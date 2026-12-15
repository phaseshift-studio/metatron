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
 * the portal app's modules, in node: each one imports without a DOM, so what it computes is tested here, and what
 * it draws is left to the browser checks (bin/test/portal-browser).
 */
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { parse, plain, write } from '../sdk/obj_mtron_serializer.js';
import { framed, readAsOn, readFreshOn, localRead, evalMtronOn, evalJsonOn, answerTextOn, readPrettyOn } from '../app/readers.js';
import { asLayout, pageSpelling } from '../app/page.js';
import { authorityOf, cleanFrame, cleanName, resolveEndpoint } from '../app/instances.js';
import { spanOf, wordOf } from '../app/layout.js';
import { humanBytes } from '../app/stats.js';
import { localBase } from '../app/config.js';

/* a machine on the other end of a socket: it opens at once, records what it is sent and answers what `answer` says,
   in application/x-mtron+json, the one format the portal reads */
class Wire extends EventTarget {
    constructor(url) {
        super();
        this.url = String(url);
        this.readyState = 0;
        this.sent = [];
        Wire.dialed.push(this);
        queueMicrotask(() => {
            this.readyState = 1;
            this.dispatchEvent(new Event('open'));
        });
    }

    send(text) {
        this.sent.push(text);
        Wire.sent.push(text);
        if (Wire.hangUp) {
            queueMicrotask(() => this.close());
            return;
        }
        queueMicrotask(() => {
            const event = new Event('message');
            event.data = Wire.answer(text);
            this.dispatchEvent(event);
        });
    }

    close() {
        if (this.readyState >= 2) return;
        this.readyState = 3;
        this.dispatchEvent(new Event('close'));
    }
}

const envelope = (bid, value) => ({_bid: bid, _tid: {uri: bid}, _value: value});
const NAMES = '*<::mem/redirect>';

function machine(frame) {
    Wire.dialed = [];
    Wire.sent = [];
    Wire.hangUp = false;
    /* the names read once per machine are none; every other frame is answered with its length, as a str */
    Wire.answer = (text) => JSON.stringify(text === NAMES ? null : envelope('/m/str', String(text.length)));
    globalThis.WebSocket = Wire;
    return {
        wsBase: 'ws://ginger.local:8555/mtron',
        readers: new Map(),
        console: {framePrefix: () => 'move(<' + (frame.at || '::') + '>)..'}
    };
}

test('portal readers — every read states the tab\'s place: the console\'s frame, the root without a console', () => {
    assert.equal(framed({console: {framePrefix: () => 'move(<::a::>)..'}}, '1.plus(2)'), 'move(<::a::>)..1.plus(2)');
    assert.equal(framed({}, '*<~::net>'), 'move(<::>)..*<~::net>', 'an instance without a console stands at the root');
});

test('portal readers — a read is cached per place: the same address at another frame is read again', async () => {
    const frame = {at: '::'};
    const instance = machine(frame);
    await readAsOn(instance, 'application/json', '~::net');
    await readAsOn(instance, 'application/json', '~::net');
    assert.deepEqual(Wire.sent, [NAMES, 'move(<::>)..*<~::net>'], 'the machine\'s names, then one read at the root');
    frame.at = '::a::';
    await readAsOn(instance, 'application/json', '~::net');
    assert.deepEqual(Wire.sent, [NAMES, 'move(<::>)..*<~::net>', 'move(<::a::>)..*<~::net>'], 'and one more where the tab moved to');
    assert.equal(Wire.dialed.length, 1, 'over one session: x-mtron+json is the one format');
    assert.match(Wire.dialed[0].url, /out=application\/x-mtron\+json/);
});

test('portal readers — a fresh read and the roster are never answered from the cache', async () => {
    const instance = machine({at: '::'});
    const text = await readFreshOn(instance, 'application/x-mtron-ui', '/portal/session/ab12c/page');
    await readFreshOn(instance, 'application/x-mtron-ui', '/portal/session/ab12c/page');
    assert.equal(text, String(Wire.sent[1].length), 'the rendered text the machine answered, as the str it is');
    assert.deepEqual(Wire.sent.slice(1), Array(2).fill('move(<::>)..*</portal/session/ab12c/page?mimeq=application/x-mtron-ui>'),
        'the session\'s page is read each time it is shown, in the format asked for at its address');
    Wire.sent = [];
    await localRead('application/json', '::net/roster');
    await localRead('application/json', '::net/roster');
    assert.deepEqual(Wire.sent, ['*<::net/roster>', '*<::net/roster>'],
        'the roster is read anew every poll (a cached one never showed a machine that joined later), and absolute');
});

