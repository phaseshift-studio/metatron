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
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { f } from '../sdk/furi.js';
import { PlatonicObj, Bool, Bytes, Int, Real, Str, Uri, Lst, Rec, Rel, Fail, noobj, of } from '../sdk/mtron-obj.js';
import { Objs, fromJSON, redirectOf, toJSON } from '../sdk/mtron-obj.js';
import { LAYOUT_FORM, PLAIN_FORM, parse, write, plain } from '../sdk/obj_mtron_serializer.js';
import { sharedRows } from './shared_rows.js';

function eq(actual, expected, label) { assert.equal(actual, expected, label); }
function t(cond, label) { assert.ok(cond, label); }

test('mtron-obj', () => {
    /* ---- the triple (js, tid, vid) ---- */
const age = new Int(29, f('int'), f('/usr/marko/age'));
t(age.isInt(), 'Int isInt');
t(!age.isReal() && !age.isStr(), 'Int is only Int');
eq(age.asInt(), 29, 'Int asInt');
eq(age.tid.toString(), 'int', 'Int tid');
eq(age.vid.toString(), '/usr/marko/age', 'Int vid');

const name = new Str('code', f('str'), null);
t(name.isStr(), 'Str isStr');
eq(name.asStr(), 'code', 'Str asStr');

const b = new Bool(true, f('bool'), null);
t(b.isBool() && b.asBool() === true, 'Bool');

const r = new Real(3.5, f('real'), null);
t(r.isReal() && r.asReal() === 3.5, 'Real');

const bytes = new Bytes(Uint8Array.from([0xaf, 0x34]), f('bytes'), null);
t(bytes.isBytes(), 'Bytes');

const uri = new Uri(f('/usr/dr/concept/today'), f('uri'), null);
t(uri.isUri(), 'Uri isUri');
eq(uri.asUri().toString(), '/usr/dr/concept/today', 'Uri asUri (fURI)');

/* ---- poly types: js is the native structure ---- */
const lst = new Lst([age, name], f('lst'), null);
t(lst.isLst(), 'Lst isLst');
t(lst.asLst() === lst, 'Lst asLst returns the Obj');
eq(lst.js.length, 2, 'Lst js is an array');

const rec = new Rec(new Map([[f('name'), name]]), f('rec'), null);
t(rec.isRec(), 'Rec isRec');
t(rec.asRec() === rec, 'Rec asRec returns the Obj');
t(rec.js instanceof Map, 'Rec js is a Map');
eq([...rec.js.keys()][0].toString(), 'name', 'Rec key is an fURI');

const rel = new Rel([f('/a'), age], f('rel'), null);
t(rel.isRel(), 'Rel isRel');
eq(rel.js.length, 2, 'Rel js is a pair');

/* ---- specials ---- */
t(noobj.isNoObj(), 'noobj isNoObj');
eq([...noobj.stream()].length, 0, 'noobj stream is empty');
t(new Fail('boom', f('fail'), null).isFail(), 'Fail');

/* ---- stream: one or many, the same code ---- */
eq([...age.stream()].length, 1, 'single obj stream yields itself');
const objs = of([age, name, lst]);
t(objs.isObjs(), 'of(many) is an Objs');
eq([...objs.stream()].length, 3, 'Objs stream yields members');
t(of([age]) === age, 'of(one) collapses to the value');
t(of([]) === noobj, 'of(empty) is noobj');

/* ---- every obj is a PlatonicObj ---- */
t(age instanceof PlatonicObj && rec instanceof PlatonicObj && noobj instanceof PlatonicObj, 'all are PlatonicObj');

/* ---- render ---- */
eq(age.toString(), '29', 'render Int');
eq(name.toString(), 'code', 'render Str');
eq(noobj.toString(), 'noobj', 'render noobj');

});

test('at — a rec answers its entry; a missing key and every other obj answer noobj', () => {
    const age = new Int(29, f('nat'), f('/usr/dr/age'));
    const rec = new Rec(new Map([[f('age'), age], [f('home'), new Uri(f('/usr/dr'), f('uri'), null)]]), f('person'), null);
    assert.equal(rec.at('age'), age);
    assert.equal(rec.at(f('home')).js.toString(), '/usr/dr', 'a key is matched by its spelling, fURI or string');
    assert.equal(rec.at('missing'), noobj);
    assert.equal(age.at('anything'), noobj);
    assert.equal(noobj.at('anything'), noobj);
    assert.equal(rec.at('missing').at('deeper'), noobj, 'a read through an absent value composes');
});

