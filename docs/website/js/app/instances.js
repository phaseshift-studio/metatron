/* one native view per connected machine: the shell its <main> is cloned from, the pulse, the tab strip, the tab's place and the file systems a page picker offers */
import { f } from '../sdk/furi.js';
import { codecUrl } from '../sdk/mtron-session.js';
import { deref, parse as parseValue } from '../sdk/obj_mtron_serializer.js';
import { actionLink } from './actions.js';
import { bootBase, localBase, metaContent, urlOf } from './config.js';
import { createConsole } from './console.js';
import { $, $$, setDot } from './dom.js';
import { HL, hlBase } from './highlight.js';
import { applySpan } from './layout.js';
import { CARDS } from './obj-card.js';
import { createPage } from './page.js';
import { evalMtronOn, localRead } from './readers.js';
import { active, setActive } from './state.js';
import { loadStats, renderActiveStats } from './stats.js';

/* every instance wears its own copy of this page's <main>, cloned here — before
   any console output or layout is rendered — so each starts from the same clean
   page. only the active instance's copy is in the document, so ids stay unique
   and $("#out") / $("#page-loaded") always resolve to the machine on screen; the
   others keep theirs detached with their connections open. */
export let PAGE_PANEL = null;
let PAGE_FOOTER = null;
let MAIN_TEMPLATE = null;

/* the shell, captured before any console output or layout is rendered, and the tab's place followed */
export function initShell() {
    PAGE_PANEL = $("#page-panel");
    PAGE_FOOTER = PAGE_PANEL.querySelector("footer");
    MAIN_TEMPLATE = PAGE_PANEL.querySelector("main").cloneNode(true);
    document.addEventListener("metatron:frame", refreshLocation);
}

/* ── the brand's pulse: is the machine on screen reachable? ────────────────
   the ring beside "metatron" reports the WEBSOCKET, not the page's mood: one
   x-mtron socket to the active instance, green when it opens, red the moment it
   closes, and a retry every few seconds while the page is visible — taking a server
   down used to leave the ring green until the page was reloaded. */
let pulseSocket = null;
let pulseAt = null;
let pulseRetry = null;

export function pulseMark(state, name) {
    const dot = $("#pulse-dot");
    const note = $("#pulse");
    if (dot) setDot(dot, state);
    if (note) {
        note.textContent = state === "up" ? "connected to " + name
            : (state === "busy" ? "connecting to " + name : "not reachable: " + name);
    }
}

export function watchPulse(instance) {
    if (!instance) return;
    if (pulseAt === instance && pulseSocket && pulseSocket.readyState <= 1) return;
    pulseAt = instance;
    clearTimeout(pulseRetry);
    if (pulseSocket) {
        try { pulseSocket.close(); } catch (ignored) { }
    }
    pulseSocket = null;
    const connect = () => {
        if (instance !== active) return;
        pulseMark("busy", instance.name);
        let socket = null;
        try {
            socket = new WebSocket(codecUrl(instance.wsBase, "application/x-mtron", "application/x-mtron"));
        } catch (ignored) {
            pulseMark("bad", instance.name);
            return;
        }
        pulseSocket = socket;
        socket.addEventListener("open", () => {
            if (instance === active) pulseMark("up", instance.name);
        });
        socket.addEventListener("error", () => {
            if (instance === active) pulseMark("bad", instance.name);
        });
        socket.addEventListener("close", () => {
            if (instance !== active) return;
            pulseMark("bad", instance.name);
            clearTimeout(pulseRetry);
            pulseRetry = setTimeout(() => {
                if (!document.hidden && instance === active) connect();
            }, 4000);
        });
    };
    connect();
}

/* WHICH BOOT FILE THE SERVER ON SCREEN RUNS — a server-wide fact, so it lives in the
   page bar (one element) and is painted for whichever instance is active: the NAME in
   the text, the whole address in the tooltip. read once per instance, remembered on it. */
export function paintBoot(instance) {
    const el = $("#boot-file");
    if (!el) return;
    const boot = instance && instance.boot;
    el.textContent = boot ? boot.name : "…";
    el.title = boot ? boot.path : "the boot file this server was started with";
}

/* ── the machine's file systems ───────────────────────────────────────────
   a fsspace names a SCHEME (its pattern, e.g. mfs:#) over a host directory (its
   route). the page searches for them when it loads, so a load/save picker can offer
   the choice; the query answers an OBJS of fsspace recs, which the serializer parses.
   the scheme is the machine's own name for its file system (mfs: on one, fs: on
   another), so it is discovered, never assumed. */
export const FSSPACE_QUERY = "<::mem/space>.{1,3}mult(+).*_.??(fsspace::T)";

