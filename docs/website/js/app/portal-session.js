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
import { fromJSON, noobj } from '../sdk/mtron-obj.js';
import { parse, deref, angleQuoted } from '../sdk/obj_mtron_serializer.js';
import { codecUrl, frameText } from '../sdk/mtron-session.js';

/* a frame of the portal's socket as the obj it is: the socket answers application/x-mtron+json, the one format the
   portal reads (Marko, 2026-12-15); a frame that is no JSON is noobj */
export function decodeFrame(text) {
    try {
        return fromJSON(JSON.parse(text));
    } catch (ignored) {
        return noobj;
    }
}

export function cardKey(vid) {
    if (/^[A-Za-z0-9_-]+$/.test(vid) && !vid.startsWith("v_")) return vid;
    return "v_" + Array.from(new TextEncoder().encode(vid), (b) => b.toString(16).padStart(2, "0")).join("");
}

// The delivery connection receives ordinary correlated to() instructions, decoded. Only the session
// notification is accepted here. All state travels as objs on the ordinary metatron reader.
export function notification(reply) {
    if (!reply.isInst() || reply.name().name() !== "reply") return null;
    const tag = reply.arg(1);
    if (!tag.isUri() || !/^0x[0-9a-f]+$/i.test(String(tag.js))) return null;
    const steps = reply.arg(0).insts();
    const changed = steps.length === 2 && steps[0].name().name() === "start"
        && steps[0].arg(0).isBool() && steps[0].arg(0).js === true
        && steps[1].name().name() === "to" && steps[1].arg(0).isUri()
        && String(steps[1].arg(0).js) === "/session";
    return { changed, answer: String(changed) + "@" + angleQuoted(String(tag.js)) };
}

/* `evaluate` answers an expression's x-mtron text (the data session's), and `decode` reads a frame of this socket:
   the page names it as the machine does (readers.js decodeOn), so its first snapshot and every later one read alike */
export function openSession(endpoint, evaluate, receive, report, snapshot, decode = (text) => Promise.resolve(decodeFrame(text))) {
    const url = new URL(codecUrl(endpoint, "application/x-mtron", "application/x-mtron+json"));
    url.pathname = url.pathname.replace(/[^/]*$/, "portal");
    if (snapshot) url.search += "&snapshot=" + encodeURIComponent(snapshot);
    let address;
    const socket = new WebSocket(url);
    let pending = false;
    let reading = false;
    async function refresh() {
        pending = true;
        if (opening || reading) return;
        reading = true;
        try {
            while (pending && socket.readyState === 1) {
                pending = false;
                const snapshot = parse(await evaluate(deref(address) + "-<[page=> >>page,card=> >>card]"));
                if (socket.readyState === 1 && snapshot.isRec()) await receive(snapshot, address);
            }
        } catch (error) {
            report(error);
        } finally {
            reading = false;
        }
    }
    let opening = true;
    socket.addEventListener("message", async event => {
        try {
            const text = await frameText(event.data);
            const state = await decode(text);
            const message = notification(state);
            if (opening && !message) {
                if (!address) {
                    if (!state.isUri() || !/^\/(?:[^/?#<>]+\/)*session\/[0-9a-f]{5}$/.test(String(state.js)))
                        throw new Error("invalid portal session address");
                    address = String(state.js);
                    socket.send(deref(address));
                    return;
                }
                if (!state.isRec()) throw new Error("portal session did not open: " + text);
                await receive(state, address);
                opening = false;
                if (pending) refresh();
                return;
            }
            if (message && socket.readyState === 1) {
                socket.send(message.answer);
                if (message.changed && opening) pending = true;
                else if (message.changed) refresh();
            }
        } catch (error) { report(error); }
    });
    return {get address() { return address; }, socket, refresh};
}
