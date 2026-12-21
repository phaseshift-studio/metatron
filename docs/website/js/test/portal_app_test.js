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
import { f } from '../sdk/furi.js';
import { Rec, Uri, toJSON } from '../sdk/mtron-obj.js';
import { parse, plain, write } from '../sdk/obj_mtron_serializer.js';
import {
    framed, readAsOn, readFreshOn, localRead, evalMtronOn, evalJsonOn, answerTextOn, readPrettyOn, namesOn, renamedOn,
    NAMES as NAMES_ASKED, NAMES_VERSION
} from '../app/readers.js';
import { asLayout, pageSpelling, serializeCard } from '../app/page.js';
import { authorityOf, cleanFrame, cleanName, frameStore, fsspaceOf, instanceIsLocal, resolveEndpoint } from '../app/instances.js';
import { applySpan, isGroupCard, nearestObjCard, spanOf, wordOf } from '../app/layout.js';
import { humanBytes, statBytes, statVal } from '../app/stats.js';
import { localBase } from '../app/config.js';
import { actionHref, cleanActionParams } from '../app/actions.js';
import { hash as pageHash, readPage } from '../app/browser-pages.js';
import { shortVid } from '../app/console.js';
import { setDot } from '../app/dom.js';
import {
    FIELD_HISTORY_MAX, fieldHistory, fieldHistoryKey, isTextField, rememberFieldHistory
} from '../app/field-history.js';
import { CONTROLS, paint, retint } from '../app/highlight.js';
import { MODAL_TRAIL_MAX, trailKey, trailSnapshot } from '../app/modal.js';
import { parseCardSpec } from '../app/sidepanel.js';
import { hasMath, typesetMath } from '../ui/mathjax.js';
import { sharedRows } from './shared_rows.js';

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

    /* an answer of undefined hangs up, as a socket that drops does */
    send(text) {
        this.sent.push(text);
        Wire.sent.push(text);
        const answer = Wire.hangUp ? undefined : Wire.answer(text);
        if (answer === undefined) {
            queueMicrotask(() => this.close());
            return;
        }
        queueMicrotask(() => {
            const event = new Event('message');
            event.data = answer;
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

/* what the machine writes: its json of an obj (rows.csv) and its layout of one (pretty.csv); and a names table in the
   shape *<::mem/redirect> answers (a rec, name => home), built here from the names the rows are written with
   (redirect.csv, which LosslessJsonRowsTest holds to the machine's table) */
const MACHINE = new Map(sharedRows('lossless_json/rows.csv'));
const LAID_OUT = new Map(sharedRows('lossless_json/pretty.csv').map(([json, pretty]) => [json, pretty.replaceAll('\\n', '\n')]));
const NAMES_JSON = JSON.stringify(toJSON(new Rec(new Map(sharedRows('lossless_json/redirect.csv')
    .map(([name, home]) => [f(name), new Uri(f(home), f('uri'), null)])), f('rec'), null)));
const PAGE = "portal_page::[title=>'home',layout=>[obj_card::[tid=>/m/sys/ui/console,vid=>/sys/console,view=>panel,span=>[col=>4,row=>2]]]]";

function machine(frame) {
    Wire.dialed = [];
    Wire.sent = [];
    Wire.hangUp = false;
    /* the names read once per machine are none, at no version; every other frame is answered with its length, as a
       str */
    Wire.answer = (text) => JSON.stringify(text === NAMES || text === NAMES_VERSION ? null : envelope('/m/str', String(text.length)));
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
    assert.deepEqual(Wire.sent, [NAMES_VERSION, NAMES, 'move(<::>)..*<~::net>'], 'the machine\'s names, then one read at the root');
    frame.at = '::a::';
    await readAsOn(instance, 'application/json', '~::net');
    assert.deepEqual(Wire.sent, [NAMES_VERSION, NAMES, 'move(<::>)..*<~::net>', 'move(<::a::>)..*<~::net>'], 'and one more where the tab moved to');
    assert.equal(Wire.dialed.length, 1, 'over one session: x-mtron+json is the one format');
    assert.match(Wire.dialed[0].url, /out=application\/x-mtron\+json/);
});

test('portal readers — a fresh read and the roster are never answered from the cache', async () => {
    const instance = machine({at: '::'});
    /* a format the machine does not count as text (MIME.isText) is answered as its bytes, as the bytes row is written */
    const rendered = "portal_page::[title=>'home']";
    const hex = '0x' + Array.from(new TextEncoder().encode(rendered), (b) => b.toString(16).padStart(2, '0')).join('');
    Wire.answer = (text) => JSON.stringify(text === NAMES ? null : {...JSON.parse(MACHINE.get('0xdeadbeef')), _value: hex});
    const text = await readFreshOn(instance, 'application/x-mtron-ui', '/portal/session/ab12c/page');
    await readFreshOn(instance, 'application/x-mtron-ui', '/portal/session/ab12c/page');
    assert.equal(text, rendered, 'the text the machine rendered, read from the bytes it sent');
    assert.deepEqual(Wire.sent.slice(2), Array(2).fill('move(<::>)..*</portal/session/ab12c/page?mimeq=application/x-mtron-ui>'),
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
    assert.deepEqual(Wire.sent, [NAMES_VERSION, 'move(<::>)..sys_stat()'], 'the evaluation was framed like every read');
});

test('portal readers — an answer is the machine\'s obj, named as the machine names it, in the shape each reader asks for', async () => {
    const instance = machine({at: '::'});
    Wire.answer = (text) => text === NAMES ? NAMES_JSON
        : MACHINE.get(text.endsWith('*</usr/marko/portal/page>') ? PAGE : text.endsWith('*/a/+') ? '{1,2,3}' : '{3}5');
    assert.equal(await evalMtronOn(instance, '*</usr/marko/portal/page>'), PAGE, 'x-mtron text, its types named as the machine writes them');
    assert.equal(await evalMtronOn(instance, '*</usr/marko/portal/n>'), '{3}5', 'the coefficient kept');
    assert.deepEqual(await readAsOn(instance, 'application/json', '/usr/marko/portal/page'),
        {title: 'home', layout: [{tid: '/m/sys/ui/console', vid: '/sys/console', view: 'panel', span: {col: 4, row: 2}}]}, 'json shapes');
    assert.deepEqual(await evalJsonOn(instance, '*/a/+'), [1, 2, 3], 'a stream is an array, as application/json writes one');
});

test('portal readers — what a person reads is laid out in the page, as the machine prettyPrints it, named as it names', async () => {
    const instance = machine({at: '::'});
    Wire.answer = (text) => text === NAMES ? NAMES_JSON : MACHINE.get(PAGE);
    const text = LAID_OUT.get(MACHINE.get(PAGE));
    assert.ok(text.includes('\n'), 'the page breaks over lines: ' + text);
    assert.equal(await answerTextOn(instance, MACHINE.get(PAGE)), text, 'a console answer');
    assert.equal(await readPrettyOn(instance, '/usr/marko/portal/page'), text, 'an address read for a person');
    assert.equal(await answerTextOn(instance, 'refused: no route'), 'refused: no route', 'an answer that is no JSON, as it came');
    assert.equal(await answerTextOn(instance, MACHINE.get('noobj')), 'noobj', 'noobj, whose json is null, is noobj');
});

test('portal readers — the page asks for the machine\'s names as the machine is held to answer them', () => {
    const asked = new Map(sharedRows('portal/names.csv').map(([expression, answer]) => [answer, expression]));
    assert.equal(NAMES_ASKED, asked.get('names'), 'the table');
    assert.equal(NAMES_VERSION, asked.get('version'), 'its version, which every write to the table moves');
});

test('portal readers — a names read that fails is not kept: the next one asks the machine again', async () => {
    const instance = machine({at: '::'});
    let asked = 0;
    Wire.answer = (text) => text === NAMES ? (++asked === 1 ? undefined : NAMES_JSON) : MACHINE.get(PAGE);
    assert.equal((await namesOn(instance))(f('/m/web/portal_page')).toString(), '/m/web/portal_page', 'no names yet: as it is');
    assert.equal(await readPrettyOn(instance, '/usr/marko/portal/page', true), LAID_OUT.get(MACHINE.get(PAGE)), 'then named');
    assert.equal(asked, 2, 'the names were asked for again');
});

test('portal readers — a names table the page cannot read is not kept either, and every read goes on', async () => {
    const instance = machine({at: '::'});
    let asked = 0;
    /* a home the page's fURI refuses: fromJSON throws on it */
    Wire.answer = (text) => text === NAMES
        ? (++asked === 1 ? JSON.stringify(envelope('/m/rec', [[envelope('/m/uri', 'page'), envelope('/m/uri', '[[[')]])) : NAMES_JSON)
        : MACHINE.get(PAGE);
    assert.equal((await namesOn(instance))(f('/m/web/portal_page')).toString(), '/m/web/portal_page', 'no names: as it is');
    assert.equal(await readPrettyOn(instance, '/usr/marko/portal/page', true), LAID_OUT.get(MACHINE.get(PAGE)), 'the read goes on, named');
    assert.equal(asked, 2, 'the names were asked for again');
});

/* the versions are ints as the machine writes them (rows.csv): 0, then 5 */
test('portal readers — after the console evaluates, the names are read again when their version moved', async () => {
    const instance = machine({at: '::'});
    let version = '0';
    let reads = 0;
    Wire.answer = (text) => text === NAMES ? (reads++, NAMES_JSON)
        : MACHINE.get(text === NAMES_VERSION ? version : PAGE);
    await namesOn(instance);
    await renamedOn(instance);
    await namesOn(instance);
    assert.equal(reads, 1, 'the same version: the names the page has are kept');
    version = '5';
    await renamedOn(instance);
    await namesOn(instance);
    assert.equal(reads, 2, 'a name re-pointed, the table as many names as it was: they are read again');
});

test('portal readers — a name written while the names are read is not lost: the version is asked before the table', async () => {
    const instance = machine({at: '::'});
    let version = '0';
    let reads = 0;
    Wire.answer = (text) => {
        if (text === NAMES_VERSION) return MACHINE.get(version);
        if (text !== NAMES) return MACHINE.get(PAGE);
        /* a write lands as the table is first read: the table holds it, the version asked before it does not */
        if (reads++ === 0) version = '5';
        return NAMES_JSON;
    };
    await namesOn(instance);
    await renamedOn(instance);
    await namesOn(instance);
    await renamedOn(instance);
    await namesOn(instance);
    assert.equal(reads, 2, 'read again once, at the version it was read at, and kept');
});

test('portal readers — a machine that answers no version keeps the names it was read with', async () => {
    const instance = machine({at: '::'});
    let reads = 0;
    /* a machine built before the version answers noobj at its address */
    Wire.answer = (text) => text === NAMES ? (reads++, NAMES_JSON)
        : MACHINE.get(text === NAMES_VERSION ? 'noobj' : PAGE);
    await namesOn(instance);
    await renamedOn(instance);
    await namesOn(instance);
    assert.equal(reads, 1, 'read once, and not again');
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

test('portal page — a card keeps the id its session minted, a uri, through the grid and the page\'s writing', () => {
    /* the cards as the grid reads them back: each carries its id */
    const read = [
        {id: 'a3f9c', tid: '/m/sys/ui/console', vid: '/sys/console', label: 'console', view: 'panel', col: 4, row: 2},
        {id: '12345', label: 'core', col: 4, row: null, card: [{id: 'b81e0', tid: '/m/mach/machine', vid: '::', label: 'machine', view: 'panel', col: 4, row: null}]}
    ];
    const spelling = pageSpelling('home', read);
    assert.ok(spelling.includes('obj_card::[id=>a3f9c,tid=></m/sys/ui/console>'), 'an id is written as the uri it is: ' + spelling);
    assert.ok(spelling.includes('obj_card::[id=><12345>,label=>'), 'one that reads as a number is quoted, as the machine writes it');
    const back = parse(spelling);
    const layout = back.at('layout').js;
    assert.deepEqual([layout[0].at('id'), layout[1].at('id'), layout[1].at('card').js[0].at('id')].map((id) => [id.isUri(), String(id.js)]),
        [[true, 'a3f9c'], [true, '12345'], [true, 'b81e0']], 'and read back as a uri');
    const config = plain(back);
    assert.deepEqual([asLayout(config.layout[0]).id, asLayout(config.layout[1]).id, asLayout(config.layout[1]).card[0].id],
        ['a3f9c', '12345', 'b81e0'], 'a card mounted from the page keeps its id');
});

test('portal app — every module but the entry imports without a DOM', async () => {
    const app = new URL('../app/', import.meta.url);
    const modules = readdirSync(app).filter((name) => name.endsWith('.js') && name !== 'portal.js');
    assert.ok(modules.length >= 17, 'the app\'s modules are there: ' + modules.length);
    for (const name of modules) await assert.doesNotReject(import(new URL(name, app).href), name + ' imports in node');
});

test('portal page — a card read from the grid takes the page\'s rec shape, a group keeps its cards', () => {
    assert.deepEqual(asLayout({tid: '/m/x', vid: '/a', label: 'a', view: 'json', col: 2, row: null}),
        {id: null, tid: '/m/x', vid: '/a', label: 'a', view: 'json', span: {col: 2, row: null}});
    assert.deepEqual(asLayout({id: 'c0d1e', label: 'g', col: 4, row: 1, card: [{id: 'a3f9c', tid: '/m/y', col: 1, row: null}, {col: 1}]}),
        {id: 'c0d1e', label: 'g', span: {col: 4, row: 1}, card: [{id: 'a3f9c', tid: '/m/y', vid: null, label: null, view: 'panel', span: {col: 1, row: null}}]},
        'a group drops a member that names no type, and each keeps its id');
    assert.equal(asLayout(null), null);
});

test('portal instances — a tab is named by its authority, and a bind wildcard is dialed by the machine\'s name', () => {
    assert.equal(authorityOf('ws://ginger.local:8555/mtron'), 'ginger.local:8555');
    assert.equal(resolveEndpoint('ginger.local', 'ws://0.0.0.0:8555/mtron'), 'ws://ginger.local:8555/mtron');
    assert.equal(resolveEndpoint('ginger.local', 'ws://chibi.local:8555/mtron'), 'ws://chibi.local:8555/mtron');
    assert.equal(resolveEndpoint('ginger.local', 'ws://[::]:8555/mtron'), 'ws://ginger.local:8555/mtron', 'IPv6\'s wildcard too');
    assert.equal(resolveEndpoint('ginger.local', 'ws://[0:0:0:0:0:0:0:0]:8555/mtron'), 'ws://ginger.local:8555/mtron');
    assert.equal(resolveEndpoint('ginger.local', 'ws://[::1]:8555/mtron'), 'ws://[::1]:8555/mtron', 'a loopback is no wildcard');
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
    assert.equal(humanBytes(0), '0B');
    assert.equal(humanBytes(512), '512B');
    assert.equal(humanBytes(1023), '1023B');
    assert.equal(humanBytes(1024), '1.0kB');
    assert.equal(humanBytes(2048), '2.0kB');
    assert.equal(humanBytes(3 * 1073741824), '3.0gB');
    assert.equal(humanBytes(1024 ** 4), '1.0tB');
    assert.equal(humanBytes(NaN), '—');
    assert.equal(humanBytes(Infinity), '—');
});

test('portal stats — a stat value keeps its unit, and bytes are read from the unit it carries', () => {
    assert.equal(statVal({js: 7, tid: {}}), 7);
    assert.equal(statVal(7), 7);
    assert.equal(statVal(null), null);
    assert.equal(statBytes({js: 2, tid: {name: () => 'gB'}}), 2 * 1073741824);
    assert.equal(statBytes({js: 2, tid: {name: () => 'bB'}}), 2);
    assert.equal(statBytes({js: 2, tid: {name: () => 'unknown'}}), 2);
    assert.ok(Number.isNaN(statBytes({js: 2})), 'a value with no unit has no byte count');
    assert.ok(Number.isNaN(statBytes(null)));
});

test('portal config — the page\'s own machine is the ws listener on this host when no meta tag names one', () => {
    assert.equal(localBase, 'ws://localhost:8555/mtron', 'node has no location: the defaults stand');
});

/* the rows Java's PortalWireRowsTest reads (@CsvFileSource): the shapes the portal reads, spelled as the machine's
   x-mtron writer spells them */
test('portal wire — each shape the portal reads is spelled one way, as the machine writes it', () => {
    const rows = sharedRows('portal/wire.csv');
    assert.ok(rows.length >= 4, 'the rows are there: ' + rows.length);
    for (const [spelling, what] of rows) assert.equal(write(parse(spelling)), spelling, what);
});

/* ── the app modules that do not touch the DOM ─────────────────────────── */

function withStorage(store, body) {
    const previous = globalThis.localStorage;
    globalThis.localStorage = store;
    try {
        return body();
    } finally {
        if (previous === undefined) delete globalThis.localStorage;
        else globalThis.localStorage = previous;
    }
}

function memoryStore() {
    const values = new Map();
    return {
        getItem: (key) => (values.has(key) ? values.get(key) : null),
        setItem: (key, value) => { values.set(key, String(value)); },
        removeItem: (key) => { values.delete(key); }
    };
}

test('portal field history — a field names its own key or falls back to its panel and place', () => {
    assert.equal(isTextField({tagName: 'TEXTAREA'}), true);
    assert.equal(isTextField({tagName: 'INPUT', type: 'text'}), true);
    assert.equal(isTextField({tagName: 'INPUT', type: 'search'}), true);
    assert.equal(isTextField({tagName: 'INPUT', type: 'checkbox'}), false);
    assert.equal(isTextField({tagName: 'SELECT'}), false);
    assert.equal(isTextField(null), false);
    assert.equal(fieldHistoryKey({dataset: {history: 'off'}}), null);
    assert.equal(fieldHistoryKey({dataset: {history: 'mine'}}), 'mine');
    const inPanel = {tagName: 'INPUT', type: 'text', dataset: {}};
    const panel = {dataset: {tid: '/m/x'}, id: 'form1', className: 'card', querySelectorAll: () => [inPanel]};
    inPanel.closest = () => panel;
    assert.equal(fieldHistoryKey(inPanel), '/m/x#0');
    const inForm = {tagName: 'INPUT', type: 'text', dataset: {}};
    const form = {dataset: {}, id: 'form1', className: 'card', querySelectorAll: () => [inForm]};
    inForm.closest = () => form;
    assert.equal(fieldHistoryKey(inForm), 'form1#0');
    const inClass = {tagName: 'INPUT', type: 'text', dataset: {}};
    const card = {dataset: {}, id: '', className: '  panel card ', querySelectorAll: () => [inClass]};
    inClass.closest = () => card;
    assert.equal(fieldHistoryKey(inClass), 'panel card#0');
});

test('portal field history — entries persist per key, skip a repeat, and keep the newest fifty', () => {
    withStorage(memoryStore(), () => {
        assert.deepEqual(fieldHistory('nothing'), []);
        rememberFieldHistory('mine', '  1.plus(2)  ');
        rememberFieldHistory('mine', '1.plus(2)');
        rememberFieldHistory('mine', '   ');
        assert.deepEqual(fieldHistory('mine'), ['1.plus(2)']);
        for (let i = 0; i < FIELD_HISTORY_MAX + 5; i += 1) rememberFieldHistory('other', 'v' + i);
        const entries = fieldHistory('other');
        assert.equal(entries.length, FIELD_HISTORY_MAX);
        assert.equal(entries[0], 'v5');
        assert.equal(entries[entries.length - 1], 'v' + (FIELD_HISTORY_MAX + 4));
    });
    withStorage({getItem: () => '{not json', setItem: () => {}}, () => {
        assert.deepEqual(fieldHistory('broken'), [], 'a broken record is no history');
    });
    withStorage({getItem: () => null, setItem: () => { throw new Error('full'); }}, () => {
        assert.doesNotThrow(() => rememberFieldHistory('mine', 'a value'), 'a full store is not a crash');
    });
});

test('portal browser pages — a page source hashes to a stable 32-bit fingerprint', () => {
    assert.equal(pageHash(''), '811c9dc5');
    assert.equal(pageHash('a'), 'e40c292c');
    assert.equal(pageHash('abc'), '1a47e90b');
    assert.equal(pageHash(null), pageHash(''));
    assert.equal(pageHash(42), pageHash('42'));
});

test('portal browser pages — a browser without IndexedDB refuses the store', async () => {
    if (globalThis.indexedDB !== undefined) return;   // a store of the environment's own
    await assert.rejects(readPage('key'), /no indexeddb/);
});

test('portal actions — an action link states one expression and its surface, dropping the old one', () => {
    const saved = globalThis.location;
    globalThis.location = {href: 'https://portal.example/portal?ws=ws://ginger:8555/mtron&mtron=old&at=popup#view'};
    try {
        const popup = actionHref('1.plus(2)', 'popup');
        assert.ok(popup.startsWith('/portal?'), popup);
        assert.ok(popup.endsWith('#view'), popup);
        const popupParams = new URLSearchParams(popup.split('#')[0].split('?')[1]);
        assert.equal(popupParams.get('mtron'), '1.plus(2)');
        assert.equal(popupParams.get('at'), 'popup');
        assert.equal(popupParams.get('ws'), 'ws://ginger:8555/mtron', 'the machine the page shows is kept');
        const consoleHref = actionHref('1.plus(2)', 'web/console');
        const consoleParams = new URLSearchParams(consoleHref.split('#')[0].split('?')[1]);
        assert.equal(consoleParams.get('mtron'), '1.plus(2)');
        assert.equal(consoleParams.has('at'), false, 'the default surface needs no at=');
        const defaulted = actionHref('1', undefined);
        const defaultedParams = new URLSearchParams(defaulted.split('#')[0].split('?')[1]);
        assert.equal(defaultedParams.has('at'), false);
    } finally {
        if (saved === undefined) delete globalThis.location;
        else globalThis.location = saved;
    }
});

test('portal actions — committing or dismissing an action strips its parameters from the page url', () => {
    const savedLocation = globalThis.location;
    const savedHistory = globalThis.history;
    let replaced = null;
    globalThis.location = {href: 'https://portal.example/portal?ws=ws://ginger:8555/mtron&mtron=1.plus(2)&at=popup#view'};
    globalThis.history = {replaceState: (state, title, url) => { replaced = url; }};
    try {
        cleanActionParams();
    } finally {
        if (savedLocation === undefined) delete globalThis.location;
        else globalThis.location = savedLocation;
        if (savedHistory === undefined) delete globalThis.history;
        else globalThis.history = savedHistory;
    }
    assert.ok(replaced);
    const params = new URLSearchParams(replaced.split('#')[0].split('?')[1]);
    assert.equal(params.has('mtron'), false);
    assert.equal(params.has('at'), false);
    assert.equal(params.get('ws'), 'ws://ginger:8555/mtron');
    assert.ok(replaced.endsWith('#view'), replaced);
});

test('portal modal — the trail stores its tail and a cursor relative to that tail', () => {
    assert.equal(trailKey(null), null);
    assert.equal(trailKey(''), null);
    assert.equal(trailKey('/usr/dr'), '/usr/dr');
    const entries = Array.from({length: MODAL_TRAIL_MAX + 4}, (_, i) => ({
        tid: '/t' + i, vid: '/v' + i, raw: 'raw ' + i, expr: 'expr ' + i, view: 'json'
    }));
    const last = trailSnapshot(entries, entries.length - 1);
    assert.equal(last.trail.length, MODAL_TRAIL_MAX);
    assert.equal(last.trail[0].tid, '/t4');
    assert.equal(last.at, MODAL_TRAIL_MAX - 1);
    assert.equal(last.trail[last.at].tid, '/t' + (entries.length - 1));
    const older = trailSnapshot(entries, 20);
    assert.equal(older.at, 16, 'the cursor follows the tail the trail was cut to');
    assert.equal(older.trail[older.at].tid, '/t20');
    assert.equal('raw' in older.trail[0], false, 'the stored entry carries no payload');
    const short = trailSnapshot([{tid: 'one'}], 0);
    assert.equal(short.at, 0);
    assert.deepEqual(short.trail, [{tid: 'one', vid: null, shortTid: null, expr: null, view: null}]);
    const empty = trailSnapshot([], -1);
    assert.equal(empty.at, -1);
    assert.deepEqual(empty.trail, []);
});

test('portal highlight — ANSI control sequences are stripped before paint, and a repaint keeps the text', () => {
    const el = {textContent: '', innerHTML: '', _text: undefined, _kind: undefined};
    paint(el, '\u001b[31mred\u001b[0m and plain', 'res');
    assert.equal(el._text, 'red and plain');
    assert.equal(el.textContent, 'red and plain');
    assert.equal(el._kind, 'res');
    assert.equal(el.innerHTML, '', 'without a loaded grammar the element is plain text');
    el._text = 'new text';
    retint(el);
    assert.equal(el.textContent, 'new text');
    assert.equal('\u001b[1;32mok\u001b[0m'.replace(CONTROLS, ''), 'ok');
});

test('portal layout — a span is applied to the element style and removed when the row is unset', () => {
    const el = {
        dataset: {},
        style: {
            values: {},
            setProperty(key, value) { this.values[key] = value; },
            removeProperty(key) { delete this.values[key]; }
        },
        gridColumn: '',
        gridRow: '',
        alignSelf: ''
    };
    applySpan(el, 2, 3);
    assert.equal(el.dataset.col, '2');
    assert.equal(el.dataset.row, '3');
    assert.equal(el.style.values['--rows'], '3');
    assert.equal(el.style.gridColumn, 'span 2');
    assert.equal(el.style.gridRow, 'span 3');
    assert.equal(el.style.alignSelf, 'stretch');
    applySpan(el, 9, null);
    assert.equal(el.dataset.col, '4', 'the grid has four columns');
    assert.equal('row' in el.dataset, false);
    assert.equal('--rows' in el.style.values, false);
    assert.equal(el.style.gridColumn, 'span 4');
    assert.equal(el.style.gridRow, '');
    assert.equal(el.style.alignSelf, '');
});

test('portal layout — the nearest card is the drop target, and a group is a card too', () => {
    const card = (tid, left, top, width, height, group) => ({
        dataset: tid ? {tid: tid} : {},
        classList: {contains: (name) => !!group && name === 'multi-card'},
        getBoundingClientRect: () => ({left, top, width, height, right: left + width, bottom: top + height})
    });
    const root = card('/root', 0, 0, 100, 100);
    const a = card('/a', 200, 0, 100, 100);
    const b = card('/b', 0, 200, 100, 100);
    const group = card(null, 400, 0, 100, 100, true);
    const ignored = card(null, 600, 0, 100, 100, false);
    const grid = {children: [root, a, b, group, ignored]};
    assert.equal(isGroupCard(group), true);
    assert.equal(isGroupCard(a), false);
    assert.equal(isGroupCard(null), false);
    let hit = nearestObjCard(grid, root, 210, 10);
    assert.equal(hit.objCard, a);
    assert.equal(hit.before, true, 'left of the card centre inserts before it');
    hit = nearestObjCard(grid, root, 300, 50);
    assert.equal(hit.objCard, a);
    assert.equal(hit.before, false, 'right of the card centre inserts after it');
    hit = nearestObjCard(grid, root, 450, 250);
    assert.equal(hit.objCard, group, 'a group with no tid of its own is still a target');
    assert.equal(hit.before, false);
    assert.equal(nearestObjCard({children: [root, ignored]}, root, 650, 50), null,
        'a child with neither a tid nor a group class is no target');
});

test('portal sidepanel — a card entry is a type, a type and address, or a subscription address', () => {
    assert.equal(parseCardSpec(''), null);
    assert.equal(parseCardSpec(null), null);
    assert.deepEqual(parseCardSpec('  /m/x  '), {tid: '/m/x', vid: null, view: 'panel'});
    assert.deepEqual(parseCardSpec('/m/x@/a/b'), {tid: '/m/x', vid: '/a/b', view: 'panel'});
    assert.deepEqual(parseCardSpec('/m/x@'), {tid: '/m/x', vid: null, view: 'panel'});
    assert.deepEqual(parseCardSpec('/a/b?subq'), {tid: '/m/rec', vid: '/a/b?subq', view: 'mtron'});
});

test('portal console — a vid is shortened from the front when it is too long for a chip', () => {
    assert.equal(shortVid(''), '(no vid)');
    assert.equal(shortVid('/short'), '/short');
    const long = '/' + 'a'.repeat(40);
    const short = shortVid(long);
    assert.equal(short.length, 28);
    assert.equal(short, '…' + long.slice(-27));
});

test('portal instances — a local machine and a named one keep their own places and file systems', () => {
    assert.equal(instanceIsLocal({wsBase: localBase}), true);
    assert.equal(instanceIsLocal({wsBase: 'ws://ginger.local:8555/mtron'}), false);
    assert.equal(instanceIsLocal(null), false);
    assert.equal(frameStore({name: 'local', wsBase: localBase}), 'metatron.frame');
    assert.equal(frameStore({name: 'ginger.local:8555', wsBase: 'ws://ginger.local:8555/mtron'}),
        'metatron.frame:ginger.local:8555');
    const space = parse('fsspace::[pattern=>mfs:#,route=>[mfs:=><.>]]@~::mem/space/mfs');
    assert.deepEqual(fsspaceOf(space), {scheme: 'mfs', root: '.', vid: '~::mem/space/mfs', name: 'mfs'});
    assert.equal(fsspaceOf(parse('noobj')), null);
    assert.equal(fsspaceOf(parse('nat::3')), null);
    assert.equal(fsspaceOf(parse('fsspace::[pattern=>/a/b/#,route=>[/a/b=><.>]]')), null, 'a pattern of no scheme');
});

test('portal page — a card writes its type, address, label, view and span, and a group its members', () => {
    assert.equal(serializeCard({tid: '/m/x', vid: '/a', label: 'a', view: 'panel', col: 1, row: null}),
        "obj_card::[tid=></m/x>,vid=></a>,label=>'a']");
    const wide = serializeCard({tid: '/m/x', vid: null, view: 'json', col: 3, row: 2});
    assert.equal(wide, 'obj_card::[tid=></m/x>,view=>json,span=>[col=>3,row=>2]]');
    const group = serializeCard({id: 'g1', label: 'g', col: 4, row: 1, card: [{tid: '/m/y', col: 1, row: null}]});
    assert.equal(group, "obj_card::[id=>g1,label=>'g',span=>[col=>4,row=>1],card=>[obj_card::[tid=></m/y>]]]");
    assert.equal(parse(serializeCard({tid: '/m/z', vid: '/b', col: 1, row: null})).at('vid').toString(), '/b');
});

test('portal dom — a dot wears one state at a time', () => {
    const classes = new Set(['down']);
    const el = {
        classList: {
            add: (name) => classes.add(name),
            remove: (...names) => names.forEach((name) => classes.delete(name))
        }
    };
    setDot(el, 'up');
    assert.deepEqual([...classes], ['up']);
    setDot(el, '');
    assert.deepEqual([...classes], []);
    assert.doesNotThrow(() => setDot(null, 'up'));
});

test('mathjax — only a text carrying math delimiters asks for the engine', async () => {
    assert.equal(hasMath('plain'), false);
    assert.equal(hasMath('x \\(a+b\\)'), true);
    assert.equal(hasMath('x \\[a+b\\]'), true);
    assert.equal(hasMath(null), false);
    await typesetMath(null, 'x \\(a\\)');
    await typesetMath({}, 'plain');
    if (typeof globalThis.window === 'undefined')
        await typesetMath({}, 'x \\(a\\)');   // no page: nothing to load, and no crash
});
