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
import { cInt, fURI, f } from './furi.js';
import { intOf, parse, parseInsts, write } from './obj_mtron_serializer.js';

/*
 * PlatonicObj — the foundation of metatron. There are objs.
 * An obj's form is grounded in JavaScript (js). It has a reference to its type
 * (tid) and a reference to its location (vid). It is the triple (js, tid, vid),
 * aligned with Java's PlatonicObj { jvm(), tid(), vid() }.
 *
 *   Int  -> js:number        Bool -> js:boolean    Str -> js:string
 *   Real -> js:number        Bytes-> js:Uint8Array Uri -> js:fURI
 *   Lst  -> js:Array<Obj>    Rec  -> js:Map<fURI,Obj>  Rel -> js:[Obj,Obj]
 */
class PlatonicObj {
    constructor(js, tid, vid) {
        this.js = js;
        this.tid = tid;   // fURI — the type
        this.vid = vid;   // fURI — the location
    }

    /* ── type predicates ── */
    isNoObj() { return false; }
    isBool() { return false; }
    isBytes() { return false; }
    isInt() { return false; }
    isReal() { return false; }
    isStr() { return false; }
    isUri() { return false; }
    isLst() { return false; }
    isRec() { return false; }
    isRel() { return false; }
    isFail() { return false; }
    isType() { return false; }
    isInst() { return false; }
    isCode() { return false; }
    isObjs() { return false; }

    /* ── casts ──
       mono types answer their native js; poly types answer themselves (the Obj),
       matching Java's asInt() -> long but asRec() -> Rec. */
    asBool() { return this.js; }
    asBytes() { return this.js; }
    asInt() { return this.js; }
    asReal() { return this.js; }
    asStr() { return this.js; }
    asUri() { return this.js; }
    asLst() { return this; }
    asRec() { return this; }
    asRel() { return this; }

    /* ── stream: one or many, the same code ──
       a single obj yields itself; an objs yields its members. */
    *stream() { yield this; }

    /* the instructions this call composes: a code's chain, a lone inst itself,
       nothing otherwise (mirrors Java Call.insts()) */
    insts() { return []; }

    /* every obj is a function that maps an obj to an obj: this(a) -> b */
    apply(lhs) { return this; }

    /* the value at a key: a rec answers its entry, every other obj (and a missing key)
       answers noobj, so a read through an absent value composes (Java's at()) */
    at(key) { return noobj; }

    /* this obj, or the other when this is noobj (Java's orElse) */
    orElse(other) { return this; }

    /* whether this obj carries a location (vid) */
    hasVID() { return this.vid != null; }

    /* whether this obj's tid is a base type (int, real, rec, …) — the writer
       elides a base tid, so a caller asks this instead of comparing strings */
    isBaseTid() {
        return this.tid != null && baseName(this.tid) != null;
    }

    toString() { return Obj.render(this); }
}

class NoObj extends PlatonicObj {
    orElse(other) { return other; }
    constructor() { super(null, fURI.NOOBJ, null); }
    isNoObj() { return true; }
    *stream() { /* the empty stream */ }
}

class Bool extends PlatonicObj { isBool() { return true; } }
class Bytes extends PlatonicObj { isBytes() { return true; } }
class Int extends PlatonicObj { isInt() { return true; } }
class Real extends PlatonicObj { isReal() { return true; } }
class Str extends PlatonicObj { isStr() { return true; } }
class Uri extends PlatonicObj { isUri() { return true; } }
class Lst extends PlatonicObj { isLst() { return true; } }
class Rec extends PlatonicObj {
    isRec() { return true; }

    /* the value at a key (an fURI or its spelling), noobj when there is none (Java's Rec.at) */
    at(key) {
        const name = String(key);
        for (const [k, v] of this.js) if (k.toString() === name) return v;
        return noobj;
    }
}
class Rel extends PlatonicObj { isRel() { return true; } }
class Fail extends PlatonicObj {
    constructor(js, tid, vid, cause = null) {
        super(js, tid, vid);
        this.cause = cause;   // the next Fail in the cause chain, or null
    }
    isFail() { return true; }
}

/* Type — a type refines a base type (tid) under a name (vid). Its predicate and
   constructor travel as the pair (js = [predicate, constructor]), mirroring the
   Java jvm() = Pair<Call predicate, Call constructor>, and the instructions it
   declares (Java's Type.insts()) ride third. A predicate is either an
   isa(rec) instruction (the `[?rec]` sugar) or a raw predicate code; the accessors
   below let a caller read tid/pred/ctor directly instead of regexing strings. */
