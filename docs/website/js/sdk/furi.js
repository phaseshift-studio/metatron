/*
 * furi.js — a mini-practical JavaScript port of studio.phaseshift.metatron.furi.fURI
 *
 * fURI is metatron's address/URI type: one immutable value that spells a scheme, an
 * authority (host:port), a path, a [poly] bracket, a {coefficient}, and a ?query —
 * with a canonical string form so that equal uris render identically.
 *
 * Ported faithfully from the Java contract (fURI.java + AbstractfURI.java + cInt.java), its methods under the
 * Java names and its static algorithms under fURI.Helper, as Java keeps them.
 * Deliberately ELIDED (documented, not hidden): the full branch/sum stream-ring algebra
 * (Helper.sum / pathSum / plus), ${…} template *evaluation* (templates are parsed and
 * rendered, never run), the deep poly bracket-matching rule, coefficient variable names
 * beyond parsing, open segment spans (Singleton.openSpan: only hasBranches reads one, as
 * no branch), and the intern pool / memoization caches. Everything a caller uses to BUILD
 * and MATCH addresses is here.
 *
 * This program is free software: you can redistribute it and/or modify it under the
 * terms of the GNU Affero General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

/* ---------------------------------------------------------------------------
 * Small utilities
 * ------------------------------------------------------------------------- */

const hashString = (s) => {
    let h = 5381;
    for (let i = 0; i < s.length; i++) h = ((h << 5) + h + s.charCodeAt(i)) | 0;
    return h;
};
const hashArray = (arr) => arr.reduce((h, x) => 31 * h + hashString(x), 1) | 0;
const arraysEqual = (a, b) => a.length === b.length && a.every((x, i) => x === b[i]);
const mapsEqual = (a, b) => {
    if (a.size !== b.size) return false;
    for (const [k, v] of a) if (b.get(k) !== v) return false;
    return true;
};
const isAlpha = (c) => /[A-Za-z]/.test(c);
const isUpper = (c) => /[A-Z]/.test(c);
const isLower = (c) => /[a-z]/.test(c);

/* A coefficient body is exactly one cInt: a signed exact or range, or a shorthand.
 * A `{...}` whose body matches this is the trailing coefficient, not a path branch. */
const COEFFICIENT_BODY =
    String.raw`-?\d+,-?\d+|,-?\d+|-?\d+,|,|-?\d+|\*\*|-\*|-\?|\?\?|\*|\+|\?|-`;
const COEFFICIENT_BODY_RE = new RegExp('^(?:' + COEFFICIENT_BODY + ')$');
/* A SEGMENT'S OPEN SPAN IS THE SEGMENT'S OWN (the Java Singleton.openSpan, over its VALUE_SEGMENT): a span after the
 * segment's atom with no bound on a side (x{*}, x{2,}) is no branch, though the span is not unrolled here */
const VALUE_SEGMENT_RE = new RegExp('^(?:\\{(' + COEFFICIENT_BODY + ')\\})?([^/{}]+?)(?:\\{(' + COEFFICIENT_BODY + ')\\})?$');
function openSpan(segment) {
    const slot = segment.endsWith('}') ? VALUE_SEGMENT_RE.exec(segment) : null;
    if (slot == null || slot[3] == null) return false;
    const span = cInt.of(slot[3]);
    return span.min() == null || span.max() == null;
}
/* A POINT AFTER A HOST IS THE URI'S POINT (Marko, 2026-12-11: //ginger{2} is "same as a data path", a/b{2}): a host's
 * name stops at a coefficient that closes the uri after it, which step 6 reads as the point, as the Java FURI_PATTERN's
 * HOST_NAME does. A brace that opens the host is the host's (//{1,2} is the names 1 and 2), and any other brace stays
 * in the name. */
const HOST_NAME_RE = new RegExp('^[^?[&<>:/](?:[^?[&<>:/{]+|\\{(?!(?:' + COEFFICIENT_BODY + ')\\}(?:\\?|$)))*');

/* the loopback host names, the wildcard's among them (the Java Singleton's LOOPBACK_HOSTS): one socket, many names */
const LOOPBACK_HOSTS = new Set([
    '0.0.0.0', '127.0.0.1', 'localhost', '::1', '[::1]', '0:0:0:0:0:0:0:1', '[0:0:0:0:0:0:0:1]',
    '::', '[::]', '0:0:0:0:0:0:0:0', '[0:0:0:0:0:0:0:0]',
]);

/* whether a bare host names loopback, one socket under several names (the Java Singleton.isLoopbackHost) */
function isLoopbackHost(host) {
    return host != null && LOOPBACK_HOSTS.has(host);
}

/* a host's labels: the subdomain (one or more labels ending with a dot), the registered domain and an optional port,
   matched whole as the Java Singleton's HOST_PATTERN is */
const HOST_PATTERN = /^((?:[^.]+\.)+)([^.]+\.[^.]+)(?::(\d+))?$/;

/* ---------------------------------------------------------------------------
 * Query ordering — the canonical spelling of a uri's query.
 * rng, dom, args lead (the instruction-signature order), then every other key in
 * REVERSE alphabetical order. This is what makes `parse(toString()).toString()`
 * an identity: one fURI has exactly one spelling.
 * ------------------------------------------------------------------------- */
const Q_LEAD = ['rng', 'dom', 'args'];

function compareQKeys(lhs, rhs) {
    const lr = Q_LEAD.indexOf(lhs);
    const rr = Q_LEAD.indexOf(rhs);
    if (lr >= 0 || rr >= 0) {
        if (lr < 0) return 1;         // a lead key precedes everything else
        if (rr < 0) return -1;
        return lr - rr;
    }
    // descending natural string order
    return rhs < lhs ? -1 : rhs > lhs ? 1 : 0;
}

function canonicalQ(query) {
    if (query == null) return new Map();
    const entries = query instanceof Map ? [...query.entries()] : Object.entries(query);
    if (entries.length === 0) return new Map();
    entries.sort((a, b) => compareQKeys(a[0], b[0]));
    return new Map(entries);
}

/* a query given whole, as a Map or a plain object of key => value, where a lone key (a string or a uri) is not */
function isQueryMap(query) {
    return query instanceof Map || (query != null && typeof query === 'object' && !(query instanceof fURI));
}

/* Percent-decode a query component: only %XX is special (a space is %20, + is a
 * literal plus — metatron never percent-encodes its own components on render). */
function decodeQueryComponent(value) {
    if (value == null || value.indexOf('%') < 0) return value;
    const bytes = [];
    let out = '';
    for (let i = 0; i < value.length; i++) {
        const c = value[i];
        const hex = c === '%' && i + 2 < value.length ? value.slice(i + 1, i + 3) : null;
        if (hex && /^[0-9A-Fa-f]{2}$/.test(hex)) {
            bytes.push(parseInt(hex, 16));
            i += 2;
        } else {
            if (bytes.length) {
                out += decodeUtf8(bytes);
                bytes.length = 0;
            }
            out += c;
        }
    }
    if (bytes.length) out += decodeUtf8(bytes);
    return out;
}

function decodeUtf8(bytes) {
    const buf = new Uint8Array(bytes);
    return new TextDecoder('utf-8').decode(buf);
}

/* ---------------------------------------------------------------------------
 * cInt — the {coefficient}: an integer interval [min, max], unbounded at either
 * end, with the shorthand spellings *, +, ?, ??, **, -, -?, -*, and ranges.
 * Its accessors are the Java cInt's: min(), max(), minName(), maxName().
 * ------------------------------------------------------------------------- */
class cInt {
    constructor(min, max, minName = null, maxName = null) {
        if (min != null && max != null && min > max)
            throw new Error('c min is greater than c max: ' + min + ' > ' + max);
        this._min = min;
        this._max = max;
        /* a COEFFICIENT VARIABLE names a bound rather than stating it (null when the bound is stated) */
        this._minName = minName;
        this._maxName = maxName;
    }

    static ZERO() {
        return C_ZERO;
    }

    static ONE() {
        return C_ONE;
    }

    static SOME() {
        return C_SOME;
    }

    static MAYBE() {
        return C_MAYBE;
    }

    static MAYBESOME() {
        return C_MAYBESOME;
    }

    static ANY() {
        return C_ANY;
    }

    static ANTIONE() {
        return cInt.of(-1, -1);
    }

    /* the interval two bounds state (one bound states an exact count), or a coefficient body read as Java's
       cInt.of(String) reads it: a bound may be NAMED rather than stated ({a} names a point, {a,b} a minimum and a
       maximum, and a stated bound may sit beside a named one, {1,b}); else a shorthand, an exact count or a range */
    static of(min, max) {
        if (typeof min !== 'string') return arguments.length >= 2 ? new cInt(min, max) : new cInt(min, min);
        const body = min;
        if (body === '') return C_ONE;
        const comma = body.indexOf(',');
        const low = comma === -1 ? body : body.slice(0, comma);
        const high = comma === -1 ? body : body.slice(comma + 1);
        const isName = (bound) => bound !== '' && /[A-Za-z]/.test(bound[0]) && /^[A-Za-z0-9_]+$/.test(bound);
        if (isName(low) || isName(high)) {
            return new cInt(
                isName(low) || low === '' ? null : Number(low),
                isName(high) || high === '' ? null : Number(high),
                isName(low) ? low : null,
                isName(high) ? high : null);
        }
        if (body === '*') return cInt.of(0, null);        // maybeSome
        if (body === ',' || body === '**') return cInt.of(null, null); // any
        if (body === '?') return cInt.of(0, 1);          // maybe
        if (body === '??') return cInt.of(-1, 1);        // anyMaybe
        if (body === '+') return cInt.of(1, null);       // some
        if (body === '-?') return cInt.of(-1, 0);        // antiMaybe
        if (body === '-') return cInt.of(null, -1);      // antiSome
        if (body === '-*') return cInt.of(null, 0);      // antiMaybeSome
        if (comma === -1) return cInt.of(Number(body));
        if (low === '') return cInt.of(null, high === '' ? null : Number(high));
        return cInt.of(Number(low), high === '' ? null : Number(high));
    }

    min() {
        return this._min;
    }

    max() {
        return this._max;
    }

    minName() {
        return this._minName;
    }

    maxName() {
        return this._maxName;
    }

    /* the shorthand predicates compare the coefficient to the one they name, as Java's C does (Objects.equals), so a
       variable is none of them; isZero and isMaybeSome read the bounds alone, as cInt overrides them */
    isZero() {
        return this._max === 0 && this._min === 0;
    }

    isOne() {
        return !this.isVariable() && this._min === 1 && this._max === 1;
    }

    isAny() {
        return !this.isVariable() && this._min == null && this._max == null;
    }

    isMaybe() {
        return !this.isVariable() && this._min === 0 && this._max === 1;
    }

    isSome() {
        return !this.isVariable() && this._min === 1 && this._max == null;
    }

    isMaybeSome() {
        return this._min === 0 && this._max == null;
    }

    /* the bounds are one, as Java's C.isExact reads them (Objects.equals): an unbounded interval is exact too */
    isExact() {
        return this._min === this._max;
    }

    isRange() {
        return !this.isExact();
    }

    isAnyMaybe() {
        return !this.isVariable() && this._min === -1 && this._max === 1;
    }

    isAntiMaybe() {
        return !this.isVariable() && this._min === -1 && this._max === 0;
    }

    isAntiSome() {
        return !this.isVariable() && this._min == null && this._max === -1;
    }

    isAntiMaybeSome() {
        return !this.isVariable() && this._min == null && this._max === 0;
    }

    isNeg() {
        return (this._min == null || this._min < 0) && this._max != null && this._max < 0;
    }

    isZeroable() {
        return (this._min == null || this._min <= 0) && (this._max == null || this._max >= 0);
    }

    isVariable() {
        return this._minName != null || this._maxName != null;
    }

    plus(rhs) {
        return new cInt(
            this._min == null || rhs._min == null ? null : this._min + rhs._min,
            this._max == null || rhs._max == null ? null : this._max + rhs._max);
    }

    neg() {
        return new cInt(
            this._max == null ? null : -this._max,
            this._min == null ? null : -this._min);
    }

    /* THE INVERSE OF THE INTERVAL PRODUCT (Java's cInt.div): the x with x·rhs = this, where there is one. A negative x
       times a non-negative [c,d] runs from x·d to x·c, so a negative bound divides by the divisor's other bound, and a
       bound divides as Java's long division does, truncating toward zero */
    div(rhs) {
        /* x·rhs = this exactly when x·(-rhs) = -this, so a divisor at or below zero flips both sides */
        const flip = rhs._max != null && rhs._max <= 0 && !rhs.isZero();
        const lhs = flip ? this.neg() : this;
        const divisor = flip ? rhs.neg() : rhs;
        const nonNegative = divisor._min != null && divisor._min >= 0;
        const minByMax = nonNegative && (lhs._min == null || lhs._min < 0);
        const minRhs = minByMax ? divisor._max : divisor._min;
        const maxRhs = nonNegative && lhs._max != null && lhs._max < 0 ? divisor._min : divisor._max;
        if ((lhs._min !== 0 && minRhs === 0) || (lhs._max !== 0 && maxRhs === 0))
            throw new Error('unable to divide {' + this + '} by {' + rhs + '}: a zero has no inverse');
        /* zero over anything is zero (0/0 = 0), and an unbounded bound on either side stays unbounded */
        const newMin = lhs._min === 0 ? 0 : lhs._min == null || minRhs == null ? null : Math.trunc(lhs._min / minRhs);
        const newMax = lhs._max === 0 ? 0 : lhs._max == null || maxRhs == null ? null : Math.trunc(lhs._max / maxRhs);
        /* ∞ over ∞ admits any bound past ±1: ±1 by convention (∞/∞ = 1, -∞/∞ = -1), or the other bound if it lies past */
        return new cInt(
            lhs._min == null && minRhs == null ? (minByMax ? Math.min(-1, newMax == null ? -1 : newMax) : 1) : newMin,
            lhs._max == null && maxRhs == null ? Math.max(1, newMin == null ? 1 : newMin) : newMax);
    }