export function fsspaceOf(rec) {
    if (!rec.isRec()) return null;
    /* the scheme is the pattern's own (mfs:#); a pattern that names no scheme (/a/b/#) is no entry of a scheme picker */
    const pattern = rec.at("pattern");
    const scheme = pattern.isUri() ? pattern.js.scheme() : null;
    if (!scheme) return null;
    const route = rec.at("route");
    const root = route.isRec() ? [...route.js.values()].map((value) => String(value))[0] : null;
    return {scheme: scheme, root: root || null, vid: rec.vid ? rec.vid.toString() : null, name: rec.vid ? rec.vid.name() : scheme};
}

export async function loadFsspaces(instance) {
    const text = String((await evalMtronOn(instance, FSSPACE_QUERY)) || "").trim();
    if (!text || text === "noobj" || /^fail::/.test(text)) return [];
    return [...parseValue(text).stream()].map(fsspaceOf).filter(Boolean);
}

/* the topbar's identity: the machine the active tab stands for */
export function renderIdentity() {
    if (!active) return;
    active.wsEp.textContent = active.wsBase;
    active.wsEp.title = active.wsUrl;
    paintBoot(active);
    watchPulse(active);
    /* the shell's own meta names the boot file it was served from: the fast path for the
       local machine, until its live `*boot/file` answers (the meta describes the shell,
       not whichever server is on screen) */
    const boot = metaContent("metatron:boot");
    const bootEl = $("#boot-file");
    if (boot && bootEl && !(active && active.boot) && instanceIsLocal(active)) {
        bootEl.textContent = f(boot).asNode().name() || boot;
        bootEl.title = boot;
    }
}

/* a bind wildcard (0.0.0.0, or IPv6's [::], however the roster writes it) is the machine's own address, not one a
   client connects to — swap it for the machine's name so the jump connects to the machine */
export function resolveEndpoint(name, endpoint) {
    try {
        const url = urlOf(endpoint);
        if (url.hostname === "0.0.0.0" || url.hostname === "[::]")
            url.hostname = String(name);
        return url.toString();
    } catch (ignored) {
        return endpoint;
    }
}

/* ── instances: one native view per connected metatron machine ────────────
   the tab strip is the cluster: a greyed tab is a machine nobody opened yet, a
   live one is an instance whose connections are open. every instance keeps its
   own websocket(s), console, page object and <main>; only the active instance's
   <main> is in the document, so ids stay unique and $("#out") keeps resolving to
   the machine on screen. */
export const INSTANCES = new Map();   // authority -> instance

/* the authority a ws endpoint names: host:port (the roster's tab key) */
export function authorityOf(base) {
    try {
        return urlOf(base).host || String(base);
    } catch (ignored) {
        return String(base);
    }
}

/* the machine this page is served from (the roster's reader)? */
export function instanceIsLocal(instance) {
    return !!instance && authorityOf(instance.wsBase) === authorityOf(localBase);
}

/* one machine's whole view — its own <main>, console, readers and page object.
   the console connects lazily, on the first read or expression. */
