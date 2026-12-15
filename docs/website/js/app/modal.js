/* the obj modal: its host, its trail of objs looked at, its chrome and its resizable corner */
import { f } from '../sdk/furi.js';
import { deref } from '../sdk/obj_mtron_serializer.js';
import { line } from './console.js';
import { $, setDot } from './dom.js';
import { backObjCard, emptyObjCard, inspectObjCard, nestedObjCard, objCardTabTo, updateBack } from './obj-card.js';
import { mountPinnedObjCard } from './pinned.js';
import { active } from './state.js';

export let modalHost = null;
export const modalObjCard = emptyObjCard();

/* ── the obj modal's trail: ‹ [pick] › ────────────────────────────────────
   every object the modal shows is pushed onto a trail; the marks walk it and the pick
   jumps anywhere in it, so a chain of uri clicks can be retreated. it sits at the
   dialog's bottom LEFT (the actions row's far end) because history is navigation, not
   an action on the object in front of you. */
export const modalTrail = [];
export let modalAt = -1;

/* THE TRAIL OUTLIVES A REFRESH: the entries are addresses, not payloads (no raw is kept),
   so the whole history is a few hundred bytes in the browser's local store — the same
   place the console keeps its input history. */
export const MODAL_TRAIL_KEY = "metatron.modal.trail";
export const MODAL_TRAIL_MAX = 60;
/* the trail stores an address normalized (absent -> null), while a card's env may carry
   undefined: compare what the two spell, not the raw fields */
export const trailKey = (value) => (value == null || value === "" ? null : String(value));

export function loadTrail() {
    try {
        const saved = JSON.parse(localStorage.getItem(MODAL_TRAIL_KEY) || "null");
        if (!saved || !Array.isArray(saved.trail)) return;
        saved.trail.forEach((entry) => {
            if (entry && typeof entry === "object")
                modalTrail.push({
                    tid: entry.tid || null,
                    vid: entry.vid || null,
                    raw: "",
                    shortTid: entry.shortTid || null,
                    expr: entry.expr || null,
                    /* the tab the card was left on (panel, mtron, json, a panel's view) */
                    view: entry.view || null
                });
        });
        modalAt = Number.isInteger(saved.at) && saved.at >= 0 && saved.at < modalTrail.length
            ? saved.at
            : modalTrail.length - 1;
    } catch (ignored) {
    }
}

export function saveTrail() {
    try {
        localStorage.setItem(MODAL_TRAIL_KEY, JSON.stringify({
            at: modalAt,
            trail: modalTrail.slice(-MODAL_TRAIL_MAX).map((entry) => ({
                tid: entry.tid || null,
                vid: entry.vid || null,
                shortTid: entry.shortTid || null,
                expr: entry.expr || null,
                view: entry.view || null
            }))
        }));
    } catch (ignored) {
    }
}
export const modalNav = {prev: null, pick: null, next: null};
export const trailLabel = (env) => {
    const name = env.shortTid || env.label || (env.vid ? f(env.vid).asNode().name() : "") || env.tid || "obj";
    const at = env.vid ? String(env.vid) : (env.tid ? String(env.tid) : "");
    return at && at !== name ? name + "  ·  " + at : String(name);
};
/* THE MODAL TRAIL, ALSO ON THE SIDEBAR: the same stack the dialog's < [pick] > walks,
   laid out flat so a modal you left can be two clicks away while the page is on screen. */
export function paintHistory() {
    const list = $("#history-list");
    if (!list) return;
    list.textContent = "";
    modalTrail.forEach((entry, index) => {
        const row = document.createElement("button");
        row.type = "button";
        row.className = "sidepanel-history-row" + (index === modalAt ? " on" : "");
        row.title = entry.vid || entry.expr || entry.tid || "";
        const label = document.createElement("span");
        label.className = "sidepanel-history-label";
        label.textContent = entry.shortTid || entry.vid || entry.tid || String(index);
        row.appendChild(label);
        const mark = document.createElement("span");
        mark.className = "sidepanel-history-mark";
        mark.textContent = index === modalAt ? "●" : "";
        row.appendChild(mark);
        row.addEventListener("click", () => goModal(index));
        list.appendChild(row);
    });
    const count = $("#history-count");
    if (count) count.textContent = modalTrail.length ? String(modalTrail.length) : "";
    const section = $("#sidepanel-history");
    if (section) section.hidden = modalTrail.length === 0;
}

