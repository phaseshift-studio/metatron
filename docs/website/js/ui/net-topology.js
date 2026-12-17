/*
 * net-topology — a network's topology as data, and the flow chart derived from it.
 *
 * ~::net/topology answers an ADJACENCY REC: each source names the peers it holds a live
 * outgoing connection to — [//35=>{//32,//36},//32=>{//35,//36},//36=>{//32,//35}]. One peer
 * is the uri alone (//35=>//32) and none is the empty lst (//35=>[,]). The door writes its
 * frame's own row first, then the row of each live named peer it can read, every machine in
 * the frame's own names: a prefix (//32), the frame's address when it has none for itself
 * (::), or the peer's origin (ws://localhost:1112). /m/mach/inst/topology answers the same
 * shape for a cluster, so one drawing serves both.
 *
 * THE DRAWING IS A FLOW CHART, NOT A SIMULATION. A machine's column is its hop distance from
 * the root (the machine the answer is about), its place in the column follows its neighbors,
 * and names break every tie: one answer always lands in one place, so a poll that brings it
 * again moves nothing. A link is a connector with rounded elbows. A machine's links into the
 * next column share one trunk and part where they reach it, and a link inside a column is a
 * bracket beside it. The model and the layout are pure (no DOM), so node:test holds them; the
 * widget is the only browser part.
 *
 * AN ARROW'S COLOR IS HOW ITS MACHINE IS DIALED: the endpoint the answering machine's prefix
 * table gives the machine the arrow points into (//0 => ws://localhost:1111/mtron), read by its
 * transport. The door names a live dial by that endpoint's origin, so the endpoint is what was
 * dialed; hovering an arrow shows its row.
 */
import { f } from '../sdk/furi.js';

/* names in the order a reader expects: //2 before //10 */
const COLLATOR = new Intl.Collator('en', {numeric: true});
const byName = (a, b) => COLLATOR.compare(a, b);

/**
 * The adjacency rec as a graph: its machines, and one link per pair that holds a connection
 * either way (`ab`: a dials b, `ba`: b dials a, a before b by name). A machine with a row of
 * its own is a `source`; one only named as a peer is not, since the answer does not hold its
 * connections. The root is the machine the answer is about, the first row's source: the door
 * writes its frame's row first, and a machine with more links (a hub the frame dials) is
 * still not who the answer is about. null for an answer that is no rec.
 */
function topologyGraph(value) {
    if (!value || !value.isRec || !value.isRec()) return null;
    const sources = new Set();
    const names = new Set();
    const links = new Map();
    let root = null;
    for (const [key, peers] of value.js) {
        const source = String(key);
        if (root === null) root = source;
        sources.add(source);
        names.add(source);
        /* one peer or many, the same walk; the empty lst streams itself, which names no peer */
        for (const peer of peers.stream()) {
            if (!peer.isUri()) continue;
            const target = peer.js.toString();
            if (target === source) continue;
            names.add(target);
            const [a, b] = byName(source, target) <= 0 ? [source, target] : [target, source];
            const id = JSON.stringify([a, b]);
            const link = links.get(id) || {a, b, ab: false, ba: false};
            if (a === source) link.ab = true;
            else link.ba = true;
            links.set(id, link);
        }
    }
    return {
        root,
        nodes: [...names].sort(byName).map((name) => ({name, source: sources.has(name)})),
        links: [...links.values()].sort((x, y) => byName(x.a, y.a) || byName(x.b, y.b))
    };
}

/* a dial's transport by its endpoint's scheme; tls is the same transport */
const SCHEME_TRANSPORT = {ws: 'ws', wss: 'ws', http: 'http', https: 'http', mqtt: 'mqtt', mqtts: 'mqtt'};

/**
 * The transport a dial at this endpoint speaks: mcp by its route, since an mcp peer is dialed over
 * ws at /mcp (ws://localhost:1111/mcp, as PeerCluster dials one), else ws, http or mqtt by its
 * scheme. null for no endpoint, or one none of the four names (loop://).
 */