export function createInstance(name, endpoint) {
    const base = String(endpoint);
    const main = MAIN_TEMPLATE.cloneNode(true);
    const instance = {
        name: String(name || authorityOf(base)),
        wsBase: base,
        wsUrl: codecUrl(base, "application/x-mtron", "application/x-mtron+json", true),
        /* the console's codecs: in reads a frame, out writes an answer — x-mtron+json, the one format, which the page
           lays out (another a person picks is shown as the machine writes it) */
        inMime: "application/x-mtron",
        outMime: "application/x-mtron+json",
        inMimeEl: main.querySelector("#in-mime"),
        outMimeEl: main.querySelector("#out-mime"),
        readers: new Map(),
        /* the last sys_stat() this machine answered — the strip repaints from it —
           and why it could not answer, when it could not */
        stats: null,
        statsError: null,
        statsFailedAt: 0,
        main: main,
        /* DOM handles are cached per instance: detaching a <main> does not
           invalidate a node reference, so they survive every attach/detach. */
        out: main.querySelector("#out"),
        consoleElement: main.querySelector("#console-card"),
        expr: main.querySelector("#expr"),
        replForm: main.querySelector("#repl"),
        clearButton: main.querySelector("#clear"),
        chips: main.querySelector(".chips"),
        pending: main.querySelector("#pending"),
        pendingExpr: main.querySelector("#pending-expr"),
        pendingAt: main.querySelector("#pending-at"),
        mConsole: main.querySelector("#m-console"),
        hlNote: main.querySelector("#hl-note"),
        wsEp: main.querySelector("#ws-ep"),
        loadedGrid: main.querySelector("#page-loaded"),
        pinned: main.querySelector("#pinned")
    };
    main.dataset.instance = instance.name;
    /* A CARD THAT LEAVES THIS <main> FOR GOOD (unpinned, removed, replaced by a page load)
       ends its panel. the <main> itself leaving the document is a tab switch, not an end,
       and a card a drag moves is back in place before the observer looks. */
    new MutationObserver((records) => records.forEach((record) => record.removedNodes.forEach((node) => {
        if (!node.querySelectorAll) return;
        [node, ...node.querySelectorAll(".obj-card")].forEach((root) => {
            const card = CARDS.get(root);
            if (card && card.life && !main.contains(root)) card.life.abort();
        });
    }))).observe(main, {childList: true, subtree: true});
    /* the static cards carry their span in data-col/data-row, and the example
       chips are real action links — both are per <main>, so a clone needs them */
    $$("[data-col]", main).forEach((el) => applySpan(el, el.dataset.col, el.dataset.row));
    $$(".chips .chip", main).forEach((chip) => {
        const expr = chip.dataset.expr || chip.textContent;
        chip.replaceWith(actionLink(chip.textContent, expr, "web/console", "chip"));
    });
    instance.console = createConsole(instance);
    instance.page = createPage(instance);
    /* the grammar is page-wide and may already be in: a fresh console says so */
    if (instance.hlNote) instance.hlNote.textContent = HL ? "syntax: mtron" : (hlBase ? "syntax: loading" : "syntax: plain");
    INSTANCES.set(instance.name, instance);
    return instance;
}

/* attach the instance's <main> (the previous one leaves the document) and make
   it the active one: the shell's chrome, page view and title follow it */
export function activate(instance) {
    if (!instance) return;
    if (active === instance) {
        syncChrome();
        /* a re-click retries a machine whose sys_stat() failed */
        if (active.statsError) loadStats();
        return;
    }
    PAGE_PANEL.replaceChildren(instance.main, PAGE_FOOTER);
    setActive(instance);
    syncChrome();
    restoreFrame(instance);
    /* the stats strip is this machine's: its cached numbers now, a fresh read next */
    renderActiveStats();
    loadStats();
    /* its file systems: discovered once, so a load/save picker can offer them */
    if (!instance.fsspaces) {
        instance.fsspaces = [];
        loadFsspaces(instance).then((spaces) => {
            instance.fsspaces = spaces;
        }).catch(() => {
        });
    }
    instance.page.show(instance.page.view);
    restyleTabs();
    pointAt(instance);
}

/* the shell's chrome — the identity line, the page vid, the save button, the
   title — always describes the active instance */
export function syncChrome() {
    if (!active) return;
    renderIdentity();
    active.page.sync();
    document.title = active.page.docTitle || "metatron";
    refreshLocation();
}

/* THE TAB IS A THREAD: it is always AT a machine, so its title is host + frame —
   "booger::", "booger::a::", "booger::b::c::". the machine answers both: ::net/host is its
   name, and *<~>.vid() is the frame it is at, which a move changes. */
/* A TAB'S LOCATION IS A HOST NAME AND A FRAME: anything else (a quoted string, an `at` expression, a
   vid in angle brackets) is neither, and a title is no spot for it. `*<~>.vid()`
   is written `<::>` — the brackets are the serializer's, not the frame's. */
export function cleanName(text) {
    const name = String(text == null ? "" : text).replace(/^<|>$/g, "").trim();
    return /^[A-Za-z0-9][A-Za-z0-9._-]*$/.test(name) ? name : "";
}

export function cleanFrame(vid) {
    /* a machine is a location, ::a::b:: (ruling 11); anything else is the root, :: */
    const at = String(vid == null ? "" : vid).replace(/^<|>$/g, "").trim();
    return /^::(?:[A-Za-z0-9_.-]+::)*$/.test(at) ? at : "::";
}

export function locationOf(instance) {
    /* THE FRAME IS THE CONSOLE'S OWN — the equivalent of `*<~>.vid()` read on the
       console's socket: `console.frame` is what the page's evaluations are moved to
       (`move(<frame>)`) and what the machine panel sets when it pushes or moves. asking
       `*<~>.vid()` over a reader socket would answer the reader's frame (the root), not
       the thread's. the NAME is machine-wide, so a plain read answers it. */
    const at = cleanFrame(instance.console && instance.console.frame ? instance.console.frame : "::");
    return evalMtronOn(instance, "*<::net/host>").then((text) => {
        const raw = String(text || "").trim();
        return {
            name: raw && raw !== "noobj" && !/^fail::/.test(raw) ? cleanName(raw) : "",
            at: at
        };
    }).catch(() => ({name: "", at: at}));
}

