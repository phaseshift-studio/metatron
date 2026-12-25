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
import { readFileSync } from 'node:fs';
import { register, registered, resolve, pollPanel, transportEndpoint, SERVER_TRANSPORTS } from '../ui/mtron-obj-panels.js';
import { f } from '../sdk/furi.js';
import { parse as parseMtron, quote } from '../sdk/obj_mtron_serializer.js';
import { toJSON } from '../sdk/mtron-obj.js';

/* the panels read document.hidden; node has no document, so the test stands one in */
globalThis.document = globalThis.document || {hidden: false};

const pause = (ms) => new Promise((done) => setTimeout(done, ms));

/* the data session (api.data) answers the lossless JSON — application/x-mtron+json, the obj
   serializer's _bid/_tid/_vid/_value form — which the panel JSON.parses and decodes with
   fromJSON. the fixtures below go through the same shape the machine sends. */
const jsonOf = (text) => JSON.stringify(toJSON(parseMtron(text)));

test('panels — a type answers to its tid and its alias with one panel', () => {
    assert.ok(resolve('/m/mach/machine'));
    assert.equal(resolve('machine'), resolve('/m/mach/machine'));
    assert.equal(resolve('network'), resolve('/m/mach/component/network'));
});

test('panels — the network card grows a [topology] tab: its panel declares the view', () => {
    assert.deepEqual(Object.keys(resolve('network').views), ['topology']);
    assert.equal(typeof resolve('/m/mach/component/network').views.topology, 'function');
});

test('panels — mcp_client has one panel, whichever way its tid is spelled', () => {
    assert.ok(resolve('/m/web/mcp/mcp_client'));
    assert.equal(resolve('mcp_client'), resolve('/m/web/mcp/mcp_client'));
});

test('panels — markdown::T has its own card', () => {
    assert.ok(resolve('/m/web/mime/markdown'));
    assert.equal(resolve('markdown'), resolve('/m/web/mime/markdown'));
});

test('panels — a tid with no panel of its own wears its nearest parent\'s', () => {
    assert.equal(resolve('/m/instset/m/mach'), resolve('/m/instset'));
    assert.equal(resolve('/usr/dr/no_such_type'), null);
    assert.equal(resolve(null), null);
});

test('panels — an unregistered rec wears the default rec panel; a list does not', () => {
    assert.ok(resolve('/m/rec'));
    assert.equal(resolve('rec'), resolve('/m/rec'));
    assert.equal(resolve('/m/no/such/rec_type', 'rec'), resolve('/m/rec'), 'a rec falls back to the default');
    assert.equal(resolve('/m/no/such/rec_type', 'lst'), null, 'a list is not a rec');
    assert.equal(resolve('/m/no/such/rec_type'), null, 'without a base the card keeps its default');
});

test('panels — a second registration for a tid or an alias is refused, and registers nothing', () => {
    const panel = () => null;
    assert.throws(() => register('/m/mach/machine', panel), /already registered for \/m\/mach\/machine/);
    assert.throws(() => register('/m/test/elsewhere', panel, 'machine'), /already registered for machine/);
    assert.equal(resolve('/m/test/elsewhere'), null, 'the refused call left no half registration');
    assert.notEqual(resolve('machine'), panel);
});

test('panels — the registry lists every registered tid once, with the aliases it answers to', () => {
    const entries = registered();
    assert.ok(entries.length >= 20, 'the page registers its panel types: ' + entries.length);
    const tids = entries.map((entry) => entry.tid);
    assert.deepEqual(tids, [...tids].sort((left, right) => left.localeCompare(right)),
        'the list is ordered by tid');
    assert.equal(new Set(tids).size, tids.length, 'one entry per registered tid');
    /* a registration keeps its aliases beside its tid, and resolve() agrees with them */
    const mqtt = entries.find((entry) => entry.tid === '/m/iot/mqtt/mqtt_server');
    assert.ok(mqtt, 'a panel is listed under the tid it was registered with');
    assert.deepEqual(mqtt.aliases, ['mqtt_server'], 'its alias sits beside it');
    assert.equal(resolve('mqtt_server'), resolve(mqtt.tid), 'an alias resolves to its panel');
    /* two types may share one factory; they are still two registered tids */
    assert.ok(entries.some((entry) => entry.tid === '/m/space/memspace'), 'the memory space');
    assert.ok(entries.some((entry) => entry.tid === '/m/space/space'), 'the plain space');
    assert.ok(entries.some((entry) => entry.tid === 'type' && entry.aliases.length === 0),
        'a panel registered by a bare name is its own tid');
    /* the card tabs it implements (its [panel] first) and the factory that draws it */
    const network = entries.find((entry) => entry.tid === '/m/mach/component/network');
    assert.deepEqual(network.views, ['panel', 'topology'], 'a panel implements its own tab first');
    assert.equal(network.name, 'networkPanel', 'the factory that draws it is named');
    assert.equal(typeof network.factory, 'function', 'the entry carries the factory itself');
    assert.ok(network.factory.toString().includes('function networkPanel'),
        'the factory source is readable, so a row can show the code');
    assert.equal(typeof network.factory.views.topology, 'function',
        'a declared view keeps its own factory, so its pill can show that code');
    assert.deepEqual(entries.find((entry) => entry.tid === '/m/space/memspace').views, ['panel', 'tree'],
        'the memory space adds a tree tab beside its panel');
    assert.deepEqual(entries.find((entry) => entry.tid === '/m/rec').views, ['panel'],
        'a panel with no tab of its own implements just its panel view');
    assert.ok(entries.filter((entry) => entry.views.length > 1).length >= 4,
        'the spaces and the network grow tabs: ' + entries.filter((entry) => entry.views.length > 1).length);
});

test('panels — mqtt_server answers to its tid and its alias', () => {
    assert.ok(resolve('/m/iot/mqtt/mqtt_server'));
    assert.equal(resolve('mqtt_server'), resolve('/m/iot/mqtt/mqtt_server'));
});

test('panels — a space names its tree as a card view, not as a card of its own', () => {
    assert.ok(resolve('/m/space/memspace'));
    assert.equal(resolve('memspace'), resolve('/m/space/memspace'));
    assert.equal(resolve('space'), resolve('/m/space/space'), 'a space type with no panel of its own');
    assert.equal(typeof resolve('memspace').views.tree, 'function', 'the space card grows a tree tab');
    assert.equal(resolve('/m/sys/ui/space_tree'), null, 'the tree is a view of the space card');
});

test('panels — every space card declares the tree view, whatever its own panel', () => {
    assert.equal(typeof resolve('/m/db/tble/space/tblespace').views.tree, 'function', 'the table space');
    assert.equal(typeof resolve('/m/sys/space/fsspace').views.tree, 'function', 'the file space');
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
        /* what a panel that toggles its heads and drop-downs asks of an element */
        this.dataset = {};
        this.hidden = false;
        const classes = new Set();
        this.classList = {
            add: (name) => classes.add(name),
            remove: (name) => classes.delete(name),
            contains: (name) => classes.has(name),
            toggle: (name, on) => {
                const wanted = on === undefined ? !classes.has(name) : Boolean(on);
                if (wanted) classes.add(name);
                else classes.delete(name);
                return wanted;
            }
        };
    }

    /* what a panel that counts a control's children (a note's parts) asks of an element */
    get childNodes() {
        return this.children;
    }

    /* the descendants with this tag name: all a panel asks of a selector */
    querySelectorAll(tag) {
        return elementsIn(this).slice(1).filter((el) => el.tag === tag);
    }

    appendChild(child) {
        child.parentNode = this;
        this.children.push(child);
        return child;
    }

    remove() {
        if (this.parentNode) {
            this.parentNode.children = this.parentNode.children.filter((child) => child !== this);
            this.parentNode = null;
        }
    }

    showModal() {
        this.attrs.open = "";
    }

    close() {
        delete this.attrs.open;
    }

    focus() { }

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
    const visit = (el) => {
        found.push(el);
        el.children.forEach(visit);
    };
    visit(root);
    return found;
}

const savedDocument = globalThis.document;

