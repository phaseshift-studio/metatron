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

/*
 * js/module-doc.js is a page script: when it runs it finds every iframe.module-doc on the page,
 * blends the module's reference into the page (its page background cleared, its root given the
 * frame's color-scheme, its top spacing dropped) and sizes the frame to the reference's own box.
 * node has no DOM, so each test stands in a page holding one frame and runs a fresh copy of the
 * script: a distinct query string is a distinct module instance.
 */

let copies = 0;
const observers = [];

/** A framed reference: its box height, its address and load state, and a head the blend style lands in. */
function reference(height, {url = 'http://site/lib/acme/solo/doc/solo.doc.html', readyState = 'complete'} = {}) {
    const doc = {
        URL: url, readyState, height, styles: [], body: {},
        createElement: (tag) => ({tag, id: '', textContent: ''}),
        getElementById: (id) => doc.styles.find((el) => el.id === id) || null,
    };
    doc.head = {appendChild: (el) => doc.styles.push(el)};
    // the box measures shorter once the blend style has dropped its top spacing
    doc.documentElement = {getBoundingClientRect: () => ({height: doc.styles.length ? doc.height : doc.height + 53})};
    return doc;
}

/** The iframe holding a reference; load() swaps in a new document and fires the frame's load listeners. */
function frame(doc, colorScheme = 'normal') {
    const f = {style: {}, colorScheme, contentDocument: doc, listeners: []};
    f.addEventListener = (type, listener) => f.listeners.push([type, listener]);
    f.load = (next) => {
        f.contentDocument = next;
        f.listeners.filter(([type]) => type === 'load').forEach(([, listener]) => listener());
    };
    return f;
}

/** Stand in the page holding the frame, then run the script on it. */
async function run(f) {
    globalThis.document = {querySelectorAll: (selector) => (selector === 'iframe.module-doc' ? [f] : [])};
    globalThis.window = {
        getComputedStyle: (el) => ({colorScheme: el.colorScheme}),
        ResizeObserver: class {
            constructor(callback) { this.callback = callback; observers.push(this); }
            observe(target) { this.target = target; }
        },
    };
    await import(`../module-doc.js?copy=${++copies}`);
}

test('module-doc — a reference loaded before the script runs is blended, sized and shown at once', async () => {
    const doc = reference(1446.4);
    const f = frame(doc);
    await run(f);

    assert.equal(doc.styles.length, 1);
    const blend = doc.styles[0].textContent;
    assert.match(blend, /:root \{ color-scheme: normal !important; \}/);
    assert.match(blend, /html, body \{ background: transparent !important; \}/);
    assert.match(blend, /body::before, body::after \{ display: none !important; \}/);
    assert.match(blend, /html \{ overflow: hidden !important; \}/);
    assert.match(blend, /main \{ padding-top: 0 !important; \}/);
    assert.match(blend, /main > :first-child \{ margin-top: 0 !important; \}/);
    // measured after the blend, and rounded up so the frame never shows a scrollbar
    assert.equal(f.style.height, '1447px');
    assert.equal(f.style.visibility, '');
});

test('module-doc — the frame follows its reference down as well as up', async () => {
    const doc = reference(1446);
    const f = frame(doc);
    await run(f);

    const observer = observers.at(-1);
    assert.equal(observer.target, doc.body);
    doc.height = 1200;
    observer.callback();
    assert.equal(f.style.height, '1200px');
    doc.height = 1600;
    observer.callback();
    assert.equal(f.style.height, '1600px');
});

test('module-doc — a reference still loading keeps its frame hidden until it is blended', async () => {
    const blank = reference(0, {url: 'about:blank'});
    const f = frame(blank);
    await run(f);

    assert.equal(f.style.visibility, 'hidden');
    assert.equal(f.style.height, undefined);
    assert.equal(blank.styles.length, 0, 'the placeholder document is never styled');
    const doc = reference(980.2);
    f.load(doc);
    assert.equal(doc.styles.length, 1);
    assert.equal(f.style.height, '981px');
    assert.equal(f.style.visibility, '');
});

test('module-doc — a reference the page cannot read (file://) is shown at its stylesheet height', async () => {
    const f = frame(null);
    await run(f);

    assert.equal(f.style.visibility, 'hidden');
    f.load(null);
    assert.equal(f.style.visibility, '');
    assert.equal(f.style.height, undefined);
});

test('module-doc — the reference takes the frame\'s color-scheme, and is blended once per document', async () => {
    const doc = reference(500);
    const f = frame(doc, 'dark');
    await run(f);

    assert.match(doc.styles[0].textContent, /:root \{ color-scheme: dark !important; \}/);
    f.load(doc);
    assert.equal(doc.styles.length, 1);
});