    mult(rhs) {
        if (this.isOne()) return rhs;
        if (rhs.isOne()) return this;
        const product = (x, y) => {
            if (x === 0 || y === 0) return 0;
            if (x === -Infinity || x === Infinity || y === -Infinity || y === Infinity)
                return (x < 0) === (y < 0) ? Infinity : -Infinity;
            return x * y;
        };
        const a = this._min == null ? -Infinity : this._min;
        const b = this._max == null ? Infinity : this._max;
        const c = rhs._min == null ? -Infinity : rhs._min;
        const d = rhs._max == null ? Infinity : rhs._max;
        const low = Math.min(product(a, c), product(a, d), product(b, c), product(b, d));
        const high = Math.max(product(a, c), product(a, d), product(b, c), product(b, d));
        return new cInt(low === -Infinity ? null : low, high === Infinity ? null : high);
    }

    within(rhs) {
        const thisMin = this._min == null ? -Infinity : this._min;
        const thisMax = this._max == null ? Infinity : this._max;
        const rhsMin = rhs._min == null ? -Infinity : rhs._min;
        const rhsMax = rhs._max == null ? Infinity : rhs._max;
        return thisMin >= rhsMin && thisMax <= rhsMax;
    }

    contains(rhs) {
        const thisMin = this._min == null ? -Infinity : this._min;
        const thisMax = this._max == null ? Infinity : this._max;
        const rhsMin = rhs._min == null ? -Infinity : rhs._min;
        const rhsMax = rhs._max == null ? Infinity : rhs._max;
        return thisMin <= rhsMin && thisMax >= rhsMax;
    }

    toString() {
        if (this.isVariable())
            return (this._minName != null && this._minName === this._maxName ? this._minName
                : (this._minName != null ? this._minName : this._min == null ? '' : '' + this._min) + ',' +
                (this._maxName != null ? this._maxName : this._max == null ? '' : '' + this._max));
        if (this.isAny()) return '**';
        if (this.isMaybe()) return '?';
        if (this.isSome()) return '+';
        if (this.isMaybeSome()) return '*';
        if (this.isExact()) return '' + this._min;
        if (this.isAnyMaybe()) return '??';
        if (this.isAntiMaybe()) return '-?';
        if (this.isAntiSome()) return '-';
        if (this.isAntiMaybeSome()) return '-*';
        return (this._min == null ? '' : this._min) + ',' + (this._max == null ? '' : this._max);
    }

    equals(other) {
        return other instanceof cInt &&
            this._min === other._min && this._max === other._max &&
            this._minName === other._minName && this._maxName === other._maxName;
    }

    hashCode() {
        let h = 1;
        h = 31 * h + (this._min == null ? 0 : this._min);
        h = 31 * h + (this._max == null ? 0 : this._max);
        h = 31 * h + (this._minName == null ? 0 : hashString(this._minName));
        h = 31 * h + (this._maxName == null ? 0 : hashString(this._maxName));
        return h | 0;
    }
}

const C_ZERO = new cInt(0, 0);
const C_ONE = new cInt(1, 1);
const C_SOME = new cInt(1, null);
const C_MAYBE = new cInt(0, 1);
const C_MAYBESOME = new cInt(0, null);
const C_ANY = new cInt(null, null);

/* ---------------------------------------------------------------------------
 * Path / branch helpers (the string algebra shared by parse and render)
 * ------------------------------------------------------------------------- */

/* Split a branch body on its top-level commas: a comma inside a nested branch or
 * poly stays in its element, so `a[x,y],{b,c}/d` is two elements. */
function splitBranchElements(inner) {
    const elements = [];
    let depth = 0;
    let sb = '';
    for (let i = 0; i < inner.length; i++) {
        const ch = inner[i];
        if (ch === '{' || ch === '[') depth++;
        else if (ch === '}' || ch === ']') depth = Math.max(0, depth - 1);
        if (ch === ',' && depth === 0) {
            elements.push(sb);
            sb = '';
        } else sb += ch;
    }
    elements.push(sb);
    return elements;
}

/* Where a text's leading coefficient closes (`{2}b` → index of `}`), or -1. */
function leadingCoefficient(text) {
    const end = text.startsWith('{') ? text.indexOf('}') : -1;
    return end > 0 && COEFFICIENT_BODY_RE.test(text.slice(1, end)) ? end : -1;
}

/* Normalize one path segment as a set of paths: a singleton branch collapses to
 * its atom; a leading branch of absolute elements hoists its marker into a leading
 * empty segment (`{/a,/b}` → `["", {a,b}]`), unless those would read as a coefficient. */
function normalizeBranch(segment, leading) {
    if (segment.length < 2 || segment[0] !== '{' || segment[segment.length - 1] !== '}')
        return [segment];
    const elements = splitBranchElements(segment.slice(1, -1));
    const relative = elements.map((e) => (e.startsWith('/') ? e.slice(1) : e));
    const absolute = leading && elements.every((e) => e.startsWith('/')) &&
        (elements.length === 1 || !COEFFICIENT_BODY_RE.test(relative.join(',')));
    const atoms = absolute ? relative : elements;
    const branch = atoms.length === 1 ? atoms[0] : '{' + atoms.join(',') + '}';
    return absolute ? ['', branch] : [branch];
}

/* Split a path on top-level `/` only — a `/` inside a {branch} or ${template} stays
 * in its segment (mimics String.split("/"): a trailing empty segment is dropped). */
function splitPath(pathStr) {
    const raw = [];
    let depth = 0;
    let sb = '';
    for (let i = 0; i < pathStr.length; i++) {
        const ch = pathStr[i];
        if (ch === '$' && pathStr[i + 1] === '{') {
            const close = pathStr.indexOf('}', i + 2);
            sb += pathStr.slice(i, close + 1);
            i = close;
            continue;
        }
        if (ch === '{') depth++;
        else if (ch === '}') depth = Math.max(0, depth - 1);
        if (ch === '/' && depth === 0) {
            raw.push(sb);
            sb = '';
        } else sb += ch;
    }
    if (sb.length > 0 || raw.length === 0) raw.push(sb);
    const segments = [];
    for (let i = 0; i < raw.length; i++) segments.push(...normalizeBranch(raw[i], i === 0));
    return segments;
}

/* Expand the first branch of a text, and recursively the rest, into every text it
   spells with that text's point (the Java Helper.expand). */
function expand(text) {
    let open = -1, close = -1, depth = 0, square = 0;
    for (let i = 0; i < text.length && close === -1; i++) {
        const ch = text[i];
        if (ch === '[') square++;
        else if (ch === ']') square--;
        else if (square !== 0) continue;
        else if (ch === '?' && depth === 0) break;
        else if (ch === '{') { if (depth === 0) open = i; depth++; }
        else if (ch === '}' && --depth === 0) close = i;
    }
    if (close === -1) return [{str: text, point: cInt.ONE()}];
    const head = text.slice(0, open);
    const body = text.slice(open + 1, close);
    const tails = expand(text.slice(close + 1));
    const expanded = [];
    if (COEFFICIENT_BODY_RE.test(body)) {
        const point = close + 1 < text.length && '/{},?[]&'.indexOf(text[close + 1]) < 0;
        for (const tail of tails)
            expanded.push(point
                ? {str: head + tail.str, point: cInt.of(body).mult(tail.point)}
                : {str: head + '{' + body + '}' + tail.str, point: tail.point});
        return expanded;
    }
    for (const element of splitBranchElements(body)) {
        const end = leadingCoefficient(element);
        const point = end === -1 ? cInt.ONE() : cInt.of(element.slice(1, end));
        for (const alternative of expand(element.slice(end + 1)))
            for (const tail of tails)
                expanded.push({str: head + alternative.str + tail.str, point: point.mult(alternative.point).mult(tail.point)});
    }
    return expanded;
}

/* The last top-level `{...}` pair, as [open, close], or null. */
function lastTopLevelBrace(text) {
    let depth = 0;
    let close = -1, open = -1;
    for (let i = text.length - 1; i >= 0; i--) {
        const ch = text[i];
        if (ch === '}') {
            if (depth === 0 && close === -1) close = i;
            depth++;
        } else if (ch === '{') {
            depth--;
            if (depth === 0 && close !== -1) {
                open = i;
                break;
            }
        }
    }
    return open === -1 || close === -1 ? null : [open, close];
}

/* The first `[` at brace-depth 0 (a poly open), skipping ${…}. */
function firstTopLevelBracket(text) {
    let brace = 0;
    for (let i = 0; i < text.length; i++) {
        const ch = text[i];
        if (ch === '$' && text[i + 1] === '{') {
            i = text.indexOf('}', i + 2);
            continue;
        }
        if (ch === '{') brace++;
        else if (ch === '}') brace = Math.max(0, brace - 1);
        else if (ch === '[' && brace === 0) return i;
    }
    return -1;
}

/* The `]` that closes the bracket opening at open, skipping ${…}: a template inside the brackets computes entries, and its
   expression may contain a `]` (lst[${[int,int]}]), as the Java FURI_TEMPLATE_PATTERN reads it. */
function bracketClose(text, open) {
    for (let i = open + 1; i < text.length; i++) {
        if (text[i] === '$' && text[i + 1] === '{') {
            i = text.indexOf('}', i + 2);
            if (i === -1) return -1;
        } else if (text[i] === ']') return i;
    }
    return -1;
}

/* The first `?` at brace- and bracket-depth 0, skipping ${…}. */
function topLevelQuestion(text) {
    let brace = 0, bracket = 0;
    for (let i = 0; i < text.length; i++) {
        const ch = text[i];
        if (ch === '$' && text[i + 1] === '{') {
            i = text.indexOf('}', i + 2);
            continue;
        }
        if (ch === '{') brace++;
        else if (ch === '}') brace = Math.max(0, brace - 1);
        else if (ch === '[') bracket++;
        else if (ch === ']') bracket = Math.max(0, bracket - 1);
        else if (ch === '?' && brace === 0 && bracket === 0) return i;
    }
    return -1;
}

/* the folded segments, or null when nothing folds. A route's hops lead its path and are its location, never data
   (the Java AbstractfURI.foldDotSegments), so the fold starts past them and a .. never pops one: //1//2/../x keeps
   its .., where popping the hop would spell the route //1//x */
function foldDotSegments(path) {
    const hops = Helper.hopsEnd(path);
    const from = 1 < hops ? hops : 0;
    let folded = null;
    for (let i = from; i < path.length; i++) {
        const seg = path[i];
        if (seg === '.') {
            if (folded == null) folded = path.slice(0, i);
            continue;
        }
        if (seg === '..') {
            if (folded == null) folded = path.slice(0, i);
            if (folded.length > from && folded[folded.length - 1] !== '..') {
                /* the data absorbs at its root (RFC 3986: /.. is /), as the Java AbstractfURI.foldDotSegments: an
                   absolute path's root marker is no segment, so a .. that meets it is dropped */
                if (!(from === 0 && folded.length === 1 && folded[0] === '')) folded.pop();
            } else folded.push(seg); // a leading `..` is kept (a displacement)
            continue;
        }
        if (folded != null) folded.push(seg);
    }
    /* a fold that lands on the root is the root, which this port spells ['', ''] as it parses / */
    if (folded != null && folded.length === 1 && folded[0] === '') return ['', ''];
    return folded == null ? null : folded;
}

/* A BRACKET'S TEMPLATES (the Java fURI.Helper.polyTemplates): the templates of the other components as given, and a POLY
   template for each ${…} in an entry of the poly the uri is built with, so a bracket built apart from the rest of the uri
   has its templates as a parsed whole does, and a replaced bracket's templates leave with it */
function polyTemplates(poly, templates) {
    const held = poly.some((entry) => entry != null && entry.includes('${'));
    if (!held && !(templates != null && templates.some((t) => t.component === 'POLY'))) return templates;
    const all = templates == null ? [] : templates.filter((t) => t.component !== 'POLY');
    for (const entry of held ? poly : []) {
        const re = /\$\{([^}]+)\}/g;
        let m;
        while ((m = re.exec(entry == null ? '' : entry))) all.push({component: 'POLY', expr: m[1]});
    }
    return all.length === 0 ? null : all;
}

/* THE TEMPLATES A QUERY HOLDS AS THE URI'S OWN (the Java fURI.Singleton.queryTemplates): a ${…} anywhere but in the
   value of an instruction signature's dom=, rng= or args=, a query that states a dom or a rng, whose templates are the
   signature's, computed as a call binds; any other query's are its own, an args= value's among them */
function queryTemplates(query) {
    const signature = /(^|&)(dom|rng)=/.test(query);
    const templates = [];
    const re = /\$\{([^}]+)\}/g;
    let m;
    while ((m = re.exec(query))) {
        const pair = query.lastIndexOf('&', m.index) + 1;
        if (!signature || !/^(dom|rng|args)=/.test(query.slice(pair))) templates.push(m[1]);
    }
    return templates;
}

function extractTemplates(schemeStr, hostStr, portStr, pathStr, queryStr) {
    const templates = [];
    const scan = (component, str) => {
        if (str == null) return;
        const re = /\$\{([^}]+)\}/g;
        let m;
        while ((m = re.exec(str))) templates.push({component, expr: m[1]});
    };
    scan('SCHEME', schemeStr);
    scan('HOST', hostStr);
    scan('PORT', portStr);
    scan('PATH', pathStr);
    for (const expr of queryStr == null ? [] : queryTemplates(queryStr)) templates.push({component: 'QUERY', expr});
    return templates.length === 0 ? null : templates;
}

/* ---- THE ALGORITHMS BEHIND THE CONTRACT, under the names the Java fURI.Helper gives them ----
   THE MACHINE PART (docs/design/furi-location-data.md) is a location's sub-authority, a machine on its host: the anchor
   (the host's root '' or here '~'), then one label per step below it. A MACHINE CLOSES WITH :: (ruling 11): its closing
   is an empty last label (::a:: is ['', 'a', '']), the anchor alone is a machine already (:: is ['']), and a label left
   unclosed is a part, a component (::a::proc). Data hangs off either: ::a::/x is the machine's, ::a::proc/fail the
   part's. */
