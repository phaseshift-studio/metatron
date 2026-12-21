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
import { parse } from '../sdk/obj_mtron_serializer.js';
import { topologyGraph, topologyLayout, transportOf, endpointOf, hostPortOf, GEOMETRY } from '../ui/net-topology.js';

/* the answers NetworkInstSetTest pins (2026-12-09, f6db29507): /m/mach/inst/topology over three
   peers, the same after //35 hangs up on //36, an alias and a stack no peer has; and the door at
   //35 before and after that hang-up, its own row first, then each live named peer's */
const CLIQUE = '[//32=>{//35,//36},//35=>{//32,//36},//36=>{//32,//35}]';
const OFFLINE = '[//32=>{//35,//36},//35=>//32,//36=>{//32,//35}]';
const ALIAS = '[//alias=>//35,//35=>//alias]';
const NO_STACK = '[//32=>[,],//35=>[,],//36=>[,]]';
const AT_35 = '[//35=>{//32,//36},//32=>{//35,//36},//36=>{//32,//35}]';
const AT_35_DROPPED = '[//35=>//32,//32=>{//35,//36}]';
/* a live cluster's doors (2026-12-09): the coordinator's, and //1's read from it (*<//1::net/topology>),
   where //1 has no prefix for itself (::) or for its siblings (their origins) */
const COORDINATOR = '[//coordinator=>{//0,//1,//2,//3,//4},//0=>//coordinator,//1=>//coordinator,'
    + '//2=>//coordinator,//3=>//coordinator,//4=>//coordinator]';
const PEER_VIEW = '[::=>//coordinator,//coordinator=>{ws://localhost:1111,::,ws://localhost:1113,'
    + 'ws://localhost:1114,ws://localhost:1115}]';

const graphOf = (text) => topologyGraph(parse(text));
const layoutOf = (text) => topologyLayout(graphOf(text));
const pair = (link) => link.a + (link.ab && link.ba ? '<->' : link.ab ? '->' : '<-') + link.b;
const node = (layout, name) => layout.nodes.find((n) => n.name === name);
const link = (layout, a, b) => layout.links.find((l) => l.a === a && l.b === b);
const xs = (d) => [...d.matchAll(/(-?[\d.]+),(-?[\d.]+)/g)].map((m) => Number(m[1]));

test('topology graph — a clique is three machines, each pair dialed both ways', () => {
    const graph = graphOf(CLIQUE);
    assert.deepEqual(graph.nodes, [{name: '//32', source: true}, {name: '//35', source: true}, {name: '//36', source: true}]);
    assert.deepEqual(graph.links.map(pair), ['//32<->//35', '//32<->//36', '//35<->//36']);
    assert.equal(graph.root, '//32');
});

test('topology graph — a hang-up leaves the link one way: //36 still dials //35', () => {
    assert.deepEqual(graphOf(OFFLINE).links.map(pair), ['//32<->//35', '//32<->//36', '//35<-//36']);
});

test('topology graph — the door\'s first row is its frame; a peer whose row it could not read is only heard of', () => {
    const before = graphOf(AT_35);
    assert.equal(before.root, '//35');
    assert.ok(before.nodes.every((n) => n.source));
    /* after the hang-up //35 reads only //32's row: //36 is named by //32 and has none of its own */
    const after = graphOf(AT_35_DROPPED);
    assert.equal(after.root, '//35');
    assert.deepEqual(after.nodes, [{name: '//32', source: true}, {name: '//35', source: true}, {name: '//36', source: false}]);
    assert.deepEqual(after.links.map(pair), ['//32<->//35', '//32->//36']);
});

test('topology graph — the first row is the root, though another machine has more links', () => {
    assert.equal(graphOf(AT_35_DROPPED).root, '//35');
    assert.equal(graphOf(PEER_VIEW).root, '::');
    assert.equal(graphOf(ALIAS).root, '//alias');
    assert.equal(graphOf('[//a=>//hub,//b=>//hub,//c=>//hub]').root, '//a');
});

test('topology graph — a peer\'s own door: it names itself ::, and a sibling it has no prefix for by its origin', () => {
    const graph = graphOf(PEER_VIEW);
    assert.deepEqual(graph.nodes.filter((n) => n.source).map((n) => n.name).sort(), ['//coordinator', '::']);
    assert.deepEqual(graph.nodes.filter((n) => !n.source).map((n) => n.name),
        ['ws://localhost:1111', 'ws://localhost:1113', 'ws://localhost:1114', 'ws://localhost:1115']);
    const home = graph.links.find((l) => [l.a, l.b].includes('::'));
    assert.ok(home.ab && home.ba, pair(home));
    assert.equal(graph.links.length, 5);
});