function transportOf(endpoint) {
    if (!endpoint) return null;
    const at = f(endpoint);
    if (at.name() === 'mcp') return 'mcp';
    return SCHEME_TRANSPORT[at.scheme()] || null;
}

/**
 * The hostname:port an endpoint reaches, as the small line under a machine's name reads:
 * ws://localhost:1111/mtron → localhost:1111, a uri with no port → its host. null for no endpoint.
 */
function hostPortOf(endpoint) {
    if (!endpoint) return null;
    let at;
    try { at = f(endpoint); } catch (ignored) { return null; }
    const host = at.host();
    if (!host) return null;
    const port = at.port();
    return String(host) + (port != null && port > 0 ? ':' + port : '');
}

/**
 * A machine's endpoint as the answering machine's prefix table gives it (//0 => ws://localhost:1111/mtron).
 * A machine the door names by its origin (ws://localhost:1112) is its own endpoint; one with neither (::,
 * the frame's own address) has none.
 */
function endpointOf(name, prefixes) {
    const row = prefixes ? prefixes.at(name) : null;
    if (row && row.isUri()) return row.js.toString();
    return f(name).scheme() ? name : null;
}

/* the drawing's measures, in svg units (px at scale 1) */
const GEOMETRY = {
    margin: 14,
    nodeH: 26,       // a box's least height
    noteH: 34,       // a box's least height with the small note under its label
    portGap: 11,     // between two ports on one side of a box: an arrow's width and a gap
    rowGap: 14,      // between two boxes of a column
    padX: 11,        // the label's inset
    charW: 6.6,      // one character of the 11px monospace label
    noteCharW: 4.8,  // one character of the 8px monospace note
    minW: 56,
    channel: 64,     // the least gap between two columns
    lead: 10,        // from a column to its first bracket, and from the brackets to the trunks
    track: 9,        // between two vertical runs
    tail: 26,        // from the last trunk to the next column: room for an arrow at each end
    radius: 5,       // an elbow
    arrow: 8,        // an arrow's length: a colored mark reads at 8px and up
    bandGap: 22      // between two parts of the graph no link joins
};

/* ORDER A COLUMN BY ITS NEIGHBORS: each machine sits at the mean place of its neighbors in the
   column it is compared with, a few sweeps down and up (fewer crossings), names breaking ties.
   A machine with no neighbor there keeps its place. */
function orderLayers(layers, near) {
    const index = new Map();
    layers.forEach((layer) => layer.forEach((name, i) => index.set(name, i)));
    const settle = (layer, other) => {
        const there = new Set(other);
        const at = new Map(layer.map((name) => {
            const places = near.get(name).filter((n) => there.has(n)).map((n) => index.get(n));
            return [name, places.length ? places.reduce((sum, i) => sum + i, 0) / places.length : index.get(name)];
        }));
        layer.sort((x, y) => at.get(x) - at.get(y) || byName(x, y));
        layer.forEach((name, i) => index.set(name, i));
    };
    for (let pass = 0; pass < 4; pass += 1) {
        for (let i = 1; i < layers.length; i += 1) settle(layers[i], layers[i - 1]);
        for (let i = layers.length - 2; i >= 0; i -= 1) settle(layers[i], layers[i + 1]);
    }
}

/* AN ORTHOGONAL POLYLINE WITH ROUNDED ELBOWS, as svg path data; a corner's radius never takes
   more than half of either side, so a short jog still meets itself */
function elbows(points, radius) {
    const at = ([x, y]) => (Math.round(x * 2) / 2) + ',' + (Math.round(y * 2) / 2);
    const pts = points.filter((p, i) => i === 0 || p[0] !== points[i - 1][0] || p[1] !== points[i - 1][1]);
    let d = 'M' + at(pts[0]);
    for (let i = 1; i < pts.length - 1; i += 1) {
        const [px, py] = pts[i - 1];
        const [x, y] = pts[i];
        const [nx, ny] = pts[i + 1];
        const r = Math.min(radius, Math.hypot(x - px, y - py) / 2, Math.hypot(nx - x, ny - y) / 2);
        d += ' L' + at([x - Math.sign(x - px) * r, y - Math.sign(y - py) * r])
            + ' Q' + at([x, y]) + ' ' + at([x + Math.sign(nx - x) * r, y + Math.sign(ny - y) * r]);
    }
    return d + ' L' + at(pts[pts.length - 1]);
}