function withFakeDocument() {
    const body = new FakeElement("body");
    globalThis.document = {
        hidden: false,
        body,
        /* a page-level notice (the peer prefix toast) and a modal (the prefix ask) land here */
        getElementById: (id) => elementsIn(body).find((el) => el.id === id) || null,
        dispatchEvent: () => true,
        createElement: (tag) => new FakeElement(tag),
        /* the network's topology view draws in svg, and listens for the page's network events */
        createElementNS: (namespace, tag) => new FakeElement(tag),
        addEventListener: () => { },
        /* the wire panel writes a cell's text as a text node beside its arrow */
        createTextNode: (text) => {
            const el = new FakeElement("#text");
            el.textContent = String(text);
            return el;
        }
    };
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

test('http_server panel — an mcp route opens a client at the listener\'s own port, not the transport\'s default', async () => {
    withFakeDocument();
    try {
        const opened = [];
        const factory = resolve('/m/web/http/http_server');
        const panel = await factory({tid: '/m/web/http/http_server', vid: '/network/web/http'}, {
            mtron: () => Promise.resolve("http_server::[origin=><http://0.0.0.0:9777>,route=>[/mcp=>mcp_mtron]]"),
            evalJson: () => Promise.resolve('kiln-gauge.local'),
            open: (env) => opened.push(env)
        });
        const row = elementsIn(panel).find((el) => el.title === 'open an mcp client of /mcp to drive this server');
        assert.ok(row, 'the mcp route is a row that opens a client');
        row.click();
        assert.deepEqual(opened.map((env) => env.expr), ['mcp_client::[host=><http://localhost:9777/mcp>]'],
            'the client dials the loopback at the port the listener is bound to');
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

test('server panels — the listener\'s machine table is a tree whose spine is the machine stack, closed to start', async () => {
    withFakeDocument();
    try {
        const factory = resolve('/m/web/http/http_server');
        const panel = await factory({tid: '/m/web/http/http_server', vid: '/webserver/http'}, {
            mtron: () => Promise.resolve("http_server::[origin=><http://0.0.0.0:8777>,"
                + "route=>[/=>fs:boot/space/home,/mcp=>mcp_mtron],"
                + "machine=>[::net=>[/=>fs:boot/space/home],"
                + "::a::net=>[/a=>/usr/a],"
                + "::a::b::net=>[/b=>/usr/b]]]"),
            evalJson: () => Promise.resolve('kiln-gauge.local'),
            open: () => { }
        });
        const labelOf = (el) => el.children.find((c) => c.tag === 'summary')
            .children.find((b) => b.className === 'space-node-name').textContent;
        const nodes = () => elementsIn(panel).filter((el) => el.tag === 'details' && el.className === 'space-node');
        const openNode = async (el) => {
            el.open = true;
            el.listeners.toggle.forEach((fn) => fn({}));
            await pause(10);
        };
        const rowFor = (path) => elementsIn(panel).find((el) => el.className === 'mpanel-row'
            && el.children.some((c) => c.className === 'mpanel-k' && c.textContent === path));
        const root = nodes().find((el) => labelOf(el) === '::');
        assert.ok(root, 'the stack tree starts at ::');
        assert.equal(root.open, false, 'the tree is closed to start');
        assert.ok(!rowFor('/b'), 'a machine\'s routes are not painted until its stack opens');
        await openNode(root);
        const a = nodes().find((el) => labelOf(el) === '::a::');
        assert.ok(a, 'the ::a:: stack sits under ::');
        assert.equal(a.open, false, 'the child stack is closed too');
        assert.ok(rowFor('/'), 'the root\'s own route is a leaf once :: opens');
        await openNode(a);
        const ab = nodes().find((el) => labelOf(el) === '::a::b::');
        assert.ok(ab, 'the ::a::b:: stack nests under ::a::');
        assert.ok(!rowFor('/b'), 'the nested stack\'s routes wait for it to open');
        await openNode(ab);
        assert.ok(rowFor('/b'), 'the stack\'s own routes are its leaves');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('server panels — a card mounted on the listener protocol digs its server out of the nested table', async () => {
    withFakeDocument();
    try {
        const factory = resolve('/m/web/http/http_server');
        const panel = await factory({tid: '/m/web/http/http_server', vid: '~::net/listener/http'}, {
            mtron: (expr) => Promise.resolve(expr === '*<~::net/listener/http>'
                ? '[localhost=>[<8777>=>http_server::[origin=><http://0.0.0.0:8777>,'
                  + 'route=>[/=>fs:boot/space/home,/mcp=>mcp_mtron]]]]'
                : ''),
            evalJson: () => Promise.resolve('kiln-gauge.local'),
            open: () => { }
        });
        const parts = elementsIn(panel);
        assert.ok(parts.some((el) => /kiln-gauge\.local/.test(el.textContent)),
            'the mounted server\'s host is resolved and shown');
        assert.ok(parts.some((el) => el.className === 'mpanel-row'
            && el.children.some((c) => c.className === 'mpanel-k' && c.textContent === '/mcp')),
            'the mounted server\'s route table is drawn');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('mcp_server panel — a card on the handler address falls back to the name bound in the root frame', async () => {
    withFakeDocument();
    try {
        const panel = await resolve('/m/web/mcp/mcp_server')({tid: '/m/web/mcp/mcp_server', vid: '~::net/mcp_dsh_mirror'}, {
            json: () => Promise.resolve('noobj'),
            read: (vid) => vid === 'mcp_dsh_mirror'
                ? Promise.resolve({tool: {write_event: {desc: 'write an event'}}})
                : Promise.resolve(null)
        });
        await pause(20);
        const parts = elementsIn(panel);
        assert.ok(parts.some((el) => /1 tools . 0 resources . 0 prompts/.test(el.textContent)),
            'the catalog of the resolved mcp_server is shown');
        assert.ok(parts.some((el) => el.className === 'mpanel-row'
            && el.children.some((c) => c.className === 'mpanel-k' && c.textContent === 'write_event')),
            'the handler\'s tool is a row');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('mcp_client panel — a resource row opens its content in the obj modal', async () => {
    withFakeDocument();
    const opened = [];
    const seen = [];
    try {
        const clientText = "mcp_client::[tool=>[echo=>[desc=>'say hi']],"
            + "resource=>[<SKILL.md>=>[name=>'metatron skill',desc=>'how to work',uri=><SKILL.md>,"
            + "mimeType=>'text/markdown'],<other.md>=>[uri=><other.md>,desc=>'no name on this one']]]";
        const panel = await resolve('/m/web/mcp/mcp_client')({tid: '/m/web/mcp/mcp_client', vid: '/usr/ai/mcp/mtron'}, {
            mtron: (expr) => {
                seen.push(expr);
                if (expr === '*</usr/ai/mcp/mtron>') return Promise.resolve(clientText);
                return Promise.resolve("");
            },
            evalJson: (expr) => {
                seen.push(expr);
                if (expr === '/usr/ai/mcp/mtron/resources/read(uri=><SKILL.md>)')
                    return Promise.resolve({text: 'one\ntwo', mimeType: 'text/markdown'});
                return Promise.resolve(null);
            },
            open: (env) => opened.push(env)
        });
        const parts = elementsIn(panel);
        assert.ok(parts.some((el) => el.className === 'mcp-sec' && el.textContent === 'resources · 2'),
            'the panel counts the resources the client carries');
        assert.ok(parts.some((el) => el.className === 'mcp-tool-name' && el.textContent === 'metatron skill'),
            'a resource is a row named by the server');
        assert.ok(parts.some((el) => el.className === 'mcp-tool-name' && el.textContent === 'other.md'),
            'a resource with no name falls back to its key');
        const row = parts.find((el) => el.className === 'mcp-resource-row'
            && el.children.some((child) => child.textContent === 'metatron skill'));
        assert.ok(row, 'a resource is a clickable row');
        row.click();
        await pause(20);
        assert.ok(seen.includes('/usr/ai/mcp/mtron/resources/read(uri=><SKILL.md>)'),
            'the resource is read through the client\'s resources/read');
        assert.equal(opened.length, 1, 'the click opens one modal card');
        assert.equal(opened[0].tid, '/m/web/mime/markdown', 'a markdown resource opens its markdown card');
        assert.equal(opened[0].view, 'panel', 'the card opens on the rendered markdown panel');
        assert.equal(opened[0].shortTid, 'metatron skill', 'the card is named by the resource');
        assert.equal(parseMtron(opened[0].raw).js, 'one\ntwo', 'the raw reads back as the str it writes');
        assert.equal(opened[0].value.js, 'one\ntwo', 'the card carries the markdown value');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('markdown panel — front matter names it and the body comes from the machine converter', async () => {
    withFakeDocument();
    try {
        const markdown = "---\nname: Fascinations\ndescription: |\n  First line\n  second line\n---\n\n"
            + "# Heading\n\nBody text.";
        const calls = [];
        const panel = await resolve('/m/web/mime/markdown')({
            tid: '/m/web/mime/markdown', raw: quote(markdown), value: parseMtron(quote(markdown)),
            shortTid: 'fascinations'
        }, {
            evalJson: (expr) => {
                calls.push(expr);
                return Promise.resolve('<h1>Heading</h1><p>Body text.</p>');
            }
        });
        const parts = elementsIn(panel);
        assert.ok(parts.some((el) => el.className === 'md-title' && el.textContent === 'Fascinations'),
            'the front matter names the document');
        assert.ok(parts.some((el) => el.className === 'md-desc'
            && el.textContent === 'First line\nsecond line'),
            'the description is distinct from the body');
        assert.ok(calls.some((expr) => expr.startsWith("markdown::") && expr.endsWith(".as(html::T)")
            && !expr.includes(".as(markdown::T)") && expr.includes("# Heading\n\nBody text.")),
            'the body is a typed markdown literal with its real newlines, converted to html');
        assert.ok(!calls.some((expr) => expr.includes('First line')), 'the front matter is not in the body');
        assert.ok(parts.some((el) => el.className === 'md-body'
            && /<h1>Heading<\/h1>/.test(el.innerHTML || '')),
            'the converted body is mounted');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('markdown panel — a document without front matter takes its title from the card label', async () => {
    withFakeDocument();
    try {
        const panel = await resolve('/m/web/mime/markdown')({
            tid: '/m/web/mime/markdown', raw: quote('Just body.'), shortTid: 'loose.md'
        }, {
            evalJson: () => Promise.resolve('<p>Just body.</p>')
        });
        const parts = elementsIn(panel);
        assert.ok(parts.some((el) => el.className === 'md-title' && el.textContent === 'loose.md'),
            'a document without a name falls back to its card label');
        assert.ok(parts.some((el) => el.className === 'md-body'
            && /<p>Just body\.<\/p>/.test(el.innerHTML || '')),
            'the body is still rendered');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('panels — an mcp resource title keeps its width beside its description', () => {
    const css = readFileSync('docs/website/css/portal.css', 'utf8');
    const rule = (selector) => {
        const at = css.indexOf(selector);
        assert.ok(at >= 0, selector + ' is styled');
        return css.slice(at, css.indexOf('}', at));
    };
    const name = rule('.mcp-tool-name {');
    assert.match(name, /flex:\s*none/, 'the name does not shrink');
    assert.match(name, /white-space:\s*nowrap/, 'the name stays on one line');
    const desc = rule('.mcp-tool-desc {');
    assert.match(desc, /flex:\s*1\s+1\s+auto/, 'the description takes the remaining width');
    assert.match(desc, /min-width:\s*0/, 'the description can shrink below its text');
});

test('rec panel — the same tree, its call leaves read at the address', async () => {
    withFakeDocument();
    try {
        const text = "[name=>'kiln-gauge',reading=>!temp,nested=>[a=>1,b=>[c=>!deeper]]]";
        const calls = [];
        const factory = resolve('/m/no/such/rec_type', 'rec');
        const panel = await factory({tid: '/m/no/such/rec_type', vid: '/usr/dr/thing'}, {
            mtron: (expr) => {
                calls.push(expr);
                if (expr === '*</usr/dr/thing>') return Promise.resolve(text);
                if (expr === '*</usr/dr/thing/reading>') return Promise.resolve('21');
                if (expr === '*</usr/dr/thing/nested/b/c>') return Promise.resolve('7');
                return Promise.resolve("");
            },
            evalJson: () => Promise.resolve(""),
            open: () => { /* not followed in this test */ }
        });
        let parts = elementsIn(panel);
        assert.equal(calls[0], '*</usr/dr/thing>', 'the rec is read over x-mtron at the card address');
        assert.ok(parts.some((el) => el.textContent === 'rec'), 'the head names the panel');
        assert.ok(parts.some((el) => el.textContent === '3 entries'), 'the size is a count line');
        assert.ok(parts.some((el) => el.textContent === 'kiln-gauge'), 'a leaf sits beside its key');
        assert.ok(parts.some((el) => el.textContent === 'nested'), 'a nested rec is a row');
        assert.ok(parts.some((el) => el.className === 'mpanel-tree-body'), 'the nested rec opens a block');
        await new Promise((done) => setTimeout(done, 20));
        parts = elementsIn(panel);
        assert.ok(parts.some((el) => el.textContent === '21'), 'a call leaf shows its value');
        assert.ok(parts.some((el) => el.attrs['aria-label'] === 'refresh reading'), 'with a refresh mark');
        assert.ok(parts.some((el) => el.textContent === '7'), 'a leaf two recs deep resolves too');
        assert.ok(!parts.some((el) => /temp/.test(el.textContent)), 'the lambda is hidden');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('rec panel — a rec with no address draws its entries, its calls as spelled', async () => {
    withFakeDocument();
    try {
        const calls = [];
        const factory = resolve('rec');
        const panel = await factory({tid: 'thing', raw: "[a=>1,b=>!later,c=>[d=>2]]"}, {
            mtron: (expr) => {
                calls.push(expr);
                return Promise.reject(new Error('a rec with no address is not read'));
            },
            evalJson: () => Promise.resolve(""),
            open: () => { /* not followed in this test */ }
        });
        const parts = elementsIn(panel);
        assert.equal(calls.length, 0, 'nothing is read for a rec with no address');
        assert.ok(parts.some((el) => el.textContent === 'a'), 'its entries are rows');
        assert.ok(parts.some((el) => el.textContent === '3 entries'), 'the size is a count line');
        assert.ok(parts.some((el) => /later/.test(el.textContent)), 'a call leaf keeps its spelling');
        assert.equal(parts.filter((el) => el.className === 'mpanel-leaf-refresh').length, 0,
            'no refresh mark promises a value that cannot be read');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('space panel — the rec view, and a declared tree view the card turns into a tab', async () => {
    withFakeDocument();
    try {
        const panel = await resolve('memspace')({
            tid: 'memspace',
            shortTid: 'memspace',
            vid: null,
            raw: 'memspace::[pattern=>/usr/marko/#,q=>[,]]'
        }, {
            mtron: () => Promise.reject(new Error('a rec with no address is not read'))
        });
        const parts = elementsIn(panel);
        assert.ok(parts.some((el) => el.textContent === 'memspace'), 'the space type names the head');
        assert.ok(parts.some((el) => el.textContent === 'pattern'), 'its configuration is the rec tree');
        assert.equal(parts.filter((el) => el.className === 'mpanel-tree').length, 0,
            'no [tree] button: the card owns the tab');
        assert.equal(typeof resolve('memspace').views.tree, 'function', 'the view the tab mounts');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('space panel — a space read answers two members; the space obj is the one shown', async () => {
    withFakeDocument();
    try {
        const opened = [];
        const panel = await resolve('memspace')(
            {tid: 'memspace', shortTid: 'memspace', vid: '::mem/space/usr/marko'}, {
                mtron: (expr) => Promise.resolve(expr === '*<::mem/space/usr/marko>'
                    ? '{memspace::[pattern=>/usr/marko/#]@::mem/space/usr/marko,[pattern=>/usr/marko/#]}'
                    : 'noobj'),
                open: (env) => opened.push(env)
            });
        const parts = elementsIn(panel);
        assert.ok(parts.some((el) => el.textContent === '::mem/space/usr/marko'), 'the space address is the head');
        assert.ok(parts.some((el) => el.textContent === 'pattern'), 'the space obj is the member shown');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('space tree panel — the pattern, the uri tree, expanding a node, opening a card', async () => {
    withFakeDocument();
    try {
        const opened = [];
        const reads = [];
        const replies = {
            '*<::mem/space/usr/marko/pattern>': '{2}/usr/marko/#',
            '</usr/marko> >>': '{/usr/marko/console,/usr/marko/metatron}',
            '</usr/marko/console> >>': '{/usr/marko/console/header,/usr/marko/console/user}'
        };
        const api = {
            mtron: (expr) => {
                reads.push(expr);
                return Promise.resolve(replies[expr] === undefined ? 'noobj' : replies[expr]);
            },
            open: (env) => opened.push(env)
        };
        const panel = await resolve('memspace').views.tree(
            {vid: '::mem/space/usr/marko'}, api);
        await pause(20);
        let parts = elementsIn(panel);
        assert.ok(parts.some((el) => el.textContent === '{2}/usr/marko/#'),
            'the pattern as the machine spells it at the space');
        assert.ok(parts.some((el) => el.textContent === '/usr/marko'), 'the literal head is the root');
        assert.ok(parts.some((el) => el.textContent === 'console'), 'the first level is open');
        assert.ok(parts.some((el) => el.textContent === 'metatron'), 'each child is a node');

        /* a node with children: its toggle reads them, once */
        const nodeOf = (text) => elementsIn(panel).find((el) => el.className === 'space-node'
            && el.children.some((child) => child.className === 'space-node-head'
                && child.children.some((entry) => entry.textContent === text)));
        const consoleNode = nodeOf('console');
        assert.ok(consoleNode, 'the console node');
        consoleNode.open = true;
        consoleNode.listeners.toggle.forEach((fn) => fn());
        await pause(20);
        parts = elementsIn(panel);
        assert.ok(parts.some((el) => el.textContent === 'header'), 'expanding reads its children');
        assert.ok(parts.some((el) => el.textContent === 'user'), 'and every one of them');
        assert.equal(reads.filter((expr) => expr === '</usr/marko/console> >>').length, 1, 'one read per node');

        /* a node's name opens that uri's card: the common uri behavior */
        const consoleName = parts.find((el) => el.className === 'space-node-name' && el.textContent === 'console');
        consoleName.listeners.click.forEach((fn) => fn({preventDefault() {}, stopPropagation() {}}));
        assert.equal(opened.length, 1, 'the uri opens a card');
        assert.equal(opened[0].vid, '/usr/marko/console');
        assert.equal(opened[0].raw, '/usr/marko/console');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('space tree panel — a card with no address draws the pattern it carries', async () => {
    withFakeDocument();
    try {
        const panel = await resolve('memspace').views.tree(
            {vid: null, raw: '{2}/usr/marko/#'},
            {mtron: () => Promise.resolve('noobj')});
        await pause(20);
        const parts = elementsIn(panel);
        assert.ok(parts.some((el) => el.textContent === '{2}/usr/marko/#'), 'the carried pattern');
        assert.ok(parts.some((el) => el.textContent === '/usr/marko'), 'the root');
        /* a childless root is a LEAF, not an empty node: no line, no expander, no marker */
        const root = parts.find((el) => el.className === 'space-node');
        assert.equal(root.dataset.leaf, 'true', 'the root is marked as a leaf');
        assert.equal(root.open, false, 'a leaf cannot be opened');
        assert.ok(!parts.some((el) => el.textContent === 'no children'),
            'a leaf says nothing — no "no children" line');
        const expand = parts.find((el) => el.className === 'space-node-expand');
        assert.ok(expand.hidden, 'a leaf carries no [+]');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('space tree panel — a read that fails says so on the node', async () => {
    withFakeDocument();
    try {
        const panel = await resolve('memspace').views.tree(
            {vid: null, raw: '/usr/marko/#'},
            {mtron: () => Promise.resolve('fail::[no members at this address]')});
        await pause(20);
        assert.ok(elementsIn(panel).some((el) => /no members at this address/.test(el.textContent)),
            'the node carries the machine\'s fail, not a quiet "no children"');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('space tree panel — [+] expands a node and everything under it', async () => {
    withFakeDocument();
    try {
        const replies = {
            '</usr/marko> >>': '{/usr/marko/console,/usr/marko/metatron}',
            '</usr/marko/console> >>': '{/usr/marko/console/header,/usr/marko/console/user}',
            '</usr/marko/metatron> >>': '{/usr/marko/metatron/root}'
        };
        const panel = await resolve('memspace').views.tree(
            {vid: null, raw: '{2}/usr/marko/#'},
            {mtron: (expr) => Promise.resolve(replies[expr] === undefined ? 'noobj' : replies[expr])});
        await pause(20);
        const nodes = elementsIn(panel).filter((el) => el.className === 'space-node');
        assert.equal(nodes.length, 3, 'the root and its first level, as before');
        assert.ok(nodes.slice(1).every((node) => !node.open), 'the children start collapsed');

        const rootExpand = elementsIn(panel).find((el) => el.className === 'space-node-expand');
        assert.ok(rootExpand, 'the root has a [+]');
        rootExpand.listeners.click.forEach((fn) => fn({preventDefault() {}, stopPropagation() {}}));
        await pause(60);

        const all = elementsIn(panel).filter((el) => el.className === 'space-node');
        assert.equal(all.length, 6, 'the whole subtree is mounted: ' + all.length);
        const leaves = all.filter((node) => node.dataset.leaf === 'true');
        assert.equal(leaves.length, 3, 'the childless nodes are leaves: ' + leaves.length);
        assert.ok(leaves.every((node) => !node.open), 'a leaf is not expandable');
        assert.ok(leaves.every((node) => {
            const head = node.children.find((child) => child.className === 'space-node-head');
            return head.children.some((entry) => entry.className === 'space-node-expand' && entry.hidden);
        }), 'a leaf carries no [+]');
        assert.ok(all.filter((node) => node.dataset.leaf !== 'true').every((node) => node.open),
            'the nodes with children are open');
        assert.ok(!elementsIn(panel).some((el) => el.textContent === 'no children'),
            'no leaf line was written');
        const labels = elementsIn(panel).filter((el) => el.className === 'space-node-name').map((el) => el.textContent);
        assert.ok(labels.includes('header') && labels.includes('user'), 'the deepest nodes: ' + labels);
    } finally {
        globalThis.document = savedDocument;
    }
});

test('space tree panel — [+] resolves a leaf it reaches and writes the obj beside its name', async () => {
    withFakeDocument();
    try {
        const reads = [];
        const replies = {
            '</usr/marko> >>': '{/usr/marko/name,/usr/marko/home,/usr/marko/console}',
            '</usr/marko/console> >>': '{/usr/marko/console/age}',
            '*</usr/marko/name>': "'marko'",
            '*</usr/marko/home>': 'marko',
            '*</usr/marko/console/age>': '/m/int::29'
        };
        const panel = await resolve('memspace').views.tree(
            {vid: null, raw: '{2}/usr/marko/#'},
            {mtron: (expr) => {
                reads.push(expr);
                return Promise.resolve(replies[expr] === undefined ? 'noobj' : replies[expr]);
            }});
        await pause(20);
        assert.ok(!reads.some((expr) => expr.startsWith('*')), 'nothing is resolved before a [+]: ' + reads);
        const rootExpand = elementsIn(panel).find((el) => el.className === 'space-node-expand');
        rootExpand.listeners.click.forEach((fn) => fn({preventDefault() {}, stopPropagation() {}}));
        await pause(60);
        const valueOf = (label) => {
            const head = elementsIn(panel).find((el) => el.className === 'space-node-head'
                && el.children.some((child) => child.className === 'space-node-name' && child.textContent === label));
            const shown = head.children.find((child) => child.className === 'space-node-value');
            return shown.hidden ? null : shown.textContent;
        };
        assert.equal(valueOf('name'), "'marko'", 'a str is written quoted');
        assert.equal(valueOf('home'), 'marko', 'a uri is written bare');
        assert.equal(valueOf('age'), '29', 'an int as the machine writes it, deeper down');
        assert.equal(valueOf('console'), null, 'a node with children is not resolved');
        assert.deepEqual(reads.filter((expr) => expr.startsWith('*')).sort(),
            ['*</usr/marko/console/age>', '*</usr/marko/home>', '*</usr/marko/name>'], 'only the leaves are read');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('space tree panel — [+] on leaves: noobj stays blank, a failed read says so, a known leaf is read again', async () => {
    withFakeDocument();
    try {
        const reads = [];
        const panel = await resolve('memspace').views.tree(
            {vid: null, raw: '{2}/usr/marko/#'},
            {mtron: (expr) => {
                reads.push(expr);
                if (expr === '</usr/marko> >>') return Promise.resolve('{/usr/marko/name,/usr/marko/empty,/usr/marko/broken}');
                if (expr === '*</usr/marko/name>') return Promise.resolve("'marko'");
                if (expr === '*</usr/marko/broken>') return Promise.reject(new Error('the socket closed'));
                return Promise.resolve('noobj');
            }});
        await pause(20);
        const plus = () => elementsIn(panel).find((el) => el.className === 'space-node-expand')
            .listeners.click.forEach((fn) => fn({preventDefault() {}, stopPropagation() {}}));
        const valueOf = (label) => {
            const head = elementsIn(panel).find((el) => el.className === 'space-node-head'
                && el.children.some((child) => child.className === 'space-node-name' && child.textContent === label));
            const shown = head.children.find((child) => child.className === 'space-node-value');
            return shown.hidden ? null : shown.textContent;
        };
        plus();
        await pause(60);
        assert.equal(valueOf('name'), "'marko'");
        assert.equal(valueOf('empty'), null, 'a leaf that holds noobj stays blank');
        assert.equal(valueOf('broken'), 'the socket closed', 'a read that fails says so beside the name');
        /* the leaves are known now: a second [+] walks past their loads and reads their values again */
        plus();
        await pause(60);
        assert.equal(reads.filter((expr) => expr === '*</usr/marko/name>').length, 2, 'a known leaf is resolved again');
        assert.equal(reads.filter((expr) => expr === '</usr/marko/name> >>').length, 1, 'its children are not read again');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('space tree panel — [+] spends one read of its budget on each leaf it resolves', async () => {
    withFakeDocument();
    try {
        const leaves = Array.from({length: 400}, (_, index) => '/w/k' + index);
        let resolved = 0;
        const panel = await resolve('memspace').views.tree(
            {vid: null, raw: '/w/#'},
            {mtron: (expr) => {
                if (expr.startsWith('*')) {
                    resolved += 1;
                    return Promise.resolve('1');
                }
                return Promise.resolve(expr === '</w> >>' ? '{' + leaves.join(',') + '}' : 'noobj');
            }});
        await pause(20);
        elementsIn(panel).find((el) => el.className === 'space-node-expand')
            .listeners.click.forEach((fn) => fn({preventDefault() {}, stopPropagation() {}}));
        await pause(200);
        /* the budget is 300 reads: each leaf costs its `>>` and its value, so about 150 are resolved */
        assert.ok(resolved >= 140 && resolved <= 150, 'two reads a leaf: ' + resolved + ' resolved');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('space tree panel — [+] is bounded when a space never ends', async () => {
    withFakeDocument();
    try {
        const panel = await resolve('memspace').views.tree(
            {vid: null, raw: '/x/#'},
            {mtron: (expr) => {
                const end = expr.lastIndexOf('> >>');
                const at = end > 1 ? expr.slice(1, end) : '/x';
                return Promise.resolve('{' + at + '/x}');
            }});
        await pause(20);
        const rootExpand = elementsIn(panel).find((el) => el.className === 'space-node-expand');
        rootExpand.listeners.click.forEach((fn) => fn({preventDefault() {}, stopPropagation() {}}));
        await pause(150);
        const all = elementsIn(panel).filter((el) => el.className === 'space-node');
        assert.ok(all.length >= 200, 'it did expand a long way: ' + all.length);
        assert.ok(all.length <= 301, 'and stopped at the budget: ' + all.length);
        assert.ok(all.some((node) => !node.open), 'the node past the budget stays collapsed');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('space tree panel — a root catch-all keeps the one root segment', async () => {
    withFakeDocument();
    try {
        const reads = [];
        const panel = await resolve('memspace').views.tree(
            {vid: null, raw: '#'},
            {mtron: (expr) => { reads.push(expr); return Promise.resolve('noobj'); }});
        await pause(20);
        const parts = elementsIn(panel);
        assert.ok(parts.some((el) => el.textContent === '#'), 'the pattern');
        assert.ok(parts.some((el) => el.textContent === '/'), 'the empty path is rooted, not left empty');
        assert.ok(reads.includes('</> >>'), 'the root is the one segment: ' + reads);
    } finally {
        globalThis.document = savedDocument;
    }
});

test('memory panel — a space row opens the space obj card the click asks for', async () => {
    withFakeDocument();
    try {
        const opened = [];
        const reads = [];
        const api = {
            evalJson: (expr) => Promise.resolve(expr.includes('>>space.>>.vid()')
                ? ['::mem/space/grph/g', '::mem/space/usr/marko']
                : null),
            mtron: (expr) => {
                reads.push(expr);
                if (expr === '*<::mem/space/grph/g>.tid()') return Promise.resolve('{/m/db/grph/space/grphspace,/m/rec}');
                if (expr === '*<::mem/space/usr/marko>.tid()') return Promise.resolve('{/m/space/memspace,/m/rec}');
                if (expr.includes('.==[')) return Promise.resolve('[q=>[/m/qproc/incrq],route=>[,]]');
                return Promise.resolve('noobj');
            },
            open: (env) => opened.push(env),
            currentFrame: () => null,
            signal: new AbortController().signal
        };
        const panel = await resolve('/m/mach/component/memory')({vid: '::mem'}, api);
        await new Promise((done) => setTimeout(done, 80));
        const vids = elementsIn(panel).filter((el) => (el.className || '').includes('memory-space-vid'));
        assert.equal(vids.length, 2, 'one clickable vid per space');
        assert.equal(vids[0].tag, 'button', 'the vid is the click target');
        assert.ok(!reads.some((expr) => expr.endsWith('.tid()')),
            'the kind is not read until the click asks: ' + reads);

        /* a space type with a panel of its own wears it */
        vids[1].listeners.click.forEach((fn) => fn({preventDefault() {}, stopPropagation() {}}));
        await new Promise((done) => setTimeout(done, 30));
        assert.equal(opened.length, 1, 'the space card is opened');
        assert.equal(opened[0].vid, '::mem/space/usr/marko');
        assert.equal(opened[0].tid, '/m/space/memspace', "the space's own tid, not a guessed one");
        assert.equal(opened[0].shortTid, 'memspace');
        assert.ok(reads.includes('*<::mem/space/usr/marko>.tid()'), 'read on the click: ' + reads);

        /* one whose type has no panel opens the space view (its own name on the card) */
        vids[0].listeners.click.forEach((fn) => fn({preventDefault() {}, stopPropagation() {}}));
        await new Promise((done) => setTimeout(done, 30));
        assert.equal(opened.length, 2);
        assert.equal(opened[1].tid, '/m/space/space', 'the space panel, as a pseudo tid');
        assert.equal(opened[1].shortTid, 'grphspace', 'the card still names the space kind it is');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('wire panel — a frame that arrived on a served socket is a recv row', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        const factory = resolve('/m/mach/component/network/trace');
        const panel = await factory({vid: '/net/analyzer/analysis/trace'}, {
            evalJson: () => Promise.resolve({
                paused: false,
                dropped: 0,
                peer: {
                    'ws://127.0.0.1:54321': {
                        exchanges: 1,
                        timeouts: 0,
                        row: [{outcome: 'recv', elapsed: 0, request: '', reply: '1.plus(1)'}]
                    }
                }
            }),
            signal: life.signal,
            open: () => { /* not followed in this test */ }
        });
        await new Promise((done) => setTimeout(done, 20));
        const parts = elementsIn(panel);
        assert.ok(parts.some((el) => el.className === 'wire-lane'), 'a lane for the served peer');
        assert.ok(parts.some((el) => el.textContent === 'ws://127.0.0.1:54321'), 'keyed by the peer');
        assert.ok(parts.some((el) => el.textContent === 'recv'), 'the row says how the frame arrived');
        assert.ok(parts.some((el) => el.textContent === '1.plus(1)'), 'the frame itself is shown');
        assert.ok(parts.some((el) => el.className === 'wire-arrow wire-recv'), 'marked as received');
        const row = parts.find((el) => /(?:^|\s)wire-row(?:\s|$)/.test(el.className || ''));
        assert.ok(row && /(?:^|\s)received(?:\s|$)/.test(row.className || ''),
            'a received frame is laid out as outcome + message, with no empty sender columns');
        const ms = parts.find((el) => el.className === 'wire-ms');
        assert.equal(ms && ms.textContent, '', 'a frame that arrived was not timed here');
    } finally {
        /* a panel polls until its card's life ends: a failed assertion must not leave it ticking */
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('analysis panel — a trace row shows its fields as they read: a str as itself, the elapsed in its unit', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        const reads = [];
        const factory = resolve('/m/isa/mach/analysis');
        const panel = await factory({vid: '::net/analyzer/analysis'}, {
            mtron: (expr) => {
                reads.push(expr);
                if (expr === '*<::net/analyzer/analysis>') return Promise.resolve("[wire=>[sent=>counter::3]]");
                return Promise.resolve("trace::[paused=>false,dropped=>0,peer=>[<ws://h:1>=>[exchanges=>1,timeouts=>0,"
                    + "row=>[[seq=>1,outcome=>'sent',elapsed=>millis::36.0,request=>'it\\'s \"*<a>\"',reply=>'C:\\temp']]]]]");
            },
            signal: life.signal
        });
        await pause(20);
        assert.deepEqual(reads, ['*<::net/analyzer/analysis>', '*<::net/analyzer/analysis/trace>']);
        const parts = elementsIn(panel);
        const row = parts.find((el) => /(?:^|\s)wire-row(?:\s|$)/.test(el.className || ''));
        assert.ok(row, 'the trace draws its row');
        const text = (cls) => elementsIn(row).filter((el) => el.className === cls)
            .map((el) => el.children.map((child) => child.textContent).join('') || el.textContent).join('');
        assert.equal(text('wire-outcome sent'), 'sent');
        assert.equal(text('wire-ms'), 'millis::36.0', 'the elapsed keeps its unit');
        /* a str holding both quote marks is written "it's \"*<a>\"", whose escapes a regex over the written row kept */
        assert.equal(text('wire-req'), '↑it\'s "*<a>"', 'a str is shown as itself');
        assert.equal(text('wire-reply'), '↓C:\\temp', 'a backslash is the character it is');
    } finally {
        life.abort();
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

test('network panel — a network card opened on another view catches its reads', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        const calls = [];
        const factory = resolve('/m/mach/component/network');
        await factory({tid: '/m/mach/component/network', vid: '~::net', view: 'topology'}, {
            data: (expr) => {
                calls.push(expr);
                return Promise.resolve('');
            },
            mtron: (expr) => {
                calls.push(expr);
                return Promise.resolve('');
            },
            currentFrame: () => '::',
            signal: life.signal
        });
        await pause(20);
        assert.ok(calls.length > 0, 'the panel reads its network');
        assert.ok(calls.every((expr) => /\.catch\(_\)$/.test(expr)),
            'every read catches its fail: ' + JSON.stringify(calls));
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('network topology view — a click opens the machine\'s network on its topology view, its location times ::net', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        /* draw a door's answer, click every machine but the root, and collect the networks opened */
        const clicked = async (vid, reply) => {
            const opened = [];
            const panel = resolve('network').views.topology({vid},
                {mtron: (expr) => Promise.resolve(reply(expr)), open: (card) => opened.push(card.vid + ' ' + card.view), signal: life.signal});
            await pause(20);
            elementsIn(panel).filter((el) => el.listeners.click).forEach((clickable) => clickable.click());
            await pause(20);
            return opened.sort();
        };
        /* this machine's door names locations: //35 is //35::net */
        assert.deepEqual(await clicked('::net', (expr) => /prefix/.test(expr)
            ? '[//32=>ws://localhost:1143/mtron,//35=>ws://localhost:1146/mtron,//36=>ws://localhost:1147/mtron]'
            : '[//32=>{//35,//36},//35=>{//32,//36},//36=>{//32,//35}]'),
            ['//35::net topology', '//36::net topology']);
        /* only a peer of the root opens: //coordinator is its peer and opens by the endpoint the
           answerer's prefix table gives it; the peers of //coordinator are not root peers */
        assert.deepEqual(await clicked('//1::net', (expr) => /prefix/.test(expr) ? '[//coordinator=><ws://localhost:1112>]'
            : '[::=>//coordinator,//coordinator=>{ws://localhost:1111,::,ws://localhost:1113}]'),
            ['ws://localhost:1112::net topology']);
        /* no prefix table: the root peer's name opens nothing, never a machine this one calls by the same name */
        assert.deepEqual(await clicked('//1::net', (expr) => /prefix/.test(expr) ? 'noobj'
            : '[::=>//coordinator,//coordinator=>{ws://localhost:1111,::}]'), []);
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('network topology view — an arrow wears the transport its machine is dialed over, and names its prefix row', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        /* the machines' names run opposite to the transports' order, so the key's order is its own */
        const prefixes = '[//coordinator=>ws://localhost:8555/mtron,//0=>mqtt://localhost:1883,'
            + '//1=>ws://localhost:1112/mcp,//2=>http://localhost:1113/mtron,//3=>ws://localhost:1114/mtron]';
        const reply = '[//coordinator=>{//0,//1,//2,//3,//4},//0=>//coordinator]';
        const panel = resolve('network').views.topology({vid: '~::net'},
            {mtron: (expr) => Promise.resolve(/prefix/.test(expr) ? prefixes : reply), open: () => { }, signal: life.signal});
        await pause(20);
        const parts = elementsIn(panel);
        const heads = parts.filter((el) => /^ntopo-head/.test(el.attrs.class || ''))
            .map((el) => el.attrs.class + ' | ' + el.children.find((child) => child.tag === 'title').textContent).sort();
        assert.deepEqual(heads, [
            'ntopo-head t-http | //2 => http://localhost:1113/mtron · http',
            'ntopo-head t-mcp | //1 => ws://localhost:1112/mcp · mcp',
            'ntopo-head t-mqtt | //0 => mqtt://localhost:1883 · mqtt',
            'ntopo-head t-ws | //3 => ws://localhost:1114/mtron · ws',
            /* //0 dials back: that arrow points into the coordinator */
            'ntopo-head t-ws | //coordinator => ws://localhost:8555/mtron · ws',
            /* a machine the table does not name keeps the plain color and says so */
            'ntopo-head | //4 · no prefix names it'
        ]);
        /* no key beneath the drawing: each arrowhead's title names its target row and transport */
        assert.equal(parts.filter((el) => el.className === 'ntopo-legend' || el.className === 'ntopo-key').length, 0,
            'the arrowhead key is gone');
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('network panel — the listeners are the sockets the machine serves, each a door to its server card', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        const text = '[http/localhost/8777=>http_server::[origin=><http://0.0.0.0:8777>,'
            + 'route=>[/mcp=>mcp_mtron,/=>fs:boot/space/home,/docs=>fs:docs/website/]],'
            + 'ws/localhost/8555=>ws_server::[origin=><ws://0.0.0.0:8555>,route=>[/mtron=>mtron_ws]]]';
        const calls = [];
        const opened = [];
        const factory = resolve('/m/mach/component/network');
        const panel = await factory({tid: '/m/mach/component/network', vid: '::net'}, {
            data: (expr) => {
                calls.push(expr);
                if (expr === '*<::net/listener>') return Promise.resolve(jsonOf(text));
                /* the sockets' states, mapped in ONE expression: 8777 live, 8555 released */
                if (expr === '*<::net/listener> >-.-<[dom()=>rng().status()].sum()')
                    return Promise.resolve(jsonOf('[http/localhost/8777=>true,ws/localhost/8555=>false]'));
                /* the roster: a machine table, and a discover STREAM of two utilities */
                if (expr === '*<::net/roster>')
                    return Promise.resolve(jsonOf('[discover=>{mdns_discovery::[status=>!λ?bool<=(){<j>}],'
                        + 'other_discovery::[status=>!λ?bool<=(){<j>}]},'
                        + 'machine=>[<chibi.local>=>[mtron=>[ws=><ws://192.168.1.37:8555/mtron>]]]]'));
                /* their states, asked for as a status() call over the stream */
                if (expr === '*<::net/roster/discover>.status()') return Promise.resolve(jsonOf('{true,false}'));
                return Promise.resolve('');
            },
            currentFrame: () => null,
            signal: life.signal,
            open: (card) => opened.push(card)
        });
        await pause(20);
        const parts = elementsIn(panel);
        assert.ok(calls.includes('*<::net/listener>'), 'the panel reads the listener table at the network');
        assert.ok(calls.includes('*<::net/listener> >-.-<[dom()=>rng().status()].sum()'),
            'every socket state comes in one read, not one read per socket');
        assert.ok(parts.some((el) => el.className === 'network-title' && el.textContent === 'listener'),
            'the section head names the listeners');
        assert.ok(parts.some((el) => el.className === 'network-sub' && el.textContent === 'bound'),
            'the sub says what a listener is');
        assert.ok(parts.some((el) => el.className === 'network-name' && el.textContent === 'http/localhost/8777'),
            'the socket key is the row label');
        assert.ok(parts.some((el) => el.className === 'network-name' && el.textContent === 'ws/localhost/8555'));
        /* the name wears its socket's state: green while status() is true, red while false */
        const keyOf = (name) => parts.find((el) => el.className === 'network-key'
            && el.children.some((child) => child.className === 'network-name' && child.textContent === name));
        assert.ok(keyOf('http/localhost/8777').children.some((child) => child.className === 'network-led up'),
            'a live socket shows a green LED beside its name');
        assert.ok(keyOf('ws/localhost/8555').children.some((child) => child.className === 'network-led bad'),
            'a released socket shows a red LED beside its name');
        const listenerLeds = parts.filter((el) => el.className === 'network-key')
            .flatMap((cell) => cell.children)
            .filter((child) => /^network-led /.test(child.className));
        assert.equal(listenerLeds.length, 2, 'one LED per listener, never a guessed third');
        assert.ok(parts.some((el) => el.textContent === 'http://0.0.0.0:8777'),
            'the row target is the origin the listener declares');
        assert.ok(parts.some((el) => el.textContent === '3 routes'), 'the route count adds every level row');
        assert.ok(parts.some((el) => el.textContent === '1 route'), 'one route says route, not routes');
        assert.ok(parts.some((el) => el.className === 'network-count' && el.textContent === '2'),
            'the section head carries the listener count');
        /* THE ROSTER'S DISCOVERY SOURCES: one row per utility in the discover stream, its
           name from the type it is, and the LED its status() answered */
        assert.ok(calls.includes('*<::net/roster/discover>.status()'),
            'each discovery source state is asked for as a status() call, not read as a field');
        const discoverRows = parts.filter((el) => el.className === 'mpanel-row'
            && el.children.some((child) => child.className === 'mpanel-k' && child.textContent === 'discover'));
        assert.equal(discoverRows.length, 2, 'one row per discovery source: ' + discoverRows.length);
        const cellOf = (rowEl) => rowEl.children.find((child) => child.className === 'mpanel-v');
        const ledOf = (rowEl) => cellOf(rowEl).children.find((child) => /^network-led /.test(child.className));
        const textOf = (rowEl) => cellOf(rowEl).children.map((child) => child.textContent).join('');
        assert.equal(textOf(discoverRows[0]), 'mdns_discovery', 'the discovery names itself by its type');
        assert.equal(textOf(discoverRows[1]), 'other_discovery', 'every member of the stream is a row');
        assert.equal(ledOf(discoverRows[0]).className, 'network-led up', 'a live source is green');
        assert.equal(ledOf(discoverRows[1]).className, 'network-led bad', 'a source that answers false is red');
        assert.ok(parts.some((el) => el.className === 'mpanel-k' && el.textContent === 'chibi.local'),
            'the machine table is still the roster\'s rows');
        /* the origin is the door into the server card that holds this socket's routes */
        const origins = parts.filter((el) => el.className === 'network-target' && el.classList.contains('openable'));
        assert.equal(origins.length, 2, 'each known server type opens its card');
        origins[0].click();
        assert.equal(opened.length, 1);
        assert.equal(opened[0].tid, '/m/web/http/http_server', 'an http socket opens its http_server card');
        assert.equal(opened[0].vid, '::net/listener/http/localhost/8777',
            'the card stands at the listener the row names');

        /* a card opened in a frame reads ~::net there, so its door opens the frame's listener */
        const framed = [];
        const framedPanel = await factory({tid: '/m/mach/component/network', vid: '~::net'}, {
            data: (expr) => Promise.resolve(expr === '*<~::net/listener>' ? jsonOf(text) : ''),
            currentFrame: () => '::a::',
            signal: life.signal,
            open: (card) => framed.push(card)
        });
        await pause(20);
        const framedOrigins = elementsIn(framedPanel).filter((el) => el.className === 'network-target' && el.classList.contains('openable'));
        framedOrigins[0].click();
        assert.equal(framed[0].vid, '~::net/listener/http/localhost/8777',
            'the door keeps the ~ (at my current machine), never an absolute frame');
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('network panel — clicking a peer reports the // prefix whose range is its uri', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        const calls = [];
        const viewed = [];
        const factory = resolve('/m/mach/component/network');
        const panel = await factory({tid: '/m/mach/component/network', vid: '::net'}, {
            data: (expr) => {
                calls.push(expr);
                if (expr === '*<::net/peer>') return Promise.resolve(jsonOf(
                    '[ws/ginger/8555/mtron=>peer::[origin=><ws://ginger:8555>,host=><ws://ginger:8555/mtron>,'
                    + 'client=>ws_client::[host=><ws://ginger:8555/mtron>]]]'));
                if (expr === '*<::net/prefix>') return Promise.resolve(jsonOf('[//0=>ws://ginger:8555/mtron]'));
                return Promise.resolve('');
            },
            currentFrame: () => null,
            signal: life.signal,
            view: (url) => viewed.push(url)
        });
        await pause(20);
        const row = elementsIn(panel).find((el) => el.classList.contains('peer-prefix'));
        assert.ok(row, 'the peer row answers the prefix question');
        row.click();
        await pause(20);
        const toast = elementsIn(document.body).find((el) => el.className === 'portal-toast');
        assert.ok(toast, 'the message appears at the bottom of the page');
        assert.equal(toast.textContent, '//0 => ws://ginger:8555/mtron', 'it states the row that has the prefix');
        assert.ok(calls.includes('*<::net/prefix>'), 'the prefix table is read for the lookup');
        assert.equal(viewed.length, 0, 'the row click no longer views the instance');
        assert.equal(elementsIn(document.body).filter((el) => el.className === 'portal-ask').length, 0,
            'a found prefix needs no popup');
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('network panel — a peer\'s chart reads the socket at its origin by the key the network holds it at', async () => {
    /* <origin>/#?analq collates the readings of the socket's addresses that asked (analysis::[=>] until one does), so
       the socket's own analysis is read at its listener key, the origin's path encoding */
    withFakeDocument();
    const life = new AbortController();
    try {
        const asked = [];
        const opened = [];
        const analysis = 'analysis::[read=>timer::[count=>1,total=>9,min=>9,max=>9]]';
        const factory = resolve('/m/mach/component/network');
        const panel = await factory({tid: '/m/mach/component/network', vid: '::net'}, {
            data: (expr) => {
                if (expr === '*<::net/peer>') return Promise.resolve(jsonOf(
                    '[ws/localhost/8555/mtron=>peer::[origin=><ws://localhost:8555>,host=><ws://localhost:8555/mtron>]]'));
                return Promise.resolve('');
            },
            eval: (expr) => {
                asked.push(expr);
                return Promise.resolve(expr.includes('~::net/listener/ws/localhost/8555?analq') ? analysis : '');
            },
            currentFrame: () => null,
            signal: life.signal,
            open: (card) => opened.push(card)
        });
        await pause(20);
        const chart = elementsIn(panel).find((el) => el.className === 'network-chart');
        assert.ok(chart, 'the peer row offers its analysis');
        chart.click();
        await pause(20);
        assert.equal(opened.length, 1, 'one card opens: ' + JSON.stringify(asked));
        assert.equal(opened[0].vid, '~::net/listener/ws/localhost/8555?analq', 'the socket\'s analysis, at its listener key');
        assert.equal(opened[0].raw, analysis, 'as the socket answers it');
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('network panel — a peer with no prefix asks for one and writes it in', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        let prefixTable = '[//0=>ws://other:8555/mtron]';
        const calls = [];
        const factory = resolve('/m/mach/component/network');
        const panel = await factory({tid: '/m/mach/component/network', vid: '::net'}, {
            data: (expr) => {
                calls.push(expr);
                if (expr === '*<::net/peer>') return Promise.resolve(jsonOf(
                    '[ws/ginger/8555/mtron=>peer::[origin=><ws://ginger:8555>,host=><ws://ginger:8555/mtron>,'
                    + 'client=>ws_client::[host=><ws://ginger:8555/mtron>]]]'));
                if (expr === '*<::net/prefix>') return Promise.resolve(jsonOf(prefixTable));
                return Promise.resolve('');
            },
            mtron: (expr) => {
                calls.push(expr);
                if (expr === '@~::net/prefix >>= +[//3 => <ws://ginger:8555/mtron>]') {
                    prefixTable = '[//0=>ws://other:8555/mtron,//3=>ws://ginger:8555/mtron]';
                    return Promise.resolve(prefixTable);
                }
                return Promise.resolve('');
            },
            currentFrame: () => null,
            signal: life.signal
        });
        await pause(20);
        elementsIn(panel).find((el) => el.classList.contains('peer-prefix')).click();
        await pause(20);
        const ask = elementsIn(document.body).find((el) => el.className === 'portal-ask');
        assert.ok(ask, 'the popup asks for a // prefix');
        const input = elementsIn(ask).find((el) => el.className === 'portal-ask-input');
        assert.equal(input.value, '//', 'the // is in the field from the start');
        input.value = '//3';
        elementsIn(ask).find((el) => el.tag === 'form')
            .listeners.submit.forEach((fn) => fn({ preventDefault() { }, stopPropagation() { } }));
        await pause(20);
        assert.ok(calls.includes('@~::net/prefix >>= +[//3 => <ws://ginger:8555/mtron>]'),
            'enter writes the console\'s own @~::net expression, whatever the machine');
        assert.ok(elementsIn(panel).some((el) => el.className === 'mpanel-row'
            && el.children.some((child) => child.className === 'mpanel-k' && child.textContent === '//3')),
            'the prefix section shows the new prefix after the write');
        assert.equal(elementsIn(document.body).filter((el) => el.className === 'portal-ask').length, 0,
            'the popup closes after the write');
        assert.ok(elementsIn(document.body).some((el) => el.className === 'portal-toast'
            && el.textContent === '//3 => ws://ginger:8555/mtron'), 'the new row is announced');
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('network panel — the prefix write is the console\'s @~::net expression whatever the frame', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        let prefixTable = '[//0=>ws://other:8555/mtron]';
        const calls = [];
        const writes = [];
        const factory = resolve('/m/mach/component/network');
        const panel = await factory({tid: '/m/mach/component/network', vid: '~::net'}, {
            mtron: (expr) => {
                calls.push(expr);
                return Promise.resolve('');
            },
            /* the data session answers JSON; the console's evaluator (bound to the console's
               frame) carries the write — both ride the page's machine */
            data: (expr) => {
                if (expr === '*<~::net/peer>') return Promise.resolve(jsonOf(
                    '[ws/ginger/8555/mtron=>peer::[origin=><ws://ginger:8555>,host=><ws://ginger:8555/mtron>,'
                    + 'client=>ws_client::[host=><ws://ginger:8555/mtron>]]]'));
                if (expr === '*<~::net/prefix>') return Promise.resolve(jsonOf(prefixTable));
                return Promise.resolve('');
            },
            eval: (expr) => {
                if (expr === '@~::net/prefix >>= +[//3 => <ws://ginger:8555/mtron>]') {
                    writes.push(expr);
                    prefixTable = '[//0=>ws://other:8555/mtron,//3=>ws://ginger:8555/mtron]';
                    return Promise.resolve(prefixTable);
                }
                return Promise.resolve('');
            },
            currentFrame: () => '::a::',
            signal: life.signal
        });
        await pause(20);
        elementsIn(panel).find((el) => el.classList.contains('peer-prefix')).click();
        await pause(20);
        const ask = elementsIn(document.body).find((el) => el.className === 'portal-ask');
        elementsIn(ask).find((el) => el.className === 'portal-ask-input').value = '//3';
        elementsIn(ask).find((el) => el.tag === 'form')
            .listeners.submit.forEach((fn) => fn({ preventDefault() { }, stopPropagation() { } }));
        await pause(20);
        assert.deepEqual(writes, ['@~::net/prefix >>= +[//3 => <ws://ginger:8555/mtron>]'],
            'the write is the console\'s frame-relative expression, sent through api.eval');
        assert.ok(!calls.some((expr) => /prefix >>=|\*<~::net/.test(expr)),
            'the reader socket is never asked: the bound console session carries every read and the write');
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('network panel — a dynamic card reads and dials at the session\'s bound machine, with no move', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        const calls = [];
        const factory = resolve('/m/mach/component/network');
        const roster = '[machine=>[<ginger.local>=>[mtron=>[ws=>{<ws://ginger:8555/mtron>}]]]]';
        const panel = await factory({tid: '/m/mach/component/network', vid: '~::net'}, {
            data: (expr) => {
                calls.push(expr);
                if (expr === '*<~::net/roster>') return Promise.resolve(jsonOf(roster));
                return Promise.resolve('');
            },
            mtron: (expr) => {
                calls.push(expr);
                return Promise.resolve('');
            },
            currentFrame: () => '::',
            signal: life.signal,
            open: () => { }
        });
        await pause(20);
        assert.ok(calls.includes('*<~::net/roster>'),
            'the dynamic card reads at the session\'s bound machine — a bare ~:: read, no move');
        const endpoint = elementsIn(panel).find((el) => el.className === 'network-uri' && el.classList.contains('connectable'));
        assert.ok(endpoint, 'a roster endpoint connects on a click');
        endpoint.click();
        await pause(20);
        assert.ok(calls.includes('map([host=><ws://ginger:8555/mtron>].as(ws_client::T))'),
            'a dial is the bare map — the session is bound to the machine it was moved to');
        assert.ok(!calls.some((expr) => /^move\(</.test(expr)),
            'no expression carries a move');
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('network panel — an endpoint under mcp dials mcp_client whatever its transport, an mtron one ws_client', async () => {
    /* a ws_client dialed at an MCP endpoint sent its mtron programs to an MCP server, which read each as JSON and
       refused it: every cut through that peer failed, a topology read with them. The client is the row's own protocol
       and transport, a group's later uri (its transport cell blank) included, and a protocol listed straight to its
       uris (ginger's mcp) is drawn and dials as one */
    withFakeDocument();
    const life = new AbortController();
    try {
        const calls = [];
        const roster = '[machine=>['
            + '<booger.local>=>[mtron=>[ws=>{<ws://booger:8555/mtron>}],'
            + 'mcp=>[ws=>{<ws://booger:8555/mcp>,<ws://192.168.1.61:8555/mcp>},http=>{<http://booger:8777/mcp>}]],'
            + '<ginger.local>=>[mtron=>[ws=>{<ws://ginger:8555/mtron>}],mcp=>{<ws://ginger:8555/mcp>,<http://ginger:8777/mcp>}]]]';
        const panel = await resolve('/m/mach/component/network')({tid: '/m/mach/component/network', vid: '~::net'}, {
            data: (expr) => {
                calls.push(expr);
                if (expr === '*<~::net/roster>') return Promise.resolve(jsonOf(roster));
                return Promise.resolve('');
            },
            mtron: (expr) => {
                calls.push(expr);
                return Promise.resolve('');
            },
            currentFrame: () => '::',
            signal: life.signal,
            open: () => { }
        });
        await pause(20);
        const endpoints = elementsIn(panel).filter((el) => el.className === 'network-uri' && el.classList.contains('connectable'));
        for (const endpoint of endpoints) {
            endpoint.click();
            await pause(20);
        }
        const dialed = Object.fromEntries(calls.map((expr) => /^map\(\[host=><(.+)>\]\.as\((\w+)::T\)\)$/.exec(expr))
            .filter(Boolean).map(([, uri, client]) => [uri, client]));
        assert.deepEqual(dialed, {
            'ws://booger:8555/mtron': 'ws_client',
            'ws://booger:8555/mcp': 'mcp_client',
            'ws://192.168.1.61:8555/mcp': 'mcp_client',
            'http://booger:8777/mcp': 'mcp_client',
            'ws://ginger:8555/mtron': 'ws_client',
            'ws://ginger:8555/mcp': 'mcp_client',
            'http://ginger:8777/mcp': 'mcp_client'
        });
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('network panel — a dial the machine refuses is reported, not swallowed', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        const calls = [];
        const factory = resolve('/m/mach/component/network');
        const roster = '[machine=>[<ginger.local>=>[mtron=>[ws=>{<ws://ginger:8555/mtron>}]]]]';
        const panel = await factory({tid: '/m/mach/component/network', vid: '~::net'}, {
            data: (expr) => {
                calls.push(expr);
                if (expr === '*<~::net/roster>') return Promise.resolve(jsonOf(roster));
                return Promise.resolve('');
            },
            eval: (expr) => {
                calls.push(expr);
                if (/^map\(\[host=>/.test(expr)) return Promise.resolve("fail::[no such host]");
                return Promise.resolve('');
            },
            currentFrame: () => '::',
            signal: life.signal,
            open: () => { }
        });
        await pause(20);
        const endpoint = elementsIn(panel).find((el) => el.className === 'network-uri' && el.classList.contains('connectable'));
        assert.ok(endpoint, 'a roster endpoint connects on a click');
        endpoint.click();
        await pause(20);
        const toast = elementsIn(document.body).find((el) => el.className === 'portal-toast');
        assert.ok(toast && /connect failed: fail::\[no such host\]/.test(toast.textContent),
            'a refused dial shows the machine\'s fail instead of vanishing');
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('network panel — a roster endpoint whose peer already exists reports the relation instead of dialing', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        const calls = [];
        const factory = resolve('/m/mach/component/network');
        const roster = '[machine=>[<ginger.local>=>[mtron=>[ws=>{<ws://ginger:8555/mtron>}]]]]';
        const peers = '[ws/ginger/8555/mtron=>peer::[origin=><ws://ginger:8555>,host=><ws://ginger:8555/mtron>,'
            + 'client=>ws_client::[host=><ws://ginger:8555/mtron>]]]';
        const panel = await factory({tid: '/m/mach/component/network', vid: '~::net'}, {
            data: (expr) => {
                calls.push(expr);
                if (expr === '*<~::net/roster>') return Promise.resolve(jsonOf(roster));
                if (expr === '*<~::net/peer>') return Promise.resolve(jsonOf(peers));
                if (expr === '*<~::net/peer/ws/ginger/8555/mtron/origin>') return Promise.resolve(jsonOf('ws://ginger:8555'));
                return Promise.resolve('');
            },
            currentFrame: () => '::',
            signal: life.signal,
            open: () => { }
        });
        await pause(20);
        const endpoint = elementsIn(panel).find((el) => el.className === 'network-uri' && el.classList.contains('connectable'));
        assert.ok(endpoint, 'a roster endpoint connects on a click');
        endpoint.click();
        await pause(20);
        const toast = elementsIn(document.body).find((el) => el.className === 'portal-toast');
        assert.equal(toast && toast.textContent, 'ws/ginger/8555/mtron => ws://ginger:8555',
            'the existing peer is reported as its row: key => origin');
        assert.ok(calls.includes('*<~::net/peer/ws/ginger/8555/mtron/origin>'),
            'the lookup reads only the peer\'s origin, not the whole peer table');
        assert.ok(!calls.some((expr) => /^map\(/.test(expr)), 'the peer is not dialed again');
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

/* a network panel over a machine whose roster has one discovery source and whose supervisor is `json` */
async function supervisorPanel(json, life) {
    return resolve('/m/mach/component/network')({tid: '/m/mach/component/network', vid: '::net'}, {
        data: (expr) => {
            if (expr === '*<::net/roster>')
                return Promise.resolve(jsonOf('[discover=>{mdns_discovery::[status=>!λ?bool<=(){<j>}]}]'));
            if (expr === '*<::net/roster/discover>.status()') return Promise.resolve(jsonOf('{true}'));
            if (expr === '*<::net/supervisor>') return Promise.resolve(json);
            return Promise.resolve('');
        },
        currentFrame: () => null,
        signal: life.signal,
        open: () => { }
    });
}

/* the supervisor's rows, from its head row on: [depth, key, text] each (the fake DOM's classList is not its className) */
function supervisorFields(panel) {
    const rows = elementsIn(panel).filter((el) => /(^|\s)mpanel-row(\s|$)/.test(el.className || ''));
    const keyOf = (rowEl) => rowEl.children.find((child) => child.className === 'mpanel-k').textContent;
    const cellOf = (rowEl) => rowEl.children.find((child) => child.className === 'mpanel-v');
    const textOf = (rowEl) => cellOf(rowEl).children.map((child) => child.textContent).join('') || cellOf(rowEl).textContent;
    const head = rows.findIndex((rowEl) => keyOf(rowEl) === 'supervisor');
    return {
        before: head > 0 ? keyOf(rows[head - 1]) : null,
        head: rows[head],
        led: cellOf(rows[head]).children[0].className,
        status: textOf(rows[head]),
        fields: rows.slice(head + 1).map((rowEl) =>
            [Number((/network-depth-(\d)/.exec(rowEl.className) || [0, 0])[1]), keyOf(rowEl), textOf(rowEl)])
    };
}

test('network panel — the supervisor follows discover, its LED its status, its fields rows of the roster by depth', async () => {
    for (const [status, led] of [['run', 'network-led up'], ['pause', 'network-led warn'], ['stop', 'network-led bad']]) {
        withFakeDocument();
        const life = new AbortController();
        try {
            /* the shape NetworkSupervisor writes: its last check a datetime, and a row per link it is retrying */
            const supervisor = 'network_supervisor::[retry=>5,status=>' + status
                + ',last=>[check=>datetime::<//2026.12:21/14/55/10/887?tz=-0700>],retrying=>[ws/localhost/8556/mtron=>'
                + '[status=>waiting,failures=>2,next_retry=>datetime::<//2026.12:21/21/55/40/000?tz=+0000>]]]';
            const panel = await supervisorPanel(jsonOf(supervisor), life);
            await pause(20);
            const shown = supervisorFields(panel);
            assert.equal(shown.before, 'discover', status + ': the supervisor follows discover');
            assert.equal(shown.led, led, status + ': the LED is its status');
            assert.equal(shown.status, status, status + ': the row says its status');
            assert.ok(shown.head.title.includes('status=>' + status), status + ': the obj, written out, is the title');
            /* a datetime reads as the machine's humanReadableDatetime writes it */
            assert.deepEqual(shown.fields, [
                [1, 'retry', '5'],
                [1, 'last', ''],
                [2, 'check', 'Monday, December 21, 2026 02:55:10 PM -07:00'],
                [1, 'retrying', ''],
                [2, 'ws/localhost/8556/mtron', 'status waiting · failures 2 · next_retry Monday, December 21, 2026 09:55:40 PM +00:00']
            ], status);
        } finally {
            life.abort();
            globalThis.document = savedDocument;
        }
    }
});

test('network panel — the supervisor as the machine sends it: full type paths, a bare int, a one-digit day, an empty last', async () => {
    /* the machine's application/x-mtron+json for its supervisor, captured from the live machine on 2026-12-21; the
       check's day is moved to 1, a day buildDatetimeUri writes as the bare port */
    const machine = (last) => '{"_bid":"/m/rec","_tid":{"uri":"/m/mach/network_supervisor"},"_value":['
        + '[{"_bid":"/m/uri","_tid":{"uri":"/m/uri"},"_value":"retry"},5],'
        + '[{"_bid":"/m/uri","_tid":{"uri":"/m/uri"},"_value":"status"},{"_bid":"/m/uri","_tid":{"uri":"/m/uri"},"_value":"run"}],'
        + '[{"_bid":"/m/uri","_tid":{"uri":"/m/uri"},"_value":"last"},' + last + ']]}';
    const check = '{"_bid":"/m/rec","_tid":{"uri":"/m/rec"},"_value":[[{"_bid":"/m/uri","_tid":{"uri":"/m/uri"},"_value":"check"},'
        + '{"_bid":"/m/uri","_tid":{"uri":"/m/math/datetime"},"_value":"//2026.12:1/09/05/03/000?tz=+0000"}]]}';
    const empty = '{"_bid":"/m/rec","_tid":{"uri":"/m/rec"},"_value":[]}';
    for (const [label, json, fields] of [
        ['a one-digit day', machine(check),
            [[1, 'retry', '5'], [1, 'last', ''], [2, 'check', 'Tuesday, December 1, 2026 09:05:03 AM +00:00']]],
        /* humanReadableDatetime reads a datetime with no tz as +0000 */
        ['no zone', machine(check.replace('?tz=+0000', '').replace('/09/05/03/', '/21/05/03/')),
            [[1, 'retry', '5'], [1, 'last', ''], [2, 'check', 'Tuesday, December 1, 2026 09:05:03 PM +00:00']]],
        ['an empty last, before the first check', machine(empty), [[1, 'retry', '5'], [1, 'last', '—']]]]) {
        withFakeDocument();
        const life = new AbortController();
        try {
            const panel = await supervisorPanel(json, life);
            await pause(20);
            const shown = supervisorFields(panel);
            assert.equal(shown.led, 'network-led up', label);
            assert.equal(shown.status, 'run', label);
            assert.deepEqual(shown.fields, fields, label);
        } finally {
            life.abort();
            globalThis.document = savedDocument;
        }
    }
});

test('network panel — a supervisor that will not read leaves its row off, and the roster stands', async () => {
    for (const [label, reply] of [['an empty reply', () => Promise.resolve('')],
        ['a fail', () => Promise.resolve(jsonOf("fail::['no supervisor']"))],
        ['a rejected read', () => Promise.reject(new Error('the socket closed'))]]) {
        withFakeDocument();
        const life = new AbortController();
        try {
            const panel = await resolve('/m/mach/component/network')({tid: '/m/mach/component/network', vid: '::net'}, {
                data: (expr) => {
                    if (expr === '*<::net/roster>')
                        return Promise.resolve(jsonOf('[discover=>{mdns_discovery::[status=>!λ?bool<=(){<j>}]},'
                            + 'machine=>[<chibi.local>=>[mtron=>[ws=><ws://192.168.1.37:8555/mtron>]]]]'));
                    if (expr === '*<::net/roster/discover>.status()') return Promise.resolve(jsonOf('{true}'));
                    if (expr === '*<::net/supervisor>') return reply();
                    return Promise.resolve('');
                },
                currentFrame: () => null,
                signal: life.signal,
                open: () => { }
            });
            await pause(20);
            const parts = elementsIn(panel);
            const keys = parts.filter((el) => el.className === 'mpanel-k').map((el) => el.textContent);
            assert.ok(keys.includes('chibi.local') && keys.includes('discover'), label + ': the roster is drawn');
            assert.ok(!keys.includes('supervisor'), label + ': no supervisor row');
            assert.ok(!parts.some((el) => /cannot read the network/.test(el.textContent || '')), label + ': the panel stands');
        } finally {
            life.abort();
            globalThis.document = savedDocument;
        }
    }
});

test('network panel — a loopback endpoint finds its peer under the key the machine stores it under', async () => {
    /* the peer's key is the uri's pathEncoding(), a loopback host written localhost: ws://127.0.0.1:8555/mtron is
       ws/localhost/8555/mtron, not ws/127/0/0/1/8555/mtron */
    for (const host of ['127.0.0.1', '[::1]']) {
        withFakeDocument();
        const life = new AbortController();
        try {
            const calls = [];
            const factory = resolve('/m/mach/component/network');
            const roster = '[machine=>[<ginger.local>=>[mtron=>[ws=>{<ws://' + host + ':8555/mtron>}]]]]';
            const peers = '[ws/localhost/8555/mtron=>peer::[origin=><ws://localhost:8555>,host=><ws://localhost:8555/mtron>]]';
            const panel = await factory({tid: '/m/mach/component/network', vid: '~::net'}, {
                data: (expr) => {
                    calls.push(expr);
                    if (expr === '*<~::net/roster>') return Promise.resolve(jsonOf(roster));
                    if (expr === '*<~::net/peer>') return Promise.resolve(jsonOf(peers));
                    if (expr === '*<~::net/peer/ws/localhost/8555/mtron/origin>') return Promise.resolve(jsonOf('ws://localhost:8555'));
                    return Promise.resolve('');
                },
                currentFrame: () => '::',
                signal: life.signal,
                open: () => { }
            });
            await pause(20);
            const endpoint = elementsIn(panel).find((el) => el.className === 'network-uri' && el.classList.contains('connectable'));
            assert.ok(endpoint, host + ': a roster endpoint connects on a click');
            endpoint.click();
            await pause(20);
            const toast = elementsIn(document.body).find((el) => el.className === 'portal-toast');
            assert.equal(toast && toast.textContent, 'ws/localhost/8555/mtron => ws://localhost:8555', host);
            assert.ok(!calls.some((expr) => /^map\(/.test(expr)), host + ': the peer is not dialed again');
        } finally {
            life.abort();
            globalThis.document = savedDocument;
        }
    }
});

test('network panel — clicking a roster endpoint glows it red for a moment', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        const factory = resolve('/m/mach/component/network');
        const roster = '[machine=>[<ginger.local>=>[mtron=>[ws=>{<ws://ginger:8555/mtron>}]]]]';
        const panel = await factory({tid: '/m/mach/component/network', vid: '~::net'}, {
            data: (expr) => Promise.resolve(expr === '*<~::net/roster>' ? jsonOf(roster) : ''),
            mtron: () => Promise.resolve(''),
            currentFrame: () => '::',
            signal: life.signal,
            open: () => { }
        });
        await pause(20);
        const endpoint = elementsIn(panel).find((el) => el.className === 'network-uri' && el.classList.contains('connectable'));
        assert.ok(endpoint, 'a roster endpoint connects on a click');
        endpoint.click();
        assert.ok(endpoint.classList.contains('clicked'), 'the click glows the endpoint');
        endpoint.listeners.animationend.forEach((fn) => fn({}));
        assert.ok(!endpoint.classList.contains('clicked'), 'the glow goes when its animation ends');
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('network panel — the topology view labels its home node with the host name', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        const factory = resolve('/m/mach/component/network');
        const topology = '[::=>{//0},//0=>{::}]';
        const calls = [];
        const panel = await factory.views.topology({tid: '/m/mach/component/network', vid: '~::net'}, {
            mtron: (expr) => {
                calls.push(expr);
                if (/topology\.catch\(_\)$/.test(expr)) return Promise.resolve(topology);
                if (/\/host\.catch\(_\)$/.test(expr)) return Promise.resolve('booger');
                if (/\/prefix\.catch\(_\)$/.test(expr)) return Promise.resolve('[//0=>ws://localhost:1111/mtron]');
                return Promise.resolve('');
            },
            currentFrame: () => '::',
            signal: life.signal,
            open: () => { }
        });
        await pause(20);
        assert.ok(calls.includes('/m/mach/inst/move(::).*~::net/host.catch(_)'), 'the host is read at ::net/host');
        const texts = elementsIn(panel).filter((el) => el.tag === 'text').map((el) => el.textContent);
        assert.ok(texts.includes('booger'), 'the home node wears the host name: ' + JSON.stringify(texts));
        assert.ok(texts.includes('//0'), 'a peer node keeps its name');
        assert.ok(!texts.includes('::'), 'the home node no longer says ::');
        assert.ok(texts.includes('localhost:1111'),
            'a peer node carries the hostname:port of its endpoint in a small line: ' + JSON.stringify(texts));
        assert.equal(texts.filter((text) => text === 'localhost:1111').length, 1,
            'only the peer node has the small line — never the home node');
        /* a host that will not read leaves the name the answer gave the machine */
        const second = await factory.views.topology({tid: '/m/mach/component/network', vid: '~::net'}, {
            mtron: (expr) => Promise.resolve(/topology\.catch\(_\)$/.test(expr) ? topology : ''),
            currentFrame: () => '::',
            signal: life.signal,
            open: () => { }
        });
        await pause(20);
        const fallback = elementsIn(second).filter((el) => el.tag === 'text').map((el) => el.textContent);
        assert.ok(fallback.includes('::'), 'no host read: the home node keeps ::');
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('network topology view — a machine that is not a peer of the root reports itself without probing', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        const opened = [];
        const calls = [];
        const failure = "fail::['inst apply failure: /m/inst/from is not reachable from ::: no peer is dialed at ws://ginger:8555::net (at /m/inst/map@0)']@<ws://booger:8555::proc/fail/293>";
        const factory = resolve('/m/mach/component/network');
        const panel = await factory.views.topology({tid: '/m/mach/component/network', vid: '~::net'}, {
            mtron: (expr) => {
                calls.push(expr);
                if (/ws:\/\/ginger:8555::net\/topology/.test(expr)) return Promise.resolve(failure);
                if (/\/topology\.catch\(_\)$/.test(expr)) return Promise.resolve('[::=>{//2},//2=>{ws://ginger:8555}]');
                if (/\/host\.catch\(_\)$/.test(expr)) return Promise.resolve('booger');
                return Promise.resolve('');
            },
            currentFrame: () => '::',
            signal: life.signal,
            open: (card) => opened.push(card)
        });
        await pause(30);
        const heard = elementsIn(panel).find((el) => /ntopo-node/.test(el.attrs.class || '')
            && /heard/.test(el.attrs.class || ''));
        assert.ok(heard, 'the heard machine is drawn dashed');
        heard.click();
        let message = null;
        for (let i = 0; i < 100 && !message; i += 1) {
            message = elementsIn(document.body).find((el) => el.className === 'portal-toast');
            if (!message) await pause(10);
        }
        assert.ok(message, 'the refusal is shown in the temporary message panel');
        assert.ok(message.textContent.includes('not a peer of booger'),
            'the message names the root the node is not a peer of: ' + message.textContent);
        assert.ok(message.textContent.includes('its own connections are not in this reply'),
            'the message keeps the dashed-node explanation: ' + message.textContent);
        assert.ok(!calls.some((expr) => /ws:\/\/ginger:8555::net\/topology/.test(expr)),
            'the click does not send a read to the machine: ' + JSON.stringify(calls));
        assert.equal(opened.length, 0, 'no network card opens for the machine that is not a peer');
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('network topology view — the roster lists machines, opens their endpoints, and picks one by dialing and naming its prefix', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        const waitFor = async (ready) => {
            for (let i = 0; i < 100; i += 1) {
                if (ready()) return true;
                await pause(10);
            }
            return false;
        };
        let prefixTable = '[//0=>ws://other:8555/mtron]';
        const calls = [];
        const writes = [];
        const topology = '[::=>{//0},//0=>{::}]';
        const roster = '[machine=>[<ginger.local>=>[mtron=>[ws=>{<ws://ginger:8555/mtron>}]]]]';
        const factory = resolve('/m/mach/component/network');
        const panel = await factory.views.topology({tid: '/m/mach/component/network', vid: '~::net'}, {
            mtron: (expr) => {
                calls.push(expr);
                if (/\/topology\.catch\(_\)$/.test(expr)) return Promise.resolve(topology);
                if (/\/roster\.catch\(_\)$/.test(expr)) return Promise.resolve(roster);
                if (/\/host\.catch\(_\)$/.test(expr)) return Promise.resolve('booger');
                if (/\/prefix\.catch\(_\)$/.test(expr)) return Promise.resolve(prefixTable);
                if (/\/peer\/.*\/origin\.catch\(_\)$/.test(expr)) return Promise.resolve('noobj');
                return Promise.resolve('');
            },
            eval: (expr) => {
                calls.push(expr);
                if (/^map\(\[host=>/.test(expr)) {
                    writes.push(expr);
                    return Promise.resolve('[ws/ginger/8555/mtron=>peer::[]]');
                }
                if (expr === '@~::net/prefix >>= +[//3 => <ws://ginger:8555/mtron>]') {
                    writes.push(expr);
                    prefixTable = '[//0=>ws://other:8555/mtron,//3=>ws://ginger:8555/mtron]';
                    return Promise.resolve(prefixTable);
                }
                return Promise.resolve('');
            },
            currentFrame: () => '::',
            signal: life.signal,
            open: () => { }
        });
        await pause(40);
        const before = elementsIn(panel);
        const keys = before.filter((el) => /ntopo-roster-pill(?:\s|$)/.test(el.className));
        assert.equal(keys.length, 1, 'the topology roster lists one known machine key as a pill');
        assert.ok(keys[0].textContent.includes('ginger.local'),
            'the roster shows the machine key, not its endpoints: ' + keys[0].textContent);
        assert.ok(!before.some((el) => el.className === 'network-uri'),
            'the endpoint values wait for a machine click');
        keys[0].click();
        await pause(20);
        const after = elementsIn(panel);
        const sheet = after.find((el) => el.className === 'ntopo-endpoint-sheet');
        assert.ok(sheet && sheet.classList.contains('open'), 'the endpoint picker slides up when a pill is clicked');
        const endpoint = after.find((el) => el.className === 'network-uri' && el.classList.contains('connectable'));
        assert.ok(endpoint, 'the opened machine lists its endpoint to connect to');
        assert.equal(endpoint.textContent, 'ws://ginger:8555/mtron');
        endpoint.click();
        assert.ok(await waitFor(() => elementsIn(document.body).some((el) => el.className === 'portal-ask')),
            'an endpoint with no prefix asks for one');
        const ask = elementsIn(document.body).find((el) => el.className === 'portal-ask');
        assert.ok(calls.some((expr) => /\/peer\/ws\/ginger\/8555\/mtron\/origin\.catch\(_\)$/.test(expr)),
            'the peer is checked at its own origin before dialing: ' + JSON.stringify(calls));
        assert.ok(writes.includes('map([host=><ws://ginger:8555/mtron>].as(ws_client::T))'),
            'the endpoint is dialed first: ' + JSON.stringify(writes));
        const input = elementsIn(ask).find((el) => el.className === 'portal-ask-input');
        input.value = '//3';
        elementsIn(ask).find((el) => el.tag === 'form')
            .listeners.submit.forEach((fn) => fn({ preventDefault() { }, stopPropagation() { } }));
        assert.ok(await waitFor(() => writes.includes('@~::net/prefix >>= +[//3 => <ws://ginger:8555/mtron>]')),
            'the chosen endpoint is written into the prefix table: ' + JSON.stringify(writes));
        await pause(20);
        const toast = elementsIn(document.body).find((el) => el.className === 'portal-toast');
        assert.equal(toast && toast.textContent, '//3 => ws://ginger:8555/mtron',
            'the new prefix row is announced');
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('network topology view — the roster is pickable even when the topology has no machines', async () => {
    withFakeDocument();
    const life = new AbortController();
    try {
        const factory = resolve('/m/mach/component/network');
        const roster = '[machine=>[<ginger.local>=>[mtron=>[ws=>{<ws://ginger:8555/mtron>}]]]]';
        const panel = await factory.views.topology({tid: '/m/mach/component/network', vid: '~::net'}, {
            mtron: (expr) => Promise.resolve(/\/roster\.catch\(_\)$/.test(expr) ? roster
                : /\/topology\.catch\(_\)$/.test(expr) ? '[]' : ''),
            currentFrame: () => '::',
            signal: life.signal,
            open: () => { }
        });
        await pause(30);
        const keys = elementsIn(panel).filter((el) => /ntopo-roster-pill(?:\s|$)/.test(el.className));
        assert.equal(keys.length, 1, 'a known machine is pickable even with no topology drawn');
        assert.ok(elementsIn(panel).some((el) => el.className === 'mpanel-empty'),
            'the empty drawing still says so');
    } finally {
        life.abort();
        globalThis.document = savedDocument;
    }
});

test('instset panel — five tables, sugar among them: a sugar row is its token and the instruction it stands for', async () => {
    withFakeDocument();
    try {
        const sent = [];
        const opened = [];
        const tables = {sugar: "[[' o ',mtrx:inst/hada]]", type: '', inst: '', rewrite: '', const: ''};
        const panel = await resolve('/m/instset')({tid: '/m/instset', vid: '/phaseshift/mtrx'}, {
            pretty: () => Promise.resolve("/m/instset::[pattern=>/phaseshift/mtrx/#,sugar=>[[' o ',mtrx:inst/hada]]]"),
            mtron: (expr) => {
                sent.push(expr);
                return Promise.resolve(tables[expr.split('/').pop()]);
            },
            open: (card) => opened.push(card)
        });
        const head = (name) => elementsIn(panel).find((el) => el.className === 'instset-table-head' && el.textContent === name);
        assert.deepEqual(elementsIn(panel).filter((el) => el.className === 'instset-table-head').map((el) => el.textContent),
            ['type', 'inst', 'rewrite', 'const', 'sugar']);
        head('sugar').click();
        await pause(10);
        /* the read is built, not spliced: mFluent's from_ written by the serializer */
        assert.equal(sent.at(-1), '*/phaseshift/mtrx/sugar');
        const rows = elementsIn(panel).filter((el) => el.className === 'instset-drop-row sugar');
        assert.equal(rows.length, 1);
        assert.equal(rows[0].children.find((el) => el.className === 'instset-sugar-token').textContent, 'o');
        const cell = rows[0].children.find((el) => el.className === 'instset-drop-cell');
        assert.equal(cell.textContent, 'mtrx:inst/hada');
        cell.click();
        assert.deepEqual([opened.at(-1).vid, opened.at(-1).isType], ['mtrx:inst/hada', false]);
        /* a table that answers nothing says so, as every table does */
        head('sugar').click();
        head('type').click();
        await pause(10);
        assert.ok(elementsIn(panel).some((el) => el.textContent === 'the instset names no type'));
    } finally {
        globalThis.document = savedDocument;
    }
});

test('instset panel — an aggregator\'s references open their own instset cards, named by the prefix that imports them', async () => {
    withFakeDocument();
    try {
        const opened = [];
        const sent = [];
        const card = async (rec) => resolve('/m/instset')({tid: '/m/instset', vid: '::instset'}, {
            pretty: () => Promise.resolve(rec),
            mtron: (expr) => {
                sent.push(expr);
                return Promise.resolve('');
            },
            open: (env) => opened.push(env)
        });
        const panel = await card('/m/instset::[reference=>{/m,/m/math,/phaseshift/clstr},pattern=>/#,'
            + 'prefix=>[math=>/m/math,clstr=>/phaseshift/clstr]]');
        const chips = elementsIn(panel).filter((el) => el.className === 'instset-ref');
        assert.deepEqual(chips.map((el) => el.textContent), ['/m', '/m/math', '/phaseshift/clstr']);
        assert.deepEqual(chips.map((el) => (el.children.find((child) => child.className === 'instset-ref-name') || {}).textContent),
            [undefined, 'math', 'clstr']);
        assert.ok(elementsIn(panel).some((el) => el.textContent === '3 references'));
        chips[2].click();
        assert.deepEqual(opened.at(-1), {tid: '/m/instset', vid: '/phaseshift/clstr', raw: '', shortTid: 'instset'});
        /* the machine's own tables are read at its card's address */
        elementsIn(panel).find((el) => el.className === 'instset-table-head' && el.textContent === 'inst').click();
        await pause(10);
        assert.equal(sent.at(-1), '*::instset/inst');
        /* a machine a transport leads is read bracketed: spliced bare, ws://h::instset reads the local ::instset */
        const remote = await resolve('/m/instset')({tid: '/m/instset', vid: 'ws://localhost:1112::instset'}, {
            pretty: () => Promise.resolve('/m/instset::[pattern=>/#]'),
            mtron: (expr) => {
                sent.push(expr);
                return Promise.resolve('');
            }
        });
        elementsIn(remote).find((el) => el.className === 'instset-table-head' && el.textContent === 'type').click();
        await pause(10);
        assert.equal(sent.at(-1), '*<ws://localhost:1112::instset/type>');
        /* one reference is the uri alone, and an instset that refers to none shows no list */
        const one = await card('/m/instset::[reference=>/m,pattern=>/#]');
        assert.deepEqual(elementsIn(one).filter((el) => el.className === 'instset-ref').map((el) => el.textContent), ['/m']);
        assert.ok(elementsIn(one).some((el) => el.textContent === '1 reference'));
        const none = await card('/m/instset::[pattern=>/phaseshift/clstr/#]');
        assert.equal(elementsIn(none).filter((el) => el.className === 'instset-ref').length, 0);
    } finally {
        globalThis.document = savedDocument;
    }
});

test('instset panel — an instruction opens at its signature\'s address: the (args) are no part of a uri', async () => {
    withFakeDocument();
    try {
        const sent = [];
        const opened = [];
        /* the inst tables as the machine answers them (2026-12-09): /m/web's, and /phaseshift/clstr's with a body */
        const tables = {
            '/m/web/inst': '[/m/web/inst/ping?/m/math/time<=(uri::T),/m/web/inst/format?/m/str<=/m/web/mime/markdown()]',
            '/phaseshift/clstr/inst': '[/phaseshift/clstr/inst/clique?/m/rec<=/m/rec(){/m/mach/inst/clique(true)}]',
            '/usr/marko/inst': '[/usr/marko/inst/total?<=int(int),/usr/marko/inst/pair?{2}<={3}(),/usr/marko/inst/each?{3}()]',
            /* the machine's own table spells named args bare in the parens and the from/auto instructions as their
               sugar (*<::instset/inst>, 2026-12-09) */
            '/m/inst': '[/m/inst/branch?B{*}<=A{?}({*}uri::T=>B{+}::T),' +
                '/m/inst/repeat?A{*}<=A&monad_out=+&monad_in=+({?}esc=>A{*}::T,code=>A{*}::T,{?}until=>bool::T,{?}emit=>bool::T),' +
                '!<#{?}>::T,*uri::T]',
            /* the rewrite table is a rec, name => rule: a row is the rule's name */
            '/m/rewrite': '[/m/inst/rewrite/law_bsp=>/m/inst/rewrite/law_bsp?/m/code<=/m/code(){/m/inst/id()}]'
        };
        const rows = async (vid, table = 'inst') => {
            const panel = await resolve('/m/instset')({tid: '/m/instset', vid}, {
                pretty: () => Promise.resolve('/m/instset::[pattern=>' + vid + '/#]'),
                mtron: (expr) => {
                    sent.push(expr);
                    return Promise.resolve(tables[expr.slice(1)] || '');
                },
                open: (card) => opened.push(card)
            });
            elementsIn(panel).find((el) => el.className === 'instset-table-head' && el.textContent === table).click();
            await pause(10);
            return elementsIn(panel).filter((el) => el.className === 'instset-drop-row');
        };
        const web = await rows('/m/web');
        const cells = web.map((row) => row.children.find((el) => el.className === 'instset-drop-cell'));
        /* a row shows the signature as the machine spells it */
        assert.deepEqual(cells.map((cell) => cell.textContent),
            ['/m/web/inst/ping?/m/math/time<=(uri::T)', '/m/web/inst/format?/m/str<=/m/web/mime/markdown()']);
        cells.forEach((cell) => cell.click());
        assert.deepEqual(opened.map((card) => [card.vid, card.shortTid, card.raw]), [
            ['/m/web/inst/ping?/m/math/time<=&args=[uri::T]', 'ping', ''],
            /* no args, no args=[] */
            ['/m/web/inst/format?/m/str<=/m/web/mime/markdown', 'format', '']]);
        /* the doc read is the same address and its docq */
        web[0].children.filter((el) => el.tag === 'button' && el.className !== 'instset-drop-cell')[0].click();
        assert.equal(sent.at(-1), '*</m/web/inst/ping?/m/math/time<=&args=[uri::T]&docq>');
        /* a body is no part of the signature: the row is the head and the args */
        const clstr = await rows('/phaseshift/clstr');
        const clique = clstr[0].children.find((el) => el.className === 'instset-drop-cell');
        assert.equal(clique.textContent, '/phaseshift/clstr/inst/clique?/m/rec<=/m/rec()');
        clique.click();
        assert.equal(opened.at(-1).vid, '/phaseshift/clstr/inst/clique?/m/rec<=/m/rec');
        /* every form of rng<=dom reads as Java's parser reads it: a side left out is the instruction's own default,
           and a coefficient alone is the unstated type in that amount, written #{n} as Java's writer writes it */
        const forms = await rows('/usr/marko');
        forms.forEach((row) => row.children.find((el) => el.className === 'instset-drop-cell').click());
        assert.deepEqual(opened.slice(-3).map((card) => card.vid),
            ['/usr/marko/inst/total?<=int&args=[int]', '/usr/marko/inst/pair?#{2}<=#{3}', '/usr/marko/inst/each?<=#{3}']);
        /* named args show as Java writes them and are addressed by their values in order (MInst.signature); a sugar
           shows as its sugar and opens the instruction it stands for */
        const machine = await rows('/m');
        const machineCells = machine.map((row) => row.children.find((el) => el.className === 'instset-drop-cell'));
        assert.deepEqual(machineCells.map((cell) => cell.textContent), [
            '/m/inst/branch?B{*}<=A{?}({*}uri::T=>B{+}::T)',
            '/m/inst/repeat?A{*}<=A&monad_out=+&monad_in=+({?}esc=>A{*}::T,code=>A{*}::T,{?}until=>bool::T,{?}emit=>bool::T)',
            '!<#{?}>::T', '*uri::T']);
        machineCells.forEach((cell) => cell.click());
        assert.deepEqual(opened.slice(-4).map((card) => [card.vid, card.shortTid]), [
            ['/m/inst/branch?B{*}<=A{?}&args=[B%7B+%7D::T]', 'branch'],
            ['/m/inst/repeat?A{*}<=A&monad_out=+&monad_in=+&args=[A%7B*%7D::T,A%7B*%7D::T,bool::T,bool::T]', 'repeat'],
            ['/m/inst/auto?args=[%3C%23%7B%3F%7D%3E::T]', 'auto'],
            ['/m/inst/from?args=[uri::T]', 'from']]);
        /* and its doc is read at that address */
        machine[2].children.filter((el) => el.tag === 'button' && el.className !== 'instset-drop-cell')[0].click();
        assert.equal(sent.at(-1), '*</m/inst/auto?args=[%3C%23%7B%3F%7D%3E::T]&docq>');
        /* a rewrite rule opens at its name */
        const rewrite = (await rows('/m', 'rewrite')).map((row) => row.children.find((el) => el.className === 'instset-drop-cell'));
        assert.deepEqual(rewrite.map((cell) => cell.textContent), ['/m/inst/rewrite/law_bsp']);
        rewrite[0].click();
        assert.deepEqual([opened.at(-1).vid, opened.at(-1).shortTid], ['/m/inst/rewrite/law_bsp', 'law_bsp']);
    } finally {
        globalThis.document = savedDocument;
    }
});

test('instset panel — a type opens at its name, a const at its vid, one with no vid as itself; a ? in a coefficient opens no query', async () => {
    withFakeDocument();
    try {
        const sent = [];
        const opened = [];
        const tables = {
            '/usr/marko/type': '[str{?}::T,lst[real,real]::T[?[real::T,real::T]]@cmplx]',
            /* a const is a value an instset declares at its vid (mathInstSet: e and pi at /m/math) */
            '/usr/marko/const': '[2.718281828459045@/m/math/e,1.5]',
            '/usr/marko/inst': '[{?}/usr/marko/inst/maybe(1)]'
        };
        const rows = async (table) => {
            const panel = await resolve('/m/instset')({tid: '/m/instset', vid: '/usr/marko'}, {
                pretty: () => Promise.resolve('/m/instset::[pattern=>/usr/marko/#]'),
                mtron: (expr) => {
                    sent.push(expr);
                    return Promise.resolve(tables[expr.slice(1)] || '');
                },
                open: (card) => opened.push(card)
            });
            elementsIn(panel).find((el) => el.className === 'instset-table-head' && el.textContent === table).click();
            await pause(10);
            return elementsIn(panel).filter((el) => el.className === 'instset-drop-row');
        };
        const cellOf = (row) => row.children.find((el) => el.className === 'instset-drop-cell');
        const docsOf = (row) => row.children.filter((el) => el.tag === 'button' && el.className !== 'instset-drop-cell');
        /* a type is its name: its vid, else its tid; one with a {?} point has no query, so its doc read opens one */
        const types = await rows('type');
        assert.deepEqual(types.map((row) => cellOf(row).textContent), ['str{?}', 'cmplx']);
        types.forEach((row) => cellOf(row).click());
        assert.deepEqual(opened.slice(-2).map((card) => [card.vid, card.isType]), [['str{?}', true], ['cmplx', true]]);
        docsOf(types[0])[0].click();
        assert.equal(sent.at(-1), '*<str{?}?docq>');
        /* a const opens at its vid; one with no vid has no address, so it opens as the value it is, with no doc */
        const consts = await rows('const');
        assert.deepEqual(consts.map((row) => cellOf(row).textContent), ['2.718281828459045@/m/math/e', '1.5']);
        consts.forEach((row) => cellOf(row).click());
        assert.deepEqual(opened.slice(-2).map((card) => [card.vid, card.raw, card.shortTid]),
            [['/m/math/e', '', 'e'], [undefined, '1.5', 'const']]);
        assert.deepEqual(consts.map((row) => docsOf(row).length), [2, 0]);
        /* an instruction led by a {?} span: its address's first query param opens with ? */
        const span = await rows('inst');
        cellOf(span[0]).click();
        assert.equal(opened.at(-1).vid, '{?}/usr/marko/inst/maybe?args=[1]');
    } finally {
        globalThis.document = savedDocument;
    }
});

test('console panel — closing the modal hands the terminal back only when the modal hosts it', async () => {
    /* a DOM where an element lives in one place: appending moves it, and a node is in the
       page when its root is */
    class FakeNode {
        constructor(tag) {
            this.tag = tag;
            this.children = [];
            this.parentNode = null;
            this.hidden = false;
            this.className = "";
            this.textContent = "";
            this.listeners = {};
            this.root = false;
        }
        appendChild(child) {
            if (child.parentNode) child.parentNode.children = child.parentNode.children.filter((c) => c !== child);
            child.parentNode = this;
            this.children.push(child);
            return child;
        }
        get isConnected() {
            let at = this;
            while (at.parentNode) at = at.parentNode;
            return at.root;
        }
        contains(other) {
            for (let at = other; at; at = at.parentNode) if (at === this) return true;
            return false;
        }
        addEventListener(type, fn, options) {
            (this.listeners[type] = this.listeners[type] || []).push({fn, once: Boolean(options && options.once)});
        }
        dispatch(type) {
            const now = this.listeners[type] || [];
            this.listeners[type] = now.filter((listener) => !listener.once);
            now.forEach((listener) => listener.fn({}));
        }
    }
    const page = new FakeNode("body");
    page.root = true;
    const shell = page.appendChild(new FakeNode("main"));
    const terminal = shell.appendChild(new FakeNode("section"));
    terminal.hidden = true;
    const card = page.appendChild(new FakeNode("article"));
    const popup = page.appendChild(new FakeNode("dialog"));
    const popupOut = popup.appendChild(new FakeNode("div"));
    const found = {"#console-card": terminal, "#popup": popup, "#popup-out": popupOut};
    globalThis.document = {
        hidden: false,
        createElement: (tag) => new FakeNode(tag),
        addEventListener: () => { },
        querySelector: (selector) => found[selector] || null
    };
    try {
        const factory = resolve("/m/sys/ui/console");
        const env = {tid: "/m/sys/ui/console", vid: "/usr/marko/console"};
        const api = {consoleElement: terminal, json: () => Promise.reject(new Error("no header")), mtron: () => Promise.resolve("")};
        const inCard = card.appendChild(await factory(env, api));
        assert.deepEqual([terminal.parentNode === inCard, terminal.hidden], [true, false], "the card hosts the terminal");
        popup.dispatch("close");
        assert.deepEqual([terminal.parentNode === inCard, terminal.hidden], [true, false],
            "closing the modal over another object leaves the card its terminal");
        const inModal = popupOut.appendChild(await factory(env, api));
        assert.equal(terminal.parentNode, inModal, "the modal hosts the terminal");
        popup.dispatch("close");
        assert.deepEqual([terminal.parentNode === inCard, terminal.hidden], [true, false],
            "closing the modal that hosts it hands the terminal back to the card");
        new FakeNode("detached grid").appendChild(card);
        found["#console-card"] = null;
        const replacement = page.appendChild(await factory(env, api));
        assert.equal(terminal.parentNode, replacement, "replacing the grid recovers this machine's terminal");

        const stale = new AbortController();
        const pending = factory(env, {...api, signal: stale.signal});
        stale.abort();
        await pending;
        assert.equal(terminal.parentNode, replacement, "a discarded panel cannot reclaim the terminal");
    } finally {
        globalThis.document = savedDocument;
    }
});