test('topology graph — one peer is the uri alone, none is the empty lst', () => {
    assert.deepEqual(graphOf('[//35=>//32]').links.map(pair), ['//32<-//35']);
    const alone = graphOf('[<::a::b::>=>[,]]');
    assert.equal(alone.root, '::a::b::');
    assert.deepEqual(alone.nodes, [{name: '::a::b::', source: true}]);
    assert.deepEqual(alone.links, []);
    const none = graphOf(NO_STACK);
    assert.equal(none.nodes.length, 3);
    assert.deepEqual(none.links, []);
});

test('topology graph — a machine never links to itself, and only a uri is a peer', () => {
    assert.deepEqual(graphOf('[//32=>{//32,//35}]').links.map(pair), ['//32->//35']);
    assert.deepEqual(graphOf("[//32=>{//35,'//36',7}]").links.map(pair), ['//32->//35']);
});

test('topology graph — an answer that is no rec has no graph', () => {
    assert.equal(topologyGraph(parse('noobj')), null);
    assert.equal(topologyGraph(parse('//35')), null);
    assert.equal(topologyGraph(null), null);
});

test('topology graph — past the first row, the rows\' order is not the graph\'s: same graph, same layout', () => {
    const reordered = '[//32=>{//36,//35},//36=>{//35,//32},//35=>//32]';
    assert.deepEqual(graphOf(reordered), graphOf(OFFLINE));
    assert.deepEqual(layoutOf(reordered), layoutOf(OFFLINE));
    /* another first row is another machine's answer */
    assert.equal(graphOf('[//36=>{//32,//35},//32=>{//35,//36},//35=>//32]').root, '//36');
});

test('topology layout — the door\'s star: the root alone in the first column, centered on its peers', () => {
    const layout = layoutOf('[//coordinator=>{//0,//1,//2,//10}]');
    assert.deepEqual(layout.nodes.filter((n) => n.hop === 0).map((n) => n.name), ['//coordinator']);
    const peers = layout.nodes.filter((n) => n.hop === 1);
    /* names in a reader's order: //2 above //10 */
    assert.deepEqual([...peers].sort((a, b) => a.y - b.y).map((n) => n.name), ['//0', '//1', '//2', '//10']);
    const root = node(layout, '//coordinator');
    const mid = (n) => n.y + n.h / 2;
    assert.equal(mid(root), (mid(peers[0]) + mid(peers[peers.length - 1])) / 2);
    /* every link leaves the root's right side and arrives at a peer's left side, arrow first */
    layout.links.forEach((l) => {
        const peer = node(layout, l.a === '//coordinator' ? l.b : l.a);
        assert.equal(xs(l.d)[0], root.x + root.w);
        assert.equal(xs(l.d).at(-1), peer.x);
        assert.deepEqual(l.arrows.map((a) => [a.dir, a.x]), [['right', peer.x]]);
    });
});

test('topology layout — a node draws its label, sized by the label; its name still speaks the links', () => {
    const graph = graphOf('[::=>{//coordinator},//coordinator=>{::}]');
    const layout = topologyLayout(graph, {'::': 'kiln-gauge.local'});
    const root = node(layout, '::');
    assert.equal(root.label, 'kiln-gauge.local', 'the node wears the label it was given');
    assert.ok(root.w >= Math.ceil('kiln-gauge.local'.length * GEOMETRY.charW) + 2 * GEOMETRY.padX,
        'the box holds the label it draws');
    assert.equal(node(layout, '//coordinator').label, '//coordinator', 'a node with no label keeps its name');
    assert.equal(layout.links.length, 1);
    assert.equal(layout.links[0].a, '::', 'the link still names the machine by its key');
    assert.equal(layout.links[0].b, '//coordinator');
    assert.equal(layoutOf('[::=>{//coordinator}]').nodes.find((n) => n.name === '::').label, '::',
        'no labels: the name is the label');
});

test('topology layout — a note sits under the label, the box grows for it, and the name is unchanged', () => {
    const graph = graphOf('[::=>{//0},//0=>{::}]');
    const layout = topologyLayout(graph, null, {'//0': 'localhost:1111'});
    const peer = node(layout, '//0');
    assert.equal(peer.label, '//0');
    assert.equal(peer.note, 'localhost:1111');
    assert.ok(peer.h >= GEOMETRY.noteH, 'the box is tall enough for the note');
    assert.ok(peer.w >= Math.ceil('localhost:1111'.length * GEOMETRY.noteCharW) + 2 * GEOMETRY.padX,
        'the box holds the note it draws');
    assert.equal(node(layout, '::').note, null, 'a node with no note carries none');
    assert.equal(layoutOf('[::=>{//0},//0=>{::}]').nodes.find((n) => n.name === '//0').h, GEOMETRY.nodeH,
        'no note: the plain box height');
});