test('orElse — noobj gives way to the other, every other obj stands', () => {
    const age = new Int(29, f('nat'), null);
    assert.equal(noobj.orElse(age), age);
    assert.equal(noobj.orElse(null), null);
    assert.equal(age.orElse(null), age);
});


test('mtron-obj — the lossless JSON (application/x-mtron+json) round-trips the parser\'s objects', () => {
    const value = parse('[machine=>[ginger.local=>[mtron=>[ws=>{<ws://ginger:8555/mtron>}]]],n=>3,ok=>true,s=>"x"]');
    const json = JSON.parse(JSON.stringify(toJSON(value)));
    const back = fromJSON(json);
    t(back.isRec(), 'a rec reads back as a rec');
    eq(plain(back).machine['ginger.local'].mtron.ws, 'ws://ginger:8555/mtron', 'the nested uri survives');
    eq(plain(back).n, 3, 'the int survives');
    eq(plain(back).ok, true, 'the bool survives');
    eq(JSON.stringify(toJSON(parse(write(back)))), JSON.stringify(json), 'the JSON is stable across a second pass');
});

/* the rows Java's LosslessJsonRowsTest reads (src/test/resources/lossless_json): an obj per row as the machine writes it,
   its x-mtron spelling % its application/x-mtron+json; and the machine's names the rows use, small % big */
function machineNames() {
    const names = sharedRows('lossless_json/redirect.csv').map(([small, big]) => [f(small), new Uri(f(big), f('uri'), null)]);
    return redirectOf(new Rec(new Map(names), f('rec'), null));
}

test('mtron-obj — the obj the machine writes as x-mtron+json is the obj the parser reads from its x-mtron spelling', () => {
    const redirect = machineNames();
    const rows = sharedRows('lossless_json/rows.csv');
    assert.ok(rows.length >= 100, 'the rows are there: ' + rows.length);
    for (const [written, json] of rows) {
        assert.equal(write(parse(written)), written, 'the page writes the obj as the machine spells it: ' + written);
        assert.equal(write(fromJSON(JSON.parse(json), redirect), PLAIN_FORM), written,
            'and the obj its json is, a built one as its data: ' + written);
    }
});

test('mtron-obj — what the machine writes but does not read back, the page writes as the machine does', () => {
    const redirect = machineNames();
    for (const [written, json] of sharedRows('lossless_json/written.csv'))
        assert.equal(write(fromJSON(JSON.parse(json), redirect), PLAIN_FORM), written, written);
});

test('mtron-obj — a lambda\'s body is left out of the plain spelling, and a built obj\'s Java members of the machine\'s x-mtron', () => {
    const [, count] = sharedRows('lossless_json/evaluated.csv').find(([expression]) => expression === '*/m/inst/count');
    const inst = fromJSON(JSON.parse(count));
    eq(write(inst), '/m/inst/count?/m/int<=A{*}(){<j>}', 'the page\'s own text keeps the body it reads back');
    eq(write(inst, PLAIN_FORM), '/m/inst/count?/m/int<=A{*}()', 'the machine\'s leaves it out');
    const [, plus] = sharedRows('lossless_json/rows.csv').find(([written]) => written === '/m/inst/plus(1)');
    const code = fromJSON({_bid: '/m/code', _tid: {uri: '/m/code'}, _value: [JSON.parse(count), JSON.parse(plus)]});
    eq(write(code, LAYOUT_FORM), '/m/inst/count?/m/int<=A{*}()./m/inst/plus(1)', 'and so does a code holding one');
    const [, handler] = sharedRows('lossless_json/rows.csv').find(([written]) => written.startsWith('ws_handler::'));
    const built = fromJSON(JSON.parse(handler));
    t(write(built, LAYOUT_FORM).includes(',status=>!λstatus?/m/bool<=(),'), 'the layout measures a built obj\'s members, bodies out');
    t(!write(built, LAYOUT_FORM).includes('<j>'), 'with no body of any of them');
});