export function paintTrail() {
    if (!modalNav.pick) return;
    modalNav.pick.textContent = "";
    modalTrail.forEach((entry, index) => modalNav.pick.appendChild(new Option(trailLabel(entry), String(index))));
    modalNav.pick.value = String(Math.max(0, modalAt));
    modalNav.prev.disabled = modalAt <= 0;
    modalNav.next.disabled = modalAt < 0 || modalAt >= modalTrail.length - 1;
    paintHistory();
    saveTrail();
    modalNav.pick.disabled = modalTrail.length < 2;
}
/* THE TRAIL REMEMBERS THE VIEW, NOT ONLY THE ADDRESS: an entry records the tab its card was
   left on — panel, mtron, json, or a panel's own view (a space's [graph], a network's
   [topology]) — so ‹ and ›, the pick, and a trail restored from the store come back to the
   same view of the same object. Only the entry the card ACTUALLY shows may be written: a
   restored trail sits on an address with no card on screen yet, and its saved view must
   survive until it is opened. */
export function saveModalView() {
    const entry = modalTrail[modalAt];
    const shown = modalObjCard && modalObjCard.env;
    if (!entry || !shown) return;
    if (trailKey(shown.tid) !== trailKey(entry.tid) || trailKey(shown.vid) !== trailKey(entry.vid)
        || trailKey(shown.expr) !== trailKey(entry.expr)) return;
    entry.view = modalObjCard.tab || null;
    /* the tab is history too: it persists without waiting for the trail's next repaint */
    saveTrail();
}
export function rememberModal(env) {
    const last = modalTrail[modalAt];
    const same = last && trailKey(last.tid) === trailKey(env.tid)
        && trailKey(last.vid) === trailKey(env.vid) && trailKey(last.expr) === trailKey(env.expr);
    if (same) {
        /* reopening the object already on screen: an explicitly requested view wins,
           otherwise the entry keeps the view it was left on */
        if (env.view) last.view = env.view;
        return;
    }
    modalTrail.splice(modalAt + 1);
    modalTrail.push({tid: env.tid || null, vid: env.vid || null, raw: env.raw || "", shortTid: env.shortTid || null, expr: env.expr || null, view: env.view || null});
    if (modalTrail.length > MODAL_TRAIL_MAX) modalTrail.splice(0, modalTrail.length - MODAL_TRAIL_MAX);
    modalAt = modalTrail.length - 1;
    paintTrail();
}
export function goModal(index) {
    if (index < 0 || index >= modalTrail.length) return;
    saveModalView();
    modalAt = index;
    paintTrail();
    /* the entry IS the env, its `view` included: the card opens on the tab it was left on */
    inspectObjCard(modalObjCard, modalHost, modalTrail[index], {open: true});
}
export function wireModalTrail() {
    const dialog = $("#popup");
    const actions = dialog && dialog.querySelector(".actions");
    if (!actions) return;
    const nav = document.createElement("div");
    nav.className = "popup-nav";
    const prev = document.createElement("button");
    prev.type = "button";
    prev.className = "ghost popup-prev";
    prev.textContent = "\u2039";
    prev.title = "previous modal";
    const pick = document.createElement("select");
    pick.className = "popup-picks";
    pick.title = "modals you have looked at in this session";
    const next = document.createElement("button");
    next.type = "button";
    next.className = "ghost popup-next";
    next.textContent = "\u203a";
    next.title = "next modal";
    nav.appendChild(prev);
    nav.appendChild(pick);
    nav.appendChild(next);
    actions.insertBefore(nav, actions.firstChild);
    modalNav.prev = prev;
    modalNav.pick = pick;
    modalNav.next = next;
    prev.addEventListener("click", () => goModal(modalAt - 1));
    next.addEventListener("click", () => goModal(modalAt + 1));
    pick.addEventListener("change", () => goModal(Number(pick.value)));
    loadTrail();
    paintTrail();
}