const Helper = {
    /* A PATH'S TEXT CUT INTO ITS SEGMENTS, as String.split("/") cuts it, but only at a / outside braces, so a branch of
       sub-paths ({a/b,c/d}) stays one segment: a text with no / is its one segment, and trailing empty segments drop */
    split(path) {
        const segments = [];
        let depth = 0;
        let start = 0;
        for (let i = 0; i < path.length; i++) {
            const ch = path[i];
            if (ch === '{') depth++;
            else if (ch === '}') depth = Math.max(0, depth - 1);
            else if (ch === '/' && depth === 0) {
                segments.push(path.slice(start, i));
                start = i + 1;
            }
        }
        segments.push(path.slice(start));
        if (segments.length === 1) return segments;
        while (segments.length && segments[segments.length - 1] === '') segments.pop();
        return segments;
    },

    /* the argument types an args value holds: absent, empty and [] are no arguments, and the body splits on its
       top-level commas, so a coefficient (A{2,3}), a branch or a poly keeps its own */
    args(value) {
        if (value == null) return [];
        let body = value.trim();
        if (body.startsWith('[') && body.endsWith(']')) body = body.slice(1, -1);
        if (body.trim() === '') return [];
        const args = [];
        let depth = 0;
        let start = 0;
        for (let i = 0; i < body.length; i++) {
            const ch = body[i];
            if (ch === '{' || ch === '[') depth++;
            else if (ch === '}' || ch === ']') depth = Math.max(0, depth - 1);
            else if (ch === ',' && depth === 0) {
                args.push(f(body.slice(start, i).trim()));
                start = i + 1;
            }
        }
        args.push(f(body.slice(start).trim()));
        return args;
    },

    /* argument types as the lst-valued text the args component stores: one uri per element, [int,rec] */
    argsString(args) {
        return '[' + args.map(String).join(',') + ']';
    },

    /* a machine part as written: the anchor, then :: before each label; nothing for none */
    machineText(machine) {
        return machine.length === 0 ? '' : machine[0] + '::' + machine.slice(1).join('::');
    },

    /* the machine part's rule, checked where every fURI is built. a label is a name or a sum of names in braces;
       an empty label is a closing, so it ends the part and follows a label; a variable hangs from a machine
       (::a:::c), never from a part; here hangs from no host, and a scheme with no authority (fs:README) or an
       empty one takes no machine part. A bare root before data is unlocated: after a host it is that host's root
       (//0:: is //0), with none it is this host's (ruling 9: ::/x is /x), unless relative data hangs from it
       (:::c, the root's variable) or a hop follows it (:://1/x) */
    machine(machine, scheme, host, path) {
        if (machine == null || machine.length === 0) return [];
        const anchor = machine[0];
        if (anchor !== '' && anchor !== '~')
            throw new Error('a machine part hangs from the root (::) or from here (~::), not from ' + anchor);
        if ((host != null && (anchor !== '' || host === '')) || (scheme != null && host == null))
            throw new Error((host == null ? 'a scheme with no authority' : host === '' ? 'an empty authority' : 'a host')
                + ' takes no machine part ' + Helper.machineText(machine));
        for (let i = 1; i < machine.length; i++) {
            const label = machine[i];
            if (label === '' ? (i === 1 || i < machine.length - 1)
                : (label.includes('/') || label.includes(':')
                    || (label.includes('{') && (label[0] !== '{' || label[label.length - 1] !== '}'))))
                throw new Error("'" + label + "' is no machine label: a label is a name, or a sum of names in braces");
        }
        const relative = path != null && path.length !== 0 && path[0] !== '';
        if (relative && machine.length > 1 && machine[machine.length - 1] !== '' && machine[machine.length - 1] !== '..')
            throw new Error('the part ' + Helper.machineText(machine) + ' keeps no variable: a variable hangs from a '
                + 'machine (' + Helper.machineText(machine) + '::)');
        const hop = host == null && path != null && path.length > 1 && path[0] === '' && path[1] === '';
        if (machine.length === 1 && anchor === '' && !relative && !hop
            && (host != null || (path != null && path.length !== 0)))
            return [];
        return [...machine];
    },

    /* A HOST IS A NAME, A BRANCH OF NAMES, OR A NAME ITS POINT LEADS: a brace in a host is the whole host, a branch of
       names whose members are hosts in turn after the point each leads with, or a point leading a name ({2}east). A
       point after a host is the uri's own and closes it, so //ginger{2}/data is no uri, and a brace of names glued to
       a name (//peer{a,b}, //ginger{a}) names no host. A later hop's host is held to the same rule (normalHops). A host
       that holds a template is the template's */
    validateHost(host) {
        if (host == null || (!host.includes('{') && !host.includes('}')) || host.includes('${')) return;
        const open = host.indexOf('{');
        const close = closingBrace(host, open);
        if (open === 0 && close === host.length - 1) {
            for (const member of splitBranchElements(host.slice(1, close)))
                Helper.validateHost(member.slice(leadingCoefficient(member) + 1));
            return;
        }
        if (open === 0 && close !== -1 && COEFFICIENT_BODY_RE.test(host.slice(1, close))) {
            const name = host.slice(close + 1);
            if (!name.includes('{') && !name.includes('}')) return;
        }
        throw new Error(host + ' names no host: a brace in a host is the whole host ({a,b}) or a point before its name '
            + '({2}east), and a point after it closes the uri (//ginger{2})');
    },

    /* THE LATER HOPS, EACH HELD TO THE HOST'S RULE AND WRITTEN AS A FIRST HOP IS (the Java Helper.normalHops): a later
       hop's host obeys validateHost, and the hop is written with its port's digits and its machine part, the root alone
       collapsing after the host, so //a//b:: is //a//b and //a//b:0080 is //a//b:80, as //b:: is //b. A hop whose text
       reads no single host and port (12:05:30, a:b:1::) or whose host holds a brace ({a}::) is kept as written. The path
       itself where every hop is written so */
    normalHops(path) {
        let normal = path;
        for (let at = 1, end = Helper.hopsEnd(path); at < end; at += 2) {
            const hop = path[at + 1];
            Helper.validateHost(hop.slice(0, hostEnd(hop)));
            const host = hop.startsWith('[') ? Math.max(0, hop.indexOf(']')) + 1 : hostEnd(hop);
            const machine = hop.indexOf('::', host);
            const portEnd = machine === -1 ? hop.length : machine;
            let digit = host + 1;
            while (digit < portEnd && hop[digit] >= '0' && hop[digit] <= '9') digit++;
            const padded = portEnd - host > 2 && hop[host + 1] === '0';
            const root = machine !== -1 && machine + 2 === hop.length;
            if ((portEnd > host && hop[host] !== ':') || digit < portEnd || hop.includes('{') || (!padded && !root))
                continue;
            let first = host + 1;
            while (first < portEnd - 1 && hop[first] === '0') first++;
            if (normal === path) normal = [...path];
            normal[at + 1] = hop.slice(0, host) + (portEnd === host ? '' : ':' + hop.slice(first, portEnd))
                + (root || machine === -1 ? '' : hop.slice(machine));
        }
        return normal;
    },

    /* where a route's hops end, the index of the first segment past them. A hop is an empty segment and then the
       authority it switches to, a host and at most a numeric port, with its machine part (1::b::, [::1]:8555::b::); a
       hop's variable waits for §8 (1:::c is no hop). The hops lead the path and end where its data begins:
       //0//1::b::/x is ['', '', '1::b::', 'x'], its hops ending at 3 */
    hopsEnd(path) {
        if (path.length === 0 || path[0] !== '') return 0;
        let at = 1;
        for (; at + 1 < path.length && path[at] === ''; at += 2) {
            const next = path[at + 1];
            const bracket = next.startsWith('[') ? Math.max(0, next.indexOf(']')) : 0;
            const machine = next.indexOf('::', bracket);
            const authority = machine === -1 ? next : next.slice(0, machine);
            const colon = next.startsWith('[') ? authority.indexOf(':', bracket) : authority.lastIndexOf(':');
            if (authority === '' || authority === '.'
                || (colon !== -1 && !/^[0-9]+$/.test(authority.slice(colon + 1)))
                || (machine !== -1 && next.slice(machine).replaceAll('::', '').includes(':'))) break;
        }
        return at;
    },

    /* THE NAMESPACE PREFIX A RELATIVE URI'S DATA LEADS WITH, read by the parser's own scheme rule (the Java
       Helper.leadingPrefix): //1:::fs:a leads with fs, as fs:a's scheme is fs. null for any other uri, and for a first
       segment the parser reads no scheme in */
    leadingPrefix(name) {
        if (!name.hasMachine() || !name.isRelative() || name.path()[0].indexOf(':') < 0) return null;
        return f(name.path()[0]).scheme();
    },

    /* DATA WITH ITS NAMESPACE PREFIX WRITTEN INTO ITS FIRST SEGMENT, as a relative uri writes it (the Java
       Helper.prefixed): fs and a/b are fs:a/b, fs and /x are fs:/x, and fs with no data is fs: */
    prefixed(prefix, data) {
        return [prefix + ':' + (data.length === 0 ? '' : data[0]), ...data.slice(1)];
    },

    /* A RELATIVE URI'S DATA WITH ITS NAMESPACE PREFIX TAKEN OUT of its first segment, the converse of prefixed (the
       Java Helper.unprefixed): fs: alone is no data */
    unprefixed(prefix, path) {
        const first = path[0].slice(prefix.length + 1);
        return first === '' && path.length === 1 ? [] : [first, ...path.slice(1)];
    }
};

/* the machine part a location leads with, and the text after it. it opens with :: from the root or ~:: from
   here, takes one label after each ::, a brace whole (::a::{b,c}), and ends at the data: a / opens absolute
   data (::a::/x), a single : a variable, data relative from there (::a:::c/d), a // a later hop. past it a ::
   is data like any other character (fs:/usr/share/man/man3/Data::Dumper.3perl.gz) */
function machineOf(text) {
    const open = text.startsWith('::') ? 0 : text.startsWith('~::') ? 1 : -1;
    if (open === -1) return [[], text];
    const machine = [open === 0 ? '' : '~'];
    let i = open;
    while (text.startsWith('::', i)) {
        const start = i += 2;
        for (let brace = 0; i < text.length && (brace !== 0 || (text[i] !== '/' && text[i] !== ':')); i++)
            brace += text[i] === '{' ? 1 : text[i] === '}' ? -1 : 0;
        const label = text.slice(start, i);
        if (label === '' && text.startsWith('::', i)) throw new Error('an empty machine label in ' + text);
        /* a closing :: makes the labels before it a machine; the anchor alone is a machine already */
        if (label !== '' || machine.length > 1) machine.push(label);
    }
    return [machine, text.startsWith(':', i) ? text.slice(i + 1) : text.slice(i)];
}

/* the brace that closes the one opening at open, or -1 when none opens there or none closes it */
function closingBrace(text, open) {
    for (let i = Math.max(0, open), depth = 0; open >= 0 && i < text.length; i++) {
        if (text[i] === '{') depth++;
        else if (text[i] === '}' && --depth === 0) return i;
    }
    return -1;
}

/* a hop's host ends at its port or its machine part, the first : outside a brace ({c::m::,d::m::} is stops) */
function hostEnd(hop) {
    for (let i = 0, depth = 0; i < hop.length; i++) {
        const ch = hop[i];
        if (ch === '{') depth++;
        else if (ch === '}') depth--;
        else if (ch === ':' && depth === 0) return i;
    }
    return hop.length;
}

/* a uri's data is made absolute where a location leads it: an authority with no machine part, or a machine
   part that holds no variable (::a::b:: extended by x is ::a::b::/x) */
function located(uri) {
    return !uri.hasMachine() ? uri._host != null : !uri.isRelative();
}

/* a machine part on the right joins a location's below its closing, as the normal form appends it: ::a::b:: and
   ::net make ::a::b::net, the root's :: and ::net make ::net, and a right that names no label below its anchor
   joins nothing, so the closing stays (::a:: and :: make ::a::) */
function joinMachine(left, right) {
    if (left.length === 0) return right;
    const keep = right.length > 1 && left.length > 1 && left[left.length - 1] === '' ? left.length - 1 : left.length;
    return [...left.slice(0, keep), ...right.slice(1)];
}

/* how far past the root a uri stands: a span that is a whole negative number -n is the anti-machine n steps above the
   root (ruling 18: ::.. is {-1}::), and any other uri stands at none (the Java AbstractfURI.pastRoot) */
function pastRoot(uri) {
    const span = uri.s();
    return span.min() != null && span.min() === span.max() && span.min() < 0 ? -span.min() : 0;
}

/* a machine part that steps up is a walk from the machine the left stands at (the Java AbstractfURI.walk): the right's
   anti-machine span -n pops n labels first, then each .. pops one and each label pushes one (::a::b:: and ::.. make
   ::a::); a pop past the root steps into the anti-machine, counted in past, and one past here stays a reference above
   it (~:: and ::.. make ~::..) */
function walkMachine(left, past, right) {
    const anchor = left.length === 0 ? '' : left[0];
    const labels = left.slice(1);
    if (labels.length && labels[labels.length - 1] === '') labels.pop();
    let closed = true;
    for (const step of [...Array(pastRoot(right)).fill('..'), ...right.machine().slice(1)]) {
        if (step === '..') {
            if (labels.length && labels[labels.length - 1] !== '..') labels.pop();
            else if (anchor === '~') labels.push(step);
            else past++;
            closed = true;
        } else if (step !== '') {
            labels.push(step);
            closed = false;
        } else closed = true;
    }
    const machine = [anchor, ...labels];
    if (closed && labels.length && labels[labels.length - 1] !== '..') machine.push('');
    return {machine, past};
}

/* a location's point after its closing, ::a::{2}: one whole number in braces, as a range reads as a branch of labels */
const POINT_LABEL_RE = /^\{-?\d+\}$/;
/* a stand-in for a brace while the fold says whether a .. pops it */
const PLACEHOLDER_LABEL = '\uE000';
/* a .. as a label of a brace's body: a term, a term behind its point ({2}..), a label of a term (b::..) or a term of a
   nested brace ({..,c}) */
const DOTS_LABEL_RE = /(?:^|[{,}]|::)\.\.(?:$|[},]|::)/;

/* THE CROSSROADS (docs/design/furi-location-data.md §4, ruling 7; the Java fURI.Singleton.crossroads): a location and
   its data read as moves along three dimensions, the network, the machine and the data. A . is "here" on the dimension
   its delimiter names: a no-op on the dimension the text is on (//a//.//e is //a//e, ::a::.::c:: is ::a::c::), and on
   one the text already passed the crossroads, after which each part is a move from here along its own dimension, the
   other two riding along: //e appends e, dialed from the last host's root (//a::b::/c/d//.//e is //a//e::b::/c/d), //..
   drops the last host, ::x:: sets the machine from the host's root and ~::x:: goes below here, ::.. goes up to a
   machine, /x sets the data and :x a variable. Written without a crossroads, a route is as it was taken: //.. drops a
   hop with its machine part. A step up past the root is counted: the anti-machine, the root's span -n after n steps
   (ruling 18). The answer is the normal form's text, its crossroads and no-op dots folded, and the steps taken past the
   root. Refused: going back past the text's own first host, which only a trail answers; a machine below here moved
   onto a host; a variable right after a host, where a colon reads a port; and a later hop's variable, which waits for
   §8 */
