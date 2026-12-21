/* the object card: one algorithm for the dialog and a pinned card, and the api a panel is mounted with */
import { f } from '../sdk/furi.js';
import * as MtronEnvelope from '../sdk/mtron-envelope.js';
import { deref, parse as parseValue, plain } from '../sdk/obj_mtron_serializer.js';
import * as MtronObjPanels from '../ui/mtron-obj-panels.js';
import { setDot } from './dom.js';
import { paint } from './highlight.js';
import { activateEndpoint, rememberFrame } from './instances.js';
import { inspectReference, modalObjCard, saveModalView } from './modal.js';
import { apartReaders, evalJsonOn, evalMtronOn, evaluateDataOn, readAsOn, readJsonOn, readPrettyOn } from './readers.js';
import { active } from './state.js';

/* ── the object card ──────────────────────────────────────────────────────
   one algorithm, two hosts: the dialog (expression line, copy, close) and a
   pinned card (title left, vid right, unpin). the card owns its views and
   reads; the codecs are shared. */
export function emptyObjCard() {
    return {
        views: {},
        tab: "mtron",
        env: null,
        prettyLoaded: false,
        jsonLoaded: false,
        objPanel: null,
        /* the views a panel declares (a space's graph): tab name -> factory, mounted lazily */
        panelViews: null,
        panelApi: null,
        viewLoaded: {},
        /* the mounted panel's lifetime: its polls and listeners end when this aborts */
        life: null,
        history: [],
        /* the chrome a card shows in its host (a tab switch restores it) */
        chrome: {title: "", at: "", expr: ""},
        dot: ""
    };
}

/* pinned card root -> its objCard, so a card that leaves the page can end its panel */
export const CARDS = new WeakMap();

export function objCardButton(host, tab) {
    return host.tabs.querySelector('[data-tab="' + tab + '"]');
}

/* a card reads from the instance that owns it: a page's cards from their own
   machine (they may mount while another instance is active), the dialog's from
   whichever machine is active when it opens. */
export function instanceOf(host) {
    return (host && host.instance) || active;
}

/* the shared modal host frames only the active tab; a background card keeps its own state
   silently. pinned cards have no dialog, so their host is always their own. */
function hostActive(objCard, host) {
    return !host || !host.dialog || objCard === modalObjCard;
}

/* the title/at/expr a card shows are its own data: the host paints them only for the active
   modal tab, and a tab switch restores them from the card instead of the shared chrome */
export function setObjCardChrome(objCard, host, chrome) {
    if (!objCard) return;
    if (!objCard.chrome) objCard.chrome = {title: "", at: "", expr: ""};
    if (chrome && chrome.title !== undefined) objCard.chrome.title = chrome.title;
    if (chrome && chrome.at !== undefined) objCard.chrome.at = chrome.at;
    if (chrome && chrome.expr !== undefined) objCard.chrome.expr = chrome.expr;
    if (!host || !hostActive(objCard, host)) return;
    if (chrome && chrome.title !== undefined && host.title) host.title.textContent = chrome.title;
    if (chrome && chrome.at !== undefined && host.at) host.at.textContent = chrome.at;
    if (chrome && chrome.expr !== undefined && host.expr) host.expr.textContent = chrome.expr;
}

export function objCardDot(host, state, objCard) {
    const card = objCard || (host && host.dialog ? modalObjCard : null);
    if (card) card.dot = state || "";
    if (host.dot && (!card || hostActive(card, host))) setDot(host.dot, state);
}

