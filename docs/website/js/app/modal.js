/* the obj modal: its host, its trail of objs looked at, its chrome and its resizable corner */
import { f } from '../sdk/furi.js';
import { deref } from '../sdk/obj_mtron_serializer.js';
import { line } from './console.js';
import { $, setDot } from './dom.js';
import { backObjCard, emptyObjCard, inspectObjCard, nestedObjCard, objCardTabTo, renderObjCard, resetObjCard, setObjCardChrome, setObjCardView, syncObjCardTabs, updateBack } from './obj-card.js';
import { mountPinnedObjCard } from './pinned.js';
import { active } from './state.js';

export let modalHost = null;
export let modalObjCard = emptyObjCard();

/* ── the obj modal's trail: ‹ [pick] › ────────────────────────────────────
   each tab has its own trail; the marks walk the active tab's trail and the pick jumps
   anywhere in it, so a chain of uri clicks can be retreated. it sits at the dialog's
   bottom LEFT (the actions row's far end) because history is navigation, not an action
   on the object in front of you. modalTrail/modalAt are the active tab's trail/where. */
export let modalTrail = [];
export let modalAt = -1;

/* ── the modal's open cards: one browser-like tab per card ────────────────
   one tab is the old single-card modal; a second one shows the strip at the dialog's top.
   the active tab's card is modalObjCard, its trail is modalTrail, and its chrome is the
   shared host's. switching tabs only swaps state: each card's DOM node and AbortController
   stay alive. a closed dialog keeps its tabs (click off, come back). tabs live only in
   this page session; each is a plain {id, card, trail, at} record, so persisting them to a
   space later is just serialising those records and rehydrating the cards. */
export const modalTabs = [];
let nextModalTabId = 1;
let activeModalTabId = 0;
let clickShift = false;
let clickModifiersInstalled = false;
const firstTab = {id: nextModalTabId++, card: modalObjCard, trail: modalTrail, at: modalAt};
modalTabs.push(firstTab);
activeModalTabId = firstTab.id;

export function activeModalTab() {
    return modalTabs.find((tab) => tab.id === activeModalTabId) || modalTabs[0];
}

/* a click's modifiers are read in the capture phase, before any handler opens a card; the
   flag clears after the dispatch so a programmatic open is never treated as shift-clicked */
export function installModalClickModifiers() {
    if (clickModifiersInstalled) return;
    clickModifiersInstalled = true;
    document.addEventListener("click", (ev) => {
        clickShift = !!ev.shiftKey;
        setTimeout(() => {
            clickShift = false;
        }, 0);
    }, true);
}

export function clickOpensNewTab() {
    return clickShift;
}

/* THE TRAIL OUTLIVES A REFRESH: the entries are addresses, not payloads (no raw is kept),
   so the whole history is a few hundred bytes in the browser's local store — the same
   place the console keeps its input history. */
export const MODAL_TRAIL_KEY = "metatron.modal.trail";
export const MODAL_TRAIL_MAX = 60;
/* the trail stores an address normalized (absent -> null), while a card's env may carry
   undefined: compare what the two spell, not the raw fields */
export const trailKey = (value) => (value == null || value === "" ? null : String(value));

function syncActiveTabAt() {
    const tab = activeModalTab();
    if (tab) tab.at = modalAt;
}

/* the shared dialog's title/at/expr belongs to the active card: save it into that card's
   chrome before a switch, restore it when the tab comes back */
export function saveModalChrome() {
    if (!modalHost) return;
    const tab = activeModalTab();
    if (!tab) return;
    const card = tab.card;
    if (!card.chrome) card.chrome = {title: "", at: "", expr: ""};
    if (modalHost.title) card.chrome.title = modalHost.title.textContent || "";
    if (modalHost.at) card.chrome.at = modalHost.at.textContent || "";
    if (modalHost.expr) card.chrome.expr = modalHost.expr.textContent || "";
    tab.at = modalAt;
}

function restoreModalChrome(tab) {
    if (!modalHost) return;
    const card = tab.card || {};
    const chrome = card.chrome || {};
    if (modalHost.title) modalHost.title.textContent = chrome.title || "";
    if (modalHost.at) modalHost.at.textContent = chrome.at || "";
    if (modalHost.expr) modalHost.expr.textContent = chrome.expr || "";
    if (modalHost.dot) setDot(modalHost.dot, card.dot || "");
}

function newModalTab() {
    const tab = {id: nextModalTabId++, card: emptyObjCard(), trail: [], at: -1};
    modalTabs.push(tab);
    return tab;
}

