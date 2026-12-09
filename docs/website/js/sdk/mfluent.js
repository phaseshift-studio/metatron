/*
 * mfluent — mtron code built as data: the JS twin of Java's mFluent
 * (src/main/java/studio/phaseshift/metatron/isa/m/parser/mFluent.java).
 *
 * A chain IS a code::T. Each `name_(…)` appends the instruction Java's fluent appends under that
 * name, /m/inst/name (move_ and cut_ at /m/mach/inst), its arguments a lst, and the obj-mtron
 * serializer writes it, so the machine reads exactly what was built and no expression is spliced
 * from strings:
 *
 *     from_(f('~::instset/sugar'))                         *<~::instset/sugar>
 *     move_(f('::a::b::')).from_(f('~::net/topology'))      /m/mach/inst/move(<::a::b::>).*<~::net/topology>
 *
 * A start-less entry begins a chain and a method continues one, as in Java (StartLess). A chain is
 * never extended in place: every step answers a new chain, so a prefix two chains share stays what
 * it was. apply(machine) sends the written chain to a machine (anything with an `mtron(text)` read,
 * such as a panel's api) and answers the obj that comes back.
 *
 * Arguments are objs. A JS value stands for the obj it plainly means: a fURI is a uri, a number an
 * int or a real, a boolean a bool, a string a str (a uri is never a string), an array a lst, and a
 * chain is its code.
 */
import { f, fURI } from './furi.js';
import { PlatonicObj, Inst, Code, Lst, Rec, Uri, Str, Int, Real, Bool, noobj } from './mtron-obj.js';
import { write, parse } from './obj_mtron_serializer.js';

const M_INST = f('/m/inst');
const MACH_INST = f('/m/mach/inst');

/* the instructions Java's mFluent appends, each under the name its method wears (lift_ and close_ are
   retired there); repeat_, auto_ and compose_ are written out below, as Java writes them */
const M_INSTS = ['start', 'update', 'block', 'range', 'else', 'apply', 'catch', 'end', 'barrier', 'zero', 'one',
    'and', 'or', 'not', 'is', 'isa', 'has', 'eq', 'neq', 'lt', 'lte', 'gt', 'gte', 'plus', 'minus', 'mult', 'div',
    'mod', 'inv', 'neg', 'conv', 'pow', 'math', 'map', 'filter', 'select', 'order', 'kmerge', 'group', 'get',
    'union', 'split', 'branch', 'choose', 'merge', 'take', 'skip', 'find', 'fill', 'count', 'sum', 'prod',
    'reduce', 'cc', 'lshift', 'rshift', 'as', 'to', 'eval', 'from', 'loop', 'auto_from', 'auto_at', 'type',
    'reify', 'id', 'explain', 'at', 'ref', 'within', 'side', 'dedup', 'source', 'swap', 'print', 'throw', 'q',
    'rng', 'dom', 'tid', 'vid'];
const MACH_INSTS = ['move', 'cut'];

/* the obj a JS value stands for (see the header) */
function obj(value) {
    if (value instanceof PlatonicObj) return value;
    if (value instanceof fURI) return new Uri(value, f('uri'), null);
    if (typeof value === 'number')
        return Number.isInteger(value) ? new Int(value, f('int'), null) : new Real(value, f('real'), null);
    if (typeof value === 'boolean') return new Bool(value, f('bool'), null);
    if (typeof value === 'string') return new Str(value, f('str'), null);
    if (Array.isArray(value)) return new Lst(value.map(obj), f('lst'), null);
    throw new Error('no obj stands for ' + value);
}

class mFluent extends Code {
    constructor(insts) {
        super(insts || [], f('code'), null);
    }

    /* the chain's instructions: built, never parsed */
    insts() {
        return this.js;
    }

    /* a chain one instruction longer, this one untouched (Java's addInst) */
    addInst(inst) {
        return new mFluent([...this.js, inst]);
    }

    /* any instruction, by its tid and arguments or built (Java's StartLess.inst_ takes the built one) */
    inst_(tid, ...args) {
        if (tid instanceof Inst) return this.addInst(tid);
        return this.addInst(new Inst(new Lst(args.map(obj), f('lst'), null), tid instanceof fURI ? tid : f(String(tid)), null));
    }

    /* repeat(code, until, emit) names its parts; repeat(poly) is its arguments as written */
    repeat_(...args) {
        const poly = args.length === 3
            ? new Rec(new Map([[f('code'), obj(args[0])], [f('until'), obj(args[1])], [f('emit'), obj(args[2])]]), f('rec'), null)
            : obj(args[0]);
        return this.addInst(new Inst(poly, M_INST.extend('repeat'), null));
    }

    /* auto is typed as Java types it: any one obj in, any many out */
    auto_(value) {
        return this.addInst(new Inst(new Lst([obj(value)], f('lst'), null),
            M_INST.extend('auto').dom(fURI.ALL.maybe()).rng(fURI.ALL.maybeSome()), null));
    }

    /* this chain followed by another's instructions */
    compose_(code) {
        return new mFluent([...this.js, ...code.insts()]);
    }

    /* the last instruction's typing and query, as Java's dom/rng/q set them */
    dom(dom) {
        return this.retyped((tid) => tid.dom(dom));
    }

    rng(rng) {
        return this.retyped((tid) => tid.rng(rng));
    }

    q(key, value) {
        return this.retyped((tid) => tid.q(key, value));
    }

    retyped(change) {
        const last = this.js[this.js.length - 1];
        return new mFluent([...this.js.slice(0, -1), new Inst(last.js, change(last.tid), last.vid, last.f())]);
    }

    /* send the written chain to a machine (anything with an `mtron(text)` read, such as a panel's
       api) and answer the obj it gives back: noobj for an empty answer, a fail as a fail */
    async apply(machine) {
        const text = String((await machine.mtron(write(this))) || '').trim();
        return text ? parse(text) : noobj;
    }

    toString() {
        return write(this);
    }
}

M_INSTS.forEach((name) => {
    mFluent.prototype[name + '_'] = function (...args) {
        return this.inst_(M_INST.extend(name), ...args);
    };
});
MACH_INSTS.forEach((name) => {
    mFluent.prototype[name + '_'] = function (...args) {
        return this.inst_(MACH_INST.extend(name), ...args);
    };
});

/* the start-less entries: each begins a chain, as Java's mFluent.StartLess does —
   const { from_, move_ } = StartLess; */
const StartLess = Object.freeze(Object.fromEntries(['inst', 'repeat', 'auto', ...M_INSTS, ...MACH_INSTS]
    .map((name) => [name + '_', (...args) => new mFluent()[name + '_'](...args)])));

export { mFluent, StartLess };