export function resetObjCard(objCard, host, keepHistory) {
    /* the panel on screen ends here — unless a nested open just pushed it onto the back
       stack, where it lives until the stack lets it go */
    if (!keepHistory) {
        if (objCard.life) objCard.life.abort();
        objCard.history.forEach((state) => state.life && state.life.abort());
    }
    objCard.life = null;
    objCard.views = {};
    objCard.tab = "mtron";
    objCard.env = null;
    objCard.prettyLoaded = false;
    objCard.jsonLoaded = false;
    objCard.objPanel = null;
    objCard.panelViews = null;
    objCard.panelApi = null;
    objCard.viewLoaded = {};
    objCard.chrome = {title: "", at: "", expr: ""};
    objCard.dot = "";
    if (!keepHistory) objCard.history = [];
    if (!hostActive(objCard, host)) return;
    host.tabs.querySelectorAll(".popup-tab").forEach((button) => {
        /* a panel's own view tabs (a space's graph) are hidden until a panel declares them */
        const own = button.dataset.tab === "panel" || button.dataset.tab === "mtron" || button.dataset.tab === "json";
        button.disabled = button.dataset.tab === "json" || button.dataset.tab === "panel" || !own;
        if (!own) button.hidden = true;
        button.setAttribute("aria-selected", String(button.dataset.tab === "mtron"));
    });
    const panelTab = objCardButton(host, "panel");
    if (panelTab) panelTab.hidden = true;
    host.out.textContent = "";
    if (host.expr) host.expr.textContent = "";
}

export function renderObjCard(objCard, host) {
    if (!hostActive(objCard, host)) return;
    const view = objCard.views[objCard.tab];
    host.tabs.querySelectorAll(".popup-tab").forEach((button) => {
        button.setAttribute("aria-selected", String(button.dataset.tab === objCard.tab));
    });
    if (!view) {
        host.out.textContent = "";
        host.out.classList.remove("panel-view");
        return;
    }
    host.out.classList.toggle("panel-view", view.kind === "dom");
    if (view.kind === "dom") {
        host.out.replaceChildren(view.node);
        return;
    }
    paint(host.out, view.text, view.kind);
    if (objCard.tab === "mtron")
        annotateObjects(host.out, view.text, host.openObject);
}

export function setObjCardView(objCard, host, tab, value, kind) {
    if (kind === "dom") objCard.views[tab] = {node: value, kind: "dom"};
    else objCard.views[tab] = {text: value, kind: kind || "sys"};
    if (!hostActive(objCard, host)) return;
    const button = objCardButton(host, tab);
    if (button) {
        button.disabled = false;
        button.hidden = false;
    }
    if (objCard.tab === tab) renderObjCard(objCard, host);
}

export function enableJson(host) {
    const button = objCardButton(host, "json");
    if (button) button.disabled = false;
}

export function ensurePretty(objCard, host) {
    const env = objCard.env;
    if (!env) return;
    if (env.vid && !env.value && f(env.vid).hasQ("subq")) return;
    if (!env.vid || env.value) {
        if (!objCard.views.mtron) setObjCardView(objCard, host, "mtron", env.raw, "res");
        return;
    }
    if (objCard.prettyLoaded) return;
    objCard.prettyLoaded = true;
    setObjCardView(objCard, host, "mtron", "pretty-printing…", "sys");
    objCardDot(host, "busy", objCard);
    readPrettyOn(instanceOf(host), env.vid).then((text) => {
        if (objCard.sessionRaw != null) return;
        objCardDot(host, "up", objCard);
        setObjCardView(objCard, host, "mtron", text, "res");
    }).catch(() => {
        objCardDot(host, "bad", objCard);
        setObjCardView(objCard, host, "mtron", env.raw, "res");
    });
}

export function ensureJson(objCard, host) {
    const env = objCard.env;
    if (!env || !env.vid) return;
    if (objCard.jsonLoaded) return;
    objCard.jsonLoaded = true;
    setObjCardView(objCard, host, "json", "reading " + env.vid + " as json…", "sys");
    objCardDot(host, "busy", objCard);
    readJsonOn(instanceOf(host), env.vid).then((value) => {
        objCardDot(host, "up", objCard);
        if (objCard.sessionRaw != null) return;
        if (value === null) setObjCardView(objCard, host, "json", "noobj", "sys");
        else if (typeof value === "string") setObjCardView(objCard, host, "json", value, "res");
        else setObjCardView(objCard, host, "json", JSON.stringify(value, null, 2), "json");
    }).catch((error) => {
        objCardDot(host, "bad", objCard);
        setObjCardView(objCard, host, "json", String(error && error.message ? error.message : error), "err");
    });
}