function setActiveModalTab(tab) {
    activeModalTabId = tab.id;
    modalObjCard = tab.card;
    modalTrail = tab.trail;
    modalAt = tab.at;
    restoreModalChrome(tab);
    if (modalHost) {
        syncObjCardTabs(modalHost, modalObjCard);
        renderObjCard(modalObjCard, modalHost);
        updateBack(modalObjCard, modalHost);
        paintTrail();
    }
    renderModalTabs();
}

export function activateModalTab(tab) {
    if (!tab) return tab;
    if (tab.id !== activeModalTabId) {
        saveModalView();
        saveModalChrome();
        setActiveModalTab(tab);
    }
    return tab;
}

/* open a card in the active tab or, when asked, a fresh tab; the caller inspects into the
   returned (now active) card */
export function beginModalCard(newTab) {
    saveModalView();
    saveModalChrome();
    const current = activeModalTab();
    if (newTab && current && current.card.env) {
        const tab = newModalTab();
        setActiveModalTab(tab);
    }
    return modalObjCard;
}

export function closeModalTab(tab) {
    const index = modalTabs.indexOf(tab);
    if (index < 0 || modalTabs.length <= 1) return;
    const wasActive = tab.id === activeModalTabId;
    if (tab.card.life) tab.card.life.abort();
    tab.card.history.forEach((state) => state.life && state.life.abort());
    tab.card.history = [];
    if (!wasActive) {
        modalTabs.splice(index, 1);
        renderModalTabs();
        return;
    }
    const next = modalTabs[index + 1] || modalTabs[index - 1];
    modalTabs.splice(index, 1);
    setActiveModalTab(next);
}

function tabLabel(tab) {
    const card = tab.card || {};
    const env = card.env;
    const chrome = card.chrome || {};
    return (env && (env.shortTid || env.tid)) || chrome.title || "value";
}

export function renderModalTabs() {
    if (!modalHost || !modalHost.cardTabs) return;
    const strip = modalHost.cardTabs;
    const shown = modalTabs.length > 1;
    strip.hidden = !shown;
    strip.textContent = "";
    if (!shown) return;
    modalTabs.forEach((tab) => {
        const active = tab.id === activeModalTabId;
        const item = document.createElement("div");
        item.className = "popup-card-item" + (active ? " on" : "");
        item.setAttribute("role", "presentation");
        const button = document.createElement("button");
        button.type = "button";
        button.className = "popup-card-tab";
        button.setAttribute("role", "tab");
        button.setAttribute("aria-selected", String(active));
        button.textContent = tabLabel(tab);
        button.title = (tab.card && tab.card.chrome && tab.card.chrome.at)
            || (tab.card && tab.card.env && tab.card.env.vid) || tabLabel(tab);
        button.addEventListener("click", () => activateModalTab(tab));
        const close = document.createElement("button");
        close.type = "button";
        close.className = "popup-card-close";
        close.title = "close tab";
        close.setAttribute("aria-label", "close " + tabLabel(tab));
        close.textContent = "×";
        close.addEventListener("click", (ev) => {
            ev.stopPropagation();
            closeModalTab(tab);
        });
        item.appendChild(button);
        item.appendChild(close);
        strip.appendChild(item);
    });
}

export function refreshModalTabs() {
    saveModalChrome();
    renderModalTabs();
}

/* the page's + launcher opens the modal without an object: if no card is open it shows a
   plain starting state (the trail stays reachable); otherwise it brings the active tab
   back with its panel and tab set intact */
export function openObjModal() {
    if (!modalHost || !modalHost.dialog) return;
    const current = activeModalTab();
    if (!current || !current.card.env) {
        const filled = modalTabs.find((candidate) => candidate.card && candidate.card.env);
        if (filled) {
            setActiveModalTab(filled);
        } else {
            resetObjCard(modalObjCard, modalHost, false);
            setObjCardChrome(modalObjCard, modalHost, {title: "obj", at: "", expr: ""});
            setObjCardView(modalObjCard, modalHost, "mtron",
                "no object open — pick one from the trail or click an object on the page", "sys");
            renderObjCard(modalObjCard, modalHost);
            renderModalTabs();
        }
    }
    if (!modalHost.dialog.open) modalHost.dialog.showModal();
}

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
        syncActiveTabAt();
    } catch (ignored) {
    }
}

/* the stored trail is its tail (MODAL_TRAIL_MAX entries) and the cursor is stored against
   that tail, so a trail longer than the limit restores on the entry the card was on */
