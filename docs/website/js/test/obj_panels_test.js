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
import { register, resolve, pollPanel, transportEndpoint, SERVER_TRANSPORTS } from '../ui/mtron-obj-panels.js';
import { f } from '../sdk/furi.js';

/* the panels read document.hidden; node has no document, so the test stands one in */
globalThis.document = globalThis.document || {hidden: false};

const pause = (ms) => new Promise((done) => setTimeout(done, ms));

test('panels — a type answers to its tid and its alias with one panel', () => {
    assert.ok(resolve('/m/mach/machine'));
    assert.equal(resolve('machine'), resolve('/m/mach/machine'));
    assert.equal(resolve('network'), resolve('/m/mach/component/network'));
});

test('panels — mcp_client has one panel, whichever way its tid is spelled', () => {
    assert.ok(resolve('/m/web/mcp/mcp_client'));
    assert.equal(resolve('mcp_client'), resolve('/m/web/mcp/mcp_client'));
});

test('panels — a tid with no panel of its own wears its nearest parent\'s', () => {
    assert.equal(resolve('/m/instset/m/mach'), resolve('/m/instset'));
    assert.equal(resolve('/usr/dr/no_such_type'), null);
    assert.equal(resolve(null), null);
});

test('panels — a second registration for a tid or an alias is refused, and registers nothing', () => {
    const panel = () => null;
    assert.throws(() => register('/m/mach/machine', panel), /already registered for \/m\/mach\/machine/);
    assert.throws(() => register('/m/test/elsewhere', panel, 'machine'), /already registered for machine/);
    assert.equal(resolve('/m/test/elsewhere'), null, 'the refused call left no half registration');
    assert.notEqual(resolve('machine'), panel);
});

test('panels — mqtt_server answers to its tid and its alias', () => {
    assert.ok(resolve('/m/iot/mqtt/mqtt_server'));
    assert.equal(resolve('mqtt_server'), resolve('/m/iot/mqtt/mqtt_server'));
});

test('server endpoints — each transport names its own scheme and default port', () => {
    const host = f('http://kiln-gauge.local:8777');
    assert.equal(transportEndpoint(host, 'http', '/mcp', ''), 'http://kiln-gauge.local:8777/mcp');
    assert.equal(transportEndpoint(host, 'ws', '/mtron', ''), 'ws://kiln-gauge.local:8555/mtron');
    assert.equal(transportEndpoint(host, 'mqtt', '$SYS/broker', ''), 'mqtt://kiln-gauge.local:1883/$SYS/broker');
});

test('server endpoints — the listener\'s own origin outranks its protocol default', () => {
    const host = f('http://kiln-gauge.local:8777');
    assert.equal(transportEndpoint(host, 'mqtt', '$SYS/broker', '<mqtt://0.0.0.0:1885>'),
        'mqtt://kiln-gauge.local:1885/$SYS/broker', 'a broker on 1885 says 1885, not the 1883 default');
    assert.equal(transportEndpoint(host, 'mqtt', '/a/b', 'mqtt://0.0.0.0'), 'mqtt://kiln-gauge.local:1883/a/b');
    assert.equal(transportEndpoint(host, 'http', '/', 'not a uri'), 'http://kiln-gauge.local:8777/');
    assert.equal(transportEndpoint(null, 'mqtt', '/a', 'mqtt://0.0.0.0'), null, 'no host, no endpoint');
});

test('server transports — only http is navigable; ws and mqtt are copied', () => {
    assert.equal(SERVER_TRANSPORTS.http.navigable, true);
    assert.equal(SERVER_TRANSPORTS.ws.navigable, false);
    assert.equal(SERVER_TRANSPORTS.mqtt.navigable, false);
});

test('server transports — a broker carries no mcp/mtron protocol shortcut', () => {
    assert.equal(SERVER_TRANSPORTS.http.protocols, true);
    assert.equal(SERVER_TRANSPORTS.ws.protocols, true);
    assert.equal(SERVER_TRANSPORTS.mqtt.protocols, false);
});

/* a panel factory is plain DOM once document exists: a fake element tree is enough to
   see the rows it builds and the marks it puts beside them. */
class FakeElement {
    constructor(tag) {
        this.tag = tag;
        this.children = [];
        this.className = "";
        this.textContent = "";
        this.title = "";
        this.attrs = {};
        this.listeners = {};
    }

    appendChild(child) {
        this.children.push(child);
        return child;
    }

    setAttribute(name, value) {
        this.attrs[name] = String(value);
    }

    addEventListener(type, fn) {
        (this.listeners[type] = this.listeners[type] || []).push(fn);
    }

    /* what the reader does with a mark: invoke its click handlers */
    click() {
        (this.listeners.click || []).forEach((fn) => fn({preventDefault() { }, stopPropagation() { }}));
    }
}