/* A PANEL MAY DECLARE MORE THAN ONE VIEW (a space's graph): the card grows a tab for each and
   mounts it lazily, on the same api and lifetime the panel has. */
export function hidePanelTabs(host) {
    host.tabs.querySelectorAll(".popup-tab").forEach((button) => {
        const own = button.dataset.tab === "panel" || button.dataset.tab === "mtron" || button.dataset.tab === "json";
        if (!own) {
            button.hidden = true;
            button.disabled = true;
        }
    });
}

export function enablePanelTabs(host, objCard) {
    if (!hostActive(objCard, host)) return;
    const views = objCard.objPanel && objCard.objPanel.views;
    if (!views) return;
    Object.keys(views).forEach((view) => {
        let button = objCardButton(host, view);
        if (!button) {
            button = document.createElement("button");
            button.type = "button";
            button.className = "popup-tab";
            button.dataset.tab = view;
            button.textContent = view;
            host.tabs.appendChild(button);
            button.addEventListener("click", () => objCardTabTo(objCard, host, view));
        }
        button.hidden = false;
        button.disabled = false;
    });
}

/* a tab switch rebuilds the shared view-tab row for the active card: the static
   panel/mtron/json tabs stay, the active panel's own views are created anew (their listeners
   capture this card) */
export function syncObjCardTabs(host, objCard) {
    if (!host || !host.tabs || !hostActive(objCard, host)) return;
    const tabs = host.tabs;
    tabs.querySelectorAll(".popup-tab").forEach((button) => {
        const own = button.dataset.tab === "panel" || button.dataset.tab === "mtron" || button.dataset.tab === "json";
        if (!own) button.remove();
    });
    const panel = objCardButton(host, "panel");
    if (panel) {
        panel.hidden = !objCard.objPanel;
        panel.disabled = !objCard.objPanel;
    }
    const json = objCardButton(host, "json");
    if (json) json.disabled = !(objCard.env && objCard.env.vid);
    const mtron = objCardButton(host, "mtron");
    if (mtron) {
        mtron.hidden = false;
        mtron.disabled = false;
    }
    if (objCard.objPanel) enablePanelTabs(host, objCard);
    tabs.querySelectorAll(".popup-tab").forEach((button) => {
        button.setAttribute("aria-selected", String(button.dataset.tab === objCard.tab));
    });
}

export function ensurePanelView(objCard, host, view) {
    const factory = objCard.panelViews && objCard.panelViews[view];
    if (!factory) return;
    if (objCard.viewLoaded[view]) return;
    objCard.viewLoaded[view] = true;
    setObjCardView(objCard, host, view, "reading the " + view + "…", "sys");
    Promise.resolve()
        .then(() => factory(objCard.env, objCard.panelApi))
        .then((node) => setObjCardView(objCard, host, view, node, "dom"))
        .catch((problem) => setObjCardView(objCard, host, view,
            String(problem && problem.message ? problem.message : problem), "err"));
}

export function objCardTabTo(objCard, host, tab) {
    if (tab === "mtron") ensurePretty(objCard, host);
    else if (tab === "json") ensureJson(objCard, host);
    else if (objCard.panelViews && objCard.panelViews[tab]) ensurePanelView(objCard, host, tab);
    if (!objCard.views[tab]) return;
    objCard.tab = tab;
    renderObjCard(objCard, host);
    /* the modal's card keeps its trail entry in step with the tab on screen, so a tab
       switched to and then left (or the dialog closed) is still what the trail restores */
    if (objCard === modalObjCard) saveModalView();
}

