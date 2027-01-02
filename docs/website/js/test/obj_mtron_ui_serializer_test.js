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

/* the text a person reads, laid out in the page as the machine lays it out (ObjmtronUISerializer.prettyPrint) */
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync } from 'node:fs';
import { f } from '../sdk/furi.js';
import { Rec, Uri, fromJSON, redirectOf } from '../sdk/mtron-obj.js';
import { LANGUAGES, prettyPrint } from '../sdk/obj_mtron_ui_serializer.js';
import { real } from '../sdk/obj_mtron_serializer.js';
import { sharedRows } from './shared_rows.js';

/* the machine's names the rows are written with (redirect.csv), as the portal builds them from its *<::instset/redirect> */
function machineNames() {
    const names = sharedRows('lossless_json/redirect.csv').map(([small, big]) => [f(small), new Uri(f(big), f('uri'), null)]);
    return redirectOf(new Rec(new Map(names), f('rec'), null));
}

test('obj ui serializer — the page lays out each obj as the machine prettyPrints it, named as the machine names it', () => {
    const redirect = machineNames();
    const rows = sharedRows('lossless_json/pretty.csv');
    assert.ok(rows.length >= 100, 'the rows are there: ' + rows.length);
    for (const [json, pretty] of rows)
        assert.equal(prettyPrint(fromJSON(JSON.parse(json), redirect), redirect), pretty.replaceAll('\\n', '\n'), json.slice(0, 120));
});

test('obj ui serializer — an answer only an evaluation makes reads as the console prints it, its Java body {<j>}', () => {
    const redirect = machineNames();
    const rows = sharedRows('lossless_json/evaluated.csv');
    assert.ok(rows.length >= 6, 'the rows are there: ' + rows.length);
    for (const [expression, json, pretty] of rows)
        assert.equal(prettyPrint(fromJSON(JSON.parse(json), redirect), redirect), pretty.replaceAll('\\n', '\n'), expression);
});

test('obj ui serializer — a str in a language the machine has a grammar for (conf/nanorc) is set on lines of its own', () => {
    const grammars = readdirSync(new URL('../../../../conf/nanorc/', import.meta.url))
        .filter((name) => name.endsWith('.nanorc')).map((name) => name.split('.')[0]);
    assert.deepEqual([...LANGUAGES].sort(), grammars.sort(), 'the languages are NanorcUtil.supportedLanguages()');
});

test('obj ui serializer — a double is written as Java writes it', () => {
    for (const [value, text] of [[5, '5.0'], [-3.25, '-3.25'], [100, '100.0'], [0.001, '0.001'], [0.0001, '1.0E-4'],
        [12345678.9, '1.23456789E7'], [1e21, '1.0E21'], [2.5e-9, '2.5E-9'], [0, '0.0'], [-0, '-0.0'], [NaN, 'NaN'],
        [Infinity, 'Infinity'], [-Infinity, '-Infinity'], [Number.MIN_VALUE, '4.9E-324'], [0.3, '0.3'], [3e-5, '3.0E-5']])
        assert.equal(real(value), text, String(value));
});