test('topology layout — a long note widens the box to hold the text', () => {
    const graph = graphOf('[::=>{//0},//0=>{::}]');
    const layout = topologyLayout(graph, null, {'//0': 'localhost::1234'});
    const peer = node(layout, '//0');
    assert.equal(peer.note, 'localhost::1234');
    assert.ok(peer.w >= Math.ceil('localhost::1234'.length * GEOMETRY.noteCharW) + 2 * GEOMETRY.padX,
        'the box holds the long note it draws');
    assert.ok(peer.w > GEOMETRY.minW, 'the note widens the box past the minimum');
});

test('topology layout — the live coordinator: every peer dials back, so each link has two arrows and no box is dashed', () => {
    const layout = layoutOf(COORDINATOR);
    assert.deepEqual(layout.nodes.filter((n) => n.hop === 0).map((n) => n.name), ['//coordinator']);
    assert.ok(layout.nodes.every((n) => n.source));
    assert.equal(layout.links.length, 5);
    layout.links.forEach((l) => assert.deepEqual(l.arrows.map((a) => a.dir).sort(), ['left', 'right'], pair(l)));
});

test('topology layout — a peer\'s own door: itself first, the machine it dials next, the siblings it only hears of last', () => {
    const layout = layoutOf(PEER_VIEW);
    assert.deepEqual(layout.nodes.map((n) => [n.name, n.hop]).sort(), [
        ['//coordinator', 1], ['::', 0], ['ws://localhost:1111', 2], ['ws://localhost:1113', 2],
        ['ws://localhost:1114', 2], ['ws://localhost:1115', 2]]);
});

test('topology layout — a link dialed both ways carries an arrow into each machine', () => {
    const layout = layoutOf(CLIQUE);
    const across = link(layout, '//32', '//35');
    assert.deepEqual(across.arrows.map((a) => a.dir).sort(), ['left', 'right']);
    const within = link(layout, '//35', '//36');
    assert.equal(within.arrows.length, 2);
    /* the one-way bracket of the hang-up points only into //35, at //35's right side */
    const offline = layoutOf(OFFLINE);
    const bracket = link(offline, '//35', '//36');
    const n35 = node(offline, '//35');
    assert.equal(bracket.arrows.length, 1);
    assert.equal(bracket.arrows[0].x, n35.x + n35.w);
    assert.ok(bracket.arrows[0].y > n35.y && bracket.arrows[0].y < n35.y + n35.h);
});

test('topology layout — a link inside a column is a bracket beside it, never across a box', () => {
    const layout = layoutOf(CLIQUE);
    const within = link(layout, '//35', '//36');
    const right = node(layout, '//35').x + node(layout, '//35').w;
    assert.equal(node(layout, '//35').hop, node(layout, '//36').hop);
    xs(within.d).forEach((x) => assert.ok(x >= right, within.d));
});

test('topology layout — a 3-cycle: the back link\'s arrow points left, into the root', () => {
    const layout = layoutOf('[//a=>//b,//b=>//c,//c=>//a]');
    assert.deepEqual(layout.nodes.map((n) => [n.name, n.hop]), [['//a', 0], ['//b', 1], ['//c', 1]]);
    assert.deepEqual(link(layout, '//a', '//b').arrows.map((a) => a.dir), ['right']);
    const back = link(layout, '//a', '//c');
    assert.deepEqual(back.arrows.map((a) => a.dir), ['left']);
    /* the arrow sits on //c's own branch, past the trunk's elbow (the first elbow's corner is
       the trunk), not on the trunk the root shares with //b */
    const trunk = Number(/Q(-?[\d.]+),/.exec(back.d)[1]);
    assert.equal(back.arrows[0].x, trunk + GEOMETRY.radius + 1);
    assert.ok(back.arrows[0].y > node(layout, '//c').y);
});

test('topology layout — every link joins one column to the next or stays in its column', () => {
    const layout = layoutOf('[//hub=>{//r1,//r2},//r1=>{//hub,//leaf1,//leaf2},//r2=>{//leaf3},//leaf3=>//r2,//leaf1=>//r2]');
    layout.links.forEach((l) => assert.ok(Math.abs(node(layout, l.a).hop - node(layout, l.b).hop) <= 1, pair(l)));
    /* a column is a hop from the root, whichever way the link was dialed */
    const chain = layoutOf('[//a=>//b,//b=>//c,//c=>//d]');
    assert.deepEqual(chain.nodes.map((n) => [n.name, n.hop]), [['//a', 0], ['//b', 1], ['//c', 2], ['//d', 3]]);
});