export function mountObjPanel(objCard, host, env) {
    const factory = objCard.objPanel;
    if (!factory) return;
    /* the card's own machine: a page's cards mount against their instance even
       when another instance is the active one at that moment */
    const owner = instanceOf(host);
    setObjCardView(objCard, host, "panel", "panel…", "sys");
    objCard.life = new AbortController();
    const api = {
        /* aborts when the card lets this panel go: its polls and listeners end with it */
        signal: objCard.life.signal,
        consoleElement: owner.consoleElement,
        json: () => env.value ? Promise.resolve(plain(env.value)) : env.vid ? readJsonOn(owner, env.vid) : Promise.resolve(null),
        pretty: () => env.vid && !env.value ? readPrettyOn(owner, env.vid) : Promise.resolve(env.raw),
        /* a panel that acts on the machine does it over that machine's mtron socket */
        eval: (expr) => owner.console.evaluateThen(expr),
        /* THE DATA SESSION: the console's framing (its bound frame) over the lossless JSON out
           codec — a panel's read answers JSON (its _tid/_vid/_value kept), never the human form */
        data: (expr) => evaluateDataOn(owner, expr),
        evalJson: (expr) => evalJsonOn(owner, expr),
        read: (vid) => vid ? readJsonOn(owner, vid) : Promise.resolve(null),
        /* a read AS a format: the obj itself (application/x-mtron+json), its JSON shapes (application/json), or the
           text the machine renders it as at its address (?mimeq=; a format it sends as bytes is read as UTF-8) —
           text/javascript answers a str of code as the code itself */
        readAs: (mime, vid) => vid ? readAsOn(owner, mime, vid) : Promise.resolve(null),
        view: (url) => activateEndpoint(url),
        instance: owner.wsBase,
        fsspaces: () => owner.fsspaces || [],
        mtron: (expr) => evalMtronOn(owner, expr),
        /* a panel's long call (a chat) rides its own lane and its own wait: `timeoutMs`
           0 means no timer — the answer comes when the machine's model is done */
        mtronApart: (expr, lane, timeoutMs) => evalMtronOn(owner, expr, apartReaders(owner, lane), timeoutMs),
        open: (env, options) => inspectReference(env || {}, options),
        at: (text) => setObjCardChrome(objCard, host, {at: text}),
        frame: (vid) => {
            const next = (!vid || vid === "::") ? null : String(vid);
            if (next !== owner.console.frame) {
                owner.console.frame = next;
                /* the tab REMEMBERS where it was: a refresh puts the console back on
                   this machine (per instance, so each server keeps its own place) */
                rememberFrame(owner, next);
                document.dispatchEvent(new CustomEvent("metatron:frame", {detail: next}));
            }
        },
        currentFrame: () => owner.console.frame,
        paint: (el, text, kind) => paint(el, text, kind)
    };
    /* the views this panel declares (a space's graph) and the api they mount with */
    objCard.panelApi = api;
    objCard.panelViews = factory.views || null;
    Promise.resolve().then(() => factory(env, api)).then((node) => {
        if (node && !api.signal.aborted) setObjCardView(objCard, host, "panel", node, "dom");
    }).catch((error) => {
        if (!api.signal.aborted) setObjCardView(objCard, host, "panel", String(error && error.message ? error.message : error), "err");
    });
}

/* a dot under every nested object in the mtron view; `open` names the host */
/* make every address in the mtron view clickable: each object (a typed rec/lst,
   a type reference, or a bare <uri>) is wrapped in a transparent button — the
   text keeps its look, only the cursor changes. shift-click opens it in a new modal
   tab; alt-click opens its ?docq. */
