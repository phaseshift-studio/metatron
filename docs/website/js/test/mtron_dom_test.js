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
import { f } from '../sdk/furi.js';
import { ICONS, iconButton, toElement } from '../ui/mtron-dom.js';

function fakeDocument() {
    return {
        createElement(tag) {
            return {
                tagName: tag,
                type: '',
                className: '',
                title: '',
                textContent: '',
                innerHTML: '',
                attributes: {},
                listeners: {},
                setAttribute(name, value) { this.attributes[name] = value; },
                addEventListener(name, fn) { (this.listeners[name] = this.listeners[name] || []).push(fn); },
                click(ev) {
                    for (const fn of this.listeners.click || []) fn(ev);
                }
            };
        }
    };
}

function withDocument(body) {
    const saved = globalThis.document;
    globalThis.document = fakeDocument();
    try {
        return body();
    } finally {
        if (saved === undefined) delete globalThis.document;
        else globalThis.document = saved;
    }
}

test('mtron-dom — an icon button carries its mark, its label and its click', () => {
    withDocument(() => {
        assert.equal(iconButton('no-such-icon'), null);
        let opened = null;
        const button = iconButton('docq', (ev) => { opened = ev; });
        assert.equal(button.tagName, 'button');
        assert.equal(button.type, 'button');
        assert.equal(button.className, 'icon-btn ic-docq');
        assert.equal(button.title, ICONS.docq.title);
        assert.equal(button.attributes['aria-label'], ICONS.docq.title);
        assert.equal(button.innerHTML, ICONS.docq.mark);
        const event = {preventDefault() {}, stopPropagation() {}};
        button.click(event);
        assert.equal(opened, event);
        const plain = iconButton('explain');
        assert.equal(plain.textContent, '?');
        assert.equal(plain.innerHTML, '', 'a textual mark is not markup');
    });
});

test('mtron-dom — a uri button opens the uri, its docs on alt-click', () => {
    withDocument(() => {
        const uri = f('/a');
        const calls = [];
        const button = toElement(uri, (value) => calls.push(value));
        assert.equal(button.className, 'obj-link');
        assert.equal(button.title, '/a · shift-click for a new tab · alt-click for ?docq');
        let prevented = 0;
        let stopped = 0;
        button.click({altKey: false, preventDefault() { prevented += 1; }, stopPropagation() { stopped += 1; }});
        button.click({altKey: true, preventDefault() {}, stopPropagation() {}});
        assert.deepEqual(calls.map(String), ['/a', '/a?docq'], 'the alt-click opens the address with ?docq added');
        assert.equal(prevented, 1);
        assert.equal(stopped, 1);
        assert.equal(toElement(uri, null, 'mine').className, 'mine');
        /* a uri with a query adds docq as a key of its own: /a?x=1?docq read x as 1?docq */
        const queried = [];
        toElement(f('/a?x=1'), (value) => queried.push(value)).click({altKey: true, preventDefault() {}, stopPropagation() {}});
        assert.equal(String(queried[0]), '/a?x=1&docq');
        assert.ok(queried[0].hasQ('docq') && queried[0].q('x') === '1', 'docq is a key, and x keeps its value');
    });
});