function crossroads(text) {
    const last = (list) => list[list.length - 1];
    const hosts = [null]; // the reader's own stop first
    const machines = [null];
    let data = '';
    let relative = false;
    let moving = false; // past a crossroads, every part is a move
    let fresh = true; // the next ::label opens a machine part from the host's root
    let dimension = 0; // 0 the network, 1 the machine, 2 the data
    let pastRoot = 0; // the steps taken above the root, the anti-machine's negated span
    let i = 0;
    while (i < text.length) {
        if (dimension === 2) {
            /* data runs on to the next crossroads, a //. or ::. outside braces (ruling 6) */
            let at = i;
            for (let depth = 0; at < text.length; at++) {
                depth += text[at] === '{' ? 1 : text[at] === '}' && depth > 0 ? -1 : 0;
                if (depth === 0 && (text.startsWith('//.', at) || text.startsWith('::.', at))
                    && (at + 3 === text.length || text[at + 3] === '/' || text[at + 3] === ':'
                        || text.startsWith('~::', at + 3))) break;
            }
            data += text.slice(i, at);
            if (at === text.length) break;
            dimension = text.startsWith('//', at) ? 0 : 1;
            /* here on the machine, where a host wrote none, is that host's root */
            if (dimension === 1 && last(hosts) != null && last(machines) == null) machines[machines.length - 1] = [''];
            moving = true;
            fresh = true;
            i = at + 3;
        } else if (text.startsWith('//', i)) {
            /* an authority as a uri reads one: a host, an IP literal's colons its own, and at most a numeric port */
            let end = i + 2;
            if (end < text.length && text[end] === '[') end = Math.max(end + 1, text.indexOf(']', end) + 1);
            while (end < text.length && '?[&<>:/'.indexOf(text[end]) < 0) end++;
            if (end + 1 < text.length && text[end] === ':' && /[0-9]/.test(text[end + 1]))
                for (end++; end < text.length && /[0-9]/.test(text[end]); end++) ;
            const authority = text.slice(i + 2, end);
            i = end;
            if (authority === '.') moving = moving || dimension !== 0;
            else if (authority === '..') {
                if (hosts.length === 1) throw new Error(text + ' goes back past its own first host, which only a trail answers');
                hosts.pop();
                const back = machines.pop();
                if (moving) machines[machines.length - 1] = back;
            } else {
                const carried = moving ? last(machines) : null;
                if (moving) machines[machines.length - 1] = null;
                if (carried != null && carried[0] === '~')
                    throw new Error(text + ' moves a machine below here onto a host, where here is not');
                hosts.push(authority);
                machines.push(carried);
                fresh = true;
            }
            dimension = 0;
        } else if (text.startsWith('::', i) || text.startsWith('~::', i)) {
            if (text[i] === '~') {
                if (last(machines) == null) machines[machines.length - 1] = ['~'];
                fresh = false;
                i++;
                /* here alone names no move: the :: after ~ is the anchor's own, never a closing */
                if (text.startsWith('::', i) && (i + 2 === text.length || text[i + 2] === '/'
                    || (text[i + 2] === ':' && !text.startsWith('::', i + 2)))) i += 2;
            }
            while (text.startsWith('::', i)) {
                let end = i + 2;
                for (let brace = 0; end < text.length && (brace !== 0 || (text[end] !== '/' && text[end] !== ':')); end++)
                    brace += text[end] === '{' ? 1 : text[end] === '}' ? -1 : 0;
                const label = text.slice(i + 2, end);
                i = end;
                if (label === '.') {
                    /* here on the machine dimension: the :: before the dot closed the label it follows, so ::a::. is
                       ::a::, as RFC 3986 folds /a/. to /a/ */
                    const machine = last(machines);
                    if (machine != null && machine.length > 1 && last(machine) !== '' && last(machine) !== '..')
                        machine.push('');
                    continue;
                }
                /* a machine closes with :: (ruling 11): a label goes on below a closed machine, and an empty one closes
                   the machine it ends */
                if ((fresh && label !== '..') || last(machines) == null) machines[machines.length - 1] = [''];
                const machine = last(machines);
                if (machine.length > 1 && last(machine) === '' && label !== '') machine.pop();
                if (label === '..') {
                    /* up to a machine: past what the text wrote a reference below here stays as written, and up from
                       the root is a step into the anti-machine, counted */
                    if (machine.length > 1 && last(machine) !== '..') machine.pop();
                    else if (machine[0] === '~') machine.push(label);
                    else pastRoot++;
                    if (machine.length > 1 && last(machine) !== '..') machine.push('');
                } else if (label !== '' || (machine.length > 1 && last(machine) !== '' && last(machine) !== '..'))
                    machine.push(label);
                fresh = false;
            }
            dimension = 1;
        } else {
            /* the data opens: from a crossroads it is set anew, and a single colon opens a variable, which hangs from a
               machine part, as right after a host a colon reads a port (§8) */
            if (text[i] === ':' && last(hosts) != null && last(machines) == null)
                throw new Error(text + ' puts a variable right after a host, where a colon reads a port');
            if (moving) data = '';
            relative = text[i] !== '/';
            i += text[i] === ':' ? 1 : 0;
            dimension = 2;
        }
    }
    let normal = '';
    for (let h = 0; h < hosts.length; h++) {
        if (hosts[h] != null) normal += '//' + hosts[h];
        /* after a host its bare root is the host itself (ruling 1), written only for a variable to hang from */
        const machine = machines[h];
        if (machine != null && !(hosts[h] != null && machine.length === 1 && machine[0] === ''
            && !(relative && data !== '' && h === hosts.length - 1)))
            normal += Helper.machineText(machine);
    }
    if (data !== '') {
        if (relative && hosts.length > 2)
            throw new Error(text + ' gives a later hop a variable, which waits for the variables of §8');
        normal += (!relative ? '' : last(machines) != null ? ':' : last(hosts) != null ? ':::' : '') + data;
    }
    return [normal, pastRoot];
}

/* A BRANCH IN THE MACHINE PART DISTRIBUTES OVER THE DOTS THAT MEET IT (ruling 18; the Java fURI.Singleton.distributed):
   a braced label that a later .. pops, or one that holds a .. itself, is the sum of its terms, each parsed, and so
   folded, alone; a term's point goes with it ({{2}b,c}). Terms that land on one uri add their points, so
   ::a::{b,c}::.. is ::a:: twice, ::a::{2}; terms that land on different uris make a sum of uris (::a::{b::c,d}::.. is
   {::a::,::a::b::}), which only the Java port builds, so it is refused here. The location is the text from its host
   or its machine part to the end of its data, pathStart where the data's text begins in it; the answer is null when no
   brace in the location is to be distributed */
function distributed(prefix, location, pathStart, suffix) {
    /* the machine part the location leads with, read as machineOf reads it: a brace in the data is the data's */
    const lead = location.startsWith('::', pathStart) ? pathStart
        : location.startsWith('~::', pathStart) ? pathStart + 1 : -1;
    if (lead === -1 || location.includes(PLACEHOLDER_LABEL)) return null;
    let machineEnd = lead;
    while (machineEnd < location.length && location.startsWith('::', machineEnd)) {
        machineEnd += 2;
        for (let depth = 0; machineEnd < location.length
        && (depth !== 0 || (location[machineEnd] !== '/' && location[machineEnd] !== ':')); machineEnd++)
            depth += location[machineEnd] === '{' ? 1 : location[machineEnd] === '}' ? -1 : 0;
    }
    for (let open = location.indexOf('::{', lead); open >= 0 && open < machineEnd; open = location.indexOf('::{', open + 1)) {
        /* the brace whole, as a label only when it is the whole label: a / or a : ends it, or the text does */
        let close = open + 2;
        for (let depth = 0; close < machineEnd; close++) {
            depth += location[close] === '{' ? 1 : location[close] === '}' ? -1 : 0;
            if (depth === 0) break;
        }
        if (close >= machineEnd
            || (close + 1 < location.length && location[close + 1] !== '/' && location[close + 1] !== ':')) continue;
        const body = location.slice(open + 3, close);
        /* a .. anywhere in the brace is a term that walks; else the fold says whether a later .. pops the brace */
        if (!DOTS_LABEL_RE.test(body)) {
            if (!location.includes('::.')) continue;
            let popped;
            try {
                popped = !crossroads(location.slice(0, open + 2) + PLACEHOLDER_LABEL + location.slice(close + 1))[0]
                    .includes(PLACEHOLDER_LABEL);
            } catch (refused) {
                return null; // what the fold refuses is refused as written, by the parse that follows
            }
            if (!popped) continue;
        }
        /* each term in the brace's place, with its point: an empty term is the location without the label, closed
           unless what follows brings its own closing */
        const before = prefix + location.slice(0, open);
        const after = location.slice(close + 1) + suffix;
        const terms = splitBranchElements(body).map((term) => {
            const point = term.startsWith('{') ? term.indexOf('}') : -1;
            const pointed = point > 0 && COEFFICIENT_BODY_RE.test(term.slice(1, point));
            const label = pointed ? term.slice(point + 1) : term;
            const parsed = f(before + (label !== '' ? '::' + label : after.startsWith('::') ? '' : '::') + after);
            return pointed ? parsed.p(parsed.p().mult(cInt.of(term.slice(1, point)))) : parsed;
        });
        /* like terms add their points (the Java Helper.sum keys a term by the uri without its point) */
        const sum = [];
        for (const term of terms) {
            const like = sum.find((entry) => entry.uri.equals(term.p(cInt.ONE())));
            if (like) like.point = like.point.plus(term.p());
            else sum.push({uri: term.p(cInt.ONE()), point: term.p()});
        }
        const live = sum.filter((entry) => !entry.point.isZero());
        if (live.length === 0) return sum[0].uri.p(cInt.ZERO());
        if (live.length === 1) return live[0].uri.p(live[0].point);
        throw new Error(prefix + location + suffix + ' distributes into a sum of uris, which only the Java port builds');
    }
    return null;
}

function parseQuery(query) {
    const map = new Map();
    if (query == null || query === '') return map;
    for (const pair of query.split('&')) {
        const idx = pair.indexOf('=');
        const k = idx === -1 ? pair : pair.slice(0, idx);
        const v = idx === -1 ? '' : pair.slice(idx + 1);
        const dk = decodeQueryComponent(k);
        const dv = decodeQueryComponent(v);
        if (map.has(dk)) map.set(dk, map.get(dk) + ';' + dv);
        else map.set(dk, dv);
    }
    return map;
}

/* ---------------------------------------------------------------------------
 * fURI — the immutable uri value
 * ------------------------------------------------------------------------- */
class fURI {
    constructor(span, scheme, host, port, machine, path, point, poly, query, templates) {
        this._span = span == null ? cInt.ONE() : span;   // the span {s}path: how many in a row
        this._scheme = scheme;                          // string | null
        /* an empty host is kept under a scheme: it is the empty authority of file:///a/b/c, which prints its // and
           names no machine. With no scheme it has no spelling (///a reads as a path), so it is no host */
        this._host = host === '' && scheme == null ? null : host;   // string | null
        this._port = this._host == null || port == null ? -1 : port; // int, -1 = absent
        this._path = path == null ? [] : path;          // string[] — the data
        Helper.validateHost(this._host);
        this._path = Helper.normalHops(this._path);      // each later hop held to the host's rule and written as the first is
        this._machine = Helper.machine(machine, scheme, host, this._path);   // string[] — the machine part, [] for none
        this._point = point == null ? cInt.ONE() : point; // the point path{p}: how many at each
        this._poly = poly == null ? [] : poly;          // string[] (the [bracket])
        this._query = canonicalQ(query);                // Map (canonical order)
        this._templates = polyTemplates(this._poly, templates == null ? null : templates); // [{component, expr}]
    }

    /* ---- the builder factory, in the Java fURI.of's order: f().scheme(HTTP).host(host).port(port) ---- */
    static of(span, scheme, host, port, machine, path, point, poly, query, templates) {
        return new fURI(span, scheme, host, port, machine, path, point, poly, query, templates);
    }

    static empty() {
        return fURI.EMPTY;
    }

    static parse(text) {
        return _parse(text);
    }

    /* ---- component getters/setters (one method each; no args = get) ---- */
    scheme(s) {
        if (arguments.length === 0) return this._scheme;
        return _of(this._span, s, this._host, this._port, this._machine, this._path, this._point, this._poly, this._query, this._templates);
    }

    host(h) {
        if (arguments.length === 0) return this._host;
        return _of(this._span, this._scheme, h, this._port, this._machine, this._path, this._point, this._poly, this._query, this._templates);
    }

    port(p) {
        if (arguments.length === 0) return this._port;
        return _of(this._span, this._scheme, this._host, p, this._machine, this._path, this._point, this._poly, this._query, this._templates);
    }

    /* the machine part: the anchor ('' the host's root, '~' here), then its labels, a closing :: an empty
       last label (::a::b:: is ['', 'a', 'b', '']); [] when the uri names no machine. Set as a list or as the labels
       themselves, as Java's machine(List) and machine(String...) set it, a null list removing it */
    machine(...labels) {
        if (labels.length === 0) return this._machine;
        const machine = labels.length === 1 && (labels[0] == null || Array.isArray(labels[0])) ? (labels[0] ?? []) : labels;
        if (arraysEqual(this._machine, machine)) return this;
        return _of(this._span, this._scheme, this._host, this._port, machine, this._path, this._point, this._poly, this._query, this._templates);
    }

    /* whether the uri names a machine: its machine part is not empty (:: alone is the root's) */
    hasMachine() {
        return this._machine.length !== 0;
    }

    path(arg) {
        if (arguments.length === 0) return this._path;
        if (typeof arg === 'string') return this.path(Helper.split(arg));
        let p = arg;
        if (located(this) && p.length && p[0] !== '' && !p[0].startsWith('/'))
            p = ['', ...p];
        return _of(this._span, this._scheme, this._host, this._port, this._machine, p, this._point, this._poly, this._query, this._templates);
    }

    poly(...args) {
        if (args.length === 0) return this._poly;
        const list = (args.length === 1 && Array.isArray(args[0])) ? args[0] : args;
        const strings = list.map((x) => String(x));
        if (arraysEqual(this._poly, strings)) return this;
        return _of(this._span, this._scheme, this._host, this._port, this._machine, this._path, this._point, strings, this._query, this._templates);
    }