export function inspectReference(env) {
    saveModalView();
    rememberModal(env);
    /* the entry remembers the view it was left in: a reopen lands on it unless the caller
       names a view (a [topology] door asks for its tab explicitly) */
    const entry = modalTrail[modalAt];
    const view = env.view || (entry && entry.view) || null;
    inspectObjCard(modalObjCard, modalHost, Object.assign({}, env, {view}), {open: true});
}

export function openNested(obj) {
    /* leaving the card for a nested object: the trail keeps the tab it was left on */
    saveModalView();
    nestedObjCard(modalObjCard, modalHost, obj);
}

export function popupBack() {
    backObjCard(modalObjCard, modalHost);
}

export function pinObjCard() {
    const env = modalObjCard.env;
    if (!env) return;
    const loaded = active.page.loadedGrid;
    const target = loaded && !loaded.hidden ? loaded : active.pinned;
    mountPinnedObjCard(env, {
        label: env.shortTid,
        view: modalObjCard.tab || "panel",
        instance: active,
        parent: target,
        close: true
    });
}

/* ── the obj modal's corner: drag it to make the dialog bigger ────────────
   the dialog is an overlay, so a resize only needs its width and height; the size is
   remembered per browser, because a person who enlarges an obj's card wants it that
   size next time too. the grip is created here, so a shell older than this script
   still gets one. */
export function wirePopupResize() {
    const dialog = $("#popup");
    if (!dialog) return;
    const KEY = "metatron.popup.size";
    const MIN_W = 360;
    const MIN_H = 220;
    const grip = document.createElement("div");
    grip.className = "popup-resize";
    grip.id = "popup-resize";
    grip.title = "drag to resize";
    grip.setAttribute("aria-hidden", "true");
    dialog.appendChild(grip);

    const clamp = (size) => ({
        w: Math.round(Math.max(MIN_W, Math.min(window.innerWidth - 16, size.w))),
        h: Math.round(Math.max(MIN_H, Math.min(window.innerHeight - 16, size.h)))
    });
    const apply = (size) => {
        if (!size || !size.w || !size.h) return;
        const fit = clamp(size);
        dialog.style.width = fit.w + "px";
        dialog.style.height = fit.h + "px";
        dialog.classList.add("sized");
    };
    try {
        apply(JSON.parse(localStorage.getItem(KEY) || "null"));
    } catch (ignored) {
    }

    /* a double-click on the grip returns the dialog to its own size (and forgets the
       stored one), so a drag is never a trap */
    grip.addEventListener("dblclick", (ev) => {
        ev.preventDefault();
        ev.stopPropagation();
        dialog.style.width = "";
        dialog.style.height = "";
        dialog.classList.remove("sized");
        try {
            localStorage.removeItem(KEY);
        } catch (ignored) {
        }
    });

    grip.addEventListener("pointerdown", (ev) => {
        if (ev.button !== 0) return;
        ev.preventDefault();
        ev.stopPropagation();
        const start = {x: ev.clientX, y: ev.clientY, w: dialog.offsetWidth, h: dialog.offsetHeight};
        grip.setPointerCapture(ev.pointerId);
        dialog.classList.add("resizing");
        dialog.dataset.resizing = "1";
        const move = (e) => {
            apply({w: start.w + (e.clientX - start.x), h: start.h + (e.clientY - start.y)});
        };
        const up = () => {
            dialog.classList.remove("resizing");
            delete dialog.dataset.resizing;
            dialog.dataset.resizedAt = String(Date.now());
            grip.removeEventListener("pointermove", move);
            grip.removeEventListener("pointerup", up);
            grip.removeEventListener("pointercancel", up);
            try {
                localStorage.setItem(KEY, JSON.stringify({w: dialog.offsetWidth, h: dialog.offsetHeight}));
            } catch (ignored) {
            }
        };
        grip.addEventListener("pointermove", move);
        grip.addEventListener("pointerup", up);
        grip.addEventListener("pointercancel", up);
    });
}

