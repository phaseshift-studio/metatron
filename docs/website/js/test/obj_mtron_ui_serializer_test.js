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
import { readFileSync } from 'node:fs';
import { f } from '../sdk/furi.js';
import { Rec, Uri, fromJSON, redirectOf } from '../sdk/mtron-obj.js';
import { javaDouble, prettyPrint } from '../sdk/obj_mtron_ui_serializer.js';

/* the rows Java's LosslessJsonRowsTest reads (src/test/resources/lossless_json), the first column % the second */
function losslessRows(name) {
    const text = readFileSync(new URL('../../../../src/test/resources/lossless_json/' + name, import.meta.url), 'utf8');
    return text.split('\n').map((line) => line.trim()).filter((line) => line && !line.startsWith('#'))
        .map((line) => [line.slice(0, line.indexOf(' % ')).trim(), line.slice(line.indexOf(' % ') + 3).trim()]);
}

test('obj ui serializer — the page lays out each obj as the machine prettyPrints it, named as the machine names it', () => {
    const names = losslessRows('redirect.csv').map(([name, home]) => [f(name), new Uri(f(home), f('uri'), null)]);
    const redirect = redirectOf(new Rec(new Map(names), f('rec'), null));
    const rows = losslessRows('pretty.csv');
    assert.ok(rows.length >= 60, 'the rows are there: ' + rows.length);
    for (const [json, pretty] of rows)
        assert.equal(prettyPrint(fromJSON(JSON.parse(json), redirect), redirect), pretty.replaceAll('\\n', '\n'), json.slice(0, 120));
});

test('obj ui serializer — a double is written as Java writes it', () => {
    for (const [value, text] of [[5, '5.0'], [-3.25, '-3.25'], [100, '100.0'], [0.001, '0.001'], [0.0001, '1.0E-4'],
        [12345678.9, '1.23456789E7'], [1e21, '1.0E21'], [2.5e-9, '2.5E-9'], [0, '0.0'], [-0, '-0.0'], [NaN, 'NaN'],
        [Infinity, 'Infinity'], [-Infinity, '-Infinity']])
        assert.equal(javaDouble(value), text, String(value));
});

test('obj ui serializer — a Java body is drawn {<j>} for the instruction asked about, as the machine\'s console draws it', () => {
    /* the machine's json of *</m/inst/count>: its body travels as its language alone (lambda: java) */
    const json = '{"_bid":"/m/inst","_tid":{"uri":"/m/inst/count?rng=/m/int&dom=A{*}&args"},"_value":{"args":{"_bid":"/m/lst","_tid":{"uri":"/m/lst"},"_value":[]},"lambda":"java"}}';
    const redirect = redirectOf(new Rec(new Map([[f('count'), new Uri(f('/m/inst/count'), f('uri'), null)],
        [f('int'), new Uri(f('/m/int'), f('uri'), null)]]), f('rec'), null));
    assert.equal(prettyPrint(fromJSON(JSON.parse(json), redirect), redirect), 'count?int<=A{*}(){<j>}');
});