class Type extends PlatonicObj {
    isType() { return true; }
    /* the predicate Call (an Inst for the isa form, a Code otherwise), or null */
    predicate() { return this.js[0]; }
    /* the constructor Call, or null */
    ctor() { return this.js[1]; }
    /* the instructions the type declares (int::T[?>0][][step?int<=(){plus(1)}]) */
    declaredInsts() { return this.js[2] || []; }
    hasPredicate() { return this.js[0] != null && !this.js[0].isNoObj(); }
    hasConstructor() { return this.js[1] != null && !this.js[1].isNoObj(); }
    /* an isa predicate is a single-instruction call whose operation is `isa` */
    isIsaPredicate() {
        if (!this.hasPredicate()) return false;
        const p = this.js[0];
        if (!p.isInst()) return false;
        const n = p.name() ? p.name().toString() : '';
        return n === 'isa' || n === '/m/inst/isa';
    }
    /* the rec argument of an isa predicate (the field map), else null */
    isPredicateObj() {
        return this.isIsaPredicate() ? this.js[0].arg(0) : null;
    }
}

/* Inst — an instruction: name + typing (rng/dom) in the tid, the argument poly in
   js (a Lst or a Rec), and the body in _f (a Code, an Inst, or null). */
class Inst extends PlatonicObj {
    constructor(js, tid, vid, f = null) {
        super(js, tid, vid);
        this._f = f;
    }
    isInst() { return true; }
    /* the operation's address — the tid without its coefficient, query and poly */
    name() { return this.tid ? this.tid.basePath() : null; }
    rng() { return this.tid ? this.tid.rng() : null; }
    dom() { return this.tid ? this.tid.dom() : null; }
    args() { return this.js; }
    arg(i) {
        const a = this.js;
        if (a == null) return noobj;
        if (a.isLst()) return a.js.length > i ? a.js[i] : noobj;
        if (a.isRec()) {
            const vals = [...a.js.values()];
            return vals.length > i ? vals[i] : noobj;
        }
        return noobj;
    }
    /* the body (mtron code or another instruction), or null */
    f() { return this._f; }
    /* whether the body is a lambda, written in a host language rather than in mtron: a Java one is the code the parser
       reads from {<j>}, and one of another language is its language alone (lambda) */
    isLambda() { return this.lambda != null || (this._f != null && this._f.isCode() && this._f.js === '<j>'); }
    insts() { return [this]; }
}
/* Code — a chain of instructions, kept as its text (js), as the parser reads it. A code decoded from the machine's
   x-mtron+json also keeps the instructions the machine sent, which a reading of the text can split differently
   (*x./m/inst/plus(2) is the pointer *x, then plus(2)) */
class Code extends PlatonicObj {
    constructor(js, tid, vid, insts = null) {
        super(js, tid, vid);
        this._insts = insts;
    }
    isCode() { return true; }
    insts() { return this._insts || parseInsts(this.js); }
}

/* Objs — a multiplicity (int{4}::T in the language). js is an array of objs and
   stream() yields the members, so one code path covers one and many. */
class Objs extends Lst {
    isObjs() { return true; }
    *stream() { yield* this.js; }
}

const noobj = new NoObj();

/* a single-value stream collapses to the value itself; an empty one to noobj */
function of(objs) {
    if (!objs || objs.length === 0) return noobj;
    if (objs.length === 1) return objs[0];
    return new Objs(objs, null, null);
}

/* A COEFFICIENT FROM ITS BOUNDS (ObjJSONSerializer.coefficient): [min, max], a bound null where it is unbounded, or
   the name it carries, read through the coefficient's own spelling (min,max) as Java reads one */
function coefficientOf(bounds) {
    const [min, max] = bounds;
    if (typeof min === 'string' || typeof max === 'string')
        return cInt.parse((min == null ? '' : String(min)) + ',' + (max == null ? '' : String(max)));
    return cInt.of(min, max);
}

/* THE BASE TYPE AN ID NAMES, by the name the text parser gives it: its base path is a base type's name (int) or that
   name's home (/m/int), as Java's Tokens.BASE_TYPES holds them. A path that only ENDS in one (/x/y/int) is a type of
   its own, and names none */
function baseName(id) {
    const path = id.basePath().toString();
    const name = path.startsWith('/m/') ? path.slice(3) : path;
    return BASE_TID.has(name) ? name : null;
}