export function annotateObjects(root, text, open) {
    const clean = root && root._text ? root._text : String(text == null ? "" : text);
    const objects = MtronEnvelope.objects(clean);
    if (!objects.length) return;
    const filtered = objects.filter((o) => !(o.start === 0 && o.end === clean.length));
    if (!filtered.length) return;
    const sorted = filtered.slice().sort((a, b) => a.start - b.start || b.end - a.end);

    /* a containment tree: the stack's top is the smallest object still open */
    const roots = [];
    const stack = [];
    sorted.forEach((obj) => {
        while (stack.length && stack[stack.length - 1].end <= obj.start) stack.pop();
        if (stack.length) (stack[stack.length - 1].kids = stack[stack.length - 1].kids || []).push(obj);
        else roots.push(obj);
        stack.push(obj);
    });

    function highlightInto(el, seg) {
        if (!seg) return;
        if (window.hljs) {
            try {
                el.innerHTML = window.hljs.highlight(seg, {language: "mtron", ignoreIllegals: true}).value;
                return;
            } catch (ignored) {
            }
        }
        el.textContent = seg;
    }

    function render(parent, start, end, objs) {
        let cursor = start;
        objs.forEach((obj) => {
            if (obj.start > cursor) {
                const seg = document.createElement("span");
                highlightInto(seg, clean.slice(cursor, obj.start));
                parent.appendChild(seg);
            }
            const btn = document.createElement("button");
            btn.type = "button";
            btn.className = "obj-link";
            btn.title = (obj.vid ? obj.vid : obj.raw)
                + (obj.vid ? " · shift-click for a new tab · alt-click for ?docq" : " · shift-click for a new tab");
            btn.addEventListener("click", (ev) => {
                ev.preventDefault();
                ev.stopPropagation();
                if (ev.shiftKey) {
                    open(obj, {newTab: true});
                } else if (ev.altKey && obj.vid) {
                    const docq = f(obj.vid).addQ("docq");
                    open({tid: null, vid: docq.toString(), raw: "!" + deref(docq), shortTid: "docs"});
                } else {
                    open(obj);
                }
            });
            render(btn, obj.start, obj.end, obj.kids || []);
            parent.appendChild(btn);
            cursor = obj.end;
        });
        if (cursor < end) {
            const seg = document.createElement("span");
            highlightInto(seg, clean.slice(cursor, end));
            parent.appendChild(seg);
        }
    }

    root.textContent = "";
    render(root, 0, clean.length, roots);
}

export function updateBack(objCard, host) {
    if (hostActive(objCard, host) && host.back) host.back.hidden = objCard.history.length === 0;
}

export function inspectObjCard(objCard, host, env, options) {
    const onScreen = hostActive(objCard, host);
    resetObjCard(objCard, host, options && options.keepHistory);
    objCard.env = env;
    if (env.vid && !env.value && f(env.vid).hasQ("subq")) {
        setObjCardChrome(objCard, host, {at: env.vid});
        setObjCardView(objCard, host, "mtron", "Waiting for a publication", "sys");
        renderObjCard(objCard, host);
        return;
    }
    /* a type obj serializes as tid::T[…]@vid — route it to the type panel
       regardless of which tid (base type) it refines */
    objCard.objPanel = (instanceOf(host)?.panelLibrary || MtronObjPanels).resolve(env.isType ? "type" : env.tid, env.base, instanceOf(host)?.renderers);
    if (objCard.objPanel && onScreen) {
        const button = objCardButton(host, "panel");
        if (button) {
            button.hidden = false;
            button.disabled = false;
        }
        enablePanelTabs(host, objCard);
    }
    /* a type's label is its vid's last segment (its name), not its tid */
    const label = (env.isType && env.vid)
        ? f(env.vid).name()
        : (env.shortTid || "value");
    const expr = (options && options.expr)
        ? options.expr
        : (env.expr ? "mtron> " + env.expr : "");
    setObjCardChrome(objCard, host, {title: label, at: env.vid || "no vid", expr});
    setObjCardView(objCard, host, "mtron", env.vid ? "pretty-printing…" : env.raw, env.vid ? "sys" : "res");
    if (env.vid && onScreen) enableJson(host);
    objCard.tab = objCard.objPanel ? "panel" : "mtron";
    if (objCard.objPanel) mountObjPanel(objCard, host, env);
    else probeRecPanel(objCard, host, env);
    renderObjCard(objCard, host);
    if (!objCard.objPanel && env.vid) ensurePretty(objCard, host);
    /* an env may name the view to open on (the topology view opens a machine's network on its
       [topology] tab); a view the card does not have leaves it where it opened */
    if (env.view) objCardTabTo(objCard, host, env.view);
    updateBack(objCard, host);
    if (options && options.open && onScreen && host.dialog && !host.dialog.open) host.dialog.showModal();
}

