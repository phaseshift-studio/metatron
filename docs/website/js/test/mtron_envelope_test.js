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
import { parse, objects } from '../sdk/mtron-envelope.js';

const envelope = (text) => {
    const env = parse(text);
    return env && {tid: env.tid, vid: env.vid};
};

test('envelope — a typed value at a path names both', () => {
    assert.deepEqual(envelope('nat::29@/usr/marko/age'), {tid: 'nat', vid: '/usr/marko/age'});
    assert.deepEqual(envelope('/m/instset::[pattern=>/m/web/#,inst=>[a=>b]]@/m/web'), {tid: '/m/instset', vid: '/m/web'});
    assert.equal(parse('nat::29@/usr/marko/age').shortTid, 'nat');
    assert.equal(parse('person::T[?[name=>str]]@/usr/dr/person').isType, true);
});

test('envelope — a machine part after the @ is the location, never the type', () => {
    assert.deepEqual(envelope('3@::a::/x'), {tid: null, vid: '::a::/x'});
    assert.deepEqual(envelope('nat::29@::a::b::/usr/age'), {tid: 'nat', vid: '::a::b::/usr/age'});
    assert.deepEqual(envelope('fail::[boom]@::a::proc/fail'), {tid: 'fail', vid: '::a::proc/fail'});
});

test('envelope — an angle-quoted uri is one token: its :: and @ are the address\'s own', () => {
    assert.equal(parse('<::a::/x>'), null, 'a bare uri has no envelope, whatever it holds');
    assert.equal(parse('<a/b@c>'), null);
    assert.deepEqual(envelope('uri::<::a::/x>@/usr/link'), {tid: 'uri', vid: '/usr/link'});
});

test('envelope — a location is the address, not its angle-quoted spelling', () => {
    assert.deepEqual(envelope('nat::29@<usr/dr.age>'), {tid: 'nat', vid: 'usr/dr.age'});
    assert.equal(objects('[a=>machine::[n=>1]@</.>]')[0].vid, '/.');
});

test('envelope — strings and brackets shield both separators', () => {
    assert.deepEqual(envelope("[note=>'meet @ noon',kind=>nat::3]@/usr/dr/today"), {tid: null, vid: '/usr/dr/today'});
    assert.equal(parse("'a::b@c'"), null);
    assert.equal(parse('[a=>nat::3@/x]'), null, 'a nested envelope is not the outer one');
});

test('envelope — a value with no type and no location has no envelope', () => {
    for (const text of ['', 'noobj', '29', 'true', '[a=>1]', null, undefined])
        assert.equal(parse(text), null, String(text));
    assert.equal(parse('http://ginger.local/a@b'), null, 'a bare url is not a value at b');
});

test('objects — nested objects keep a machine-part vid, and <= is not a uri', () => {
    const text = '[m=>machine::[name=>a]@::a::/x,f=>plus?int<=int(2),g=><a/b>]';
    const found = objects(text).map((o) => ({tid: o.tid, vid: o.vid, raw: o.raw}));
    assert.deepEqual(found, [
        {tid: 'machine', vid: '::a::/x', raw: 'machine::[name=>a]@::a::/x'},
        {tid: null, vid: 'a/b', raw: '<a/b>'}
    ]);
});

test('objects — a type reference opens at its own address', () => {
    const [type] = objects('[t=>person::T[?[name=>str]]]');
    assert.equal(type.tid, 'person');
    assert.equal(type.vid, 'person');
    assert.equal(type.isType, true);
});

test('the base a value spells — a rec is an entry bracket, a list is not', () => {
    assert.equal(parse('person::[name=>str]').base, 'rec');
    assert.equal(parse('person::[1,2]').base, 'lst');
    assert.equal(parse('nat::29').base, null);
    assert.equal(parse('[a=>1]@/x').base, 'rec', 'a bare rec at an address still names its base');
    const found = objects('[a=>person::[name=>str],b=>vals::[1,2]]');
    assert.deepEqual(found.map((o) => o.base), ['rec', 'lst']);
});
