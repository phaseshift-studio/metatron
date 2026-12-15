/* action links: an expression and the surface it lands on (?mtron=…&at=…) */
import * as MtronEnvelope from '../sdk/mtron-envelope.js';
import { evaluateThen, line, run } from './console.js';
import { $ } from './dom.js';
import { modalHost, modalObjCard } from './modal.js';
import { inspectObjCard, objCardDot, resetObjCard, setObjCardView } from './obj-card.js';
import { active } from './state.js';

/* ── actions: an expression and the surface it lands on ──────────────────
   the console's url protocol, carried on any page: ?mtron=<expr>&at=<surface>.
   every clickable action renders as a real anchor, so copy-link works. */
export const SURFACES = {
    "web/console": (action) => run(action.expr),
    "popup": (action) => showPopup(action)
};

export function act(expr, at) {
    expr = String(expr || "").trim();
    if (!expr) return;
    const surface = at && SURFACES[at] ? at : "web/console";
    if (at && !SURFACES[at]) line("sys", "unknown at=" + at + " — using web/console");
    SURFACES[surface]({expr: expr, at: surface});
    if (surface === "web/console")
        $("#console-card").scrollIntoView({behavior: "smooth", block: "center"});
}

export function actionHref(expr, at) {
    const url = new URL(location.href);
    url.searchParams.delete("mtron");
    url.searchParams.delete("at");
    url.searchParams.set("mtron", expr);
    if (at && at !== "web/console") url.searchParams.set("at", at);
    return url.pathname + url.search + url.hash;
}

export function actionLink(label, expr, at, cls) {
    const anchor = document.createElement("a");
    anchor.className = "act" + (cls ? " " + cls : "");
    anchor.href = actionHref(expr, at);
    anchor.dataset.act = "1";
    anchor.dataset.expr = expr;
    anchor.dataset.at = at || "web/console";
    anchor.textContent = label;
    anchor.title = "mtron: " + expr + "   →   at=" + (at || "web/console");
    return anchor;
}

export function showPopup(action) {
    const host = modalHost;
    resetObjCard(modalObjCard, host, false);
    if (host.title) host.title.textContent = "result";
    if (host.at) host.at.textContent = "at=" + action.at;
    if (host.expr) host.expr.textContent = "mtron> " + action.expr;
    setObjCardView(modalObjCard, host, "mtron", "evaluating…", "sys");
    objCardDot(host, "busy");
    if (!host.dialog.open) host.dialog.showModal();
    evaluateThen(action.expr).then((result) => {
        const env = MtronEnvelope.parse(result);
        objCardDot(host, "up");
        inspectObjCard(modalObjCard, host, env || {raw: result}, {open: true, expr: "mtron> " + action.expr});
    }).catch((error) => {
        objCardDot(host, "bad");
        setObjCardView(modalObjCard, host, "mtron", "!!! " + (error && error.message ? error.message : String(error)), "err");
    });
}


export function cleanActionParams() {
    const url = new URL(location.href);
    url.searchParams.delete("mtron");
    url.searchParams.delete("at");
    history.replaceState(null, "", url.pathname + url.search + url.hash);
}

export function showPending(expr, at) {
    if (!active) return;
    const bar = active.pending;
    bar.hidden = false;
    active.pendingExpr.textContent = expr;
    active.pendingAt.textContent = "→ at=" + (at || "web/console");
    bar.querySelector("#pending-run").onclick = () => {
        bar.hidden = true;
        cleanActionParams();
        act(expr, at);
    };
    bar.querySelector("#pending-dismiss").onclick = () => {
        bar.hidden = true;
        cleanActionParams();
    };
}

/* every action link on the page runs where its anchor says */
export function installActions() {
    document.addEventListener("click", (ev) => {
        const anchor = ev.target && ev.target.closest ? ev.target.closest("a[data-act]") : null;
        if (!anchor) return;
        if (ev.button !== 0 || ev.metaKey || ev.ctrlKey || ev.shiftKey || ev.altKey) return;
        ev.preventDefault();
        act(anchor.dataset.expr, anchor.dataset.at);
    });
}
