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
import { register, resolve, pollPanel } from '../ui/mtron-obj-panels.js';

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