/* the dialog's own buttons, its backdrop and its close */
export function wireModalChrome() {
    modalHost.tabs.querySelectorAll(".popup-tab").forEach((button) => {
        button.addEventListener("click", () => objCardTabTo(modalObjCard, modalHost, button.dataset.tab));
    });
    $("#popup-back").addEventListener("click", popupBack);
    $("#popup-pin").addEventListener("click", pinObjCard);
    $("#popup-close").addEventListener("click", () => $("#popup").close());
    /* clicking the backdrop — outside the dialog's box — also closes it. NOT while the
       corner is being dragged, and not for the click that ENDS a drag: a release outside
       the box is a release, not a click-off (the two ends of a drag are one gesture) */
    $("#popup").addEventListener("click", (ev) => {
        const el = ev.currentTarget;
        /* the target says where the click STARTED: anything inside the dialog's content is
           not a click-off, even when the click itself re-rendered the dialog shorter and the
           old point now falls outside its box (that used to close it) */
        if (ev.target !== el) return;
        if (el.dataset.resizing) return;
        if (Date.now() - Number(el.dataset.resizedAt || 0) < 400) return;
        /* A CLICK JUST PAST THE EDGE IS NOT A VOTE TO CLOSE: the history keys sit at the
           panel's bottom-left corner, and a click a few pixels beyond them used to dismiss
           the panel. the box gets a 20px collar where a click still counts as inside. */
        const rect = el.getBoundingClientRect();
        const collar = 20;
        if (ev.clientX >= rect.left - collar && ev.clientX <= rect.right + collar
            && ev.clientY >= rect.top - collar && ev.clientY <= rect.bottom + collar) return;
        el.close();
    });
    $("#popup").addEventListener("close", () => {
        setDot($("#popup-dot"), "");
        /* a closed dialog is still in the document, so its panel would poll on unseen */
        if (modalObjCard.life) modalObjCard.life.abort();
        modalObjCard.history.forEach((state) => state.life && state.life.abort());
        modalObjCard.history = [];
        updateBack(modalObjCard, modalHost);
    });
    /* COPY THE DATA, NOT THE PIXELS: a panel view is rendered nodes, and its textContent
       has no separators between cells (a table came out as `stagesrewrite1.9…`). So a
       panel — and any tab with no text of its own — copies the object's own mtron text,
       which is the machine's spelling and pastes straight back into the console; the text
       views copy themselves. */
    $("#popup-copy").addEventListener("click", async () => {
        const button = $("#popup-copy");
        button.title = "copy the object's data (its mtron text)";
        const views = (modalObjCard && modalObjCard.views) || {};
        const tab = (modalObjCard && modalObjCard.tab) || "mtron";
        const view = tab === "json" && views.json ? views.json : views.mtron;
        /* the fallbacks are what actually reproduces the object: the expression it was
           opened with (a panel opened from `x.profile()` holds no shell text), then the
           address a read would use */
        const env = (modalObjCard && modalObjCard.env) || {};
        const text = (view && view.text != null && String(view.text).trim())
            ? String(view.text)
            : (env.expr ? String(env.expr) : (env.vid ? deref(env.vid) : ""));
        if (!text.trim()) {
            line("err", "nothing copyable in this view");
            return;
        }
        try {
            await navigator.clipboard.writeText(text);
            button.textContent = "copied";
            button.title = view && view.text ? "copied the " + (view === views.json ? "json" : "mtron") + " text" : "copied what reproduces this object";
        } catch (ignored) {
            line("err", "clipboard unavailable");
        }
        setTimeout(() => {
            button.textContent = "copy";
        }, 1200);
    });
}

/* the obj modal: its host (the dialog's parts), its trail, its chrome and its corner */
export function initModal() {
    modalHost = {
        dialog: $("#popup"),
        title: $("#popup-title"),
        at: $("#popup-at"),
        expr: $("#popup-expr"),
        tabs: $("#popup .popup-tabs"),
        out: $("#popup-out"),
        dot: $("#popup-dot"),
        back: $("#popup-back"),
        openObject: (obj) => openNested(obj)
    };
    wireModalTrail();
    wireModalChrome();
    wirePopupResize();
}