/**
 * Where everything goes. Each part of the graph that links join is a band of columns, the
 * root's band first; a column is a hop from the root. Every link joins one column to the next
 * or stays inside a column, because a breadth-first walk puts two neighbors at most one hop
 * apart. A box's left side takes one port per neighbor in the column before it; its right side
 * one port for its trunk into the next column and one per bracket. Each arrow is its tip, the
 * way it points, and the machine it points into: the one that is dialed.
 *
 * A node is named by its `name` (the machine's key in the answer, what its links and clicks
 * speak) and drawn with its `label` — `labels[name]` when the caller names one, the name
 * otherwise — with an optional small `note` underneath it (notes[name]: the hostname:port the
 * machine is reached at). The box is sized by the wider of the label and the note it shows,
 * never by a name it does not draw; a node with a note is tall enough for two lines.
 */
function topologyLayout(graph, labels, notes) {
    const g = GEOMETRY;
    const labelOf = (name) => (labels && labels[name] != null && String(labels[name]) !== "")
        ? String(labels[name]) : name;
    const noteOf = (name) => (notes && notes[name] != null && String(notes[name]) !== "")
        ? String(notes[name]) : null;
    const near = new Map(graph.nodes.map((n) => [n.name, []]));
    graph.links.forEach((link) => {
        near.get(link.a).push(link.b);
        near.get(link.b).push(link.a);
    });
    const source = new Map(graph.nodes.map((n) => [n.name, n.source]));
    const starts = [graph.root, ...graph.nodes.map((n) => n.name)
        .sort((x, y) => near.get(y).length - near.get(x).length || byName(x, y))];
    const hopOf = new Map();
    const bands = [];
    starts.forEach((start) => {
        if (start == null || hopOf.has(start)) return;
        hopOf.set(start, 0);
        const layers = [[start]];
        for (let hop = 0; layers[hop].length; hop += 1) {
            const next = [];
            layers[hop].forEach((name) => near.get(name).forEach((other) => {
                if (hopOf.has(other)) return;
                hopOf.set(other, hop + 1);
                next.push(other);
            }));
            layers.push(next.sort(byName));
        }
        layers.pop();
        orderLayers(layers, near);
        bands.push(layers);
    });

    const boxes = new Map();
    let top = g.margin;
    let width = 2 * g.margin;
    bands.forEach((layers) => {
        /* the boxes: one width per column, each box as tall as its busier side's ports */
        const cols = layers.map((names) => {
            const textW = (text, charW) => (text == null || text === "")
                ? 0 : Math.ceil(String(text).length * charW) + 2 * g.padX;
            const w = Math.max(g.minW, ...names.map((name) => Math.max(
                textW(labelOf(name), g.charW),
                textW(noteOf(name), g.noteCharW)
            )));
            const items = names.map((name) => {
                const hop = hopOf.get(name);
                const left = near.get(name).filter((n) => hopOf.get(n) === hop - 1);
                const same = near.get(name).filter((n) => hopOf.get(n) === hop);
                const right = near.get(name).filter((n) => hopOf.get(n) === hop + 1);
                const ports = Math.max(left.length, same.length + (right.length ? 1 : 0));
                const note = noteOf(name);
                const box = {
                    name, label: labelOf(name), note, hop, w,
                    h: Math.max(g.nodeH, (ports + 1) * g.portGap, note ? g.noteH : 0),
                    root: name === graph.root, source: source.get(name),
                    left, same, right, x: 0, y: 0, in: new Map(), out: new Map(), track: new Map()
                };
                boxes.set(name, box);
                return box;
            });
            const h = items.reduce((sum, box) => sum + box.h, 0) + (items.length - 1) * g.rowGap;
            return {w, h, items, brackets: 0, trunks: []};
        });
        const bandH = Math.max(...cols.map((col) => col.h));
        cols.forEach((col) => {
            let y = top + (bandH - col.h) / 2;
            col.items.forEach((box) => {
                box.y = y;
                y += box.h + g.rowGap;
            });
        });
        const mid = (box) => box.y + box.h / 2;
        const spread = (box, count, k) => box.y + box.h * (k + 1) / (count + 1);
        /* the ports, each side ordered by where its other end sits, so links leave a box uncrossed;
           the trunk (a null name) sits at the mean of the boxes it reaches */
        cols.forEach((col) => col.items.forEach((box) => {
            [...box.left].sort((x, y) => mid(boxes.get(x)) - mid(boxes.get(y)) || byName(x, y))
                .forEach((name, k, all) => box.in.set(name, spread(box, all.length, k)));
            const ends = box.same.map((name) => ({name, at: mid(boxes.get(name))}));
            if (box.right.length)
                ends.push({name: null, at: box.right.reduce((sum, name) => sum + mid(boxes.get(name)), 0) / box.right.length});
            ends.sort((x, y) => x.at - y.at || (x.name === null) - (y.name === null) || byName(x.name || '', y.name || ''))
                .forEach((end, k, all) => {
                    const y = spread(box, all.length, k);
                    if (end.name === null) box.trunkY = y;
                    else box.out.set(end.name, y);
                });
        }));
        /* the brackets of a column, nested: the shortest takes the track nearest the boxes */
        cols.forEach((col) => {
            const tracks = [];
            col.items.flatMap((box) => box.same.filter((name) => byName(box.name, name) < 0).map((name) => {
                const ys = [box.out.get(name), boxes.get(name).out.get(box.name)];
                return {pair: [box, boxes.get(name)], lo: Math.min(...ys), hi: Math.max(...ys)};
            })).sort((x, y) => (x.hi - x.lo) - (y.hi - y.lo) || x.lo - y.lo || byName(x.pair[0].name, y.pair[0].name))
                .forEach((span) => {
                    let t = tracks.findIndex((spans) => spans.every((s) => span.hi < s.lo - 1 || span.lo > s.hi + 1));
                    if (t < 0) t = tracks.push([]) - 1;
                    tracks[t].push(span);
                    span.pair[0].track.set(span.pair[1].name, t);
                    span.pair[1].track.set(span.pair[0].name, t);
                });
            col.brackets = tracks.length;
            col.trunks = col.items.filter((box) => box.right.length).sort((x, y) => x.trunkY - y.trunkY);
        });
        /* the columns left to right: each channel holds its brackets, then its trunks, then an arrow's room */
        let x = g.margin;
        cols.forEach((col, i) => {
            col.items.forEach((box) => box.x = x);
            const right = x + col.w;
            const brackets = col.brackets ? g.lead + (col.brackets - 1) * g.track : 0;
            if (i === cols.length - 1) {
                width = Math.max(width, right + brackets + g.margin);
                return;
            }
            const trunks = (col.trunks.length - 1) * g.track;
            const channel = Math.max(g.channel, brackets + g.lead + trunks + g.tail);
            const first = (right + brackets + g.lead + right + channel - g.tail - trunks) / 2;
            col.trunks.forEach((box, t) => box.trunk = first + t * g.track);
            x = right + channel;
        });
        top += bandH + g.bandGap;
    });

    const links = graph.links.map((link) => {
        const a = boxes.get(link.a);
        const b = boxes.get(link.b);
        if (a.hop === b.hop) {
            const [upper, lower] = a.y <= b.y ? [a, b] : [b, a];
            const x = upper.x + upper.w + g.lead + upper.track.get(lower.name) * g.track;
            const yu = upper.out.get(lower.name);
            const yl = lower.out.get(upper.name);
            const downward = upper === a ? link.ab : link.ba;
            const upward = upper === a ? link.ba : link.ab;
            return {
                ...link,
                d: elbows([[upper.x + upper.w, yu], [x, yu], [x, yl], [lower.x + lower.w, yl]], g.radius),
                arrows: [
                    ...(downward ? [{x: lower.x + lower.w, y: yl, dir: 'left', into: lower.name}] : []),
                    ...(upward ? [{x: upper.x + upper.w, y: yu, dir: 'left', into: upper.name}] : [])
                ]
            };
        }
        const [u, v] = a.hop < b.hop ? [a, b] : [b, a];
        const yv = v.in.get(u.name);
        const dials = u === a ? link.ab : link.ba;
        const dialed = u === a ? link.ba : link.ab;
        return {
            ...link,
            d: elbows([[u.x + u.w, u.trunkY], [u.trunk, u.trunkY], [u.trunk, yv], [v.x, yv]], g.radius),
            arrows: [
                ...(dials ? [{x: v.x, y: yv, dir: 'right', into: v.name}] : []),
                ...(dialed ? [{x: u.trunk + g.radius + 1, y: yv, dir: 'left', into: u.name}] : [])
            ]
        };
    });
    const nodes = [...boxes.values()].map((box) => ({
        name: box.name, label: box.label, note: box.note, x: box.x, y: box.y, w: box.w, h: box.h,
        hop: box.hop, root: box.root, source: box.source
    }));
    return {width, height: bands.length ? top - g.bandGap + g.margin : 2 * g.margin, nodes, links};
}