export function trailSnapshot(trail, at) {
    const entries = Array.isArray(trail) ? trail : [];
    const start = Math.max(0, entries.length - MODAL_TRAIL_MAX);
    const cursorAt = Number.isInteger(at) ? at : entries.length - 1;
    const cursor = entries.length ? Math.min(entries.length - start - 1, Math.max(0, cursorAt - start)) : -1;
    return {
        at: cursor,
        trail: entries.slice(start).map((entry) => ({
            tid: entry.tid || null,
            vid: entry.vid || null,
            shortTid: entry.shortTid || null,
            expr: entry.expr || null,
            view: entry.view || null
        }))
    };
}

export function saveTrail() {
    try {
        localStorage.setItem(MODAL_TRAIL_KEY, JSON.stringify(trailSnapshot(modalTrail, modalAt)));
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
    syncActiveTabAt();
    paintTrail();
}
export function goModal(index) {
    if (index < 0 || index >= modalTrail.length) return;
    saveModalView();
    modalAt = index;
    syncActiveTabAt();
    paintTrail();
    /* the entry IS the env, its `view` included: the card opens on the tab it was left on */
    inspectObjCard(modalObjCard, modalHost, modalTrail[index], {open: true});
    refreshModalTabs();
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

function sameModalEnv(a, b) {
    return !!a && !!b
        && trailKey(a.tid) === trailKey(b.tid)
        && trailKey(a.vid) === trailKey(b.vid)
        && trailKey(a.expr) === trailKey(b.expr);
}

export function inspectReference(env, options) {
    const wantNew = options && options.newTab !== undefined ? !!options.newTab : clickOpensNewTab();
    const current = activeModalTab();
    /* clicking the card already on screen again just brings it back (a click-off must not
       throw away the panel it left behind) */
    if (!wantNew && current && current.card.env && sameModalEnv(current.card.env, env)) {
        saveModalView();
        rememberModal(env);
        const view = (options && options.view) || env.view;
        if (view) objCardTabTo(modalObjCard, modalHost, view);
        if (modalHost && modalHost.dialog && !modalHost.dialog.open) modalHost.dialog.showModal();
        refreshModalTabs();
        return;
    }
    beginModalCard(wantNew);
    rememberModal(env);
    /* the entry remembers the view it was left in: a reopen lands on it unless the caller
       names a view (a [topology] door asks for its tab explicitly) */
    const entry = modalTrail[modalAt];
    const view = (options && options.view) || env.view || (entry && entry.view) || null;
    inspectObjCard(modalObjCard, modalHost, Object.assign({}, env, {view}), {
        open: true,
        expr: options && options.expr
    });
    refreshModalTabs();
}

function modalObjectEnv(obj) {
    return {
        tid: obj.tid,
        vid: obj.vid,
        raw: obj.raw,
        shortTid: obj.shortTid,
        isType: obj.isType,
        /* the envelope's read of the value's base rides along: it is what hands an
           unregistered rec type to the default rec panel */
        base: obj.base
    };
}

export function openNested(obj, options) {
    const env = modalObjectEnv(obj);
    if (options && options.newTab) {
        inspectReference(env, {newTab: true, expr: "nested " + obj.tid});
        return;
    }
    if (!modalObjCard.env) {
        inspectReference(env, {expr: "nested " + obj.tid});
        return;
    }
    /* leaving the card for a nested object: the trail keeps the tab it was left on */
    saveModalView();
    nestedObjCard(modalObjCard, modalHost, obj);
    refreshModalTabs();
}

export function popupBack() {
    backObjCard(modalObjCard, modalHost);
    refreshModalTabs();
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
    /* CLICKING OFF HIDES THE MODAL, IT DOES NOT TEAR DOWN ITS TABS: the active panel keeps
       its DOM and its AbortController, and the tab set comes back when any card is opened */
    $("#popup").addEventListener("close", () => {
        saveModalView();
        saveModalChrome();
        renderModalTabs();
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
        cardTabs: $("#popup-card-tabs"),
        out: $("#popup-out"),
        dot: $("#popup-dot"),
        back: $("#popup-back"),
        openObject: (obj, options) => openNested(obj, options)
    };
    installModalClickModifiers();
    wireModalTrail();
    wireModalChrome();
    wirePopupResize();
    const launcher = $("#modal-launcher");
    if (launcher) launcher.addEventListener("click", openObjModal);
    renderModalTabs();
}