function elementsIn(root) {
    const found = [];
    const walk = (el) => {
        found.push(el);
        el.children.forEach(walk);
    };
    walk(root);
    return found;
}

const savedDocument = globalThis.document;

function withFakeDocument() {
    globalThis.document = {hidden: false, createElement: (tag) => new FakeElement(tag)};
}

test('mqtt_server panel — read over x-mtron, its $SYS state a tree of values', async () => {
    withFakeDocument();
    try {
        /* the server's SYS field and its $SYS/broker route name the same rec, so a leaf
           inside the route target is addressable below the card and can be resolved */
        const state = "[broker=>[version=>'mqtt 5.0 / metatron',uptime=>!mqtt_uptime]," +
            "store=>[messages=>!mqtt_pending,queue=>[[n=>1],[n=>2]]]]";
        const text = "mqtt_server::[origin=><mqtt://0.0.0.0:1885>,SYS=>" + state +
            ",route=>[$SYS/broker=>" + state + ",/usr/dr=>/usr/dr]]";
        let uptime = '203';
        const calls = [];
        const factory = resolve('/m/iot/mqtt/mqtt_server');
        const panel = await factory({tid: '/m/iot/mqtt/mqtt_server', vid: '/network/web/mqtt'}, {
            mtron: (expr) => {
                calls.push(expr);
                if (expr === '*</network/web/mqtt>') return Promise.resolve(text);
                if (/\/uptime>$/.test(expr)) return Promise.resolve(uptime);
                if (/\/messages>$/.test(expr)) return Promise.resolve('0');
                return Promise.resolve("");
            },
            json: () => Promise.reject(new Error('the server panel reads x-mtron, not json')),
            evalJson: () => Promise.resolve(""),
            open: () => { /* not followed in this test */ }
        });
        let parts = elementsIn(panel);
        assert.equal(calls[0], '*</network/web/mqtt>', 'the obj is read over x-mtron at the card\'s address');
        assert.ok(parts.some((el) => el.textContent === 'mqtt_server'), 'the head names the panel');
        assert.ok(parts.some((el) => el.textContent === 'mqtt://0.0.0.0:1885'), 'the head carries the socket address');
        assert.ok(parts.some((el) => el.textContent === '$SYS/broker'), 'the broker\'s own route is a row');
        /* a structured target is a tree under its route row, one row per member, indented
           per level — never one line of braces. the list in store nests too. */
        assert.equal(parts.filter((el) => el.className === 'mpanel-tree-body').length, 6,
            'the $SYS route, its broker, its store and each queued packet open a block');
        assert.ok(parts.some((el) => el.textContent === '2 entries'), 'a nested rec wears its size, not its braces');
        assert.ok(parts.some((el) => el.textContent === 'lst · 2 items'), 'a list is structured as well');
        assert.ok(parts.some((el) => el.textContent === 'version'), 'the nested entries are rows');
        assert.ok(parts.some((el) => el.textContent === 'mqtt 5.0 / metatron'), 'a leaf sits beside its key');
        assert.ok(!parts.some((el) => /mqtt_uptime/.test(el.textContent)), 'the lambda is hidden, not printed');
        assert.ok(calls.includes('*</network/web/mqtt/SYS/broker/uptime>'),
            'an auto-resolving leaf is read at its own address');
        await new Promise((done) => setTimeout(done, 20));
        parts = elementsIn(panel);
        assert.ok(parts.some((el) => el.textContent === '203'), 'the leaf shows the value it resolves to');
        const refresh = parts.find((el) => el.attrs['aria-label'] === 'refresh uptime');
        assert.ok(refresh, 'a refresh mark sits beside the value');
        uptime = '207';
        refresh.click();
        await new Promise((done) => setTimeout(done, 20));
        parts = elementsIn(panel);
        assert.ok(parts.some((el) => el.textContent === '207'), 'the refresh mark reads the value again');
        assert.ok(!parts.some((el) => el.textContent.indexOf('{"broker"') >= 0), 'no JSON blob');
        const copy = parts.filter((el) => el.tag === 'button' && /copy mqtt address/.test(el.title));
        assert.equal(copy.length, 2, 'every route copies its mqtt address');
        assert.ok(copy.some((el) => el.title === 'copy mqtt address: mqtt://0.0.0.0:1885/$SYS/broker'));
        assert.equal(parts.filter((el) => el.tag === 'a').length, 0, 'no mqtt address is a browser link');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('server panel — a lambda the card cannot address stays its spelling', async () => {
    withFakeDocument();
    try {
        /* no SYS field here: the route target names no address below the card, so a leaf
           inside it cannot be read and must stay the machine's own lambda text */
        const text = "mqtt_server::[origin=><mqtt://0.0.0.0:1885>," +
            "route=>[$SYS/broker=>[uptime=>!mqtt_uptime]]]";
        const calls = [];
        const factory = resolve('/m/iot/mqtt/mqtt_server');
        const panel = await factory({tid: '/m/iot/mqtt/mqtt_server', vid: '/network/web/mqtt'}, {
            mtron: (expr) => {
                calls.push(expr);
                return Promise.resolve(text);
            },
            evalJson: () => Promise.resolve(""),
            open: () => { /* not followed in this test */ }
        });
        await new Promise((done) => setTimeout(done, 20));
        const parts = elementsIn(panel);
        assert.equal(calls.length, 1, 'nothing is read for a leaf with no address');
        assert.ok(parts.some((el) => /mqtt_uptime/.test(el.textContent)), 'the lambda keeps its spelling');
        assert.equal(parts.filter((el) => el.className === 'mpanel-leaf-refresh').length, 0,
            'no refresh mark promises a value that cannot be read');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('http_server panel — read over x-mtron, an http route is still a link', async () => {
    withFakeDocument();
    try {
        const factory = resolve('/m/web/http/http_server');
        const panel = await factory({tid: '/m/web/http/http_server', vid: '/network/web/http'}, {
            mtron: () => Promise.resolve("http_server::[origin=><http://0.0.0.0:8777>," +
                "route=>[/mcp=>mcp_mtron,/=>fs:boot/space/home]]"),
            evalJson: () => Promise.resolve('kiln-gauge.local'),
            open: () => { /* not followed in this test */ }
        });
        const parts = elementsIn(panel);
        const links = parts.filter((el) => el.tag === 'a');
        assert.ok(links.some((el) => el.href === 'http://kiln-gauge.local:8777/'), 'the root route opens in a tab');
        assert.ok(parts.some((el) => el.title === 'open an mcp client of /mcp to drive this server'),
            'the mcp route opens a client');
        assert.ok(parts.some((el) => el.textContent === 'fs:boot/space/home'), 'the root target is a resolvable door');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('server panels — http, ws and mqtt inherit one abstract server panel', async () => {
    withFakeDocument();
    try {
        const servers = [
            ['/m/web/http/http_server', 'http://0.0.0.0:8777'],
            ['/m/web/ws/ws_server', 'ws://0.0.0.0:8555'],
            ['/m/iot/mqtt/mqtt_server', 'mqtt://0.0.0.0:1883']
        ];
        for (const [tid, origin] of servers) {
            const title = tid.split('/').pop();
            const factory = resolve(tid);
            const panel = await factory({tid: tid, vid: '/network/web/x'}, {
                mtron: () => Promise.resolve(title + '::[origin=><' + origin + '>,route=>[/a=>/usr/dr]]'),
                evalJson: () => Promise.resolve(""),
                open: () => { /* not followed in this test */ }
            });
            const parts = elementsIn(panel);
            assert.ok(parts.some((el) => el.textContent === title), title + ' names itself in the head');
            assert.ok(parts.some((el) => el.textContent === origin), title + ' carries its own socket address');
            assert.ok(parts.some((el) => el.textContent === '/a'), title + ' wears the route rows');
            assert.ok(parts.some((el) => el.textContent === '/usr/dr'), title + ' names the route target');
        }
    } finally {
        globalThis.document = savedDocument;
    }
});

test('pollPanel — off screen it reads nothing, back on screen it reads again', async () => {
    const box = {isConnected: true};
    const life = new AbortController();
    let reads = 0;
    pollPanel(box, () => { reads += 1; }, 10, life.signal);
    await pause(150);
    assert.ok(reads >= 2, 'it polls while on screen (' + reads + ')');

    box.isConnected = false;   // another machine's tab, or another view of the card
    await pause(20);
    const away = reads;
    await pause(150);
    assert.equal(reads, away, 'nothing is read while the panel is off screen');

    box.isConnected = true;    // the tab comes back
    await pause(150);
    assert.ok(reads > away, 'the poll resumes when the panel is back');
    life.abort();
});

test('pollPanel — its signal ends it for good', async () => {
    const box = {isConnected: true};
    const life = new AbortController();
    let reads = 0;
    pollPanel(box, () => { reads += 1; }, 10, life.signal);
    await pause(60);
    life.abort();               // the card is unpinned
    const ended = reads;
    await pause(150);
    assert.equal(reads, ended);
});

test('pollPanel — a read still running is never joined by another', async () => {
    const box = {isConnected: true};
    const life = new AbortController();
    let running = 0;
    let most = 0;
    pollPanel(box, async () => {
        running += 1;
        most = Math.max(most, running);
        await pause(40);         // a machine slower than the pace
        running -= 1;
    }, 10, life.signal);
    await pause(200);
    life.abort();
    assert.equal(most, 1);
});
