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
import { fromJSON, redirectOf, toJSON } from '../sdk/mtron-obj.js';
import { parse, write, plain } from '../sdk/obj_mtron_serializer.js';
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
   its x-mtron spelling % its application/x-mtron+json; and the machine's names the rows use, name % home */
function machineNames() {
    const names = sharedRows('lossless_json/redirect.csv').map(([name, home]) => [f(name), new Uri(f(home), f('uri'), null)]);
    return redirectOf(new Rec(new Map(names), f('rec'), null));
}

test('mtron-obj — the obj the machine writes as x-mtron+json is the obj the parser reads from its x-mtron spelling', () => {
    const redirect = machineNames();
    const rows = sharedRows('lossless_json/rows.csv');
    assert.ok(rows.length >= 100, 'the rows are there: ' + rows.length);
    for (const [spelling, json] of rows) {
        assert.equal(write(parse(spelling)), spelling, 'the page writes the obj as the machine spells it: ' + spelling);
        assert.equal(write(fromJSON(JSON.parse(json), redirect)), spelling, 'and the obj its json is: ' + spelling);
    }
});

test('mtron-obj — toJSON hands an obj to the page\'s own reader: what it writes reads back as the obj it was', () => {
    for (const [spelling] of sharedRows('lossless_json/rows.csv'))
        assert.equal(write(fromJSON(JSON.parse(JSON.stringify(toJSON(parse(spelling)))))), spelling, spelling);
});

test('mtron-obj — the machine\'s names, both ways: a home to the name it is written by, a name to its home', () => {
    const redirect = machineNames();
    assert.equal(String(redirect(f('/m/web/portal_page/obj_card'))), 'obj_card');
    assert.equal(String(redirect.big(f('obj_card'))), '/m/web/portal_page/obj_card');
    assert.equal(String(redirect.big(f('/usr/marko/portal/page'))), '/usr/marko/portal/page', 'an address no name is, as it is');
    assert.equal(redirect.count, sharedRows('lossless_json/redirect.csv').length, 'and how many names there are');
    assert.equal(redirectOf(noobj).count, 0, 'a machine that answered none has none');
});

test('mtron-obj — a name the machine writes an id by keeps the rest of the id: its query, span and point', () => {
    const redirect = redirectOf(new Rec(new Map([[f('plus'), new Uri(f('/m/inst/plus'), f('uri'), null)]]), f('rec'), null));
    eq(redirect(f('/m/inst/plus?args=[/m/int]')).toString(), 'plus?args=[/m/int]', 'the query stays');
    eq(redirect(f('/m/inst/plus')).toString(), 'plus', 'the base path is named');
    eq(redirect(f('/m/math/plus')).toString(), '/m/math/plus', 'a path no name covers is written as it is');
    eq(String(redirect(f('{2}/m/inst/plus{3}'))), String(f('{2}plus{3}')), 'the span and the point stay');
});