let locating = 0;

export function refreshLocation() {
    if (!active) return;
    const instance = active;
    const ticket = ++locating;
    locationOf(instance).then((location) => {
        if (ticket !== locating || instance !== active) return;
        instance.page.hostName = location.name;
        instance.page.frame = location.at;
        document.title = (location.name || "metatron") + location.at;
    }).catch(() => {
    });
}


/* ── the tab's place, remembered ──────────────────────────────────────────
   A MACHINE IS WHERE A THREAD IS. the console's frame is stored per instance, so a
   refresh puts the tab back on the machine it was on; a frame that no longer exists (a
   reboot mints new ones) resolves to the root, and its stale entry is dropped. */
export function frameStore(instance) {
    return "metatron.frame" + (instanceIsLocal(instance) ? "" : ":" + instance.name);
}

export function rememberFrame(instance, frame) {
    if (!instance) return;
    try {
        if (frame) localStorage.setItem(frameStore(instance), String(frame));
        else localStorage.removeItem(frameStore(instance));
    } catch (ignored) {
    }
}

export function restoreFrame(instance) {
    if (!instance || !instance.console || instance.console.frame) return;
    let saved = "";
    try {
        saved = localStorage.getItem(frameStore(instance)) || "";
    } catch (ignored) {
        return;
    }
    if (!saved || saved === "::") return;
    /* a saved place must still look like a location: an `at` expression, a quoted vid or a path
       from some earlier console is not a machine and is dropped */
    if (cleanFrame(saved) !== saved) {
        rememberFrame(instance, null);
        return;
    }
    /* a machine answers `machine::[…]` at its root; a stale vid answers nothing */
    evalMtronOn(instance, deref(saved)).then((text) => {
        const reply = String(text || "").trim();
        if (/^machine::/.test(reply)) {
            if (!instance.console.frame) {
                instance.console.frame = saved;
                document.dispatchEvent(new CustomEvent("metatron:frame", {detail: saved}));
            }
        } else {
            rememberFrame(instance, null);
        }
    }).catch(() => {
    });
}

/* ?ws= is the instance the page is looking at: a switch is URL state, so a
   reload reopens the same machine (the local machine is the unnamed default) */
export function pointAt(instance) {
    try {
        const url = new URL(location.href);
        const named = url.searchParams.get("ws") || "";
        const wanted = instanceIsLocal(instance) ? "" : instance.wsBase;
        if (named === wanted) return;
        if (wanted) url.searchParams.set("ws", wanted);
        else url.searchParams.delete("ws");
        history.replaceState(null, "", url.pathname + url.search + url.hash);
    } catch (ignored) {
    }
}

/* the same machine can be named by its roster authority or by an endpoint */
export function instanceFor(name, endpoint) {
    const known = INSTANCES.get(String(name));
    if (known) return known;
    let same = null;
    INSTANCES.forEach((instance) => {
        if (!same && instance.wsBase === String(endpoint)) same = instance;
    });
    return same;
}

/* a greyed tab: open the machine natively — its own console, readers and page
   object — and put it on screen. the console connects on its first use. */
export async function activateServer(name, endpoint) {
    const known = instanceFor(name, endpoint);
    if (known) {
        activate(known);
        return known;
    }
    const instance = createInstance(name, endpoint);
    activate(instance);
    /* the machine's page arrives with its portal session */
    instance.page.connect();
    restyleTabs();
    return instance;
}

/* the local link and a panel's api.view(url): the same native switch, no reload */
export function activateEndpoint(url) {
    const base = url ? String(url) : localBase;
    return activateServer(authorityOf(base), base);
}

/* restyle every server tab: the active machine is current, the open ones are
   live, everything else is greyed. covers the nested menu entries too. */
export function restyleTabs() {
    const bar = $("#servers");
    if (!bar) return;
    const current = active ? active.name : null;
    bar.querySelectorAll(".server-tab[data-name]").forEach((tab) => {
        const n = tab.dataset.name;
        tab.classList.toggle("current", n === current);
        tab.classList.toggle("live", n !== current && INSTANCES.has(n));
    });
    bar.querySelectorAll(".server-summary").forEach((summary) => {
        const menu = summary.parentElement ? summary.parentElement.querySelector(".server-menu") : null;
        const entries = menu ? menu.querySelectorAll(".server-tab[data-name]") : [];
        let hasCurrent = false;
        let hasLive = false;
        entries.forEach((e) => {
            if (e.dataset.name === current) hasCurrent = true;
            else if (INSTANCES.has(e.dataset.name)) hasLive = true;
        });
        summary.classList.toggle("current", hasCurrent);
        summary.classList.toggle("live", !hasCurrent && hasLive);
        summary.textContent = (hasCurrent && current ? current : (summary.dataset.host || "group")) + " ▾";
    });
}

