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
import { parse, deref, angleQuoted } from '../sdk/obj_mtron_serializer.js';
import { codecUrl, frameText } from '../sdk/mtron-session.js';

// An explicitly opened page wins on a fresh connection. A named snapshot owns its layout.
export function useBrowserLayout(hasServerPage, explicit, snapshot) {
    return !snapshot && (explicit || !hasServerPage);
}

export function cardKey(vid) {
    if (/^[A-Za-z0-9_-]+$/.test(vid) && !vid.startsWith("v_")) return vid;
    return "v_" + Array.from(new TextEncoder().encode(vid), (b) => b.toString(16).padStart(2, "0")).join("");
}

// The delivery connection receives ordinary correlated to() instructions. Only the session
// notification is accepted here. All state travels as objs on the ordinary metatron reader.
export function notification(text) {
    const reply = parse(text);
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

export function openSession(endpoint, evaluate, receive, report, snapshot) {
    const url = new URL(codecUrl(endpoint, "application/x-mtron", "application/x-mtron"));
    url.pathname = url.pathname.replace(/[^/]*$/, "portal");
    // A UUID also works on LAN HTTP origins where randomUUID() isn't exposed.
    const bytes = crypto.getRandomValues(new Uint8Array(16));
    bytes[6] = (bytes[6] & 15) | 64;
    bytes[8] = (bytes[8] & 63) | 128;
    const hex = Array.from(bytes, b => b.toString(16).padStart(2, "0")).join("");
    const id = [hex.slice(0,8), hex.slice(8,12), hex.slice(12,16), hex.slice(16,20), hex.slice(20)].join("-");
    url.search += "&session=" + id;
    if (snapshot) url.search += "&snapshot=" + encodeURIComponent(snapshot);
    const address = "/portal/session/" + id;
    const socket = new WebSocket(url);
    let pending = false;
    let reading = false;
    async function refresh() {
        pending = true;
        if (reading) return;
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
    socket.addEventListener("open", () => socket.send(deref(address)));
    socket.addEventListener("message", async event => {
        try {
            const text = await frameText(event.data);
            const message = notification(text);
            if (opening && !message) {
                const state = parse(text);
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
    return {address, socket, refresh};
}