/* AN ID FROM ITS PARTS (ObjJSONSerializer.furi): its text, its span and its point. A type's id is NAMED as the machine
   writes it in x-mtron — a base type by its own name, any other through the machine's redirects — and an
   instruction's id is written whole, as x-mtron writes an instruction (generateInstHead's basePath). */
function idOf(parts, redirect, named) {
    if (parts == null || parts.uri == null) return null;
    let id = f(String(parts.uri));
    if (named) {
        const base = baseName(id);
        /* a base type's poly is named too: lst[obj_card{*}] */
        const poly = base && id.hasPoly() ? id.poly().map((part) => idOf({uri: part}, redirect, true).toString()) : null;
        id = base ? (poly ? f(base).poly(poly) : f(base)).q(id.qMap()) : redirect(id);
    }
    if (parts.s) id = id.s(coefficientOf(parts.s));
    if (parts.p) id = id.p(coefficientOf(parts.p));
    return id;
}

/* THE MACHINE'S NAMES — what *<::mem/redirect> answers, name => home (or the homes a name denotes), decoded — as the
   function BasicMemory.redirect(id, false) is: a full path to the short name the machine writes it by, the base path
   looked up and the rest of the id (span, point, query, poly, dom, rng) carried over. An id no name covers is written
   as it is. Its big() is the other way, BasicMemory.redirect(id, true): a name to the home it stands for, as the
   machine's console writes an address (a vid) in full; its count is how many names the table holds. The table holds a
   name's homes, not which of them the machine writes back by that name: a home it writes in full (stdin's
   /sys/io/stdin) is named here as the table names it. */
function redirectOf(table) {
    const rows = table != null && table.isRec() ? [...table.js] : [];
    const small = new Map();
    const big = new Map();
    for (const [name, homes] of rows) {
        const paths = [...homes.stream()].filter((home) => home.isUri()).map((home) => home.js.basePath().toString());
        paths.forEach((path) => small.set(path, String(name)));
        /* a name read as a home (BasicMemory.redirect(id, true)): the one in the machine's primary vocabulary, else the
           first, as the machine keeps a name's homes shortest first */
        if (paths.length) big.set(String(name), paths.find((path) => path.startsWith(PRIMARY_VOCABULARY)) || paths[0]);
    }
    const redirect = (id) => {
        if (!id.hasPoly() && id.isGeneric()) return id;
        const name = small.get(id.basePath().toString());
        let named = name == null ? id : f(name);
        if (id.hasPoly()) named = named.poly(id.poly().map((part) => redirect(f(part)).toString()));
        named = named.p(id.p()).q(id.qMap()).s(id.s());
        if (id.hasDom()) named = named.dom(redirect(id.dom()));
        if (id.hasRng()) named = named.rng(redirect(id.rng()));
        return named;
    };
    redirect.big = (id) => {
        const home = big.get(id.basePath().toString());
        return home == null ? id : f(home).p(id.p()).q(id.qMap()).s(id.s());
    };
    redirect.count = rows.length;
    return redirect;
}

/* THE LOSSLESS JSON READ — application/x-mtron+json writes an obj as data (its _bid, _tid, _vid and _value kept, and
   an id as its parts) and reads back into the obj the mtron text parser builds from the machine's x-mtron spelling of
   it, so a reader gets one object model whichever codec answered. Mirrors ObjJSONSerializer.decode: the base type is
   _bid, a rec's _value is its [key, value] pairs (each key keeping its spelling, as the parser keeps it: 'k', 1, a), a
   code is the chain of its instructions, and a type's name is the one the machine writes (redirect: redirectOf over
   the machine's *<::mem/redirect>; without it a name stays the path it is). */