    s(span) {
        if (arguments.length === 0) return this._span;
        if (this._span.equals(span == null ? cInt.ONE() : span)) return this;
        return _of(span, this._scheme, this._host, this._port, this._machine, this._path, this._point, this._poly, this._query, this._templates);
    }

    p(point) {
        if (arguments.length === 0) return this._point;
        if ((this._point).equals(point)) return this;
        return _of(this._span, this._scheme, this._host, this._port, this._machine, this._path, point, this._poly, this._query, this._templates);
    }

    /* the COUNT: the coefficients written in place, the span and the point, multiplied and summed over the branches
       ({2}int{3} counts 6). Given a count, this uri counting it (the Java AbstractfURI.c): a coefficient floats, so it
       is written into the point, over the span and the branch points when they divide it ({2}int{3} at 8 is
       {2}int{4}), else alone ({2}int{3} at 7 is int{7}); a branched uri whose points do not divide it keeps them. A
       range never divides one nonzero count, and a range divides a range only in order */
    c(coefficient) {
        if (arguments.length === 0) {
            if (this.hasBranches())
                return this.branches().map((t) => t.s().mult(t.p())).reduce((a, b) => a.plus(b), cInt.ZERO());
            return this._span.isOne() ? this._point : this._span.mult(this._point);
        }
        if (this._span.isOne() && !this.hasBranches()) return this.p(coefficient);
        const count = coefficient == null ? cInt.ONE() : coefficient;
        if (this.c().equals(count)) return this;
        const rest = this.p(cInt.ONE()).c();
        const flip = rest.max() != null && rest.max() < 0;
        const k = flip ? count.neg() : count;
        const r = flip ? rest.neg() : rest;
        const crosses = k.min() != null && k.max() != null && r.min() != null && r.max() != null && k.min() >= 0
            && r.min() > 0 && Math.trunc(k.min() / r.min()) > Math.trunc(k.max() / r.max());
        if (!rest.isZeroable() && !crosses && (rest.isExact() || count.isRange() || count.isZero())
            && rest.mult(count.div(rest)).equals(count))
            return this.p(count.div(rest));
        return this.hasBranches() ? this.p(count) : this.s(cInt.ONE()).p(count);
    }

    qMap() {
        return this._query;
    }

    templates() {
        return this._templates;
    }

    pathLength() {
        return this._path.length;
    }

    pathString() {
        return this._path.join('/');
    }

    hasScheme() {
        return this._scheme != null;
    }

    /* only a named host is a host: an empty authority (file:///a) names no machine */
    hasHost() {
        return this._host != null && this._host !== '';
    }

    hasPort() {
        return this._port !== -1;
    }

    portOrDefault(defaultPort) {
        return this.hasPort() ? this._port : defaultPort;
    }

    hasAuthority() {
        return this._host != null && this._port !== -1;
    }

    hasPoly() {
        return this._poly.length !== 0;
    }

    /* whether the query holds a key (a string or a uri), or any key at all */
    hasQ(key) {
        if (arguments.length === 0)
            return this._query.size !== 0;
        return this._query.has(String(key));
    }

    hasTemplates() {
        return this._templates != null && this._templates.length !== 0;
    }

    isEmpty() {
        return !this.hasScheme() && !this.hasHost() && !this.hasPort() && !this.hasMachine() &&
            this._path.length === 0 && !this.hasQ();
    }

    isRelative() {
        return this._path.length !== 0 && this._path[0] !== '';
    }

    isAbsolute() {
        return !this.isRelative();
    }

    isBranch() {
        return this._path.length !== 0 && this._path[this._path.length - 1] === '';
    }

    isNode() {
        return !this.isBranch();
    }

    isLocal() {
        return !this.hasScheme() && !this.hasHost();
    }

    isAddressed() {
        return this.hasHost();
    }

    isHosted() {
        return !this.hasScheme() && this.hasHost() && !this.hasPort();
    }

    isPrefixed() {
        return this.hasScheme() && !this.hasHost();
    }

    isLoopbackHost() {
        return isLoopbackHost(this._host);
    }

    name() {
        return this._path.length === 0 ? '' : this._path[this._path.length - 1];
    }

    /* this uri's authority, host:port (the host alone when no port is stated), null when it names no host.
       Given a text, this uri at that authority, an IP literal's colons its own ([::1]:8555), as the Java
       fURI.authority(String): null drops the authority, a uri with none being itself, and an authority is its host and
       its port, so one written without a port has none (//1 written over ws://localhost:1223 is //1) */
    authority(text) {
        if (arguments.length === 0) {
            if (this.hasHost()) return this.hasPort() ? this._host + ':' + this._port : this._host;
            return null;
        }
        if (text == null)
            return this.authority() == null ? this
                : _of(this._span, this._scheme, null, -1, this._machine, this._path, this._point, this._poly, this._query, this._templates);
        const colon = text.indexOf(':', text.startsWith('[') ? Math.max(0, text.indexOf(']')) : 0);
        if (colon === -1) return this.host(text).port(-1);
        /* the port's digits, as Integer.parseInt reads them: no hex, no exponent, no blank */
        if (!/^[+-]?\d+$/.test(text.slice(colon + 1))) throw new Error('no port in the authority ' + text);
        return this.host(text.slice(0, colon)).port(Number(text.slice(colon + 1)));
    }

    /* THE LOCATION, the uri's data aside: its scheme, its authority, its machine part and a route's hops, which lead
       its path (Helper.hopsEnd), so //0//1/x is at //0//1, as the Java <//0>.mult(<//1/x>) writes it (this port's
       mult refuses a hop on the right); the Java fURI.location(), a route located at every stop (ruling 20, Marko
       2026-12-21). Given another uri, this uri's data at that one's location, null dropping it (location(fURI)): the
       data is what follows a route's last hop, rooted, and it is written after the location's own hops. Each is ONE
       CONSTRUCTION, as the Java ones build: an empty authority (file:///a) is a host of its own, which authority()
       reads as none, and each setter checks the uri it builds (Helper.machine), so a scheme set over a machine part
       with no host yet, or a host set over a ~ machine, was refused part way */
    location(location) {
        const end = Helper.hopsEnd(this._path);
        /* A SCHEME COMES WITH AN AUTHORITY (ruling 23): ws://h:1/a is at ws://h:1, while fs:README.txt has no location,
           its namespace prefix the data's */
        if (arguments.length === 0)
            return _of(null, this._host == null ? null : this._scheme, this._host, this._port, this._machine,
                end < 2 ? [] : this._path.slice(0, end), null, null, new Map(), null);
        const past = this._path.slice(end);
        /* a namespace prefix (fs:) is the data's, a scheme (ws://) the location's: a relative uri (//1:::fs:a) writes the
           prefix into its first segment, and its data keeps it where fs:a keeps it */
        const leading = Helper.leadingPrefix(this);
        const prefix = leading != null ? leading : this._host == null ? this._scheme : null;
        const data = leading != null ? Helper.unprefixed(leading, this._path)
            : end < 2 ? this._path : past.length === 0 ? [] : ['', ...past];
        if (location == null)
            return _of(this._span, prefix, null, -1, [], data, this._point, this._poly, this._query, this._templates);
        const stops = Helper.hopsEnd(location.path());
        /* RELATIVE DATA AT A LOCATION IS A NAME THERE (ruling 23): x at //1 is //1:::x, a relative uri at the root, and
           fs:a at ::a:: is ::a:::fs:a, which only the machine that binds fs: expands. A later hop's relative uri waits
           for the variables of §8, and an empty authority names no machine, so data written there is rooted (file://
           writes x as file:///x) */
        if ((prefix != null || this.isRelative()) && (location.hasHost() || location.hasMachine() || stops > 1)) {
            if (stops > 1)
                throw new Error(this + ' at ' + location + ' gives a later hop a variable, which waits for the variables of §8');
            return _of(this._span, location.hasHost() ? location.scheme() : null, location.host(), location.port(),
                location.hasMachine() ? location.machine() : [''], prefix == null ? data : Helper.prefixed(prefix, data),
                this._point, this._poly, this._query, this._templates);
        }
        /* the root alone keeps its marker after the hops: / at //0//1 is //0//1/, never //0//1 */
        const after = end === 1 && past.length === 0 ? [''] : past;
        const rooted = location.host() != null && this.isRelative();
        return _of(this._span, location.host() == null ? prefix : location.scheme(), location.host(), location.port(),
            location.machine(), stops > 1 ? [...location.path().slice(0, stops), ...after] : rooted ? ['', ...data] : data,
            this._point, this._poly, this._query, this._templates);
    }

    segments(index, defaultSegment) {
        if (arguments.length > 0)
            return this.segmentLength() > index ? this.segments()[index] : defaultSegment;
        if (this.isEmpty()) return [];
        const p = this._path;
        if (p.length === 0 || (p[0] !== '' && p[p.length - 1] !== '')) return p;
        if (p[0] === '' && p[p.length - 1] === '' && p.length > 1) return p.slice(1, -1);
        if (p[0] === '') return p.slice(1);
        if (p[p.length - 1] === '') return p.slice(0, -1);
        return p;
    }

    segmentLength() {
        if (this.isEmpty()) return 0;
        const p = this._path;
        if (p.length === 0 || (p[0] !== '' && p[p.length - 1] !== '')) return p.length;
        if (p[0] === '' && p[p.length - 1] === '' && p.length > 1) return p.length - 2;
        return p.length - 1;
    }

    domain() {
        if (this.hasHost() && this._host.includes('.')) {
            const split = this._host.split('.');
            if (split.length > 2) return split[1];
            return split[0];
        }
        if (this.hasHost()) return this._host;
        return null;
    }

    tldomain() {
        if (this.hasHost() && this._host.includes('.'))
            return this._host.slice(this._host.lastIndexOf('.') + 1);
        return null;
    }

    subdomain() {
        const h = this._host;
        if (h == null || h.startsWith('[')) return null;
        const m = HOST_PATTERN.exec(h);
        if (m && m[1] != null) return m[1].replace(/\./g, '');
        return null;
    }

    /* THE QUERY, as the Java fURI's q() overloads read and write it: q(key) is a key's value (null when absent), q(key,
       value) this uri with the key set (a null value is the bare key), and q(map) this uri with that query. A key may be
       a string or a uri */
    q(key, value) {
        if (arguments.length >= 2) {
            const query = canonicalQ(this._query);
            query.set(String(key), value == null ? '' : String(value));
            return _of(this._span, this._scheme, this._host, this._port, this._machine, this._path, this._point, this._poly, query, this._templates);
        }
        if (isQueryMap(key)) {
            const query = canonicalQ(key);
            if (mapsEqual(this._query, query)) return this;
            return _of(this._span, this._scheme, this._host, this._port, this._machine, this._path, this._point, this._poly, query, this._templates);
        }
        return key == null || !this._query.has(String(key)) ? null : this._query.get(String(key));
    }

    qString() {
        let sb = '';
        for (const [k, v] of this._query) {
            if (sb) sb += '&';
            sb += k;
            if (v !== '') sb += '=' + v;
        }
        return sb;
    }

    /* a key's value read as a type: a uri (fURI), a number or a boolean, else the string it is; null when absent */
    qValue(key, type) {
        if (!this.hasQ(key)) return null;
        const v = this._query.get(String(key));
        if (type === fURI || type === 'furi') return f(v);
        if (type === Number || type === 'number') return Number(v);
        if (type === Boolean || type === 'boolean') return v === 'true';
        return v;
    }

    /* this uri with more query: a map's entries, or one key, bare when it has no value (the Java addQ overloads) */
    addQ(key, value) {
        if (!isQueryMap(key)) return this.q(key, value);
        const entries = key instanceof Map ? [...key] : Object.entries(key);
        if (entries.length === 0) return this;
        const query = canonicalQ(this._query);
        for (const [k, v] of entries) query.set(k, v);
        return this.q(query);
    }

    removeQ(key) {
        if (!this.hasQ(key)) return this;
        const query = canonicalQ(this._query);
        query.delete(String(key));
        return this.q(query);
    }

    copyQ(other) {
        if (!other.hasQ()) return this;
        const m = canonicalQ(other.qMap());
        for (const [k, v] of this._query) m.set(k, v);
        return this.q(m);
    }

    qLess(...except) {
        if (!this.hasQ()) return this;
        const m = new Map();
        for (const [k, v] of this._query) if (except.includes(k)) m.set(k, v);
        return this.q(m);
    }

    noQ() {
        return this.q(new Map());
    }

    qprocLess() {
        if (this._query.size === 0) return this;
        const m = new Map();
        for (const [k, v] of this._query) if (!k.endsWith('q')) m.set(k, v);
        return this.q(m);
    }

    dom(d) {
        if (arguments.length === 0)
            return this.hasQ('dom') ? f(this._query.get('dom')) : fURI.ALL;
        return this.q('dom', d);
    }

    rng(r) {
        if (arguments.length === 0)
            return this.hasQ('rng') ? f(this._query.get('rng')) : fURI.ALL;
        return this.q('rng', r);
    }

    hasDom() {
        return this.hasQ('dom');
    }

    hasRng() {
        return this.hasQ('rng');
    }

    /* THE ARGUMENT TYPES an instruction signature declares, as the Java args() overloads read and set them: args() reads
       them in order (none when the key is absent or bare), args(list) or args(type, …) sets them, and an empty list
       removes the key, so a uri that declares no arguments writes no ?args. hasArgs() tells a bare key from none */
    args(...types) {
        if (types.length === 0) return Helper.args(this.q('args'));
        const list = types.length === 1 && (types[0] == null || Array.isArray(types[0])) ? (types[0] || []) : types;
        if (list.length === 0) return this.hasQ('args') ? this.removeQ('args') : this;
        return this.q('args', Helper.argsString(list));
    }

    hasArgs() {
        return this.hasQ('args');
    }

    constant() {
        return this.q('constq', null);
    }

    type(t) {
        return this.q('T', t);
    }

    /* ---- coefficient sugar ---- */
    any() {
        return this.c(cInt.ANY());
    }

    zero() {
        return this.c(cInt.ZERO());
    }

    one() {
        return this.c(cInt.ONE());
    }

    maybe() {
        return this.c(cInt.MAYBE());
    }

    maybeMaybe() {
        return this.c(cInt.of(-1, 1));
    }

    some() {
        return this.c(cInt.SOME());
    }

    maybeSome() {
        return this.c(cInt.MAYBESOME());
    }