test('topology layout — no two boxes overlap, and the drawing holds them all', () => {
    for (const text of [CLIQUE, OFFLINE, NO_STACK, AT_35, AT_35_DROPPED, COORDINATOR, PEER_VIEW, '[//a=>//b,//c=>{//d,//e}]',
        '[//a=>{//b,//c,//d,//e,//f},//b=>{//a,//c,//d,//e,//f},//c=>{//a,//b,//d,//e,//f},//d=>{//a,//b,//c,//e,//f},//e=>{//a,//b,//c,//d,//f},//f=>{//a,//b,//c,//d,//e}]']) {
        const layout = layoutOf(text);
        layout.nodes.forEach((n, i) => {
            assert.ok(n.x >= 0 && n.y >= 0 && n.x + n.w <= layout.width && n.y + n.h <= layout.height, text + ' ' + n.name);
            layout.nodes.slice(i + 1).forEach((m) => assert.ok(
                n.x + n.w <= m.x || m.x + m.w <= n.x || n.y + n.h <= m.y || m.y + m.h <= n.y,
                text + ': ' + n.name + ' overlaps ' + m.name));
        });
        layout.links.forEach((l) => xs(l.d).forEach((x) => assert.ok(x >= 0 && x <= layout.width, text + ' ' + pair(l))));
    }
});

test('topology layout — parts no link joins stack as bands, the root\'s first', () => {
    const layout = layoutOf('[//a=>//b,//c=>{//d,//e}]');
    const band = (names) => names.map((name) => node(layout, name));
    const lowest = Math.max(...band(['//a', '//b']).map((n) => n.y + n.h));
    band(['//c', '//d', '//e']).forEach((n) => assert.ok(n.y > lowest, n.name));
});

test('topology layout — the same answer lays out the same, so a poll moves nothing', () => {
    assert.deepEqual(layoutOf(OFFLINE), layoutOf(OFFLINE));
    assert.deepEqual(topologyLayout({root: null, nodes: [], links: []}).nodes, []);
});

test('topology layout — each arrow names the machine it points into, the one dialed', () => {
    const layout = layoutOf('[//a=>//b,//b=>//c,//c=>//a]');
    assert.deepEqual(link(layout, '//a', '//b').arrows.map((a) => a.into), ['//b']);
    /* //c dials the root: the arrow on //c's branch points into //a */
    assert.deepEqual(link(layout, '//a', '//c').arrows.map((a) => a.into), ['//a']);
    /* the bracket: //b dials //c */
    assert.deepEqual(link(layout, '//b', '//c').arrows.map((a) => a.into), ['//c']);
    assert.deepEqual(link(layoutOf(CLIQUE), '//32', '//35').arrows.map((a) => a.into).sort(), ['//32', '//35']);
});

test('topology transport — the scheme names it, tls folding into its transport; an mcp dial is ws at /mcp', () => {
    assert.equal(transportOf('ws://localhost:1111/mtron'), 'ws');
    assert.equal(transportOf('wss://localhost:1111/mtron'), 'ws');
    assert.equal(transportOf('http://localhost:8777/mtron'), 'http');
    assert.equal(transportOf('https://localhost:8777/mtron'), 'http');
    assert.equal(transportOf('ws://localhost:1111/mcp'), 'mcp');
    assert.equal(transportOf('http://localhost:8777/mcp'), 'mcp');
    assert.equal(transportOf('mqtt://localhost:1883'), 'mqtt');
    /* mcp is the route itself, not any path below it */
    assert.equal(transportOf('ws://localhost:1111/mcp/tools'), 'ws');
    assert.equal(transportOf('loop://local'), null);
    assert.equal(transportOf(null), null);
});

test('topology endpoint — the small line is the endpoint\'s hostname:port', () => {
    assert.equal(hostPortOf('ws://localhost:1111/mtron'), 'localhost:1111');
    assert.equal(hostPortOf('http://ginger:8777/mcp'), 'ginger:8777');
    assert.equal(hostPortOf('ws://ginger/mtron'), 'ginger');
    assert.equal(hostPortOf(null), null);
});

test('topology endpoint — a name\'s endpoint is its prefix row; an origin is its own; :: has none', () => {
    const prefixes = parse('[//0=>ws://localhost:1111/mtron,//coordinator=>ws://localhost:8555/mtron]');
    assert.equal(endpointOf('//0', prefixes), 'ws://localhost:1111/mtron');
    assert.equal(endpointOf('ws://localhost:1112', prefixes), 'ws://localhost:1112');
    assert.equal(endpointOf('::', prefixes), null);
    assert.equal(endpointOf('//9', prefixes), null);
    /* no table read: only an origin still names its endpoint */
    assert.equal(endpointOf('//0', null), null);
    assert.equal(endpointOf('//0', parse('noobj')), null);
    assert.equal(endpointOf('ws://localhost:1112', null), 'ws://localhost:1112');
});