/* ── the widget ─────────────────────────────────────────────────────────── */

const SVG = 'http://www.w3.org/2000/svg';

function svg(tag, attrs, cls) {
    const el = document.createElementNS(SVG, tag);
    if (cls) el.setAttribute('class', cls);
    Object.entries(attrs || {}).forEach(([k, v]) => el.setAttribute(k, String(v)));
    return el;
}

/* the transports a key names, in their fixed color order; an arrow none of them names keeps the plain color */
const TRANSPORTS = ['ws', 'http', 'mcp', 'mqtt'];

/* an arrowhead with its tip at (x, y), pointing right or left */
function headPath(x, y, dir) {
    const back = dir === 'right' ? -GEOMETRY.arrow : GEOMETRY.arrow;
    return 'M' + x + ',' + y + ' L' + (x + back) + ',' + (y - GEOMETRY.arrow / 2)
        + ' L' + (x + back) + ',' + (y + GEOMETRY.arrow / 2) + ' Z';
}

/**
 * The layout drawn, with a key beneath: boxes, connectors and arrows. Hovering a machine lights its
 * links and its neighbors; hovering an arrow shows the prefix row of the machine it points into, and
 * the arrow wears that row's transport. `prefixes` is the answering machine's prefix table,
 * `open(name)` is what a click on a source machine other than the root does, and `notice(name)`
 * is what a click on a heard-only (dashed) machine does when the caller wants to check its
 * network before opening it.
 */