test('portal readers — an evaluation the machine never answers comes back empty, so a poll behind it is not held', async () => {
    const instance = machine({at: '::'});
    Wire.hangUp = true;
    assert.equal(await evalMtronOn(instance, 'sys_stat()'), '');
    assert.deepEqual(Wire.sent, [NAMES, 'move(<::>)..sys_stat()'], 'the evaluation was framed like every read');
});

test('portal readers — an answer is the machine\'s obj, named as the machine names it, in the shape each reader asks for', async () => {
    const instance = machine({at: '::'});
    const page = (rows) => envelope('/m/rec', rows);
    const name = (text) => envelope('/m/uri', text);
    Wire.answer = (text) => JSON.stringify(text === NAMES
        ? page([[name('portal_page'), name('/m/web/portal_page')]])
        : text.endsWith('*</usr/marko/portal/page>')
            ? {_bid: '/m/rec', _tid: {uri: '/m/web/portal_page'}, _value: [[name('title'), 'home'], [name('n'), {_bid: '/m/int', _tid: {uri: '/m/int', p: [3, 3]}, _value: 5}]]}
            : envelope('/m/objs', [1, 2]));
    assert.equal(await evalMtronOn(instance, '*</usr/marko/portal/page>'), "portal_page::[title=>'home',n=>{3}5]",
        'x-mtron text, the type named as the machine writes it, the coefficient kept');
    assert.deepEqual(await readAsOn(instance, 'application/json', '/usr/marko/portal/page'), {title: 'home', n: 5}, 'json shapes');
    assert.deepEqual(await evalJsonOn(instance, '*/a/+'), [1, 2], 'a stream is an array, as application/json writes one');
});

test('portal readers — what a person reads is laid out in the page, as the machine prettyPrints it, named as it names', async () => {
    const instance = machine({at: '::'});
    const name = (text) => envelope('/m/uri', text);
    const page = {_bid: '/m/rec', _tid: {uri: '/m/web/portal_page'}, _value: [
        [name('title'), 'a page with a long title'], [name('layout'), envelope('/m/lst', ['first card', 'second card'])]]};
    Wire.answer = (text) => JSON.stringify(text === NAMES ? envelope('/m/rec', [[name('portal_page'), name('/m/web/portal_page')]]) : page);
    const text = "portal_page::[title=>'a page with a long title',\n              layout=>['first card','second card']]";
    assert.equal(await answerTextOn(instance, JSON.stringify(page)), text, 'a console answer');
    assert.equal(await readPrettyOn(instance, '/usr/marko/portal/page'), text, 'an address read for a person');
    assert.equal(await answerTextOn(instance, 'refused: no route'), 'refused: no route', 'an answer that is no JSON, as it came');
});

test('portal page — the shipped general page comes back through the save path as it was written', () => {
    const text = readFileSync(new URL('../../../../boot/space/web/default.mtron', import.meta.url), 'utf8');
    const page = plain(parse(text.trim()));
    /* a card as the grid reads it: col/row on the card, a group's cards under card */
    const asRead = (entry) => {
        const span = entry.span || {};
        const shape = {label: entry.label || null, col: Number(span.col) || 1, row: span.row == null ? null : Number(span.row)};
        return Array.isArray(entry.card)
            ? {...shape, card: entry.card.map(asRead)}
            : {...shape, tid: String(entry.tid), vid: entry.vid ? String(entry.vid) : null, view: String(entry.view || 'panel')};
    };
    const again = plain(parse(pageSpelling(page.title, page.layout.map(asRead))));
    /* what a card is: its type, its address, its label, its view and its place on the grid (the grid's defaults filled) */
    const norm = (entry) => {
        const span = entry.span || {};
        const place = {col: Number(span.col) || 1, row: span.row == null ? null : Number(span.row)};
        return Array.isArray(entry.card)
            ? {label: entry.label || null, place, card: entry.card.map(norm)}
            : {tid: String(entry.tid), vid: String(entry.vid), label: entry.label || null, view: String(entry.view || 'panel'), place};
    };
    assert.equal(again.title, page.title);
    assert.deepEqual(again.layout.map(norm), page.layout.map(norm));
    assert.equal(String(page.layout[0].tid), '/m/sys/ui/console', 'the general page opens on its console');
    assert.equal(String(page.layout[0].vid), '/sys/console', 'at the address every boot puts it');
});