function fromJSON(json, redirect = (id) => id) {
    if (json == null) return noobj;
    const decode = (item) => (item === undefined ? noobj : fromJSON(item, redirect));
    if (Array.isArray(json)) return new Lst(json.map(decode), f('lst'), null);
    if (typeof json !== 'object') {
        if (typeof json === 'boolean') return new Bool(json, f('bool'), null);
        if (typeof json === 'number') {
            return Number.isInteger(json) ? new Int(json, f('int'), null) : new Real(json, f('real'), null);
        }
        return new Str(String(json), f('str'), null);
    }
    const bid = String(json._bid == null ? '' : json._bid);
    const tid = idOf(json._tid, redirect, bid !== '/m/inst');
    const vid = idOf(json._vid, redirect, false);
    const value = json._value;
    const items = Array.isArray(value) ? value : [];
    const asRec = (pairs) => {
        const entries = new Map();
        const spellings = new Map();
        pairs.forEach((pair) => {
            if (!Array.isArray(pair) || pair.length < 2) return;
            const key = decode(pair[0]);
            const at = key.isUri && key.isUri() ? key.js : f(String(key.js));
            entries.set(at, decode(pair[1]));
            spellings.set(at, write(key));
        });
        const rec = new Rec(entries, tid, vid);
        if (spellings.size) rec.keySpellings = spellings;
        return rec;
    };
    switch (bid) {
        /* a fail is its chain of levels, the outermost first, each the cause of the one above it (as the parser
           reads fail::['outer']['inner']) */
        case '/m/fail': {
            const levels = items.map((level) => String(level));
            let cause = null;
            for (let i = levels.length - 1; i > 0; i--) cause = new Fail(levels[i], f('fail'), null, cause);
            return new Fail(levels.length ? levels[0] : '', tid, vid, cause);
        }
        /* a body is mtron code, or a lambda written as its language alone: a Java one is the code the parser reads
           from {<j>}; one of another language keeps its language (inst.lambda) and draws no body */
        case '/m/inst': {
            const parts = value && typeof value === 'object' && !Array.isArray(value) ? value : {};
            const body = parts.lambda === 'java' ? new Code('<j>', f('code'), null)
                : parts.lambda === undefined && parts.body !== undefined ? decode(parts.body) : null;
            const inst = new Inst(decode(parts.args), tid, vid, body);
            if (parts.lambda !== undefined) inst.lambda = String(parts.lambda);
            return inst;
        }
        /* a code is its text, as the parser keeps it: the chain of its instructions as x-mtron spells them */
        case '/m/code': {
            const insts = items.map(decode);
            return new Code(insts.map((inst) => write(inst)).join('.'), tid, vid, insts);
        }
        /* a type is named as x-mtron names it: its tid (rec, uri{?}), and the address it is registered at when that is
           another id (rec::T[?[…]]@obj_card, uri) */
        case '/m/type': {
            const parts = value && typeof value === 'object' && !Array.isArray(value) ? value : {};
            const name = idOf(json._tid, redirect, true);
            const at = idOf(json._vid, redirect, true);
            const declared = Array.isArray(parts.inst) ? parts.inst.map(decode) : [];
            return new Type([decode(parts.pred), decode(parts.ctor), declared], name,
                at == null || String(at) === String(name) ? null : at);
        }
        case '/m/rel': return new Rel(items.map(decode), tid, vid);
        case '/m/objs': return new Objs(items.map(decode), tid, vid);
        case '/m/lst': return new Lst(items.map(decode), tid, vid);
        case '/m/rec': return asRec(items);
        case '/m/uri': return new Uri(f(String(value == null ? '' : value)), tid, vid);
        case '/m/str': return new Str(String(value == null ? '' : value), tid, vid);
        /* an int past 2^53 travels as its digits, which it keeps (intOf) */
        case '/m/int': return intOf(String(value), tid, vid);
        case '/m/real': return new Real(typeof value === 'string' ? parseFloat(value) : Number(value), tid, vid);
        case '/m/bool': return new Bool(Boolean(value), tid, vid);
        /* bytes travel as their hex (0xdeadbeef) */
        case '/m/bytes': {
            const hex = String(value == null ? '' : value).replace(/^0x/i, '');
            return new Bytes(Uint8Array.from(hex.match(/../g) || [], (pair) => parseInt(pair, 16)), tid, vid);
        }
        default:
            if (Array.isArray(value) && value.every((pair) => Array.isArray(pair) && pair.length === 2)) return asRec(value);
            return new PlatonicObj(value, tid, vid);
    }
}

/* THE LOSSLESS JSON WRITE — the counterpart of fromJSON: an obj as an envelope with its _bid, _tid, _vid (when set) and
   _value kept, which fromJSON reads back as the obj it is. Its ids are the page's (a name the parser read stays that
   name), so it is not the machine's writing of the obj (ObjJSONSerializer resolves names and types arguments): it is
   how the page hands an obj to its own reader, as a test's fake machine does. */
