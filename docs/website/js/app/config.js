/* the shell's configuration: the url's parameters, the <meta> knobs, the page's own machine and the machine the page boots on. node has no location or document, so every read of them is guarded */
import { f } from '../sdk/furi.js';

/* ── configuration ─────────────────────────────────────────────────────── */
export const params = new URLSearchParams(globalThis.location ? location.search : "");
export const metaContent = (name) => {
    const el = globalThis.document ? document.querySelector('meta[name="' + name + '"]') : null;
    return el ? el.content || "" : "";
};
export const host = (globalThis.location && location.hostname) || "localhost";
export const secure = !!globalThis.location && location.protocol === "https:";

/* this page's own machine: the roster is read here, and it is the machine the
   "local" link returns to. everything else — the page object, the data, the
   console — belongs to the instance a tab stands for. */
export const localBase = f().scheme(secure ? "wss" : "ws").host(host).port(8555).path(["mtron"]).toString();

/* the machine the page boots on: ?ws= (or the meta tag), else this machine.
   activating a tab rewrites ?ws=, so a reload reopens the same machine. */
export const bootBase = params.get("ws") || metaContent("metatron:ws") || localBase;

/* a url as the page reads it: a relative one against the page's own address, an absolute one as it stands (node has
   no page address, and an endpoint or a page's address is absolute anyway) */
export function urlOf(text) {
    return globalThis.location ? new URL(text, location.href) : new URL(text);
}