test('mtron-obj — a small uri with several big uris is read as the one the machine reads it as', () => {
    for (const [name, big, bigs] of sharedRows('lossless_json/bigs.csv')) {
        const paths = bigs.split(/\s+/).map((path) => new Uri(f(path), f('uri'), null));
        const redirect = redirectOf(new Rec(new Map([[f(name), new Objs(paths, f('uri'), null)]]), f('rec'), null));
        eq(String(redirect.big(f(name))), big, name);
        eq(String(redirect(f(big))), name, big + ' is written by its small uri');
    }
});

test('mtron-obj — toJSON hands an obj to the page\'s own reader: what it writes reads back as the obj it was', () => {
    for (const [written] of sharedRows('lossless_json/rows.csv'))
        assert.equal(write(fromJSON(JSON.parse(JSON.stringify(toJSON(parse(written)))))), written, written);
    const back = (written) => write(fromJSON(JSON.parse(JSON.stringify(toJSON(parse(written))))));
    eq(back('[{?}tid=>uri::T]'), '[{?}tid=>uri::T]', 'an optional key keeps its coefficient');
    eq(back('["it\'s"=>1]'), '["it\'s"=>1]', 'a str key stays a str');
    eq(back('web_socket::T[][ctor?web_socket<=(rec::T){<j>}]'), 'web_socket::T[][ctor?web_socket<=(rec::T){<j>}]', 'a constructor');
    const other = fromJSON({_bid: '/m/inst', _tid: {uri: 'render'}, _value: {args: {_bid: '/m/lst', _tid: {uri: '/m/lst'}, _value: []}, lambda: 'javascript'}});
    t(other.isLambda() && other.lambda === 'javascript' && other.f() == null, 'a lambda of another language keeps its language and no body');
    eq(JSON.stringify(toJSON(other)._value.lambda), '"javascript"', 'and is written back with it');
});

test('mtron-obj — the machine\'s names, both ways: a big uri to the small uri it is written by, a small uri to its big uri', () => {
    const redirect = machineNames();
    assert.equal(String(redirect(f('/m/web/portal_page/obj_card'))), 'obj_card');
    assert.equal(String(redirect.big(f('obj_card'))), '/m/web/portal_page/obj_card');
    assert.equal(String(redirect.big(f('/usr/marko/portal/page'))), '/usr/marko/portal/page', 'an address no name is, as it is');
    assert.equal(String(redirectOf(noobj)(f('/m/web/portal_page/obj_card'))), '/m/web/portal_page/obj_card',
        'a machine that answered none names nothing');
});

test('mtron-obj — a name the machine writes an id by keeps the rest of the id: its query, span and point', () => {
    const redirect = redirectOf(new Rec(new Map([[f('plus'), new Uri(f('/m/inst/plus'), f('uri'), null)]]), f('rec'), null));
    eq(redirect(f('/m/inst/plus?args=[/m/int]')).toString(), 'plus?args=[/m/int]', 'the query stays');
    eq(redirect(f('/m/inst/plus')).toString(), 'plus', 'the base path is named');
    eq(redirect(f('/m/math/plus')).toString(), '/m/math/plus', 'a path no name covers is written as it is');
    eq(String(redirect(f('{2}/m/inst/plus{3}'))), String(f('{2}plus{3}')), 'the span and the point stay');
});

test('mtron-obj — a chain in a rec is a walk of recs, and parentheses make a rel (mParser rec_value_parser, 2026-12-19)', () => {
    eq(write(parse('[a=>b=>c=>d]')), '[a=>[b=>[c=>d]]]', 'inside [ ] an arrow is a rec\'s');
    eq(write(parse('[a=>(b=>c)]')), '[a=>(b=>c)]', 'a rel value keeps its parentheses');
    eq(write(parse('[marko=>{josh=>lop}]')), '[marko=>[josh=>lop]]', 'a bare arrow in a value\'s bag is a rec\'s too');
    eq(write(parse('[a=>{(b=>c),d}]')), '[a=>{(b=>c),d}]', 'and a rel among them keeps its parentheses');
    eq(write(parse('[a=>(b=>c)=>d]')), '[a=>[(b=>c)=>d]]', 'a rel at the head of a chain is a rel key');
    t([...parse('[a=>b=>c]').js.values()][0].isRec(), 'the value is a rec');
    t([...parse('[a=>(b=>c)]').js.values()][0].isRel(), 'the parenthesized value is a rel');
    t(parse('a=>b=>c').isRel() && parse('(a=>b=>c)').isRel(), 'outside a rec a chain is the rel it always was');
});