export async function loadServers() {
    const bar = $("#servers");
    if (!bar) return;
    let machines = {};
    try {
        const roster = await localRead("application/json", "::net/roster");
        machines = roster && roster.machine && typeof roster.machine === "object" ? roster.machine : {};
    } catch (ignored) { }

    const tabButton = (authority, endpoint, after) => {
        const isCurrent = !!active && authority === active.name;
        const isLive = !isCurrent && INSTANCES.has(authority);
        const b = document.createElement("button");
        b.type = "button";
        b.className = "server-tab" + (isCurrent ? " current" : isLive ? " live" : "");
        b.dataset.name = authority;
        b.textContent = authority;
        b.title = isCurrent ? authority + " · this instance" : (isLive ? "view " + authority : "connect to " + authority + " · " + endpoint);
        b.addEventListener("click", () => {
            if (after) after();
            activateServer(authority, endpoint);
        });
        return b;
    };

    /* collect authorities, grouped by host */
    const groups = new Map();   // host -> [{authority, endpoint}]
    const seen = new Set();
    const remember = (host, authority, endpoint) => {
        if (!authority || seen.has(authority)) return;
        seen.add(authority);
        if (!groups.has(host)) groups.set(host, []);
        groups.get(host).push({authority, endpoint});
    };
    Object.keys(machines).sort().forEach((name) => {
        const machine = machines[name] && typeof machines[name] === "object" ? machines[name] : {};
        const mtron = machine.mtron && typeof machine.mtron === "object" ? machine.mtron : {};
        const wsList = Array.isArray(mtron.ws) ? mtron.ws : (mtron.ws ? [mtron.ws] : []);
        wsList.forEach((ws) => {
            const endpoint = resolveEndpoint(name, String(ws));
            let url;
            try { url = urlOf(endpoint); } catch (ignored) { return; }
            const port = url.port || "";
            /* one authority per (host:port) — the same port over several
               interfaces collapses to one entry */
            remember(name, name + (port ? ":" + port : ""), endpoint);
        });
    });
    /* a machine we can already reach is always present, even when the roster
       omits it: the page's own, the local one, and every instance opened so far */
    const ensure = (authority, endpoint) => {
        let host = authority;
        try { host = urlOf(endpoint).hostname || authority; } catch (ignored) { }
        remember(host, authority, endpoint);
    };
    ensure(authorityOf(bootBase), bootBase);
    ensure(authorityOf(localBase), localBase);
    INSTANCES.forEach((instance) => ensure(instance.name, instance.wsBase));

    bar.textContent = "";
    Array.from(groups.keys()).sort().forEach((host) => {
        const list = groups.get(host);
        if (list.length === 1) {
            bar.appendChild(tabButton(list[0].authority, list[0].endpoint));
            return;
        }
        /* a host with several authorities: a button that opens a menu of host:port */
        const group = document.createElement("div");
        group.className = "server-group";
        const summary = document.createElement("button");
        summary.type = "button";
        summary.className = "server-tab server-summary";
        summary.dataset.host = host;
        summary.textContent = host + " ▾";
        summary.title = list.length + " servers on " + host;
        const menu = document.createElement("div");
        menu.className = "server-menu";
        menu.hidden = true;
        list.forEach((e) => menu.appendChild(tabButton(e.authority, e.endpoint, () => { menu.hidden = true; })));
        summary.addEventListener("click", (ev) => {
            ev.stopPropagation();
            const wasOpen = !menu.hidden;
            bar.querySelectorAll(".server-menu").forEach((m) => { m.hidden = true; });
            menu.hidden = wasOpen;
        });
        group.appendChild(summary);
        group.appendChild(menu);
        bar.appendChild(group);
    });
    restyleTabs();
}

let refreshing = false;

export async function refresh() {
    if (refreshing) return;
    refreshing = true;
    try {
        renderIdentity();
        renderActiveStats();
        /* the frame a machine is at can change without an event (a console `move`):
           the tab's host/frame follows on the same tick */
        refreshLocation();
        /* a machine that just aborted sys_stat() is not asked again on the next tick:
           activation retries it, and so does the poll after a minute */
        if (active && (!active.statsError || Date.now() - (active.statsFailedAt || 0) > 60000)) loadStats();
    } finally {
        refreshing = false;
    }
}