    isZero() {
        return this.c().isZero();
    }

    isOne() {
        return this.c().isOne();
    }

    isAny() {
        return this.c().isAny();
    }

    isSome() {
        return this.c().isSome();
    }

    isMaybe() {
        return this.c().isMaybe();
    }

    isMaybeSome() {
        return this.c().isMaybeSome();
    }

    isZeroable() {
        return this.c().isZeroable();
    }

    cLess() {
        return this.p(null);
    }

    polyLess() {
        return this.poly([]);
    }

    /* ---- path shape ops ---- */
    asAbsolute() {
        if (this._path.length && this._path[0] === '') return this;
        const p = [...this._path];
        if (p.length && p[0] !== '') p.unshift('');
        return _of(this._span, this._scheme, this._host, this._port, this._machine, p, this._point, this._poly, this._query, this._templates);
    }

    asRelative() {
        if (this._path.length === 0 || this._path[0] !== '') return this;
        const p = [...this._path];
        if (p.length && p[0] === '') p.shift();
        return _of(this._span, this._scheme, this._host, this._port, this._machine, p, this._point, this._poly, this._query, this._templates);
    }

    asNode() {
        if (this._path.length === 0 || this._path[this._path.length - 1] !== '') return this;
        const p = [...this._path];
        if (p.length && p[p.length - 1] === '') p.pop();
        return _of(this._span, this._scheme, this._host, this._port, this._machine, p, this._point, this._poly, this._query, this._templates);
    }

    asBranch() {
        if (this._path.length && this._path[this._path.length - 1] === '') return this;
        const p = [...this._path];
        if (p.length && p[p.length - 1] !== '') p.push('');
        return _of(this._span, this._scheme, this._host, this._port, this._machine, p, this._point, this._poly, this._query, this._templates);
    }

    trim() {
        const trimmed = this._path.filter((s) => s !== '');
        if (trimmed.length !== this._path.length)
            return this.isAbsolute() ? this.path(trimmed).asAbsolute() : this.path(trimmed).asRelative();
        return this;
    }

    /* this uri's data extended by a segment's text (a number by its digits, a uri by its path and query), as the Java
       AbstractfURI.extend: the text is cut as Helper.split cuts a path, a trailing / keeps the branch marker, the root
       alone extends to the segment's own root (/ by /c is /c), and a location's data is absolute */
    extend(segment) {
        if (segment == null) return this;
        if (typeof segment === 'number') return this.extend('' + segment);
        if (segment instanceof fURI) return this.extend(segment.pathString()).addQ(segment.qMap());
        if (segment === '' && this._path.length && this._path[this._path.length - 1] === '') return this.asBranch();
        const newPath = [...this._path];
        const prefix = Helper.split(segment);
        if (newPath.length && newPath[newPath.length - 1] === '') newPath.pop();
        if (newPath.length && prefix.length && prefix[0] === '') prefix.shift();
        const rooted = newPath.length === 0 && prefix.length !== 0 && prefix[0] === '';
        newPath.push(...prefix);
        if (segment.endsWith('/')) newPath.push('');
        if (this._path.length === 1 && this._path[0] === '' && !rooted) newPath.unshift('');
        if (located(this) && newPath.length && newPath[0] !== '') newPath.unshift('');
        const query = segment.includes('?') ? new Map([...this._query, ...f(segment).qMap()]) : this._query;
        return _of(this._span, this._scheme, this._host, this._port, this._machine, newPath, this._point, this._poly, query, this._templates);
    }

    extendBranch(...siblings) {
        if (siblings.length < 2) return this.extend(siblings[0]);
        return this.extend('{' + siblings.join(',') + '}');
    }

    /* this uri's data led by a segment's text, cut as Helper.split cuts a path; an authority's data stays absolute */
    prepend(segment) {
        if (segment == null) return this;
        if (segment === '' && this._path.length && this._path[0] === '') return this;
        const newPath = (segment.startsWith('/') && !this.pathString().startsWith('/')) || located(this) ? [''] : [];
        newPath.push(...Helper.split(segment));
        newPath.push(...(this._path.length && this._path[0] === '' ? this._path.slice(1) : this._path));
        return _of(this._span, this._scheme, this._host, this._port, this._machine, newPath, this._point, this._poly, this._query, this._templates);
    }

    _hasBlankCap(prefix) {
        return this._path.length !== 0 &&
            (prefix ? this._path[0] === '' : this._path[this._path.length - 1] === '');
    }

    head(steps) {
        if (steps === 0) return _of(this._span, this._scheme, this._host, this._port, this._machine, [], this._point, this._poly, this._query, this._templates);
        if (steps >= this.pathLength()) return this;
        const hasBlankRight = this._hasBlankCap(false);
        const hasBlankLeft = this._hasBlankCap(true);
        const newPath = this._path.slice(0, steps + (hasBlankLeft ? 1 : 0));
        if (hasBlankRight && newPath.length && newPath[newPath.length - 1] !== '') newPath.push('');
        return _of(this._span, this._scheme, this._host, this._port, this._machine, newPath, this._point, this._poly, this._query, this._templates);
    }

    tail(steps) {
        if (steps === 0) return _of(this._span, this._scheme, this._host, this._port, this._machine, [], this._point, this._poly, this._query, this._templates);
        if (steps >= this.pathLength()) return this;
        const hasBlankRight = this._hasBlankCap(false);
        const hasBlankLeft = this._hasBlankCap(true);
        const newPath = this._path.slice(this._path.length - steps - (hasBlankRight ? 1 : 0));
        if (hasBlankLeft && newPath.length && newPath[0] !== '') newPath.unshift('');
        return _of(this._span, this._scheme, this._host, this._port, this._machine, newPath, this._point, this._poly, this._query, this._templates);
    }

    retract(arg) {
        if (typeof arg === 'string') {
            if (this.hasPrefix(arg))
                return _of(this._span, this._scheme, this._host, this._port, this._machine,
                    this._path.slice(0, this._path.length - Helper.split(arg).length),
                    this._point, this._poly, this._query, this._templates);
            return this;
        }
        const steps = arg;
        if (steps === 0) return this;
        if (steps >= this.pathLength())
            return _of(this._span, this._scheme, this._host, this._port, this._machine, [], this._point, this._poly, this._query, this._templates);
        const hasBlank = this._hasBlankCap(false);
        const newPath = [...this._path];
        if (hasBlank) newPath.pop();
        for (let i = 0; i < steps; i++) newPath.pop();
        if (hasBlank) newPath.push('');
        if (newPath.length && newPath.every((s) => s === '')) newPath.length = 0;
        return _of(this._span, this._scheme, this._host, this._port, this._machine, newPath, this._point, this._poly, this._query, this._templates);
    }

    retractPattern() {
        if (this._path.length === 0) return this;
        const newPath = [...this._path];
        const hasBlank = this._hasBlankCap(false);
        while (newPath.length &&
        (newPath[newPath.length - 1] === '' || newPath[newPath.length - 1] === '#' || newPath[newPath.length - 1] === '+'))
            newPath.pop();
        if (hasBlank && newPath.length && newPath[newPath.length - 1] !== '') newPath.push('');
        return _of(this._span, this._scheme, this._host, this._port, this._machine, newPath, this._point, this._poly, this._query, this._templates);
    }

    pretract(arg) {
        if (arg == null) return this;
        if (typeof arg === 'string') {
            if (arg === '' && this._path.length && this._path[0] === '')
                return _of(this._span, this._scheme, this._host, this._port, this._machine, this._path.slice(1),
                    this._point, this._poly, this._query, this._templates);
            if (this.hasPrefix(arg)) return this.pretract(Helper.split(arg).length);
            return this;
        }
        const steps = arg;
        if (steps === 0) return this;
        if (steps >= this.pathLength())
            return _of(this._span, this._scheme, this._host, this._port, this._machine, [], this._point, this._poly, this._query, this._templates);
        const hasBlank = this._hasBlankCap(true);
        const newPath = [...this._path];
        if (hasBlank) newPath.shift();
        for (let i = 0; i < steps; i++) newPath.shift();
        if (hasBlank && newPath.length && newPath[0] !== '') newPath.unshift('');
        return _of(this._span, this._scheme, this._host, this._port, this._machine, newPath, this._point, this._poly, this._query, this._templates);
    }

    hasPrefix(prefix) {
        if (prefix == null) return false;
        if (typeof prefix === 'string') return this.hasPrefix(f(prefix));
        if (prefix.hasPattern()) {
            let running = this;
            while (!running.isEmpty() && running.segmentLength() > 0) {
                if (running.bimatches(prefix)) return this.hasPrefix(running);
                running = running.isBranch() ? running.asNode() : running.retract(1).asBranch();
            }
            return false;
        }
        if (prefix.hasScheme() && (!this.hasScheme() || this.scheme() !== prefix.scheme())) return false;
        if (prefix.hasAuthority() && (!this.hasAuthority() || this.authority() !== prefix.authority())) return false;
        if (!arraysEqual(this._machine, prefix._machine)) return false;
        let prefixLen = prefix.pathLength();
        if (prefixLen > 0 && prefix.path()[prefixLen - 1] === '') prefixLen--;
        for (let i = 0; i < prefixLen; i++) {
            if (this.pathLength() <= i) return false;
            if (this._path[i] !== prefix.path()[i]) return false;
        }
        return true;
    }

    hasPostfix(postfix) {
        if (postfix == null) return false;
        return this.toString().endsWith(typeof postfix === 'string' ? postfix : postfix.toString());
    }

    removePrefix(prefix) {
        if (prefix == null) return this;
        if (prefix.hasPattern()) {
            let running = this;
            while (!running.isEmpty() && running.segmentLength() > 0) {
                if (running.bimatches(prefix)) return this.removePrefix(running);
                running = running.isBranch() ? running.asNode() : running.retract(1).asBranch();
            }
            return this;
        }
        const newPath = this.toString();
        const pre = prefix.toString();
        if (!newPath.startsWith(pre)) return this;
        if (f(pre).equals(this)) return f('');
        return _parse(newPath.slice(pre.length + (newPath[pre.length] === '/' ? 1 : 0)));
    }

    origin(o) {
        if (arguments.length === 0)
            return _of(null, this._scheme, this._host, this._port, [], [], null, null, new Map(), null);
        return _of(this._span, o.scheme(), o.host(), o.port(), this._machine, this._path, this._point, this._poly, this._query, this._templates);
    }

    /* the address as the owner of its authority writes it, the scheme and the authority stripped (the Java
       fURI.localize): a route localizes to its rest, the route past its first hop with the first machine part kept
       (//0//1/data/g is //1/data/g), a machine part and a relative uri staying as written (//1::a:::x is ::a:::x).
       A PREFIX PATH IS RETIRED (ruling 23): //1//fs:abc is refused, naming the relative uri it is written as,
       //1:::fs:abc */
    localize() {
        if (this._scheme == null && this._host == null) return this;
        if (Helper.hopsEnd(this._path) > 1)
            return f(Helper.machineText(this._machine) + this._path.join('/')).p(this._point).q(this._query);
        if (this._path.length > 2 && this._path[0] === '' && this._path[1] === '') {
            const written = f(this._path.slice(2).join('/'));
            const local = _of(this._span, written.scheme(), written.host(), written.port(), written.machine(),
                written.path(), this._point, this._poly, this._query, this._templates);
            if (written.hasScheme() && !written.hasHost())
                throw new Error('a prefix path is retired: ' + this + ' is written ' + local.location(this.location()));
            return local;
        }
        return _of(this._span, null, null, -1, this._machine, this._path, this._point, this._poly, this._query, this._templates);
    }