function topologyElement(layout, open, prefixes, notice) {
    const g = GEOMETRY;
    const figure = document.createElement('div');
    figure.className = 'ntopo-figure';
    const drawing = svg('svg', {viewBox: '0 0 ' + layout.width + ' ' + layout.height,
        width: layout.width, height: layout.height, role: 'img'}, 'ntopo');
    const links = svg('g', {}, 'ntopo-links');
    const arrows = svg('g', {}, 'ntopo-arrows');
    const nodes = svg('g', {}, 'ntopo-nodes');
    const touching = new Map(layout.nodes.map((n) => [n.name, []]));
    const worn = new Set();
    layout.links.forEach((link) => {
        const parts = [svg('path', {d: link.d}, 'ntopo-link')];
        links.appendChild(parts[0]);
        link.arrows.forEach((arrow) => {
            const endpoint = endpointOf(arrow.into, prefixes);
            const transport = transportOf(endpoint);
            worn.add(transport);
            const head = svg('g', {}, 'ntopo-head' + (transport ? ' t-' + transport : ''));
            /* the mark is small, so the hover takes a circle around it */
            head.appendChild(svg('circle', {cx: arrow.x + (arrow.dir === 'right' ? -g.arrow : g.arrow) / 2,
                cy: arrow.y, r: g.arrow}, 'ntopo-hit'));
            head.appendChild(svg('path', {d: headPath(arrow.x, arrow.y, arrow.dir)}, 'ntopo-arrow'));
            const title = svg('title');
            title.textContent = !endpoint ? arrow.into + ' · no prefix names it'
                : endpoint === arrow.into ? endpoint : arrow.into + ' => ' + endpoint;
            head.appendChild(title);
            parts.push(head);
            arrows.appendChild(head);
        });
        touching.get(link.a).push({parts, other: link.b});
        touching.get(link.b).push({parts, other: link.a});
    });
    const boxOf = new Map();
    layout.nodes.forEach((n) => {
        const door = open && !n.root;
        const heard = !n.source;
        const checkHeard = heard && typeof notice === 'function';
        const box = svg('g', {transform: 'translate(' + n.x + ',' + n.y + ')'},
            'ntopo-node' + (n.root ? ' root' : '') + (n.source ? '' : ' heard') + (door ? ' door' : ''));
        box.appendChild(svg('rect', {width: n.w, height: n.h, rx: 6}));
        const shown = n.label != null ? n.label : n.name;
        const label = svg('text', {x: n.w / 2, y: n.note ? n.h / 2 - 5 : n.h / 2});
        label.textContent = shown;
        box.appendChild(label);
        if (n.note) {
            const note = svg('text', {x: n.w / 2, y: n.h / 2 + 8}, 'ntopo-note');
            note.textContent = n.note;
            box.appendChild(note);
        }
        const dials = layout.links.filter((l) => (l.a === n.name && l.ab) || (l.b === n.name && l.ba)).length;
        const dialed = layout.links.filter((l) => (l.a === n.name && l.ba) || (l.b === n.name && l.ab)).length;
        const title = svg('title');
        title.textContent = shown + (n.note ? ' · ' + n.note : '') + (n.root ? ' · the machine this answer is about' : '')
            + (n.source ? ' · dials ' + dials + ' · dialed by ' + dialed : ' · its own connections are not in this answer')
            + (door ? ' · click to open its network' : '');
        box.appendChild(title);
        box.addEventListener('mouseenter', () => {
            drawing.classList.add('focus');
            box.classList.add('on');
            touching.get(n.name).forEach(({parts, other}) => {
                parts.forEach((part) => part.classList.add('on'));
                boxOf.get(other).classList.add('on');
            });
        });
        box.addEventListener('mouseleave', () => {
            drawing.classList.remove('focus');
            drawing.querySelectorAll('.on').forEach((el) => el.classList.remove('on'));
        });
        if (door) box.addEventListener('click', () => (checkHeard ? notice(n.name) : open(n.name)));
        boxOf.set(n.name, box);
        nodes.appendChild(box);
    });
    drawing.appendChild(links);
    drawing.appendChild(arrows);
    drawing.appendChild(nodes);
    figure.appendChild(drawing);
    /* THE KEY names only what the drawing wears: each transport an arrow is colored by, then what an
       arrow and a dashed box mean */
    const key = document.createElement('div');
    key.className = 'ntopo-legend';
    if (!layout.links.length) key.appendChild(document.createTextNode('no live connections'));
    [...TRANSPORTS, null].filter((transport) => worn.has(transport)).forEach((transport) => {
        const item = document.createElement('span');
        item.className = 'ntopo-key';
        const swatch = svg('svg', {width: g.arrow, height: g.arrow, viewBox: '0 0 ' + g.arrow + ' ' + g.arrow},
            'ntopo-swatch' + (transport ? ' t-' + transport : ''));
        swatch.appendChild(svg('path', {d: headPath(g.arrow, g.arrow / 2, 'right')}, 'ntopo-arrow'));
        item.appendChild(swatch);
        item.appendChild(document.createTextNode(transport || 'other'));
        key.appendChild(item);
    });
    if (layout.links.length) key.appendChild(document.createTextNode('an arrow points at the machine dialed'
        + (layout.nodes.some((n) => !n.source) ? ' · dashed: its own connections are not in this answer' : '')));
    figure.appendChild(key);
    return figure;
}

export { topologyGraph, topologyLayout, topologyElement, transportOf, endpointOf, hostPortOf, GEOMETRY };