function toJSON(obj) {
    if (obj == null || obj.isNoObj()) return null;
    /* an id as its parts: its text, and its span and point as [min, max] where they are not one */
    const bounds = (c) => [c.minName != null ? c.minName : c.min, c.maxName != null ? c.maxName : c.max];
    const id = (furi) => {
        if (furi == null) return null;
        const parts = {uri: String(furi.s(null).p(null))};
        if (!furi.s().isOne()) parts.s = bounds(furi.s());
        if (!furi.p().isOne()) parts.p = bounds(furi.p());
        return parts;
    };
    const envelope = (bid, value) => {
        const out = {_bid: bid, _tid: id(obj.tid), _value: value};
        if (obj.vid != null) out._vid = id(obj.vid);
        return out;
    };
    /* a key is the scalar its spelling reads as ('k', 1, {?}tid), or the uri it is */
    const key = (k) => toJSON(scalarOf(obj.keySpellings ? obj.keySpellings.get(k) : null) || new Uri(k, f('uri'), null));
    if (obj.isObjs()) return envelope('/m/objs', obj.js.map(toJSON));
    if (obj.isLst()) return envelope('/m/lst', obj.js.map(toJSON));
    if (obj.isRec()) return envelope('/m/rec', [...obj.js].map(([k, v]) => [key(k), toJSON(v)]));
    if (obj.isRel()) return envelope('/m/rel', obj.js.map(toJSON));
    if (obj.isUri()) return envelope('/m/uri', String(obj.js));
    if (obj.isStr()) return envelope('/m/str', String(obj.js));
    if (obj.isInt()) return envelope('/m/int', obj.text != null ? obj.text : Number(obj.js));
    if (obj.isReal()) return envelope('/m/real', Number(obj.js));
    if (obj.isBool()) return envelope('/m/bool', Boolean(obj.js));
    if (obj.isBytes()) return envelope('/m/bytes', '0x' + Array.from(obj.js, (b) => b.toString(16).padStart(2, '0')).join(''));
    if (obj.isFail()) {
        const levels = [];
        for (let level = obj; level != null; level = level.cause) levels.push(level.js == null ? '' : String(level.js));
        return envelope('/m/fail', levels);
    }
    /* a body is mtron code, or a lambda written as its language alone; a body the parser kept as its text ({4}) is the
       obj that text is */
    if (obj.isInst()) {
        const parts = {args: toJSON(obj.js)};
        const body = obj.f();
        if (obj.isLambda()) parts.lambda = obj.lambda != null ? obj.lambda : 'java';
        else if (body != null) parts.body = toJSON(body.isCode() && body._insts == null ? parse(body.js) : body);
        return envelope('/m/inst', parts);
    }
    if (obj.isCode()) return envelope('/m/code', obj.insts().map(toJSON));
    if (obj.isType()) {
        const parts = {};
        if (obj.hasPredicate()) parts.pred = toJSON(obj.predicate());
        if (obj.hasConstructor()) parts.ctor = toJSON(obj.ctor());
        if (obj.declaredInsts().length) parts.inst = obj.declaredInsts().map(toJSON);
        return envelope('/m/type', parts);
    }
    return envelope('/m/str', String(obj.js));
}

/* the scalar a key's spelling reads as, or null for a spelling that is none (ginger.local reads as code) */
function scalarOf(spelling) {
    if (spelling == null) return null;
    try {
        const read = parse(spelling);
        return read.isUri() || read.isStr() || read.isInt() || read.isReal() || read.isBool() ? read : null;
    } catch (ignored) {
        return null;
    }
}

/* the serializer lives beside this file; a placeholder keeps toString() honest */
const Obj = {
    render(obj) {
        if (obj == null) return 'noobj';
        if (obj.isNoObj()) return 'noobj';
        if (obj.isBool()) return String(obj.js);
        if (obj.isInt()) return String(obj.js);
        if (obj.isReal()) return String(obj.js);
        if (obj.isStr()) return obj.js;
        if (obj.isUri()) return obj.js.toString();
        if (obj.isFail()) return 'fail::' + obj.js;
        return (obj.tid ? obj.tid.toString() : 'obj') + '@' + (obj.vid ? obj.vid.toString() : '');
    }
};

/* base tids render bare (no `tid::` prefix, no clickable type) */
const BASE_TID = new Set(['int', 'real', 'str', 'bool', 'bytes', 'uri', 'rec', 'lst', 'rel', 'fail', 'type', 'inst', 'code', 'objs']);
/* the machine's primary vocabulary (BasicMemory.primary): a name with homes in it and elsewhere is read as its home there */
const PRIMARY_VOCABULARY = '/m/';

export {
    PlatonicObj, NoObj, Bool, Bytes, Int, Real, Str, Uri, Lst, Rec, Rel,
    Fail, Type, Inst, Code, Objs, noobj, of, fromJSON, toJSON, redirectOf, baseName
};
export default PlatonicObj;
