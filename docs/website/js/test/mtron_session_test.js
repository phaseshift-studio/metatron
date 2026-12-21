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
import { Session, codecUrl, frameText } from '../sdk/mtron-session.js';

/* a machine on the other end of a socket: it opens when told, records what it was sent,
   and answers (or not) when the test says so */
class Wire extends EventTarget {
    constructor(url) {
        super();
        this.url = url;
        this.readyState = 0;
        this.sent = [];
        Wire.sockets.push(this);
        if (Wire.autoOpen) queueMicrotask(() => this.open());
    }

    open() {
        this.readyState = 1;
        this.dispatchEvent(new Event('open'));
    }

    send(text) {
        if (this.readyState !== 1) throw new Error('send on a socket that is not open');
        this.sent.push(text);
        if (Wire.echo) queueMicrotask(() => this.reply(Wire.echo(text)));
    }

    reply(data) {
        if (this.readyState !== 1) return;   // a closed socket delivers nothing
        const event = new Event('message');
        event.data = data;
        this.dispatchEvent(event);
    }

    close() {
        if (this.readyState >= 2) return;
        this.readyState = 2;
        queueMicrotask(() => {
            this.readyState = 3;
            this.dispatchEvent(new Event('close'));
        });
    }
}

function fresh(options) {
    Wire.sockets = [];
    Wire.autoOpen = true;
    Wire.echo = null;
    return new Session('ws://ginger.local:8555/mtron', Object.assign({WebSocket: Wire}, options));
}

const tick = () => new Promise((resolve) => setTimeout(resolve, 0));
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test('session — each answer goes to the request that sent it, in order', async () => {
    const session = fresh();
    Wire.echo = (text) => 'answer to ' + text;
    const replies = await Promise.all(['1.plus(2)', '*</usr/dr>', 'sys_stat()'].map((expr) => session.request(expr)));
    assert.deepEqual(replies, ['answer to 1.plus(2)', 'answer to *</usr/dr>', 'answer to sys_stat()']);
    assert.equal(Wire.sockets.length, 1, 'one socket carries the whole queue');
});

test('session — a request waits for the answer before the next is sent', async () => {
    const session = fresh();
    const first = session.request('first');
    const second = session.request('second');
    await tick();
    const wire = Wire.sockets[0];
    assert.deepEqual(wire.sent, ['first'], 'the second frame waits behind the first answer');
    wire.reply('one');
    assert.equal(await first, 'one');
    await tick();
    assert.deepEqual(wire.sent, ['first', 'second']);
    wire.reply('two');
    assert.equal(await second, 'two');
});

test('session — a timed-out request closes its socket, so its late answer never reaches the next request', async () => {
    const session = fresh();
    const slow = session.request('slow()', 20);
    await assert.rejects(slow, /no reply in 0.02 s/);
    const old = Wire.sockets[0];
    const next = session.request('fast()', 200);
    await tick();
    old.reply('the answer to slow()');   // the machine finally answers the first frame
    const wire = Wire.sockets[1];
    assert.ok(wire, 'the next request dials a new socket');
    assert.deepEqual(wire.sent, ['fast()']);
    wire.reply('the answer to fast()');
    assert.equal(await next, 'the answer to fast()');
});

test('session — a socket that closes mid-request settles it at once, and the next request dials again', async () => {
    const session = fresh();
    const pending = session.request('sys_stat()', 10000);
    await tick();
    Wire.sockets[0].close();   // the machine drops the connection instead of answering
    await assert.rejects(pending, /connection closed/);
    Wire.echo = () => 'back';
    assert.equal(await session.request('1'), 'back');
    assert.equal(Wire.sockets.length, 2);
});

test('session — a socket that never opens fails its request after the connect timeout, and the queue moves on', async () => {
    const session = fresh({connectTimeout: 20});
    Wire.autoOpen = false;
    const stuck = session.request('1');
    const after = session.request('2');
    await assert.rejects(stuck, /cannot reach ws:\/\/ginger.local:8555\/mtron in 0.02 s/);
    assert.equal(Wire.sockets[0].readyState >= 2, true, 'the half-open socket is hung up');
    await tick();
    Wire.sockets[1].open();
    await tick();
    Wire.sockets[1].reply('2');
    assert.equal(await after, '2');
});

test('session — an unreachable machine fails the request, it does not hang it', async () => {
    const session = fresh();
    Wire.autoOpen = false;
    const pending = session.request('1');
    await tick();
    Wire.sockets[0].dispatchEvent(new Event('error'));
    await assert.rejects(pending, /cannot reach/);
});

test('session — timeout 0 waits for as long as the socket lives', async () => {
    const session = fresh();
    const chat = session.request('@dr.chat("hello")', 0);
    await pause(40);   // longer than any timer the other tests use
    Wire.sockets[0].reply('hi');
    assert.equal(await chat, 'hi');
});

test('session — open, error and close are told once each, and only for the socket in use', async () => {
    const told = [];
    const session = fresh({onopen: () => told.push('open'), onclose: () => told.push('close')});
    Wire.echo = () => 'ok';
    await session.request('1');
    session.close();   // a codec change hangs up on purpose: no "closed" for that
    await tick();
    await session.request('2');
    Wire.sockets[1].close();
    await tick();
    assert.deepEqual(told, ['open', 'open', 'close']);
});

test('frameText — a binary reply frame answers its text', async () => {
    const bytes = new TextEncoder().encode('machine::[name=>ginger]');
    assert.equal(await frameText('text'), 'text');
    assert.equal(await frameText(bytes.buffer), 'machine::[name=>ginger]');
    assert.equal(await frameText(bytes), 'machine::[name=>ginger]');
    assert.equal(await frameText(new Blob([bytes])), 'machine::[name=>ginger]');
});

test('codecUrl — the pair replaces any codecs the base names, unless asked to keep them', () => {
    const IN = 'application/x-mtron';
    assert.equal(codecUrl('ws://ginger.local:8555/mtron', IN, 'application/json'),
        'ws://ginger.local:8555/mtron?out=application/json&in=application/x-mtron');
    assert.equal(codecUrl('ws://ginger.local:8555/mtron?out=application/json', IN, 'application/x-mtron'),
        'ws://ginger.local:8555/mtron?out=application/x-mtron&in=application/x-mtron');
    assert.equal(codecUrl('ws://ginger.local:8555/mtron?out=application/json', IN, 'application/x-mtron', true),
        'ws://ginger.local:8555/mtron?out=application/json&in=application/x-mtron');
    assert.equal(codecUrl('wss://[::1]:8555/mtron?clientq=me', IN, IN),
        'wss://[::1]:8555/mtron?out=application/x-mtron&in=application/x-mtron&clientq=me');
    assert.equal(codecUrl('ws://ginger.local:8555/mtron'),
        'ws://ginger.local:8555/mtron?out=application/x-mtron-ui&in=application/x-mtron', 'the console default');
});
