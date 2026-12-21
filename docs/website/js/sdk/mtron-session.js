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
 * mtron-session — one websocket to a machine's /mtron route, as bin/wsplus speaks it:
 * one text frame is one expression, one reply frame is its answer, and the session
 * carries across frames.
 *
 *   const session = new Session(codecUrl('ws://ginger.local:8555/mtron', IN, OUT));
 *   session.request('1.plus(2)').then((text) => …);
 *
 * The frames carry no request id, so a session QUEUES its requests: the n-th answer is
 * the n-th request's. A request that times out CLOSES the socket — its answer may still
 * come, and on a live socket it would be taken as the next request's — and the next
 * request dials again. A socket that closes settles its request at once.
 *
 * No DOM: the WebSocket class is the global one unless the options name another.
 */
import { f } from './furi.js';

const OPEN = 1;

/* the endpoint a session dials: the base plus its codecs, ?in= what a frame is and ?out=
   what an answer is. `keep` leaves a codec the base already names (a ?ws= that picks its
   own); otherwise the pair replaces it. a MIME stays unescaped — the server matches the
   codec string literally, as wsplus writes it — and fURI leaves its '/' alone. */
function codecUrl(base, inMime, outMime, keep) {
    let uri = f(String(base));
    if (!keep) uri = uri.removeQ('in').removeQ('out');
    if (!uri.hasQ('in')) uri = uri.q('in', inMime || 'application/x-mtron');
    if (!uri.hasQ('out')) uri = uri.q('out', outMime || 'application/x-mtron-ui');
    return uri.toString();
}

/* a reply frame is text OR bytes: x-mtron answers in a text frame, x-mtron-ui (and the
   other binary serializations) in a binary one, which wsplus also decodes before it prints */
async function frameText(data) {
    if (typeof data === 'string') return data;
    if (typeof Blob !== 'undefined' && data instanceof Blob) return data.text();
    if (data instanceof ArrayBuffer || ArrayBuffer.isView(data)) return new TextDecoder().decode(data);
    return String(data);
}

class Session {
    /* options: connectTimeout (ms), WebSocket (the class to dial with), and onopen /
       onerror / onclose, told when THIS session's socket opens, fails or goes away */
    constructor(url, options) {
        const opts = options || {};
        this.url = url;
        this.connectTimeout = opts.connectTimeout || 5000;
        this.WebSocket = opts.WebSocket || globalThis.WebSocket;
        this.on = {open: opts.onopen, error: opts.onerror, close: opts.onclose};
        this.socket = null;
        this.opening = null;
        this.chain = Promise.resolve();
    }

    /* the open socket, dialing this.url when there is none */
    connect() {
        if (this.socket && this.socket.readyState === OPEN) return Promise.resolve(this.socket);
        if (this.opening) return this.opening;
        const url = this.url;
        const opening = new Promise((resolve, reject) => {
            const socket = new this.WebSocket(url);
            const timer = setTimeout(() => {
                socket.close();
                reject(new Error('cannot reach ' + url + ' in ' + this.connectTimeout / 1000 + ' s'));
            }, this.connectTimeout);
            socket.addEventListener('open', () => {
                clearTimeout(timer);
                this.socket = socket;
                if (this.on.open) this.on.open();
                resolve(socket);
            }, {once: true});
            socket.addEventListener('error', () => {
                clearTimeout(timer);
                if (this.on.error) this.on.error();
                reject(new Error('cannot reach ' + url));
            }, {once: true});
            socket.addEventListener('close', () => {
                if (this.socket !== socket) return;
                this.socket = null;
                if (this.on.close) this.on.close();
            }, {once: true});
        });
        this.opening = opening;
        const settle = () => {
            if (this.opening === opening) this.opening = null;
        };
        opening.then(settle, settle);
        return opening;
    }

    /* send one expression and answer its reply's text. timeoutMs 0 waits for as long as
       the socket lives (a chat answers when the model is done); the default is 15 s */
    request(text, timeoutMs) {
        const wait = timeoutMs === 0 ? 0 : (timeoutMs || 15000);
        const run = this.chain.then(() => this.connect()).then((socket) => new Promise((resolve, reject) => {
            let settled = false;
            let timer = null;
            const done = (error, value) => {
                if (settled) return;
                settled = true;
                clearTimeout(timer);
                socket.removeEventListener('message', receive);
                socket.removeEventListener('close', gone);
                socket.removeEventListener('error', gone);
                if (error) reject(error);
                else resolve(value);
            };
            const receive = (event) => {
                clearTimeout(timer);
                frameText(event.data).then((value) => done(null, value), (error) => done(error));
            };
            const gone = () => done(new Error('connection closed'));
            socket.addEventListener('message', receive);
            socket.addEventListener('close', gone);
            socket.addEventListener('error', gone);
            if (wait) timer = setTimeout(() => {
                done(new Error('no reply in ' + wait / 1000 + ' s'));
                socket.close();
            }, wait);
            socket.send(String(text));
        }));
        this.chain = run.catch(() => {
        });
        return run;
    }

    /* hang up; the next request dials this.url again (a codec change sets it first) */
    close() {
        const socket = this.socket;
        this.socket = null;
        if (socket) socket.close();
    }
}

export { Session, codecUrl, frameText };