/* AN UNREGISTERED TID MAY STILL BE A REC: the envelope names a value's base when the text is
   in hand (a clicked object), but a page card names only a tid and an address — so the card
   asks the machine once (the x-mtron read its panel would make anyway) and wears the default
   rec panel when the answer is a rec. any other value keeps the default card (mtron/json). */
export function probeRecPanel(objCard, host, env) {
    if (!env || env.isType || objCard.objPanel) return;
    /* the value's text when the card holds it (an answer's result), the address when the
       card stands on one (a page card, a clicked address) */
    const bare = env.raw == null || env.raw === "" || env.raw === env.vid || env.raw === "<" + env.vid + ">";
    const read = env.vid && bare
        ? evalMtronOn(instanceOf(host), deref(env.vid))
        : Promise.resolve(env.raw == null ? "" : String(env.raw));
    read.then((text) => {
        if (objCard.env !== env || objCard.objPanel) return;
        let value = null;
        try {
            value = parseValue(String(text == null ? "" : text).trim());
        } catch (ignored) {
            return;
        }
        if (!value || !value.isRec || !value.isRec()) return;
        objCard.objPanel = (instanceOf(host)?.panelLibrary || MtronObjPanels).resolve("rec");
        if (!objCard.objPanel) return;
        objCard.tab = "panel";
        syncObjCardTabs(host, objCard);
        mountObjPanel(objCard, host, env);
        renderObjCard(objCard, host);
    }).catch(() => { /* no answer: the default card stands */ });
}

export function nestedObjCard(objCard, host, obj) {
    const chrome = objCard.chrome || {};
    objCard.history.push({
        title: chrome.title !== undefined ? chrome.title : (host.title ? host.title.textContent : ""),
        at: chrome.at !== undefined ? chrome.at : (host.at ? host.at.textContent : ""),
        expr: chrome.expr !== undefined ? chrome.expr : (host.expr ? host.expr.textContent : ""),
        views: objCard.views,
        tab: objCard.tab,
        env: objCard.env,
        prettyLoaded: objCard.prettyLoaded,
        jsonLoaded: objCard.jsonLoaded,
        objPanel: objCard.objPanel,
        panelViews: objCard.panelViews,
        panelApi: objCard.panelApi,
        viewLoaded: objCard.viewLoaded,
        life: objCard.life
    });
    inspectObjCard(objCard, host, {
            tid: obj.tid,
            vid: obj.vid,
            raw: obj.raw,
            shortTid: obj.shortTid,
            isType: obj.isType,
            /* the envelope's read of the value's base rides along: it is what hands an
               unregistered rec type to the default rec panel */
            base: obj.base
        },
        {open: true, keepHistory: true, expr: "nested " + obj.tid});
}

export function backObjCard(objCard, host) {
    const state = objCard.history.pop();
    if (!state) return;
    if (objCard.life) objCard.life.abort();
    objCard.life = state.life;
    objCard.views = state.views;
    objCard.tab = state.tab;
    objCard.env = state.env;
    objCard.prettyLoaded = state.prettyLoaded;
    objCard.jsonLoaded = state.jsonLoaded;
    objCard.objPanel = state.objPanel;
    objCard.panelViews = state.panelViews;
    objCard.panelApi = state.panelApi;
    objCard.viewLoaded = state.viewLoaded || {};
    hidePanelTabs(host);
    enablePanelTabs(host, objCard);
    setObjCardChrome(objCard, host, {title: state.title, at: state.at, expr: state.expr});
    renderObjCard(objCard, host);
    updateBack(objCard, host);
}