test('portal app — every module but the entry imports without a DOM', async () => {
    const app = new URL('../app/', import.meta.url);
    const modules = readdirSync(app).filter((name) => name.endsWith('.js') && name !== 'portal.js');
    assert.ok(modules.length >= 17, 'the app\'s modules are there: ' + modules.length);
    for (const name of modules) await assert.doesNotReject(import(new URL(name, app).href), name + ' imports in node');
});

test('portal page — a card read from the grid takes the page\'s rec shape, a group keeps its cards', () => {
    assert.deepEqual(asLayout({tid: '/m/x', vid: '/a', label: 'a', view: 'json', col: 2, row: null}),
        {tid: '/m/x', vid: '/a', label: 'a', view: 'json', span: {col: 2, row: null}});
    assert.deepEqual(asLayout({label: 'g', col: 4, row: 1, card: [{tid: '/m/y', col: 1, row: null}, {col: 1}]}),
        {label: 'g', span: {col: 4, row: 1}, card: [{tid: '/m/y', vid: null, label: null, view: 'panel', span: {col: 1, row: null}}]},
        'a group drops a member that names no type');
    assert.equal(asLayout(null), null);
});

test('portal instances — a tab is named by its authority, and a bind wildcard is dialed by the machine\'s name', () => {
    assert.equal(authorityOf('ws://ginger.local:8555/mtron'), 'ginger.local:8555');
    assert.equal(resolveEndpoint('ginger.local', 'ws://0.0.0.0:8555/mtron'), 'ws://ginger.local:8555/mtron');
    assert.equal(resolveEndpoint('ginger.local', 'ws://chibi.local:8555/mtron'), 'ws://chibi.local:8555/mtron');
});

test('portal instances — a place is a machine location and a host name, nothing else', () => {
    assert.equal(cleanFrame('<::a::b::>'), '::a::b::');
    assert.equal(cleanFrame('::'), '::');
    assert.equal(cleanFrame('/usr/dr'), '::', 'data is no machine: the root');
    assert.equal(cleanFrame('move(<::a::>)'), '::', 'an expression is no place');
    assert.equal(cleanName('<booger>'), 'booger');
    assert.equal(cleanName("'booger'"), '', 'a quoted string is no name');
});

test('portal layout — a span is clamped to the grid\'s four columns, and a row only when stated', () => {
    assert.deepEqual(spanOf({col: 9, row: 2}), {col: 4, row: 2});
    assert.deepEqual(spanOf({col: 0}), {col: 1, row: null});
    assert.deepEqual(spanOf(null), {col: 1, row: null});
    assert.equal(wordOf(null), null);
    assert.equal(wordOf('panel'), 'panel');
});

test('portal stats — bytes are written in the unit they reach', () => {
    assert.equal(humanBytes(512), '512B');
    assert.equal(humanBytes(2048), '2.0kB');
    assert.equal(humanBytes(3 * 1073741824), '3.0gB');
    assert.equal(humanBytes(NaN), '—');
});

test('portal config — the page\'s own machine is the ws listener on this host when no meta tag names one', () => {
    assert.equal(localBase, 'ws://localhost:8555/mtron', 'node has no location: the defaults stand');
});

/* the rows Java's PortalWireRowsTest reads (@CsvFileSource): the shapes the portal reads, spelled as the machine's
   x-mtron writer spells them.
   a line opening with # is a comment; a cell is trimmed */
function portalRows(name) {
    const text = readFileSync(new URL('../../../../src/test/resources/portal/' + name, import.meta.url), 'utf8');
    return text.split('\n').map((line) => line.trim()).filter((line) => line && !line.startsWith('#'))
        .map((line) => line.split('%').map((cell) => cell.trim()));
}

test('portal wire — each shape the portal reads is spelled one way, as the machine writes it', () => {
    const rows = portalRows('wire.csv');
    assert.ok(rows.length >= 4, 'the rows are there: ' + rows.length);
    for (const [spelling, what] of rows) assert.equal(write(parse(spelling)), spelling, what);
});