    toPath() {
        let temp = f('');
        temp = temp.extend(this.hasScheme() ? this._scheme.replace(/\[/g, '/').replace(/\]/g, '/') : null).asNode();
        temp = temp.extend(this.hasHost() ? this._host.replace(/\./g, '/').replace(/:/g, '/') : null);
        if (this._port !== -1) temp = temp.extend(this._port);
        temp = temp.extend(this.pathString()
            .replace(/\./g, '/').replace(/:/g, '/').replace(/\[/g, '/').replace(/\]/g, '/').replace(/\/\//g, '/'));
        return temp;
    }

    pathEncoding() {
        return (this.isLoopbackHost() ? this.host('localhost') : this).toPath();
    }

    basePath() {
        return this.cLess().qLess().polyLess().s(null);
    }

    hasDotSegments() {
        return this._path.some((s) => s === '.' || s === '..');
    }

    folded() {
        if (this.isEmpty()) return this;
        const folded = foldDotSegments(this._path);
        return (folded == null || arraysEqual(folded, this._path)) ? this : this.path(folded);
    }

    resolve() {
        // dot-segment normal form (branch sum-normalization is elided in the mini port)
        return this.folded();
    }

    isId() {
        return this.resolve().path().length === 0;
    }

    id() {
        return f('.');
    }

    /* a branch in the host (//{ginger,chibi}/a), in a machine label (::a::{b,c}::) or in the path, as Java's reads,
       a segment's open span (x{*}) none */
    hasBranches() {
        if (this.hasTemplates()) return false;
        if (this._host != null && this._host.indexOf('{') >= 0) return true;
        for (const label of this._machine) if (label.indexOf('{') >= 0) return true;
        for (const seg of this._path) if (seg.indexOf('{') >= 0 && !openSpan(seg)) return true;
        return false;
    }

    branches() {
        if (!this.hasBranches()) return [this];
        /* a sum with no scheme, host or machine of its own reads each member whole, its machine part too, so
           {::a:::y,::b:::z} is ::a:::y + ::b:::z, as the Java Helper.branches reads a root branch */
        const alone = this._scheme == null && this._host == null && !this.hasMachine();
        const out = [];
        for (const {str, point} of expand(this.pathString())) {
            const el = _parse(str);
            out.push(_of(
                el.s().isOne() ? this._span : el.s(),
                el.scheme() == null ? this._scheme : el.scheme(),
                el.host() == null ? this._host : el.host(),
                el.port() === -1 ? this._port : el.port(),
                alone && el.hasMachine() ? el.machine() : this._machine,
                el.path(),
                this._point.mult(point).mult(el.p()),
                el.poly().length === 0 ? this._poly : el.poly(),
                el.qMap().size === 0 ? this._query : el.qMap(),
                this._templates));
        }
        return out;
    }

    hasPattern(pattern) {
        if (pattern !== undefined) {
            if (this._scheme === pattern || this._host === pattern || this._machine.includes(pattern)) return true;
            for (const seg of this._path) if (seg === pattern) return true;
            for (const [k, v] of this._query) if (v === pattern || k === pattern) return true;
            return false;
        }
        if (this._scheme === '#' || this._scheme === '+' || this._host === '#' || this._host === '+') return true;
        if (this._machine.includes('#') || this._machine.includes('+')) return true;
        for (const seg of this._path) if (seg === '#' || seg === '+') return true;
        for (const [k, v] of this._query) if (v === '#' || v === '+' || k === '#' || k === '+') return true;
        return false;
    }

    isGeneric() {
        if (this.hasScheme() || this.hasAuthority() || this._path.length === 0) return false;
        if (this.segmentLength() === 1 && (this._path[0] === '#' || this._path[0] === '+')) return false;
        let hasCapitalGeneric = false;
        for (const seg of this._path) {
            if (seg === '') continue;
            let allUpper = true;
            for (const c of seg) {
                if ((c !== '#' && c !== '+' && !isAlpha(c)) || isLower(c)) return false;
                if (!isUpper(c)) allUpper = false;
            }
            if (allUpper) hasCapitalGeneric = true;
        }
        return hasCapitalGeneric;
    }

    hasAnchor() {
        if (this.hasScheme()) return this._scheme.startsWith('@');
        if (this.hasHost()) return this._host.startsWith('@');
        if (this.segments().length) return this.segments()[0].startsWith('@');
        return false;
    }

    stripAnchor() {
        return this.hasAnchor() ? f(this.toString().slice(1)) : this;
    }

    addAnchor() {
        return this.hasAnchor() ? this : f('@' + this.toString());
    }

    bimatches(other) {
        return this.test(other) || other.test(this);
    }

    test(rhs) {
        if (rhs == null) return false;
        if (rhs.hasBranches()) {
            if (this.hasBranches()) return this.branches().some((b) => rhs.branches().some((c) => b._testHarness(c)));
            return rhs.branches().some((c) => this._testHarness(c));
        }
        if (this.hasBranches()) return this.branches().some((b) => b._testHarness(rhs));
        return this._testHarness(rhs);
    }

    _testHarness(rhs) {
        if (rhs == null) return false;
        const point = this._point;
        const rhsPoint = rhs.p();
        if (point.isZero() && rhsPoint.isZero()) return true;
        if (point.within(rhsPoint)) {
            if (point.isZero()) return true;
        } else return false;
        // a bare `#` uri accepts everything
        if (rhs.path().length === 1 && rhs.path()[0] === '#' && rhs.scheme() == null && rhs.host() == null &&
            rhs.poly().length === 0 && rhs.qMap().size === 0 && !rhs.hasTemplates())
            return true;
        if (!rhs.hasPattern() && !this.hasPattern()) {
            if (this.name() !== rhs.name()) return false;
        }
        // the bracket rule (simplified: specialization needs an acceptor)
        const lhsPoly = this._poly, rhsPoly = rhs.poly();
        if (lhsPoly.length) {
            if (rhsPoly.length === 0) return false;
            for (let i = 0; i < Math.max(lhsPoly.length, rhsPoly.length); i++) {
                const rp = f(rhsPoly[Math.min(i, rhsPoly.length - 1)]);
                if (rp.equals(fURI.ALL)) break;
                if (i >= lhsPoly.length) {
                    if (!rp.s().isZeroable()) return false;
                    continue;
                }
                if (rp.equals(fURI.WILD_ONE)) continue;
                const lp = f(lhsPoly[i]);
                if (!lp.s().within(rp.s()) || !(rp.isGeneric() && !lp.isGeneric() ? lp.p().within(rp.p()) : lp.test(rp)))
                    return false;
            }
        }
        if (rhs.scheme() === '#') return true;
        if (this._scheme !== rhs.scheme() && rhs.scheme() !== '+') return false;
        if (rhs.host() === '#') return true;
        /* an empty authority names no host, so it matches a pattern with none (fs:///etc/hosts reaches fs:#), and back */
        if ((this.hasHost() ? this._host : null) !== (rhs.hasHost() ? rhs.host() : null) && rhs.host() !== '+') return false;
        if (rhs.port() !== -1 || rhs.host() !== '+') {
            if (this._port !== -1 && (rhs.port() === -1 || (rhs.port() !== 0 && this._port !== rhs.port())))
                return false;
        }
        /* a machine part matches label by label, as a path does: + is one label, a machine's closing among them
           (as /a/+ matches /a/), and # every one after it. unlocated data is the root's (ruling 9), so it meets a
           pattern that hangs from the root as the root does (/x under ::#/x) */
        const rhsMachine = rhs.machine();
        const machine = !this.hasMachine() && rhs.hasMachine() && rhsMachine[0] === '' ? [''] : this._machine;
        const rest = rhsMachine.indexOf('#');
        if (rest === -1 ? machine.length !== rhsMachine.length : machine.length < rest) return false;
        for (let i = 0; i < (rest === -1 ? rhsMachine.length : rest); i++)
            if (rhsMachine[i] !== '+' && rhsMachine[i] !== machine[i]) return false;
        if (!rhs.hasPattern()) return arraysEqual(this._path, rhs.path());
        if (rhs.path().length === 1 && rhs.path()[0] === '#') return true;
        if (this.isAbsolute() !== rhs.isAbsolute()) return false;
        for (let i = 0; i < rhs.path().length; i++) {
            if (rhs.path()[i] === '#') return true;
            if (rhs.path()[i] !== '+') {
                if (this._path.length <= i) return false;
                if (this._path[i] !== rhs.path()[i]) return false;
            }
        }
        if (this._path.length !== rhs.path().length) return false;
        for (const [k, v] of rhs.qMap()) {
            let matched = false;
            for (const [xk, xv] of this._query) {
                if (f(xk).test(f(k)) && (v === '' || v === '+' || xv === v)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) return false;
        }
        return true;
    }

    /* THE PRODUCT (the Java AbstractfURI.mult): this uri's data extended by the other's as they are written, their
       points multiplied, and the data rooted under a location (//32 times peer is //32/peer). A MACHINE PART ON THE
       RIGHT JOINS THE LOCATION THIS URI STANDS AT (ruling 20: the locations chain, the data concatenates): //32 times
       ::net is //32::net and ::a::b:: times ::net is ::a::b::net, while relative data stays the machine's variable
       (x times ::b:: is ::b:::x). A route's joins its last stop (//0//1 times ::b:: is //0//1::b::), Claude's reading
       of ruling 20 that docs/design/furi-location-data.md §19 (c) leaves for Marko to rule. A hop on the right (//1,
       ::b:://1) switches machines, and the Java port multiplies a sum term by term and sums the products again: one on
       the right whose terms have a root, an authority or a machine part of their own (z times {/x,y} is z/{x,y}, and
       ::a:::x times {::a:::y,::b:::z} is ::a::a:::x/y + ::a::b:::x/z), one on the left whose terms have an authority
       or a machine part of their own, against a machine part a sum whose terms carry their own root ({/0,/1} times
       ::c::), and a sum holding the unit against data ({,b} times c is c + b/c); a machine part every term shares
       takes no sum term by term (::m:::{b,a} times z is ::m:::{b,a}/z in both ports). These are products only the
       Java port carries, so they are refused here, though the empty uri is still the unit: this port has no sum of uris
       to build, and where the text extended would write the same terms, the Java sum may write them otherwise (z times
       {/a,/a/b} is z/a{,/b} there, its text extended z/{a,a/b}; //h/{b,a} times c is //h/{a,b}/c there). Neither
       port's parse reads a later hop's bracketed host (//0//[::1]:8555/x is refused: the Java grammar reads an IP
       literal only after the first //), so no product here sees that hop */
    mult(other) {
        if (other.isZero()) return fURI.NOOBJ;
        if (this.isEmpty() && this._span.isOne() && !this.hasPoly()) return other.p(this._point.mult(other.p()));
        // A position belonging to a single term must travel with that term through the product.
        // Like other products requiring the Java sum constructor, refuse to drop the association.
        if ((this.hasBranches() && this.branches().some((term) => !arraysEqual(term.poly(), this._poly)))
            || (other.hasBranches() && other.polyLess().branches().some((term) => term.hasPoly())))
            throw new Error('a sum with distinct poly positions is multiplied term by term, a product only the Java port carries: '
                + this + ' times ' + other);
        // Multiply the routes once and retain each poly position with its written coefficients.
        if (this.hasPoly() || other.hasPoly()) {
            const product = this.polyLess().mult(other.polyLess());
            return product.isZero() ? product : product.poly([...this._poly, ...other.poly()]);
        }
        /* A NAMESPACE PREFIX IS THE DATA'S (ruling 23): data written at a location keeps it as the first segment of its
           relative uri there, so fs:a times ::b:: is ::b:::fs:a (and g:V/1 times //1 is //1:::g:V/1, a hop this port
           refuses below) */
        if (this._host == null && this._scheme != null && !this.hasTemplates() && (other.hasHost() || other.hasMachine()))
            return _of(this._span, null, null, -1, [], Helper.prefixed(this._scheme, this._path), this._point, this._poly,
                this._query, this._templates).mult(other);
        const hop = (other.host() != null && other.host() !== '')
            || (other.hasMachine() && Helper.hopsEnd(other.path()) > 1);
        if (hop)
            throw new Error('a hop on the right switches machines, a product only the Java port carries: '
                + this + ' times ' + other);
        /* the Java port's first sum: one on the right whose terms have a root, an authority or a machine part of their
           own, the empty uri among the rooted as there (z times {,b} is z{,/b}, where its text extended reads z/{,b});
           a machine part is a term's own where the sum names none, so a machine part every term shares takes no sum
           term by term */
        if (other.hasBranches() && other.branches().some((term) => term.isAbsolute() || term.host() != null
            || (term.hasMachine() && !other.hasMachine())))
            throw new Error('a sum on the right whose terms have a root, an authority, or a machine part of their own, is'
                + ' multiplied term by term, a product only the Java port carries: ' + this + ' times ' + other);
        if (other.hasMachine() && this.hasBranches()
            && this.branches().some((term) => term.path().length !== 0 && term.path()[0] === ''))
            throw new Error('a sum of rooted terms times a machine part is multiplied term by term, a product only the'
                + ' Java port carries: ' + this + ' times ' + other);
        /* a sum whose last branch holds the empty uri, the unit, or a term that ends at a separator is multiplied term by
           term against data the unit would root ({,b} times c is c + b/c, {,b/}c, never /c + b/c), a product only the
           Java port carries: this port has no sum of uris to build */
        const last = this._path.length === 0 ? '' : this._path[this._path.length - 1];
        if (this.hasBranches() && other.path().length !== 0 && last !== ''
            && this.branches().some((term) => term.path().length === 0
                ? other.isRelative() || this._host != null || this.hasMachine()
                : term.path()[term.path().length - 1] === ''))
            throw new Error('a sum holding the unit is multiplied term by term, a product only the Java port carries: '
                + this + ' times ' + other);
        /* and a sum on the left whose terms have an authority or a machine part of their own, each term's location its
           own ({::a:::y,::b:::z} times ::a:::x is ::a::a:::y/x + ::b::a:::z/x), as the Java port takes it */
        if (this.hasBranches() && this.branches().some((term) => term.host() != null
            || (term.hasMachine() && !this.hasMachine())))
            throw new Error('a sum whose terms have an authority, or a machine part of their own, is multiplied term by'
                + ' term, a product only the Java port carries: ' + this + ' times ' + other);
        /* AN OPEN AUTHORITY IS A SLOT (Marko, 2026-11-29): a scheme's // still without a name is an authority waiting
           for one, so the product names it with the other's first segment and reads the rest as the path (http://
           times a.com/b is http://a.com/b); a path with its own root and a bare query stay under the empty authority
           (http:// times /a/b is http:///a/b) */
        if (this._host === '' && other.path().length && other.path()[0] !== '') {
            const name = other.path();
            const newQ = canonicalQ(this._query);
            for (const [k, v] of other.qMap()) newQ.set(k, v);
            return _of(this._span, this._scheme, name[0], -1, this._machine, name.length > 1 ? ['', ...name.slice(1)] : [],
                this._point.mult(other.p()), this._poly, newQ, other.templates());
        }
        const newPath = [...this._path];
        let machine = this._machine;
        let span = this._span;
        if (other.hasMachine()) {
            const end = Helper.hopsEnd(newPath);
            const walks = pastRoot(other) > 0 || other.machine().includes('..');
            if (end > 1) {
                const stop = _parse('//' + newPath[end - 1]);
                const walked = walks ? walkMachine(stop.machine(), 0, other) : {machine: joinMachine(stop.machine(), other.machine()), past: 0};
                if (walked.past > 0)
                    throw new Error(this + ' times ' + other + ' steps past a later hop\'s root, an anti-machine a route has no'
                        + ' spelling for');
                newPath[end - 1] = stop.machine(walked.machine).toString().slice(2);
            } else if (walks) {
                const walked = walkMachine(machine, pastRoot(this), other);
                machine = walked.machine;
                if (walked.past > 0) span = cInt.of(-walked.past);
            } else machine = joinMachine(machine, other.machine());
        }
        if (other.path().length) {
            /* read before the path below changes: a uri keeps the array it is given */
            const rooted = located(_of(span, this._scheme, this._host, this._port, machine, newPath, this._point,
                this._poly, this._query, this._templates));
            /* the other's root is read only where this uri has a path for it to extend, as Java's extend reads it, so
               the empty uri is the unit (<> times /x is /x, x times /y is x/y); the root alone extends nothing, so a
               path keeps its own end (a times / is a, a/ times / is a/) and only the empty path takes it */
            const root = other.path().length === 2 && other.path()[0] === '' && other.path()[1] === '';
            if (root) {
                if (newPath.length === 0) newPath.push('', '');
            } else {
                if (newPath.length && newPath[newPath.length - 1] === '') newPath.pop();
                newPath.push(...(newPath.length && other.path()[0] === '' ? other.path().slice(1) : other.path()));
            }
            if (rooted && newPath[0] !== '') newPath.unshift('');
        }
        const newQ = canonicalQ(this._query);
        for (const [k, v] of other.qMap()) newQ.set(k, v);
        return _of(span, this._scheme, this._host, this._port, machine, newPath,
            this._point.mult(other.p()), this._poly, newQ, this._templates);
    }

    neg() {
        return _of(this._span, this._scheme, this._host, this._port, this._machine, this._path,
            this._point.neg(), this._poly, this._query, this._templates);
    }

    _getTemplate(component) {
        if (!this._templates) return undefined;
        const t = this._templates.find((t) => t.component === component);
        return t ? '${' + t.expr + '}' : undefined;
    }

    toString() {
        const sb = [];
        if (!this._span.isOne()) sb.push('{' + this._span.toString() + '}');
        if (this.hasTemplates()) {
            const sch = this._getTemplate('SCHEME') ?? this._scheme;
            if (sch != null) sb.push(sch + ':');
            const h = this._getTemplate('HOST') ?? this._host;
            if (h != null) sb.push('//' + h);
            const p = this._getTemplate('PORT') ?? (this._port === -1 ? null : '' + this._port);
            if (p != null) sb.push(':' + p);
            sb.push(Helper.machineText(this._machine) + (this.hasMachine() && this.isRelative() ? ':' : ''));
            if (this._path.length === 1 && this._path[0] === '') sb.push('/');
            else sb.push(this._path.join('/'));
            /* the poly and the point are written where the untemplated branch writes them, as the Java toString does, so a
               templated uri reads back with its bracket (lst[${[int,int]}]) and its point (//${h}{2}) */
            if (this._poly.length) sb.push('[' + this._poly.join(',') + ']');
            if (!this._point.isOne()) sb.push('{' + this._point.toString() + '}');
            const q = this._getTemplate('QUERY') ?? (this.qString() === '' ? null : this.qString());
            if (q != null) sb.push('?' + q);
        } else {
            if (this._scheme != null) sb.push(this._scheme + ':');
            if (this._host != null) {
                sb.push('//' + this._host);
                if (this._port !== -1) sb.push(':' + this._port);
            }
            sb.push(Helper.machineText(this._machine) + (this.hasMachine() && this.isRelative() ? ':' : ''));
            if (this._path.length === 1 && this._path[0] === '') sb.push('/');
            else sb.push(this._path.join('/'));
            if (this._poly.length) sb.push('[' + this._poly.join(',') + ']');
            if (!this._point.isOne()) sb.push('{' + this._point.toString() + '}');
            if (this._query.size) sb.push('?' + this.qString());
        }
        return sb.join('');
    }

    /* equality of the folded written forms (the Java AbstractfURI.equals, a sum's normal form aside), where every zero is the
       one zero: a zero point equals any other, whatever it is a point of */
    equals(other) {
        if (!(other instanceof fURI)) return false;
        if (this === other) return true;
        const a = this.folded(), b = other.folded();
        if (a._point.isZero()) return b._point.isZero();
        return a._scheme === b._scheme &&
            a._host === b._host &&
            a._port === b._port &&
            arraysEqual(a._machine, b._machine) &&
            arraysEqual(a._path, b._path) &&
            ((!a.hasPoly() && !b.hasPoly()) || arraysEqual(a._poly, b._poly)) &&
            a._point.equals(b._point) &&
            a._span.equals(b._span) &&
            ((!a.hasTemplates() && !b.hasTemplates()) || _templatesEqual(a._templates, b._templates)) &&
            ((!a.hasQ() && !b.hasQ()) || mapsEqual(a._query, b._query));
    }

    hashCode() {
        const a = this.folded();
        /* every zero is the one zero, so every zero hashes alike */
        if (a._point.isZero()) return 1;
        let h = 1;
        h = 31 * h + (a._scheme == null ? 0 : hashString(a._scheme));
        h = 31 * h + hashArray(a._path);
        if (a.hasMachine()) h = 31 * h + hashArray(a._machine);
        h = 31 * h + a._point.hashCode();
        h = 31 * h + a._span.hashCode();
        h = 31 * h + (a._templates == null ? 0 : hashArray(a._templates.map((t) => t.component + '\u0000' + t.expr)));
        if (h === 0) h = -1;
        return h | 0;
    }
}

const _templatesEqual = (a, b) =>
    a.length === b.length && a.every((t, i) => t.component === b[i].component && t.expr === b[i].expr);

/* ---------------------------------------------------------------------------
 * Construction funnel + parser + factory
 * ------------------------------------------------------------------------- */

function _of(span, scheme, host, port, machine, path, point, poly, query, templates) {
    return new fURI(span, scheme, host, port, machine, path, point, poly, query, templates);
}

/* whether the text opens with a host branch some member of which is a route (//{earth//moon,mars}/radius), which the
   Java port reads as the root branch of those routes (Singleton.routeBranch): a sum of uris, which this port does not
   build */
function hostBranchOfRoutes(text) {
    const open = text.indexOf('//{');
    if (open === -1 || (open > 0 && !/^[^:/.{}\[\]?&]+:$/.test(text.slice(0, open)))) return false;
    let close = open + 2;
    for (let depth = 0; close < text.length; close++) {
        depth += text[close] === '{' ? 1 : text[close] === '}' ? -1 : 0;
        if (depth === 0) break;
    }
    return close < text.length && splitBranchElements(text.slice(open + 3, close)).some((member) => member.includes('//'));
}

function _parse(raw) {
    let s = raw;
    if (s.startsWith('<') && s.endsWith('>')) s = s.slice(1, -1);
    if (s === '') return fURI.EMPTY;
    if (s === '{0}') return fURI.NOOBJ;
    if (s === '/') return _of(null, null, null, -1, [], ['', ''], cInt.ONE(), [], new Map(), null);
    if (hostBranchOfRoutes(s))
        throw new Error(s + ' is a host branch of routes, a sum of uris, which only the Java port builds');

    const hasTemplates = s.includes('${');

    // 1. split query at the first top-level `?`
    let head = s, queryStr = null;
    const qIdx = topLevelQuestion(s);
    if (qIdx !== -1) {
        head = s.slice(0, qIdx);
        queryStr = s.slice(qIdx + 1);
    }

    // 2. parse the query (optional rng<=dom shorthand leads)
    let rng = null, dom = null, qRest = queryStr;
    const arrow = queryStr == null ? null : /^([^<&]+)<=([^&?]+)/.exec(queryStr);
    if (arrow) {
        rng = decodeQueryComponent(arrow[1]);
        dom = decodeQueryComponent(arrow[2]);
        qRest = queryStr.slice(arrow[0].length);
        if (qRest.startsWith('&')) qRest = qRest.slice(1);
    }
    let q = new Map();
    if (dom != null) q.set('dom', dom);
    if (rng != null) q.set('rng', rng);
    for (const [k, v] of parseQuery(qRest)) q.set(k, v);
    q = canonicalQ(q);

    // 3. leading span {b} before a `/` or a lone atom (type slots)
    let span = cInt.ONE();
    let spanText = '';
    const spanMatch = /^\{([^{}]+)\}(?=\/|~?::|[^/{}?&[\]:]+($|[\{[?]))/.exec(head);
    if (spanMatch && COEFFICIENT_BODY_RE.test(spanMatch[1])) {
        span = cInt.of(spanMatch[1]);
        spanText = spanMatch[0];
        head = head.slice(spanText.length);
    }

    // 4. scheme: the `:` before any `/`
    let scheme = null, host = null, port = -1, rest = head;
    const colon = rest.indexOf(':');
    const slash = rest.indexOf('/');
    /* a location's machine part (::a, ~::c) opens with no scheme, and neither does a brace, a sum's
       ({::a:::y,::b:::z} is no scheme {), as the Java FURI_PATTERN's scheme reads (?!\{|~::) */
    if (colon > 0 && (slash === -1 || colon < slash) && !rest.startsWith('~::') && !rest.startsWith('{')) {
        scheme = rest.slice(0, colon);
        rest = rest.slice(colon + 1);
    }

    // 5. authority `//host[:port]`: an IPv6 IP literal, its colons its own, or a name, and at most a numeric port,
    //    the authority ending at its path or at a machine part, :: with no slash (//localhost:1112::c::). AN EMPTY
    //    AUTHORITY IS AN AUTHORITY (Marko, 2026-11-24), file:///a/b/c being the scheme file, an empty host and the
    //    path /a/b/c (RFC 3986), but only between a scheme's :// and a / or the end; a // that opens no authority is
    //    the path's, so a schemeless ///a/b/c and ws://:8555 keep their readings (the Java FURI_PATTERN's host)
    let authText = null;
    let portText = null;
    if (rest.startsWith('//')) {
        const after = rest.slice(2);
        const literal = /^\[(?=[^\]]*:)[0-9A-Fa-f:.]+(?:%[0-9A-Za-z._~%-]+)?\]/.exec(after);
        const name = literal ? null : HOST_NAME_RE.exec(after);
        if (literal || name || (scheme != null && (after.startsWith('/') || (after === '' && queryStr == null)))) {
            host = literal ? literal[0] : name ? name[0] : '';
            const numbered = (hasTemplates ? /^:(\d+|\$\{[^}]+\})/ : /^:(\d+)/).exec(after.slice(host.length));
            if (numbered) {
                portText = numbered[1];
                port = portText.startsWith('${') ? -1 : parseInt(portText, 10);
            }
            authText = host + (numbered ? numbered[0] : '');
            rest = after.slice(authText.length);
        }
    }

    // 6. path [poly] {coefficient}: the first [ outside braces opens the poly, which closes the uri but for its point.
    //    The Java grammar reads an IP literal only after the first //, so a later hop's bracketed host opens the poly
    //    too, and a text that goes on past it (//0//[::1]:8555/x) is refused, as the Java parse refuses it
    let poly = [];
    let coeffText = null;
    let pathStr = rest;
    const ps = firstTopLevelBracket(rest);
    if (ps !== -1) {
        const close = bracketClose(rest, ps);
        coeffText = close === -1 ? null : rest.slice(close + 1);
        if (coeffText == null || (coeffText !== '' && !(coeffText.startsWith('{') && coeffText.endsWith('}')
            && (hasTemplates || COEFFICIENT_BODY_RE.test(coeffText.slice(1, -1))))))
            throw new Error('unable to parse ' + s + ' to a furi: a poly closes the uri but for its point');
        poly = splitBranchElements(rest.slice(ps + 1, close)).map((x) => x.trim()).filter((x) => x !== '');
        pathStr = rest.slice(0, ps);
    }
    if (coeffText == null) {
        /* the point closes the text, but a brace right after :: is a machine label (::{0,1}::, ::a::{2}), whose
           whole number step 8 reads as the location's point; a template's text holds no machine part, so there the
           brace is the point (//${h}::a::{2}), as the Java FURI_TEMPLATE_PATTERN reads it */
        const brace = lastTopLevelBrace(pathStr);
        if (brace && brace[1] === pathStr.length - 1 && COEFFICIENT_BODY_RE.test(pathStr.slice(brace[0] + 1, brace[1]))
            && (hasTemplates || !(brace[0] >= 2 && pathStr.slice(brace[0] - 2, brace[0]) === '::'))) {
            coeffText = pathStr.slice(brace[0], brace[1] + 1);
            pathStr = pathStr.slice(0, brace[0]);
        }
    }
    let d = cInt.ONE();
    if (coeffText && coeffText.startsWith('{') && coeffText.endsWith('}'))
        d = cInt.of(coeffText.slice(1, -1));

    // 7. THE CROSSROADS (ruling 7): a location and its data that hold a dot read as moves first, and the normal form
    //    they fold to is what is parsed, a machine branch the dots meet distributed first (ruling 18). A scheme's text
    //    folds only where it spells a metatron location, a machine part after its host (ws://h::a::/x//.//e is
    //    ws://h//e::a::/x); elsewhere it reads as RFC 3986 reads it (ws://h//./x). A leading //.. stays as written
    if (!hasTemplates && host !== '..' && (scheme == null || (host != null && host !== '' && pathStr.startsWith('::')))) {
        const prefix = spanText + (scheme == null ? '' : scheme + ':');
        const location = (host == null ? '' : '//' + authText) + pathStr;
        const suffix = rest.slice(pathStr.length) + (queryStr == null ? '' : '?' + queryStr);
        if (s.includes('::{') && s.includes('..')) {
            const sum = distributed(prefix, location, location.length - pathStr.length, suffix);
            if (sum != null) return sum;
        }
        if (s.includes('//.') || s.includes('::.')) {
            const [folded, pastRoot] = crossroads(location);
            if (scheme != null && !folded.startsWith('//'))
                throw new Error(s + " goes back past its transport's host, and a transport names a host");
            /* a walk past the root reaches the anti-machine: the location carries its span -n after n steps */
            if (folded !== location || pastRoot > 0) {
                const parsed = _parse(prefix + folded + suffix);
                return pastRoot === 0 ? parsed : parsed.s(parsed.s().mult(cInt.of(-pastRoot)));
            }
        }
    }

    // 8. the machine part a location leads with (a scheme with no authority names opaque data), then the data. A
    //    location's point follows its closing (::a::{2}): a last label that is one whole number, with no data after
    //    it, is the point of the location before it, save after a host's bare root, which is written as the host
    //    itself, where it stays the label it is (//h::{2})
    let machine = [];
    if (!hasTemplates && (scheme == null || host != null)) {
        [machine, pathStr] = machineOf(pathStr);
        if (machine.length > 1 && pathStr === '' && POINT_LABEL_RE.test(machine[machine.length - 1])
            && !(host != null && machine.length === 2)) {
            d = d.mult(cInt.of(machine[machine.length - 1].slice(1, -1)));
            machine = machine.slice(0, -1);
            if (machine.length > 1) machine.push('');
        }
    }

    // 9. path segments (branch-aware)
    let path = pathStr === '' ? [] : splitPath(pathStr);
    if (pathStr !== '' && pathStr.endsWith('/')) path.push('');
    if (path.length && path.every((x) => x === '')) path = [];

    const templates = hasTemplates ? extractTemplates(scheme, host, portText, pathStr, queryStr) : null;
    return _of(span, scheme, host, port, machine, path, d, poly, q, templates);
}

function f(arg) {
    if (arg == null) return fURI.EMPTY;
    if (arg instanceof fURI) return arg;
    return _parse(String(arg));
}

/* the empty uri is one shared value */
fURI.EMPTY = new fURI(cInt.ONE(), null, null, -1, [], [], cInt.ONE(), [], new Map(), null);
fURI.NOOBJ = new fURI(null, null, null, -1, [], ['noobj'], cInt.ZERO(), [], new Map(), null);
fURI.ALL = f('#');
fURI.WILD_ONE = f('+');
fURI.Helper = Helper;

export {fURI, cInt, f, topLevelQuestion, COEFFICIENT_BODY_RE};
export default fURI;