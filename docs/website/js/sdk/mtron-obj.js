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
import { fURI, f } from './furi.js';
import { parseInsts } from './obj_mtron_serializer.js';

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
        if (this.tid == null) return false;
        const n = this.tid.name();
        return n != null && n !== '' && BASE_TID.has(n);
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
   Java jvm() = Pair<Call predicate, Call constructor>. A predicate is either an
   isa(rec) instruction (the `[?rec]` sugar) or a raw predicate code; the accessors
   below let a caller read tid/pred/ctor directly instead of regexing strings. */
class Type extends PlatonicObj {
    isType() { return true; }
    /* the predicate Call (an Inst for the isa form, a Code otherwise), or null */
    predicate() { return this.js[0]; }
    /* the constructor Call, or null */
    ctor() { return this.js[1]; }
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
    insts() { return [this]; }
}
class Code extends PlatonicObj {
    isCode() { return true; }
    insts() { return parseInsts(this.js); }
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

/* THE LOSSLESS JSON READ — application/x-mtron+json writes an obj as data (its _bid, _tid,
   _vid and _value kept) and reads back into the same classes the mtron text parser builds,
   so the page has one object model whichever codec answered. mirrors
   ObjJSONSerializer.decode: the base type is _bid, the tid is _tid.uri, the location is
   _vid.uri, and a rec's _value is its [key, value] pairs. */
function fromJSON(json) {
    if (json == null) return noobj;
    if (Array.isArray(json)) return new Lst(json.map(fromJSON), f('lst'), null);
    if (typeof json !== 'object') {
        if (typeof json === 'boolean') return new Bool(json, f('bool'), null);
        if (typeof json === 'number') {
            return Number.isInteger(json) ? new Int(json, f('int'), null) : new Real(json, f('real'), null);
        }
        return new Str(String(json), f('str'), null);
    }
    const bid = String(json._bid == null ? '' : json._bid);
    const tid = json._tid && json._tid.uri != null ? f(String(json._tid.uri)) : null;
    const vid = json._vid && json._vid.uri != null ? f(String(json._vid.uri)) : null;
    const value = json._value;
    const items = Array.isArray(value) ? value : [];
    const decode = (item) => (item === undefined ? noobj : fromJSON(item));
    const asRec = (pairs) => {
        const entries = new Map();
        pairs.forEach((pair) => {
            if (!Array.isArray(pair) || pair.length < 2) return;
            const key = decode(pair[0]);
            entries.set(key && key.isUri && key.isUri() ? key.js : String(key.js === undefined ? key : key.js), decode(pair[1]));
        });
        return new Rec(entries, tid, vid);
    };
    switch (bid) {
        case '/m/fail': {
            const levels = items.map((level) => String(level));
            return new Fail(levels.length ? levels[levels.length - 1] : '', tid, vid);
        }
        case '/m/inst': {
            const parts = value && typeof value === 'object' && !Array.isArray(value) ? value : {};
            return new Inst(decode(parts.args), tid, vid, parts.body === undefined ? null : decode(parts.body));
        }
        case '/m/code': return new Code(items.map(decode), tid, vid);
        case '/m/type': {
            const parts = value && typeof value === 'object' && !Array.isArray(value) ? value : {};
            return new Type([decode(parts.pred), decode(parts.ctor)], tid, vid);
        }
        case '/m/rel': return new Rel(items.map(decode), tid, vid);
        case '/m/objs': return new Objs(items.map(decode), tid, vid);
        case '/m/lst': return new Lst(items.map(decode), tid, vid);
        case '/m/rec': return asRec(items);
        case '/m/uri': return new Uri(f(String(value == null ? '' : value)), tid, vid);
        case '/m/str': return new Str(String(value == null ? '' : value), tid, vid);
        case '/m/int': return new Int(typeof value === 'string' ? parseInt(value, 10) : Number(value), tid, vid);
        case '/m/real': return new Real(typeof value === 'string' ? parseFloat(value) : Number(value), tid, vid);
        case '/m/bool': return new Bool(Boolean(value), tid, vid);
        case '/m/bytes': return new Bytes(value, tid, vid);
        default:
            if (Array.isArray(value) && value.every((pair) => Array.isArray(pair) && pair.length === 2)) return asRec(value);
            return new PlatonicObj(value, tid, vid);
    }
}

/* THE LOSSLESS JSON WRITE — the counterpart of fromJSON: an obj as data with its _bid,
   _tid, _vid (when set) and _value kept, the form application/x-mtron+json carries. the
   class names the base _bid; the obj's own tid and vid ride along unchanged. */
function toJSON(obj) {
    if (obj == null || (obj.isNoObj && obj.isNoObj())) return null;
    const tid = obj.tid != null ? {uri: String(obj.tid)} : null;
    const vid = obj.vid != null ? {uri: String(obj.vid)} : null;
    const envelope = (bid, value) => {
        const out = {_bid: bid, _tid: tid, _value: value};
        if (vid != null) out._vid = vid;
        return out;
    };
    const pairs = (rec) => [...rec.js].map(([k, v]) => [envelope('/m/uri', String(k)), toJSON(v)]);
    if (obj.isRec && obj.isRec()) return envelope('/m/rec', pairs(obj));
    if (obj.isObjs && obj.isObjs()) return envelope('/m/objs', obj.js.map(toJSON));
    if (obj.isLst && obj.isLst()) return envelope('/m/lst', obj.js.map(toJSON));
    if (obj.isUri && obj.isUri()) return envelope('/m/uri', String(obj.js));
    if (obj.isStr && obj.isStr()) return envelope('/m/str', String(obj.js));
    if (obj.isInt && obj.isInt()) return envelope('/m/int', Number(obj.js));
    if (obj.isReal && obj.isReal()) return envelope('/m/real', Number(obj.js));
    if (obj.isBool && obj.isBool()) return envelope('/m/bool', Boolean(obj.js));
    if (obj.isRel && obj.isRel()) return envelope('/m/rel', obj.js.map(toJSON));
    if (obj.isFail && obj.isFail()) return envelope('/m/fail', [String(obj.js)]);
    if (obj.isInst && obj.isInst()) return envelope('/m/inst', {args: toJSON(obj.js), lambda: 'java'});
    if (obj.isCode && obj.isCode()) return envelope('/m/code', obj.insts().map(toJSON));
    return envelope('/m/str', String(obj.js));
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

export {
    PlatonicObj, NoObj, Bool, Bytes, Int, Real, Str, Uri, Lst, Rec, Rel,
    Fail, Type, Inst, Code, Objs, noobj, of, fromJSON, toJSON, BASE_TID
};
export default PlatonicObj;
