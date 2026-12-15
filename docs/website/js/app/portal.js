import * as MtronEnvelope from '../sdk/mtron-envelope.js';
import { parse as parseValue, plain, quote, angleQuoted, deref } from '../sdk/obj_mtron_serializer.js';
import { f } from '../sdk/furi.js';
import * as MtronObjPanels from '../ui/mtron-obj-panels.js';
import { ICONS } from '../ui/mtron-dom.js';
import { typesetMath } from '../ui/mathjax.js';
import { cardKey, openSession, useBrowserLayout } from './portal-session.js';
import { write as writeObj } from '../sdk/obj_mtron_serializer.js';
import { Session, codecUrl } from '../sdk/mtron-session.js';
import { forgetPage, hash as hashText, readPage, writePage } from './browser-pages.js';

/* ── configuration ─────────────────────────────────────────────────────── */
const params = new URLSearchParams(location.search);
const metaContent = (name) => {
    const el = document.querySelector('meta[name="' + name + '"]');
    return el ? el.content || "" : "";
};
const host = location.hostname || "localhost";
const secure = location.protocol === "https:";

/* the page object is the APP's, never the instance's: a deployment names it in
   metatron:page, else it sits beside the app (the served directory), else the
   shipped path. an instance only ever supplies the machine's objects. */
function defaultPage() {
    const declared = metaContent("metatron:page");
    if (declared) return declared;
    const at = location.pathname || "/";
    const mfs = at.match(/^\/mfs\/(.*)$/);
    if (mfs) return "mfs:" + mfs[1] + "default.mtron";
    return "mfs:boot/space/web/default.mtron";
}

/* this page's own machine: the roster is read here, and it is the machine the
   "local" link returns to. everything else — the page object, the data, the
   console — belongs to the instance a tab stands for. */
const localBase = f().scheme(secure ? "wss" : "ws").host(host).port(8555).path(["mtron"]).toString();

/* the console obj the page reads its banner from: the drstynx boot writes it here, and the
   shipped page (default.mtron) names the same address on its console card */
const CONSOLE = {tid: "/m/sys/ui/console", vid: "/usr/marko/console"};

// A linked machine may supply card values. Executable panels come from the page's
// own machine or an origin explicitly named by the application serving this page.
function canLoadRenderers(instance) {
    const origin = new URL(instance.wsBase).origin;
    return origin === new URL(localBase).origin
        || metaContent("metatron:renderer-origins").split(/\s+/).includes(origin);
}

/* the machine the page boots on: ?ws= (or the meta tag), else this machine.
   activating a tab rewrites ?ws=, so a reload reopens the same machine. */
const bootBase = params.get("ws") || metaContent("metatron:ws") || localBase;

const $ =(sel, root) => (root || document).querySelector(sel);
const $$ = (sel, root) => Array.from((root || document).querySelectorAll(sel));

/* every instance wears its own copy of this page's <main>, cloned here — before
   any console output or layout is rendered — so each starts from the same clean
   page. only the active instance's copy is in the document, so ids stay unique
   and $("#out") / $("#page-loaded") always resolve to the machine on screen; the
   others keep theirs detached with their connections open. */
const PAGE_PANEL = $("#page-panel");
const PAGE_FOOTER = PAGE_PANEL.querySelector("footer");
const MAIN_TEMPLATE = PAGE_PANEL.querySelector("main").cloneNode(true);

/* the instance on screen; its <main> is the one in the document */
let active = null;

/* ── the brand's pulse: is the machine on screen reachable? ────────────────
   the ring beside "metatron" reports the WEBSOCKET, not the page's mood: one
   x-mtron socket to the active instance, green when it opens, red the moment it
   closes, and a retry every few seconds while the page is visible — taking a server
   down used to leave the ring green until the page was reloaded. */
let pulseSocket = null;
let pulseAt = null;
let pulseRetry = null;

function pulseMark(state, name) {
    const dot = $("#pulse-dot");
    const note = $("#pulse");
    if (dot) setDot(dot, state);
    if (note) {
        note.textContent = state === "up" ? "connected to " + name
            : (state === "busy" ? "connecting to " + name : "not reachable: " + name);
    }
}

function watchPulse(instance) {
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

/* the reader pool a panel's background probes use: one per instance, so their reads
   run beside the page's rather than in front of them */
function apartReaders(instance, lane) {
    if (!instance.readersApart) instance.readersApart = [new Map(), new Map(), new Map(), new Map()];
    return instance.readersApart[Number(lane || 0) % instance.readersApart.length];
}

function setDot(el, state) {
    if (!el) return;
    el.classList.remove("down", "busy", "up", "warn", "bad");
    if (state) el.classList.add(state);
}

const ms = (n) => n + " ms";

/* ── card span ──────────────────────────────────────────────────────────
   a obj_card's span is [col=>n,row=>n]; a field the page leaves out is
   the UI's choice (1). the grid is 4 columns, so col is clamped to it. */
function spanOf(value) {
    const rec = value && value.isRec ? plain(value) : (value && typeof value === "object" ? value : {});
    return {
        col: Math.max(1, Math.min(4, Number(rec.col) || 1)),
        row: rec.row == null ? null : Math.max(1, Number(rec.row) || 1)
    };
}

function wordOf(value) {
    if (value == null) return null;
    const p = plain(value);
    return p == null ? null : String(p);
}

/* one place that turns a col/row pair into the grid placement */
function applySpan(el, col, row) {
    const span = spanOf({col: col, row: row});
    el.dataset.col = String(span.col);
    if (span.row != null) {
        el.dataset.row = String(span.row);
        el.style.setProperty("--rows", String(span.row));
    } else {
        delete el.dataset.row;
        el.style.removeProperty("--rows");
    }
    el.style.gridColumn = span.col > 1 ? "span " + span.col : "";
    el.style.gridRow = (span.row != null && span.row > 1) ? "span " + span.row : "";
    el.style.alignSelf = (span.row != null && span.row > 1) ? "stretch" : "";
}

/* ── card move + resize ─────────────────────────────────────────────────
   a card is moved by dragging its header grip to reorder it in its grid (the
   grid is auto-flow, so position IS dom order — the order savePage() keeps);
   a card is resized by dragging its corner grip to change the col/row span.
   both touch only the card's dataset and dom order, which pageCards() already
   reads back, so drag + resize persist through the existing save path. */
const isGroupCard = (el) => !!(el && el.classList && el.classList.contains("multi-card"));

/* exchange two cards' places. a comment marks the first one's spot, so adjacent
   siblings and different parents both come out right. */
function swapNodes(a, b) {
    if (!a || !b || a === b || !a.parentNode || !b.parentNode) return;
    const marker = document.createComment("swap");
    a.parentNode.insertBefore(marker, a);
    b.parentNode.insertBefore(a, b);
    marker.parentNode.insertBefore(b, marker);
    marker.remove();
}

function nearestObjCard(grid, root, x, y) {
    let best = null, bestD = Infinity, bestBefore = false;
    Array.from(grid.children).forEach((objCard) => {
        /* a GROUP has no tid of its own, and it is a drop target all the same */
        if (objCard === root || !(isGroupCard(objCard) || (objCard.dataset && objCard.dataset.tid))) return;
        const r = objCard.getBoundingClientRect();
        const cx = r.left + r.width / 2;
        const cy = r.top + r.height / 2;
        const d = (x - cx) * (x - cx) + (y - cy) * (y - cy);
        if (d < bestD) {
            bestD = d;
            best = objCard;
            bestBefore = y < r.top ? true : (y > r.bottom ? false : (x < cx));
        }
    });
    return best ? {objCard: best, before: bestBefore} : null;
}

function makeDraggable(root) {
    const grip = root.querySelector(".obj-card-grip");
    if (!grip) return;
    grip.addEventListener("pointerdown", (ev) => {
        if (ev.button !== 0) return;
        ev.preventDefault();
        ev.stopPropagation();
        const grid = root.parentElement;
        let target = null;
        let before = false;
        root.classList.add("dragging");
        grip.setPointerCapture(ev.pointerId);
        const move = (e) => {
            const found = nearestObjCard(grid, root, e.clientX, e.clientY);
            if (found) {
                before = found.before;
                if (found.objCard !== target) {
                    if (target) target.classList.remove("drop-target");
                    target = found.objCard;
                    target.classList.add("drop-target");
                }
            } else if (target) {
                target.classList.remove("drop-target");
                target = null;
            }
        };
        const up = () => {
            if (target) {
                target.classList.remove("drop-target");
                /* A SINGLE CARD AND A GROUP SWAP PLACES: a leaf dropped on a group takes
                   the group's cell and the group takes the leaf's. inserting beside it (the
                   reorder below) only shifts the leaf, which cannot change what a cell IS. */
                if (isGroupCard(root) !== isGroupCard(target)) {
                    swapNodes(root, target);
                } else if (before) {
                    grid.insertBefore(root, target);
                } else {
                    target.insertAdjacentElement("afterend", root);
                }
            }
            root.classList.remove("dragging");
            grip.removeEventListener("pointermove", move);
            grip.removeEventListener("pointerup", up);
            grip.removeEventListener("pointercancel", up);
        };
        grip.addEventListener("pointermove", move);
        grip.addEventListener("pointerup", up);
        grip.addEventListener("pointercancel", up);
    });
}

function makeResizable(root) {
    const grip = root.querySelector(".obj-card-resize");
    if (!grip) return;
    grip.addEventListener("pointerdown", (ev) => {
        if (ev.button !== 0) return;
        ev.preventDefault();
        ev.stopPropagation();
        const grid = root.parentElement;
        const rect = root.getBoundingClientRect();
        const startX = ev.clientX;
        const startY = ev.clientY;
        const startW = rect.width;
        const startH = rect.height;
        const startCol = Number(root.dataset.col) || 1;
        const startRow = Number(root.dataset.row) || 1;
        const gs = getComputedStyle(grid);
        const gap = parseFloat(gs.columnGap) || parseFloat(gs.rowGap) || 14;
        /* columns are uniform (4 per row); rows are auto and uneven, so a row
           is the card's own current height. each stride also adds one gap. */
        const colStride = (grid.clientWidth - gap * 3) / 4 + gap;
        const rowStride = startH / startRow + gap;
        const MAX_ROW = 6;
        root.classList.add("resizing");
        grip.setPointerCapture(ev.pointerId);
        const move = (e) => {
            const col = Math.max(1, Math.min(4, Math.round((startW + (e.clientX - startX)) / colStride)));
            const row = Math.max(1, Math.min(MAX_ROW, Math.round((startH + (e.clientY - startY)) / rowStride)));
            if (col !== Number(root.dataset.col) || row !== Number(root.dataset.row)) {
                applySpan(root, col, row);
            }
        };
        const up = () => {
            root.classList.remove("resizing");
            grip.removeEventListener("pointermove", move);
            grip.removeEventListener("pointerup", up);
            grip.removeEventListener("pointercancel", up);
        };
        grip.addEventListener("pointermove", move);
        grip.addEventListener("pointerup", up);
        grip.addEventListener("pointercancel", up);
    });
}

/* ── mtron syntax ────────────────────────────────────────────────────────
   The docs' highlighter is a standard highlight.js core plus a grammar
   GENERATED from conf/nanorc/mtron.nanorc (NanorcToHljs) — the nanorc is
   the standard of truth. It is loaded from a mount the boot provides
   (`metatron:highlight`, default /highlight/); if it is not there the
   console stays plain text, never broken. */
const hlBase = params.get("hl") || metaContent("metatron:highlight") || "/highlight/";
let HL = null;

const CONTROLS = /\u001b\[[0-9;?]*[ -/]*[@-~]/g;   // CSI: SGR colour, cursor moves, erase

function paint(el, text, kind) {
    text = String(text == null ? "" : text).replace(CONTROLS, "");
    el._text = text;
    el._kind = kind;
    if (HL && kind !== "sys" && text.length < 500000) {
        const language = kind === "json" ? "json" : "mtron";
        if (language !== "json" || (HL.getLanguage && HL.getLanguage("json"))) {
            try {
                el.innerHTML = HL.highlight(text, {language: language, ignoreIllegals: true}).value;
                typesetMath(el, text);
                return;
            } catch (ignored) {
                // a grammar that cannot read a fragment is not a reason to lose the fragment
            }
        }
    }
    el.textContent = text;
    typesetMath(el, text);
}

function retint(el) {
    if (undefined !== el._text)
        paint(el, el._text, el._kind);
}

function highlighterReady() {
    HL = window.hljs && window.hljs.getLanguage && window.hljs.getLanguage("mtron") ? window.hljs : null;
    /* the grammar arrived after some consoles had already printed: re-tint every
       instance's output, not just the one on screen */
    INSTANCES.forEach((instance) => {
        if (instance.hlNote) instance.hlNote.textContent = HL ? "syntax: mtron" : "syntax: plain";
        if (HL) $$(".line", instance.out).forEach(retint);
    });
    if (HL && modalObjCard.views.mtron) renderObjCard(modalObjCard, modalHost);
}

function loadScript(src) {
    return new Promise((resolve) => {
        const script = document.createElement("script");
        script.src = src;
        script.onload = () => resolve(true);
        script.onerror = () => resolve(false);
        document.head.appendChild(script);
    });
}

async function loadHighlighter() {
    if (!hlBase) return;
    try {
        if (!(await loadScript(hlBase + "highlight.min.js"))) return;
        if (!(await loadScript(hlBase + "languages/mtron.min.js"))) return;
        await loadScript(hlBase + "languages/json.min.js");   // the JSON views, when present
        await loadScript(hlBase + "languages/javascript.min.js");   // the panel registry's code
    } finally {
        highlighterReady();
    }
}

/* ── console: one socket per instance, one answer per frame, in order ─────
   every connected machine's console is live at once: its own socket, output,
   history, references and machine frame. the ACTIVE instance's console is what
   the module-level names below (line, run, evaluateThen) drive, so the page
   code and the panels keep calling them unchanged. */

function shortVid(vid) {
    if (!vid) return "(no vid)";
    return vid.length > 30 ? "…" + vid.slice(-27) : vid;
}

function createConsole(instance) {
    const out = instance.out;
    const REPL = {
        /* the machine frame this console stands in; null means the root. every
           evaluation is framed so the console and its panels act in one machine. */
        frame: null,
        references: [],
        commands: [],
        cursor: 0
    };
    /* history — persisted so a reload keeps the last few expressions; per
       instance, so each machine's console remembers its own */
    const historyKey = "metatron.console.history" + (instanceIsLocal(instance) ? "" : ":" + instance.name);
    try {
        REPL.commands = JSON.parse(localStorage.getItem(historyKey) || "[]");
    } catch (ignored) {
        REPL.commands = [];
    }
    REPL.cursor = REPL.commands.length;

    /* the LOG/LITERAL markup the Java side writes inside its strings: `{{r}}…{{X}}`
       opens a tone and {{X}} (or {{/r}}) closes it. it is not mtron syntax, so the
       highlighter escapes it as text — a raw line paints it instead. */
    const GRAFFITI = /\{\{([a-zX]|\/[a-z])\}\}/g;
    const TONES = {r: "g-r", g: "g-g", y: "g-y", b: "g-b", m: "g-m", c: "g-c", w: "g-w"};
    function graffiti(el, text) {
        let at = 0;
        let tone = null;
        let span = null;
        const write = (chunk) => {
            if (!chunk) return;
            if (!tone) {
                (span || el).appendChild(document.createTextNode(chunk));
                return;
            }
            if (!span) {
                span = document.createElement("span");
                span.className = tone;
                el.appendChild(span);
            }
            span.appendChild(document.createTextNode(chunk));
        };
        const flush = () => { span = null; };
        String(text).replace(GRAFFITI, (token, code, index) => {
            write(String(text).slice(at, index));
            if (code === "X" || code.charAt(0) === "/") {
                tone = null;
                flush();
            } else {
                tone = TONES[code] || null;
                flush();
            }
            at = index + token.length;
            return token;
        });
        write(String(text).slice(at));
    }
    function line(kind, text) {
        const el = document.createElement("span");
        el.className = "line " + kind;
        if (kind === "raw") graffiti(el, text);
        else paint(el, text, kind);
        if (kind === "res")
            annotateObjects(el, text, (obj) => openNested(obj));
        out.appendChild(el);
        while (out.childElementCount > 500) out.removeChild(out.firstElementChild);
        out.scrollTop = out.scrollHeight;
    }

    /* the console's own session carries the pair of codecs showing in its head (a ?ws=
       that names codecs keeps its own): a change hangs up, and the next expression dials
       with the new pair */
    const consoleUrl = () => codecUrl(instance.wsBase, instance.inMime, instance.outMime, true);
    const session = new Session(consoleUrl(), {
        connectTimeout: 4000,
        onopen: () => {
            instance.mConsole.textContent = "connected";
        },
        onerror: () => {
            instance.mConsole.textContent = "not connected";
        },
        onclose: () => {
            instance.mConsole.textContent = "closed";
        }
    });

    async function header() {
        /* the console's whole preamble: its banner (the console object's own header),
           then what goes in and what comes out. it is read on the instance's readers,
           never the console's session, whose answers are printed as results */
        out.textContent = "";
        try {
            const text = String((await evalMtronOn(instance, deref(f(CONSOLE.vid).extend("header")))) || "").trim();
            const value = parseValue(text);
            const banner = value && value.isStr && value.isStr() ? value.js : "";
            String(banner).split("\n").forEach((row) => {
                if (row.trim()) line("raw", row);
            });
        } catch (ignored) {
            /* a machine without a console header just gets the codec line */
        }
        try {
            const text = String((await evalMtronOn(instance, "*boot/file")) || "").trim();
            const value = parseValue(text);
            const uri = value && value.isUri && value.isUri() ? value.js : null;
            const path = uri ? String(uri) : "";
            /* the uri's own name() — the same answer `*boot/file.name()` gives */
            const name = uri ? String(uri.name()) : "";
            if (name) {
                instance.boot = {name: name, path: path};
                if (instance === active) paintBoot(instance);
            }
        } catch (ignored) {
            /* a server that answers no boot file keeps the placeholder */
        }
        line("sys", "in " + instance.inMime + "  ·  out " + instance.outMime);
    }

    function framePrefix() {
        /* TWO DOTS, NOT ONE: a move quotes the frame and the next expression continues
           with `..` — `move(</a>).ws_client::[…]` is a parse error, `move(</a>)..…` is
           the code it names (Marko's rule: the parser's move seam is `..`).
           ALWAYS FRAMED, `::` INCLUDED: a session that was moved to a machine stays
           there — returning the console to the root has to move the session back, or
           every `~::…` expression at the root runs at the machine it was last moved to. */
        return "move(" + angleQuoted(REPL.frame || "::") + ")..";
    }

    /* one expression, moved to the console's frame, on the console's session (30 s) */
    function evaluateThen(expr) {
        return session.request(framePrefix() + String(expr == null ? "" : expr), 30000);
    }

    /* ── references: what the console just named ──────────────────────────
       a result's envelope carries its type (tid) and location (vid); the pill row
       becomes those references, and clicking one reads the object's JSON form.
       x-mtron is complete (the ui form clips), so this is the machine protocol. */
    function renderReferences() {
        const row = instance.chips;
        if (!row) return;
        row.textContent = "";
        REPL.references.forEach((env) => {
            const chip = document.createElement("button");
            chip.type = "button";
            chip.className = "chip ref";
            const tid = document.createElement("span");
            tid.className = "tid";
            tid.textContent = env.shortTid || "value";
            const vid = document.createElement("span");
            vid.className = "vid";
            vid.textContent = " · " + shortVid(env.vid);
            chip.appendChild(tid);
            chip.appendChild(vid);
            chip.title = [env.tid, env.vid].filter(Boolean).join(" @ ");
            chip.addEventListener("click", () => inspectReference(env));
            row.appendChild(chip);
        });
    }

    function reference(text, expr) {
        const env = MtronEnvelope.parse(text);
        if (!env) return;
        env.expr = expr ? String(expr).trim() : null;
        /* one chip per (tid, vid) — and two answers can share both: every explain()
           answer is an explanation at NO vid, so the chip keeps its place but takes
           the LATEST expression and text, or a card opened from it would re-run the
           expression that produced the previous answer. */
        const same = REPL.references.find((r) => r.tid === env.tid && r.vid === env.vid);
        if (same) {
            same.expr = env.expr;
            same.raw = env.raw;
        } else {
            REPL.references.unshift(env);
            if (REPL.references.length > 8) REPL.references.pop();
        }
        renderReferences();
    }

    function run(expr, echo) {
        expr = String(expr || "").trim();
        if (!expr) return Promise.resolve();
        if (echo !== false) line("cmd", expr);
        return evaluateThen(expr).then((result) => {
            line("res", result);
            reference(result, expr);
            return result;
        }).catch((error) => {
            line("err", error && error.message ? error.message : String(error));
        });
    }

    function remember(expr) {
        expr = String(expr || "").trim();
        if (!expr || REPL.commands[REPL.commands.length - 1] === expr) return;
        REPL.commands.push(expr);
        if (REPL.commands.length > 100) REPL.commands = REPL.commands.slice(-100);
        REPL.cursor = REPL.commands.length;
        try {
            localStorage.setItem(historyKey, JSON.stringify(REPL.commands));
        } catch (ignored) {
        }
    }

    instance.replForm.addEventListener("submit", (ev) => {
        ev.preventDefault();
        const value = instance.expr.value;
        instance.expr.value = "";
        remember(value);
        run(value);
    });

    instance.clearButton.addEventListener("click", () => {
        header();
        instance.expr.focus();
    });

    instance.expr.addEventListener("keydown", (ev) => {
        if (ev.key === "ArrowUp") {
            if (!REPL.commands.length) return;
            ev.preventDefault();
            REPL.cursor = Math.max(0, REPL.cursor - 1);
            instance.expr.value = REPL.commands[REPL.cursor];
            instance.expr.setSelectionRange(instance.expr.value.length, instance.expr.value.length);
        } else if (ev.key === "ArrowDown") {
            if (!REPL.commands.length) return;
            ev.preventDefault();
            REPL.cursor = Math.min(REPL.commands.length, REPL.cursor + 1);
            instance.expr.value = REPL.cursor === REPL.commands.length ? "" : REPL.commands[REPL.cursor];
        } else if (ev.key === "l" && (ev.ctrlKey || ev.metaKey)) {
            ev.preventDefault();
            header();
        }
    });

    /* ── the codecs the console speaks ──────────────────────────────────────
       in is how a frame is read, out is how an answer is written. a change drops
       the socket, so the next expression reconnects with the new pair. */
    const wireMime = (el, field) => {
        if (!el) return;
        el.value = instance[field];
        el.addEventListener("change", () => {
            instance[field] = el.value;
            instance.wsUrl = consoleUrl();
            if (instance.wsEp) {
                instance.wsEp.textContent = instance.wsUrl;
                instance.wsEp.title = instance.wsUrl;
            }
            session.url = instance.wsUrl;
            session.close();
            instance.mConsole.textContent = "codecs changed";
            line("sys", "in " + instance.inMime + "  ·  out " + instance.outMime);
        });
    };
    wireMime(instance.inMimeEl, "inMime");
    wireMime(instance.outMimeEl, "outMime");

    instance.mConsole.textContent = "not connected";
    header();
    return Object.assign(REPL, {line, header, evaluateThen, run, remember, framePrefix});
}

/* the ACTIVE instance's console — the names the page code and the panels call */
const line = (kind, text) => {
    if (active) active.console.line(kind, text);
};
const evaluateThen = (expr) => active.console.evaluateThen(expr);
const run = (expr, echo) => active.console.run(expr, echo);

/* readers: one session per output codec. x-mtron is the machine form, x-mtron-ui the
   human form (clipped), json the structure. each keeps its own queue and cache —
   per instance, so one cache per machine; the local pool serves only the roster. */
const localReaders = new Map();

function readerFor(pool, base, mime) {
    let reader = pool.get(mime);
    if (!reader) {
        reader = {session: new Session(codecUrl(base, "application/x-mtron", mime)), cache: new Map()};
        pool.set(mime, reader);
    }
    return reader;
}

/* a json answer is structure; anything else (noobj, a fail, a ui rendering) stays text */
function jsonOrText(text) {
    try {
        return JSON.parse(text);
    } catch (ignored) {
        return text;
    }
}

function readVia(mime, vid, base, pool) {
    const reader = readerFor(pool, base, mime);
    if (reader.cache.has(vid)) return Promise.resolve(reader.cache.get(vid));
    return reader.session.request(deref(vid)).then((text) => {
        const value = jsonOrText(text);
        reader.cache.set(vid, value);
        return value;
    });
}

/* the console's framing over the lossless JSON out codec: the session a panel reads machine
   data from. the frame prefix is the console's (the bound frame), so a `~` read follows the
   page's machine; the answer is JSON, parsed by the JS serializer's fromJSON. */
function evaluateDataOn(instance, expr) {
    if (!instance.dataReader) {
        instance.dataReader = new Session(codecUrl(instance.wsBase, "application/x-mtron", "application/x-mtron+json"));
    }
    /* the console's frame prefix: the console owns the frame (REPL.frame lives in its closure) */
    const prefix = instance.console && typeof instance.console.framePrefix === "function"
        ? instance.console.framePrefix()
        : "move(" + angleQuoted("::") + ")..";
    return instance.dataReader.request(prefix + String(expr));
}

/* one instance's data */
function readAsOn(instance, mime, vid) {
    return readVia(mime, vid, instance.wsBase, instance.readers);
}

/* the app's own page object */
function localRead(mime, vid) {
    return readVia(mime, vid, localBase, localReaders);
}

function readJsonOn(instance, vid) {
    return readAsOn(instance, "application/json", vid);
}

function readPrettyOn(instance, vid) {
    return readAsOn(instance, "application/x-mtron-ui", vid)
        .then((value) => typeof value === "string" ? value : String(value));
}

/* evaluate an arbitrary expression on the JSON socket — a panel that needs a
   projection (a tree, a count) instead of one object's value. */
function evalJsonOn(instance, expr) {
    return readerFor(instance.readers, instance.wsBase, "application/json").session.request(String(expr)).then(jsonOrText);
}

/* ── the object card ──────────────────────────────────────────────────────
   one algorithm, two hosts: the dialog (expression line, copy, close) and a
   pinned card (title left, vid right, unpin). the card owns its views and
   reads; the codecs are shared. */
function emptyObjCard() {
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
        history: []
    };
}

/* pinned card root -> its objCard, so a card that leaves the page can end its panel */
const CARDS = new WeakMap();

function objCardButton(host, tab) {
    return host.tabs.querySelector('[data-tab="' + tab + '"]');
}

/* a card reads from the instance that owns it: a page's cards from their own
   machine (they may mount while another instance is active), the dialog's from
   whichever machine is active when it opens. */
function instOf(host) {
    return (host && host.instance) || active;
}

function objCardDot(host, state) {
    if (host.dot) setDot(host.dot, state);
}

function resetObjCard(objCard, host, keepHistory) {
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
    if (!keepHistory) objCard.history = [];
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

function renderObjCard(objCard, host) {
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

function setObjCardView(objCard, host, tab, value, kind) {
    if (kind === "dom") objCard.views[tab] = {node: value, kind: "dom"};
    else objCard.views[tab] = {text: value, kind: kind || "sys"};
    const button = objCardButton(host, tab);
    if (button) {
        button.disabled = false;
        button.hidden = false;
    }
    if (objCard.tab === tab) renderObjCard(objCard, host);
}

function enableJson(host) {
    const button = objCardButton(host, "json");
    if (button) button.disabled = false;
}

function ensurePretty(objCard, host) {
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
    objCardDot(host, "busy");
    readPrettyOn(instOf(host), env.vid).then((text) => {
        if (objCard.sessionRaw != null) return;
        objCardDot(host, "up");
        setObjCardView(objCard, host, "mtron", text, "res");
    }).catch(() => {
        objCardDot(host, "bad");
        setObjCardView(objCard, host, "mtron", env.raw, "res");
    });
}

function ensureJson(objCard, host) {
    const env = objCard.env;
    if (!env || !env.vid) return;
    if (objCard.jsonLoaded) return;
    objCard.jsonLoaded = true;
    setObjCardView(objCard, host, "json", "reading " + env.vid + " as json…", "sys");
    objCardDot(host, "busy");
    readJsonOn(instOf(host), env.vid).then((value) => {
        objCardDot(host, "up");
        if (objCard.sessionRaw != null) return;
        if (value === null) setObjCardView(objCard, host, "json", "noobj", "sys");
        else if (typeof value === "string") setObjCardView(objCard, host, "json", value, "res");
        else setObjCardView(objCard, host, "json", JSON.stringify(value, null, 2), "json");
    }).catch((error) => {
        objCardDot(host, "bad");
        setObjCardView(objCard, host, "json", String(error && error.message ? error.message : error), "err");
    });
}

/* A PANEL MAY DECLARE MORE THAN ONE VIEW (a space's graph): the card grows a tab for each and
   mounts it lazily, on the same api and lifetime the panel has. */
function hidePanelTabs(host) {
    host.tabs.querySelectorAll(".popup-tab").forEach((button) => {
        const own = button.dataset.tab === "panel" || button.dataset.tab === "mtron" || button.dataset.tab === "json";
        if (!own) {
            button.hidden = true;
            button.disabled = true;
        }
    });
}

function enablePanelTabs(host, objCard) {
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

function ensurePanelView(objCard, host, view) {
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

function objCardTabTo(objCard, host, tab) {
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

function mountObjPanel(objCard, host, env) {
    const factory = objCard.objPanel;
    if (!factory) return;
    /* the card's own machine: a page's cards mount against their instance even
       when another instance is the active one at that moment */
    const owner = instOf(host);
    setObjCardView(objCard, host, "panel", "panel…", "sys");
    objCard.life = new AbortController();
    const api = {
        /* aborts when the card lets this panel go: its polls and listeners end with it */
        signal: objCard.life.signal,
        consoleElement: owner.consoleElement,
        allowModule: vid => canLoadRenderers(owner) && /^\/(?:portal\/js\/cards|fs\/boot\/space\/web\/cards)\/[A-Za-z0-9_-]+\.js$/.test(vid),
        json: () => env.value ? Promise.resolve(plain(env.value)) : env.vid ? readJsonOn(owner, env.vid) : Promise.resolve(null),
        pretty: () => env.vid && !env.value ? readPrettyOn(owner, env.vid) : Promise.resolve(env.raw),
        /* a panel that acts on the machine does it over that machine's mtron socket */
        eval: (expr) => owner.console.evaluateThen(expr),
        /* THE DATA SESSION: the console's framing (its bound frame) over the lossless JSON out
           codec — a panel's read answers JSON (its _tid/_vid/_value kept), never the human form */
        data: (expr) => evaluateDataOn(owner, expr),
        evalJson: (expr) => evalJsonOn(owner, expr),
        read: (vid) => vid ? readJsonOn(owner, vid) : Promise.resolve(null),
        /* a read AS a mime: a card's code is fetched as application/x-mtron+js, so the
           machine answers the source itself rather than an mtron value holding it */
        readAs: (mime, vid) => vid ? readAsOn(owner, mime, vid) : Promise.resolve(null),
        view: (url) => activateEndpoint(url),
        instance: owner.wsBase,
        fsspaces: () => owner.fsspaces || [],
        mtron: (expr) => evalMtronOn(owner, expr),
        /* a panel's long call (a chat) rides its own lane and its own wait: `timeoutMs`
           0 means no timer — the answer comes when the machine's model is done */
        mtronApart: (expr, lane, timeoutMs) => evalMtronOn(owner, expr, apartReaders(owner, lane), timeoutMs),
        open: (env) => inspectReference(env || {}),
        at: (text) => {
            if (host.at) host.at.textContent = text;
        },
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
   text keeps its look, only the cursor changes. shift-click opens its ?docq. */
function annotateObjects(root, text, open) {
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
            btn.title = (obj.vid ? obj.vid : obj.raw) + (obj.vid ? " · shift-click for ?docq" : "");
            btn.addEventListener("click", (ev) => {
                ev.preventDefault();
                ev.stopPropagation();
                if (ev.shiftKey && obj.vid) {
                    const docq = f(obj.vid).q("docq", "");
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

function updateBack(objCard, host) {
    if (host.back) host.back.hidden = objCard.history.length === 0;
}

function inspectObjCard(objCard, host, env, options) {
    resetObjCard(objCard, host, options && options.keepHistory);
    objCard.env = env;
    if (env.vid && !env.value && f(env.vid).hasQ("subq")) {
        if (host.at) host.at.textContent = env.vid;
        setObjCardView(objCard, host, "mtron", "Waiting for a publication", "sys");
        renderObjCard(objCard, host);
        return;
    }
    /* a type obj serializes as tid::T[…]@vid — route it to the type panel
       regardless of which tid (base type) it refines */
    objCard.objPanel = (instOf(host)?.panelLibrary || MtronObjPanels).resolve(env.isType ? "type" : env.tid, env.base, instOf(host)?.renderers);
    if (objCard.objPanel) {
        const button = objCardButton(host, "panel");
        button.hidden = false;
        button.disabled = false;
        enablePanelTabs(host, objCard);
    }
    /* a type's label is its vid's last segment (its name), not its tid */
    if (host.title) {
        const label = (env.isType && env.vid)
            ? f(env.vid).name()
            : (env.shortTid || "value");
        host.title.textContent = label;
    }
    if (host.at) host.at.textContent = env.vid || "no vid";
    if (host.expr) {
        if (options && options.expr) host.expr.textContent = options.expr;
        else host.expr.textContent = env.expr ? "mtron> " + env.expr : "";
    }
    setObjCardView(objCard, host, "mtron", env.vid ? "pretty-printing…" : env.raw, env.vid ? "sys" : "res");
    if (env.vid) enableJson(host);
    objCard.tab = objCard.objPanel ? "panel" : "mtron";
    if (objCard.objPanel) mountObjPanel(objCard, host, env);
    else probeRecPanel(objCard, host, env);
    renderObjCard(objCard, host);
    if (!objCard.objPanel && env.vid) ensurePretty(objCard, host);
    /* an env may name the view to open on (the topology view opens a machine's network on its
       [topology] tab); a view the card does not have leaves it where it opened */
    if (env.view) objCardTabTo(objCard, host, env.view);
    updateBack(objCard, host);
    if (options && options.open && host.dialog && !host.dialog.open) host.dialog.showModal();
}

/* AN UNREGISTERED TID MAY STILL BE A REC: the envelope names a value's base when the text is
   in hand (a clicked object), but a page card names only a tid and an address — so the card
   asks the machine once (the x-mtron read its panel would make anyway) and wears the default
   rec panel when the answer is a rec. any other value keeps the default card (mtron/json). */
function probeRecPanel(objCard, host, env) {
    if (!env || env.isType || objCard.objPanel) return;
    /* the value's text when the card holds it (an answer's result), the address when the
       card stands on one (a page card, a clicked address) */
    const bare = env.raw == null || env.raw === "" || env.raw === env.vid || env.raw === "<" + env.vid + ">";
    const read = env.vid && bare
        ? evalMtronOn(instOf(host), deref(env.vid))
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
        objCard.objPanel = (instOf(host)?.panelLibrary || MtronObjPanels).resolve("rec");
        if (!objCard.objPanel) return;
        const button = objCardButton(host, "panel");
        if (button) {
            button.hidden = false;
            button.disabled = false;
        }
        enablePanelTabs(host, objCard);
        objCard.tab = "panel";
        mountObjPanel(objCard, host, env);
        renderObjCard(objCard, host);
    }).catch(() => { /* no answer: the default card stands */ });
}

function nestedObjCard(objCard, host, obj) {
    objCard.history.push({
        title: host.title ? host.title.textContent : "",
        at: host.at ? host.at.textContent : "",
        expr: host.expr ? host.expr.textContent : "",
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

function backObjCard(objCard, host) {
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
    if (host.title) host.title.textContent = state.title;
    if (host.at) host.at.textContent = state.at;
    if (host.expr) host.expr.textContent = state.expr;
    renderObjCard(objCard, host);
    updateBack(objCard, host);
}

const modalHost = {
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
const modalObjCard = emptyObjCard();

/* ── the obj modal's trail: ‹ [pick] › ────────────────────────────────────
   every object the modal shows is pushed onto a trail; the marks walk it and the pick
   jumps anywhere in it, so a chain of uri clicks can be retreated. it sits at the
   dialog's bottom LEFT (the actions row's far end) because history is navigation, not
   an action on the object in front of you. */
const modalTrail = [];
let modalAt = -1;

/* THE TRAIL OUTLIVES A REFRESH: the entries are addresses, not payloads (no raw is kept),
   so the whole history is a few hundred bytes in the browser's local store — the same
   place the console keeps its input history. */
const MODAL_TRAIL_KEY = "metatron.modal.trail";
const MODAL_TRAIL_MAX = 60;
/* the trail stores an address normalized (absent -> null), while a card's env may carry
   undefined: compare what the two spell, not the raw fields */
const trailKey = (value) => (value == null || value === "" ? null : String(value));

function loadTrail() {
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

function saveTrail() {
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
const modalNav = {prev: null, pick: null, next: null};
const trailLabel = (env) => {
    const name = env.shortTid || env.label || (env.vid ? f(env.vid).asNode().name() : "") || env.tid || "obj";
    const at = env.vid ? String(env.vid) : (env.tid ? String(env.tid) : "");
    return at && at !== name ? name + "  ·  " + at : String(name);
};
/* THE MODAL TRAIL, ALSO ON THE SIDEBAR: the same stack the dialog's < [pick] > walks,
   laid out flat so a modal you left can be two clicks away while the page is on screen. */
function paintHistory() {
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

function paintTrail() {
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
function saveModalView() {
    const entry = modalTrail[modalAt];
    const shown = modalObjCard && modalObjCard.env;
    if (!entry || !shown) return;
    if (trailKey(shown.tid) !== trailKey(entry.tid) || trailKey(shown.vid) !== trailKey(entry.vid)
        || trailKey(shown.expr) !== trailKey(entry.expr)) return;
    entry.view = modalObjCard.tab || null;
    /* the tab is history too: it persists without waiting for the trail's next repaint */
    saveTrail();
}
function rememberModal(env) {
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
function goModal(index) {
    if (index < 0 || index >= modalTrail.length) return;
    saveModalView();
    modalAt = index;
    paintTrail();
    /* the entry IS the env, its `view` included: the card opens on the tab it was left on */
    inspectObjCard(modalObjCard, modalHost, modalTrail[index], {open: true});
}
(function wireModalTrail() {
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
})();

/* WHICH BOOT FILE THE SERVER ON SCREEN RUNS — a server-wide fact, so it lives in the
   page bar (one element) and is painted for whichever instance is active: the NAME in
   the text, the whole address in the tooltip. read once per instance, remembered on it. */
function paintBoot(instance) {
    const el = $("#boot-file");
    if (!el) return;
    const boot = instance && instance.boot;
    el.textContent = boot ? boot.name : "…";
    el.title = boot ? boot.path : "the boot file this server was started with";
}

function inspectReference(env) {
    saveModalView();
    rememberModal(env);
    /* the entry remembers the view it was left in: a reopen lands on it unless the caller
       names a view (a [topology] door asks for its tab explicitly) */
    const entry = modalTrail[modalAt];
    const view = env.view || (entry && entry.view) || null;
    inspectObjCard(modalObjCard, modalHost, Object.assign({}, env, {view}), {open: true});
}

function openNested(obj) {
    /* leaving the card for a nested object: the trail keeps the tab it was left on */
    saveModalView();
    nestedObjCard(modalObjCard, modalHost, obj);
}

function popupBack() {
    backObjCard(modalObjCard, modalHost);
}

/* one pinned card factory: the dialog's pin and a loaded page's cards both use it.
   `opts.instance` names the machine the card reads from — a page's cards belong to
   their own instance, the dialog's to whichever machine is active. */
function mountPinnedObjCard(env, options) {
    const opts = options || {};
    const owner = opts.instance || active;
    const root = document.createElement("article");
    root.className = "obj-card";
    root.dataset.tid = env.tid || "";
    root.dataset.vid = env.vid || "";
    root.dataset.label = opts.label || env.shortTid || "value";
    root.dataset.view = opts.view || "panel";
    applySpan(root, opts.col, opts.row);
    root.innerHTML = '<header class="obj-card-head">' +
        '<button type="button" class="obj-card-grip" title="drag to move" aria-label="move">⠿</button>' +
        '<span class="obj-card-title"></span>' +
        '<div class="popup-tabs" role="tablist">' +
        '<button type="button" class="popup-tab" data-tab="panel" hidden>panel</button>' +
        '<button type="button" class="popup-tab" data-tab="mtron">mtron</button>' +
        '<button type="button" class="popup-tab" data-tab="json" disabled>json</button></div>' +
        '<span class="obj-card-vid"></span>' +
        '<button type="button" class="obj-card-expand" title="open in the obj modal" aria-label="expand">⛶</button>' +
        '<button type="button" class="obj-card-unpin" title="unpin">×</button></header>' +
        '<div class="popup-out"></div>' +
        '<button type="button" class="obj-card-resize" title="drag to resize" aria-label="resize">◢</button>';
    const host = {
        instance: owner,
        dialog: null,
        title: root.querySelector(".obj-card-title"),
        at: root.querySelector(".obj-card-vid"),
        expr: null,
        tabs: root.querySelector(".popup-tabs"),
        out: root.querySelector(".popup-out"),
        dot: null,
        back: null,
        openObject: (obj) => inspectReference({
            tid: obj.tid,
            vid: obj.vid,
            raw: obj.raw,
            shortTid: obj.shortTid,
            isType: obj.isType
        })
    };
    const objCard = emptyObjCard();
    CARDS.set(root, objCard);
    objCard.sessionCard = (record, address) => {
        if (!record.isRec()) return;
        const signature = writeObj(record);
        if (objCard.sessionSignature === signature) return;
        objCard.sessionSignature = signature;
        const card = plain(record);
        const value = record.at("value");
        const tab = objCard.tab;
        const next = {...env, card, address, tid: card.tid || env.tid};
        objCard.sessionRaw = null;
        if (!value.isNoObj()) {
            next.value = value;
            next.raw = writeObj(value);
            objCard.sessionRaw = next.raw;
        }
        inspectObjCard(objCard, host, next, {open: false});
        if (next.value) {
            objCard.prettyLoaded = objCard.jsonLoaded = true;
            setObjCardView(objCard, host, "mtron", next.raw, "res");
            setObjCardView(objCard, host, "json", JSON.stringify(plain(value), null, 2), "json");
        }
        objCardTabTo(objCard, host, tab);
        if (host.title) host.title.textContent = card.label || root.dataset.label;
        host.at.title = address;
    };
    /* EXPAND: the same object, in the modal — the card stays pinned underneath, and the
       modal is the resizeable form (its corner grip). the modal reads from the ACTIVE
       machine, so a card of another instance is activated first. */
    root.querySelector(".obj-card-expand").addEventListener("click", (ev) => {
        ev.stopPropagation();
        if (owner && owner !== active) activate(owner);
        inspectReference({
            tid: env.tid || null,
            vid: env.vid || null,
            raw: env.vid ? String(env.vid) : String(env.tid || ""),
            shortTid: opts.label || env.shortTid || "value"
        });
    });
    root.querySelector(".obj-card-unpin").addEventListener("click", () => {
        const parent = root.parentElement;
        root.remove();
        if (parent && parent.id === "pinned" && parent.childElementCount === 0) parent.hidden = true;
    });
    root.querySelectorAll(".popup-tab").forEach((button) => {
        button.addEventListener("click", () => {
            objCardTabTo(objCard, host, button.dataset.tab);
            root.dataset.view = button.dataset.tab;
        });
    });
    makeDraggable(root);
    makeResizable(root);
    inspectObjCard(objCard, host, env, {open: false});
    if (host.title) host.title.textContent = root.dataset.label;
    if (opts.view) objCardTabTo(objCard, host, opts.view);
    const parent = opts.parent || owner.pinned;
    parent.appendChild(root);
    if (parent.id === "pinned") parent.hidden = false;
    if (opts.close && modalHost.dialog.open) modalHost.dialog.close();
    return root;
}

function pinObjCard() {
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

/* the console's input, output and history are per instance; only the keyboard
   shortcut is the page's: "/" focuses whichever machine's console is on screen */
document.addEventListener("keydown", (ev) => {
    const tag = (document.activeElement || {}).tagName || "";
    const typing = /^(INPUT|TEXTAREA|SELECT)$/.test(tag);
    if (ev.key === "/" && !typing && active) {
        ev.preventDefault();
        active.expr.focus();
    }
});

/* ── input history: up/down on any text field ─────────────────────────────
   every text field on the page keeps its own little shell history — up for the
   older entry, down for the newer, and down past the end restores what was being
   typed. delegated, so a field a panel mints later has it too. a field names its
   own key with data-history="<key>" (data-history="off" opts out, as the console's
   REPL does: it keeps its own per-server history). otherwise the key is the panel
   the field stands in and its place among that panel's fields. entries persist,
   like the console's. */
const FIELD_HISTORY_PREFIX = "metatron.field.history.";
const FIELD_HISTORY_MAX = 50;

function fieldHistoryKey(field) {
    const declared = field.dataset ? field.dataset.history : null;
    if (declared) return declared === "off" ? null : declared;
    const host = field.closest(".mpanel, .obj-card, dialog, section, form") || document.body;
    const owner = (host.dataset && (host.dataset.tid || host.id))
        || String(host.className || "").trim() || host.id || "page";
    const peers = Array.from(host.querySelectorAll("input, textarea"))
        .filter((el) => !(el.dataset && el.dataset.history === "off"))
        .filter((el) => el.tagName === "TEXTAREA" || !el.type || el.type === "text" || el.type === "search");
    return owner + "#" + peers.indexOf(field);
}

function fieldHistory(key) {
    try {
        const entries = JSON.parse(localStorage.getItem(FIELD_HISTORY_PREFIX + key) || "[]");
        return Array.isArray(entries) ? entries : [];
    } catch (ignored) {
        return [];
    }
}

function rememberFieldHistory(key, value) {
    const text = String(value == null ? "" : value).trim();
    if (!text) return;
    const entries = fieldHistory(key);
    if (entries[entries.length - 1] === text) return;
    entries.push(text);
    while (entries.length > FIELD_HISTORY_MAX) entries.shift();
    try {
        localStorage.setItem(FIELD_HISTORY_PREFIX + key, JSON.stringify(entries));
    } catch (ignored) {
        /* a full or disabled store keeps the session's history only */
    }
}

document.addEventListener("keydown", (ev) => {
    const field = ev.target;
    if (!field || !field.tagName) return;
    const textual = field.tagName === "TEXTAREA"
        || (field.tagName === "INPUT" && (!field.type || field.type === "text" || field.type === "search"));
    if (!textual) return;
    if (ev.key === "Enter" && !ev.shiftKey && !ev.altKey && !ev.ctrlKey && !ev.metaKey) {
        const key = fieldHistoryKey(field);
        if (key) {
            rememberFieldHistory(key, field.value);
            field.__history = null;   /* the next up starts from the newest entry */
        }
        return;
    }
    if (ev.key !== "ArrowUp" && ev.key !== "ArrowDown") return;
    if (ev.altKey || ev.ctrlKey || ev.metaKey) return;
    /* in a textarea the arrows are the caret's until they reach the edge */
    if (field.tagName === "TEXTAREA") {
        if (field.selectionStart !== field.selectionEnd) return;
        if (ev.key === "ArrowUp" && field.selectionStart !== 0) return;
        if (ev.key === "ArrowDown" && field.selectionStart !== field.value.length) return;
    }
    const key = fieldHistoryKey(field);
    if (!key) return;
    const entries = fieldHistory(key);
    if (!entries.length) return;
    /* the cursor and the draft live on the ELEMENT (a cloned card is a new field
       with a new cursor), while the entries come from the key */
    const state = field.__history || (field.__history = {cursor: entries.length, draft: field.value});
    if (ev.key === "ArrowUp") {
        if (state.cursor >= entries.length) state.draft = field.value;
        if (state.cursor === 0) {
            ev.preventDefault();
            return;
        }
        state.cursor -= 1;
        field.value = entries[state.cursor];
    } else {
        if (state.cursor >= entries.length) return;
        state.cursor += 1;
        field.value = state.cursor === entries.length ? state.draft : entries[state.cursor];
    }
    field.setSelectionRange(field.value.length, field.value.length);
    ev.preventDefault();
});

/* a value committed on blur (a press of compile, a table pick) is history too */
document.addEventListener("change", (ev) => {
    const field = ev.target;
    if (!field || !field.tagName) return;
    const textual = field.tagName === "TEXTAREA"
        || (field.tagName === "INPUT" && (!field.type || field.type === "text" || field.type === "search"));
    if (!textual) return;
    const key = fieldHistoryKey(field);
    if (key) rememberFieldHistory(key, field.value);
});

/* ── actions: an expression and the surface it lands on ──────────────────
   the console's url protocol, carried on any page: ?mtron=<expr>&at=<surface>.
   every clickable action renders as a real anchor, so copy-link works. */
const SURFACES = {
    "web/console": (action) => run(action.expr),
    "popup": (action) => showPopup(action)
};

function act(expr, at) {
    expr = String(expr || "").trim();
    if (!expr) return;
    const surface = at && SURFACES[at] ? at : "web/console";
    if (at && !SURFACES[at]) line("sys", "unknown at=" + at + " — using web/console");
    SURFACES[surface]({expr: expr, at: surface});
    if (surface === "web/console")
        $("#console-card").scrollIntoView({behavior: "smooth", block: "center"});
}

function actionHref(expr, at) {
    const url = new URL(location.href);
    url.searchParams.delete("mtron");
    url.searchParams.delete("at");
    url.searchParams.set("mtron", expr);
    if (at && at !== "web/console") url.searchParams.set("at", at);
    return url.pathname + url.search + url.hash;
}

function actionLink(label, expr, at, cls) {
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

function showPopup(action) {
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

document.addEventListener("click", (ev) => {
    const anchor = ev.target && ev.target.closest ? ev.target.closest("a[data-act]") : null;
    if (!anchor) return;
    if (ev.button !== 0 || ev.metaKey || ev.ctrlKey || ev.shiftKey || ev.altKey) return;
    ev.preventDefault();
    act(anchor.dataset.expr, anchor.dataset.at);
});

function cleanActionParams() {
    const url = new URL(location.href);
    url.searchParams.delete("mtron");
    url.searchParams.delete("at");
    history.replaceState(null, "", url.pathname + url.search + url.hash);
}

function showPending(expr, at) {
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

/* ── boot ──────────────────────────────────────────────────────────────── */
/* ── physical machine stats ─────────────────────────────────────────────
   evaluate sys_stat() on the x-mtron socket, so the byte values keep their
   unit — the json codec drops it. */
const BYTE_UNITS = {bB: 1, kB: 1024, mB: 1048576, gB: 1073741824, tB: 1099511627776, pB: 1125899906842624};

function statVal(v) {
    return v && typeof v === "object" && "js" in v ? v.js : v;
}

function statBytes(v) {
    if (!v || typeof v !== "object" || !("js" in v) || !v.tid) return NaN;
    const unit = v.tid.name();
    return (v.js || 0) * (BYTE_UNITS[unit] || 1);
}

function humanBytes(n) {
    if (!Number.isFinite(n)) return "—";
    if (n >= 1099511627776) return (n / 1099511627776).toFixed(1) + "tB";
    if (n >= 1073741824) return (n / 1073741824).toFixed(1) + "gB";
    if (n >= 1048576) return (n / 1048576).toFixed(1) + "mB";
    if (n >= 1024) return (n / 1024).toFixed(1) + "kB";
    return n + "B";
}

function statChip(k, v, title) {
    const chip = document.createElement("span");
    chip.className = "stat";
    const key = document.createElement("span");
    key.className = "k";
    key.textContent = k;
    const val = document.createElement("span");
    val.className = "v";
    val.textContent = v;
    chip.appendChild(key);
    chip.appendChild(val);
    if (title) chip.title = title;
    return chip;
}

/* the stats strip is the ACTIVE machine's, not the page's own host: the `at` pill
   names that machine (the authority its tab shows) and sys_stat() is read on it.
   the numbers are cached per instance, so a switch repaints at once and the fresh
   read lands a beat later. a machine that cannot answer says so rather than leaving
   a blank (some builds abort the connection on sys_stat — see loadStats). */
function renderStats(s, instance) {
    const el = $("#topbar-stats");
    if (!el || !instance) return;
    const chips = [statChip("at", instance.name, instance.wsBase)];
    const rec = s && typeof s.isRec === "function" && s.isRec() ? s : null;
    if (rec) {
        const g = (key) => rec.at(key).orElse(undefined);
        const memFree = statBytes(g("free_mem_phys"));
        const memTotal = statBytes(g("total_mem_phys"));
        const diskFree = statBytes(g("disk_free"));
        const diskTotal = statBytes(g("disk_total"));
        const cpu = statVal(g("cpu_load"));
        const model = statVal(g("cpu_model"));
        const cores = statVal(g("processor"));
        if (Number.isFinite(memFree) && Number.isFinite(memTotal))
            chips.push(statChip("mem", humanBytes(memFree) + " / " + humanBytes(memTotal)));
        if (Number.isFinite(diskFree) && Number.isFinite(diskTotal))
            chips.push(statChip("disk", humanBytes(diskFree) + " / " + humanBytes(diskTotal)));
        if (cpu != null && cpu !== "")
            chips.push(statChip("load", (typeof cpu === "number" ? Math.round(cpu) : cpu) + "%"));
        if (model)
            chips.push(statChip("cpu", (cores ? cores + " cores · " : "") + String(model).split(" w/ ")[0]));
    } else if (instance.statsError) {
        chips.push(statChip("stats", "—", "sys_stat() on " + instance.name + ": " + instance.statsError));
    }
    el.replaceChildren(...chips);
}

/* repaint the strip from the active machine's cached numbers */
function renderActiveStats() {
    if (active) renderStats(active.stats, active);
}

/* ── the machine's file systems ───────────────────────────────────────────
   a fsspace names a SCHEME (its pattern, e.g. mfs:#) over a host directory (its
   route). the page searches for them when it loads, so a load/save picker can offer
   the choice; the query answers an OBJS of fsspace recs, which the serializer parses.
   the scheme is the machine's own name for its file system (mfs: on one, fs: on
   another), so it is discovered, never assumed. */
const FSSPACE_QUERY = "<::mem/space>.{1,3}mult(+).*_.??(fsspace::T)";

function fsspaceOf(rec) {
    if (!rec.isRec()) return null;
    const pattern = rec.at("pattern");
    if (pattern.isNoObj()) return null;
    const scheme = String(pattern).replace(/#.*$/, "").replace(/:$/, "").trim();
    if (!scheme) return null;
    const route = rec.at("route");
    const root = route.isRec() ? [...route.js.values()].map((value) => String(value))[0] : null;
    return {scheme: scheme, root: root || null, vid: rec.vid ? rec.vid.toString() : null, name: rec.vid ? rec.vid.name() : scheme};
}

async function loadFsspaces(instance) {
    const text = String((await evalMtronOn(instance, FSSPACE_QUERY)) || "").trim();
    if (!text || text === "noobj" || /^fail::/.test(text)) return [];
    return [...parseValue(text).stream()].map(fsspaceOf).filter(Boolean);
}

/* evaluate one expression on the x-mtron (structural) socket — unit- and
   vid-preserving; the json codec drops tids/vids, so the stats strip and
   the panels that need the raw machine form read through here. a BACKGROUND read
   passes its own pool: its queue is separate, so a panel's probes (several reads deep)
   never hold the page's polls behind them. A CALL THAT RUNS FOR MINUTES ASKS FOR ITS OWN
   WAIT — a chat answers when the model is done, and 0 means no timer at all; every other
   read keeps the 15 s ceiling. a machine that does not answer (a timeout, a dropped
   socket) answers "" at once, so one aborted sys_stat() never stalls the reads queued
   behind it. */
function evalMtronOn(instance, expr, pool, timeoutMs) {
    const reader = readerFor(pool || instance.readers, instance.wsBase, "application/x-mtron");
    return reader.session.request(String(expr), timeoutMs).catch(() => "");
}

/* sys_stat() on the ACTIVE machine: its numbers, read over its own socket. a machine
   that cannot answer is REMEMBERED — some builds abort the websocket on sys_stat()
   (the reply never comes, the connection closes), and the strip must say so instead
   of staying blank while the poll keeps killing a socket every tick. */
async function loadStats() {
    /* NEVER TWO IN FLIGHT: a slow sys_stat() would otherwise be queued behind its own
       predecessor every poll tick, on the same reader every panel reads through */
    if (loadStats.busy) return;
    loadStats.busy = true;
    try {
        await loadStatsNow();
    } finally {
        loadStats.busy = false;
    }
}

async function loadStatsNow() {
    if (!active) return;
    const instance = active;
    let text = "";
    let problem = null;
    try {
        text = String((await evalMtronOn(instance, "sys_stat()")) || "").trim();
    } catch (error) {
        problem = error && error.message ? error.message : String(error);
    }
    if (text && !/^fail::/.test(text)) {
        try {
            instance.stats = parseValue(text);
        } catch (error) {
            problem = error && error.message ? error.message : String(error);
        }
    } else if (!problem) {
        problem = text ? text.replace(/^fail::/, "") : "no answer";
    }
    if (problem) {
        instance.stats = null;
        instance.statsError = problem;
        instance.statsFailedAt = Date.now();
    } else {
        instance.statsError = null;
    }
    if (instance === active) renderStats(instance.stats, instance);
}

/* the topbar's identity: the machine the active tab stands for */
function renderIdentity() {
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

/* a bind wildcard (0.0.0.0 / ::) is the machine's own address, not a dialable
   one — swap it for the machine's name so the jump actually lands */
function resolveEndpoint(name, endpoint) {
    try {
        const url = new URL(endpoint, location.href);
        if (url.hostname === "0.0.0.0" || url.hostname === "::" || url.hostname === "[::]" || url.hostname === "0:0:0:0:0:0:0:1")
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
const INSTANCES = new Map();   // authority -> instance

/* the authority a ws endpoint names: host:port (the roster's tab key) */
function authorityOf(base) {
    try {
        return new URL(base, location.href).host || String(base);
    } catch (ignored) {
        return String(base);
    }
}

/* the machine this page is served from (the roster's reader)? */
function instanceIsLocal(instance) {
    return !!instance && authorityOf(instance.wsBase) === authorityOf(localBase);
}

/* one machine's whole view — its own <main>, console, readers and page object.
   the console connects lazily, on the first read or expression. */
function createInstance(name, endpoint) {
    const base = String(endpoint);
    const main = MAIN_TEMPLATE.cloneNode(true);
    const instance = {
        name: String(name || authorityOf(base)),
        wsBase: base,
        wsUrl: codecUrl(base, "application/x-mtron", "application/x-mtron-ui", true),
        /* the console's codecs: in reads a frame, out writes an answer */
        inMime: "application/x-mtron",
        outMime: "application/x-mtron-ui",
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
function activate(instance) {
    if (!instance) return;
    if (active === instance) {
        syncChrome();
        /* a re-click retries a machine whose sys_stat() failed */
        if (active.statsError) loadStats();
        return;
    }
    PAGE_PANEL.replaceChildren(instance.main, PAGE_FOOTER);
    active = instance;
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
function syncChrome() {
    if (!active) return;
    renderIdentity();
    active.page.sync();
    document.title = active.page.docTitle || "metatron";
    refreshPlace();
}

/* THE TAB IS A THREAD: it is always AT a machine, so its title is host + frame —
   "booger::", "booger::a::", "booger::b::c::". the machine answers both: ::net/host is its
   name, and *<~>.vid() is the frame it is at, which a move changes. */
/* a PLACE IS A NAME AND A LOCATION: anything else (a quoted string, an `at` expression, a
   vid in angle brackets) is not a place, and a title is no spot for it. `*<~>.vid()`
   answers `<::>` — the brackets are the serializer's, not the location's. */
function cleanName(text) {
    const name = String(text == null ? "" : text).replace(/^<|>$/g, "").trim();
    return /^[A-Za-z0-9][A-Za-z0-9._-]*$/.test(name) ? name : "";
}

function cleanFrame(vid) {
    /* a machine is a location, ::a::b:: (ruling 11); anything else is the root, :: */
    const at = String(vid == null ? "" : vid).replace(/^<|>$/g, "").trim();
    return /^::(?:[A-Za-z0-9_.-]+::)*$/.test(at) ? at : "::";
}

function placeOf(instance) {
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

let placing = 0;

function refreshPlace() {
    if (!active) return;
    const instance = active;
    const ticket = ++placing;
    placeOf(instance).then((place) => {
        if (ticket !== placing || instance !== active) return;
        instance.page.hostName = place.name;
        instance.page.frame = place.at;
        document.title = (place.name || "metatron") + place.at;
    }).catch(() => {
    });
}

document.addEventListener("metatron:frame", refreshPlace);

/* ── the tab's place, remembered ──────────────────────────────────────────
   A MACHINE IS WHERE A THREAD IS. the console's frame is stored per instance, so a
   refresh puts the tab back on the machine it was on; a frame that no longer exists (a
   reboot mints new ones) resolves to the root, and its stale entry is dropped. */
function frameStore(instance) {
    return "metatron.frame" + (instanceIsLocal(instance) ? "" : ":" + instance.name);
}

function rememberFrame(instance, frame) {
    if (!instance) return;
    try {
        if (frame) localStorage.setItem(frameStore(instance), String(frame));
        else localStorage.removeItem(frameStore(instance));
    } catch (ignored) {
    }
}

function restoreFrame(instance) {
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
        const answer = String(text || "").trim();
        if (/^machine::/.test(answer)) {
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
function pointAt(instance) {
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
function instanceFor(name, endpoint) {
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
async function activateServer(name, endpoint) {
    const known = instanceFor(name, endpoint);
    if (known) {
        activate(known);
        return known;
    }
    const instance = createInstance(name, endpoint);
    activate(instance);
    try {
        await instance.page.loadPage(instance.page.PAGE);
    } catch (error) {
        instance.console.line("err", "page load: " + (error && error.message ? error.message : error));
    }
    restyleTabs();
    return instance;
}

/* the local link and a panel's api.view(url): the same native switch, no reload */
function activateEndpoint(url) {
    const base = url ? String(url) : localBase;
    return activateServer(authorityOf(base), base);
}

/* restyle every server tab: the active machine is current, the open ones are
   live, everything else is greyed. covers the nested menu entries too. */
function restyleTabs() {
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

async function loadServers() {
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
            try { url = new URL(endpoint, location.href); } catch (ignored) { return; }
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
        try { host = new URL(endpoint, location.href).hostname || authority; } catch (ignored) { }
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

async function refresh() {
    if (refreshing) return;
    refreshing = true;
    try {
        renderIdentity();
        renderActiveStats();
        /* the frame a machine is at can change without an event (a console `move`):
           the tab's host/frame follows on the same tick */
        refreshPlace();
        /* a machine that just aborted sys_stat() is not asked again on the next tick:
           activation retries it, and so does the poll after a minute */
        if (active && (!active.statsError || Date.now() - (active.statsFailedAt || 0) > 60000)) loadStats();
    } finally {
        refreshing = false;
    }
}

/* the static cards' spans and the example chips are per <main>, so every
   instance does them for its own clone in createInstance(); the highlighter (one
   grammar for the whole page) loads once, and re-tints whatever is already out. */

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

/* ── boot ────────────────────────────────────────────────────────────────
   the page's own machine is the first instance; every other tab opens on demand
   and keeps its connections once it has them. */
const home = createInstance(authorityOf(bootBase), bootBase);
activate(home);

/* an action carried on this page's own url waits for one click */
const actionExpr = params.get("mtron");
const actionAt = params.get("at") || "web/console";
if (actionExpr) showPending(actionExpr, actionAt);

loadHighlighter();

const homeSource = params.get("page") || params.get("vid");
if (homeSource) {
    home.page.loadPage(homeSource, true).catch((error) => {
        line("err", "page load: " + (error && error.message ? error.message : error));
    });
} else {
    /* no source in the url: load the saved default page, falling back to the static page.
       a failure MUST be said out loud: an empty grid with no message is indistinguishable
       from a page still loading, and it hid a real one (a grouped card that failed the
       obj_card type check, so the default page parsed nowhere on a machine whose typer
       checks type predicates) */
    home.page.loadPage(home.page.PAGE).catch((error) => {
        line("err", "page load: " + (error && error.message ? error.message : error));
    });
}

refresh();
loadServers();
/* 30 s, not 15: refresh() reads sys_stat and loadServers() reads the roster, and both are
   compiled evaluations on the machine — the strip and the server list do not change fast
   enough to pay for them every fifteen seconds */
setInterval(() => {
    if (!document.hidden) {
        refresh();
        loadServers();
    }
}, 30000);
document.addEventListener("visibilitychange", () => {
    if (!document.hidden) {
        refresh();
        loadServers();
    }
});
document.addEventListener("click", (ev) => {
    /* close any open server menu when clicking outside its group */
    if (!ev.target.closest(".server-group")) {
        const bar = $("#servers");
        if (bar) bar.querySelectorAll(".server-menu").forEach((m) => { m.hidden = true; });
    }
});

/* ── the panel registry, on the header ────────────────────────────────────
   the wrench mark beside ☰ opens the list of every panel type js/ui/mtron-obj-panels.js
   registers — one row per panel, its tid and the aliases it also answers to. the list is
   built when the mark opens, so it is what the page registered at that moment; it closes
   on a click away or Escape, as the servers' menus do. */
(function wirePanelList() {
    const button = $("#panel-list");
    const menu = $("#panel-menu");
    if (!button || !menu) return;
    /* the mark has ONE home (mtron-dom's ICONS.tools, the wrench the peer rows wear) */
    button.innerHTML = ICONS.tools.mark;
    const source = $("#panel-source");
    const sourceTitle = $("#panel-source-title");
    const sourceMeta = $("#panel-source-meta");
    const sourceOut = $("#panel-source-out");
    const sourceCopy = $("#panel-source-copy");
    const sourceClose = $("#panel-source-close");
    let shown = null;
    /* THE CODE BEHIND EACH MARK: a pill opens just that view's factory; the full name opens
       every section the obj card wears for that type — its [panel], then each declared view
       — so the dialog reads as the card's whole implementation for the type. */
    const factoryOf = (entry, view) => view === "panel"
        ? entry.factory
        : (entry.factory && entry.factory.views ? entry.factory.views[view] : null);
    const sectionText = (view, factory) => "/* [" + view + "] — "
        + (factory && factory.name ? factory.name : "anonymous") + " */\n"
        + (factory ? factory.toString() : "(no factory)");
    const openSource = (entry, view) => {
        if (!source || !sourceOut) return;
        const views = view ? [view] : ["panel", ...entry.views.filter((each) => each !== "panel")];
        const sections = views.map((each) => ({view: each, factory: factoryOf(entry, each)}));
        shown = {
            entry,
            view: view || null,
            text: sections.map(({view: each, factory}) => sectionText(each, factory)).join("\n\n")
        };
        if (sourceTitle) sourceTitle.textContent = view ? entry.tid + " · " + view : entry.tid;
        if (sourceMeta) {
            const names = sections.map(({factory}) => (factory && factory.name) || "anonymous");
            sourceMeta.textContent = [names.join(" · "), entry.aliases.join(" · ")].filter(Boolean).join(" — ");
        }
        sourceOut.textContent = shown.text;
        /* the page's highlighter paints the code: the JavaScript grammar when it is served
           beside mtron, else the JSON one (its strings and numbers), else mtron. a plain
           pre is the last resort — a grammar that cannot read a fragment never loses it. */
        const language = HL && HL.getLanguage ? (HL.getLanguage("javascript") ? "javascript"
            : (HL.getLanguage("json") ? "json" : (HL.getLanguage("mtron") ? "mtron" : null))) : null;
        if (HL && language) {
            try {
                sourceOut.innerHTML = HL.highlight(shown.text, {language, ignoreIllegals: true}).value;
            } catch (ignored) {
                sourceOut.textContent = shown.text;
            }
        }
        sourceOut.scrollTop = 0;
        source.showModal();
    };
    const close = () => {
        menu.hidden = true;
        button.setAttribute("aria-expanded", "false");
    };
    const open = () => {
        const entries = (active?.panelLibrary || MtronObjPanels).registered();
        menu.textContent = "";
        const head = document.createElement("div");
        head.className = "panel-menu-head";
        /* the collection's own name: every panel the page registers is a custom obj card */
        head.textContent = "custom obj card collection";
        menu.appendChild(head);
        entries.forEach((entry) => {
            const row = document.createElement("div");
            row.className = "panel-menu-row";
            /* THE FULL NAME: every section the card wears for the type */
            const name = document.createElement("button");
            name.type = "button";
            name.className = "panel-menu-name";
            name.title = "open every view's code the obj card wears for " + entry.tid;
            name.addEventListener("click", () => {
                close();
                openSource(entry, null);
            });
            const tid = document.createElement("code");
            tid.className = "panel-menu-tid";
            tid.textContent = entry.tid;
            tid.title = entry.tid + (entry.name ? " — drawn by " + entry.name : "");
            name.appendChild(tid);
            row.appendChild(name);
            /* EACH PILL: that view's own factory */
            const pills = document.createElement("span");
            pills.className = "panel-menu-pills";
            entry.views.forEach((view) => {
                const pill = document.createElement("button");
                pill.type = "button";
                pill.className = "panel-menu-pill";
                pill.textContent = view;
                pill.title = "open just its [" + view + "] view's code";
                pill.addEventListener("click", () => {
                    close();
                    openSource(entry, view);
                });
                pills.appendChild(pill);
            });
            row.appendChild(pills);
            if (entry.aliases.length) {
                const aliases = document.createElement("span");
                aliases.className = "panel-menu-alias";
                aliases.textContent = entry.aliases.join(" · ");
                aliases.title = "also answers to " + entry.aliases.join(", ");
                row.appendChild(aliases);
            }
            menu.appendChild(row);
        });
        menu.hidden = false;
        button.setAttribute("aria-expanded", "true");
    };
    if (sourceCopy) sourceCopy.addEventListener("click", async () => {
        if (!shown) return;
        /* the JSON of what the dialog is showing: the registration, the view it is (or
           null for the whole card), and the code */
        const payload = JSON.stringify({
            tid: shown.entry.tid,
            aliases: shown.entry.aliases,
            views: shown.entry.views,
            name: shown.entry.name,
            view: shown.view,
            source: shown.text
        }, null, 2);
        try {
            await navigator.clipboard.writeText(payload);
            sourceCopy.textContent = "copied";
        } catch (ignored) {
            sourceCopy.textContent = "clipboard unavailable";
        }
        setTimeout(() => { sourceCopy.textContent = "copy json"; }, 1200);
    });
    if (sourceClose && source) sourceClose.addEventListener("click", () => source.close());
    button.addEventListener("click", (ev) => {
        ev.stopPropagation();
        if (menu.hidden) open();
        else close();
    });
    document.addEventListener("click", (ev) => {
        if (!ev.target.closest(".panel-menu-wrap")) close();
    });
    document.addEventListener("keydown", (ev) => {
        if (ev.key === "Escape" && !menu.hidden) close();
    });
})();

/* ── the page object: one per instance ────────────────────────────────────
   each machine wears its own portal_page, so the layout and its save follow the
   instance a tab stands for. the chrome (the topbar view tabs, the save button,
   the save dialog, the mtron/json view) is the shell's, and always describes the
   ACTIVE instance. ?vid=<vid> or ?page=<url with ?vid=> loads a named page. */
function createPage(instance) {
    const tabs = $$(".page-tabs .popup-tab");
    const pagePanel = PAGE_PANEL;
    const encoding = $("#page-encoding");
    const out = $("#page-encoding-out");
    const pageSave = $("#page-save");
    const loadedGrid = instance.loadedGrid;
    const pinned = instance.pinned;
    const saveDialog = $("#save-as");
    const saveVid = $("#save-as-vid");
    const saveError = $("#save-as-error");
    const page = {
        PAGE: defaultPage(),
        /* "instance": the layout came from the machine itself; "local": it was
           inherited from the local machine and is the machine's to adopt */
        origin: "local",
        title: "metatron",
        docTitle: "metatron",
        view: "panel",
        cache: new Map(),
        loadedGrid: loadedGrid,
        pinned: pinned
    };

    /* the instance's own page object — the local machine is only a fallback */
    function pageRead(mime, vid) {
        return readAsOn(instance, mime, vid);
    }

    function pageEval(expr) {
        return evalMtronOn(instance, expr);
    }

    const BEFORE = [
        {tid: "/m/web/http/http_server", label: "http server", col: 1, row: 1, vid: "/network/web/http"},
        {tid: "/m/web/ws/ws_server", label: "ws server", col: 1, row: 1, vid: "/network/web/ws"},
        {tid: "/m/iot/mqtt/mqtt_server", label: "mqtt server", col: 1, row: 1, vid: "/network/web/mqtt"},
        {tid: CONSOLE.tid, label: "console", col: 4, row: 2, vid: CONSOLE.vid}
    ];
    const KNOWN = {
        http_server: ["/m/web/http/http_server", "/network/web/http"],
        ws_server: ["/m/web/ws/ws_server", "/network/web/ws"],
        mqtt_server: ["/m/iot/mqtt/mqtt_server", "/network/web/mqtt"],
        console: [CONSOLE.tid, CONSOLE.vid]
    };
    const AFTER = [
        {tid: "mcp_client", label: "mcp tools", col: 2, row: 1}
    ];

    /* the shipped page is read-only: saving it asks where the copy should live.
       a machine that INHERITED the local layout has no page of its own yet, so
       there "save" writes it its own default.mtron — the inherited layout becomes
       that machine's own. */
    function isDefaultPage(vid) {
        const value = String(vid == null ? "" : vid).trim().replace(/^</, "").replace(/>$/, "");
        return value === "mfs:boot/space/web/default.mtron" ||
            value === "/mfs/boot/space/web/default.mtron";
    }

    function readOnly() {
        return isDefaultPage(page.PAGE) && !(page.origin === "local" && !instanceIsLocal(instance));
    }

    function saveLabel() {
        return readOnly() ? "save as…" : "save";
    }

    function updateSaveButton() {
        if (!pageSave || instance !== active) return;
        pageSave.textContent = saveLabel();
        pageSave.title = readOnly()
            ? "the default page is read-only — save this page somewhere else"
            : "write this page to " + page.PAGE;
    }

    /* the shell's page chrome — the bar's vid and the save button, active only */
    function sync() {
        if (instance !== active) return;
        const barVid = $(".page-vid");
        if (barVid) {
            /* the bar marks an EDIT made here since the page loaded: that is knowable.
               whether a restored copy differs from the machine's page is not, so the bar
               stays quiet about it. save as… is what writes edits to a machine. */
            barVid.textContent = page.PAGE + (page.localEdit ? "  ·  edited here · unsaved" : "");
            barVid.title = page.localEdit
                ? "edited in this browser · " + new Date(page.localEdit).toLocaleString() + " · save as… writes it to a machine"
                : "";
        }
        updateSaveButton();
    }

    function suggestPage() {
        const at = f(String(page.PAGE == null ? "" : page.PAGE).replace(/^<|>$/g, ""));
        return (at.segmentLength() > 1 ? at.retract(1) : f("mfs:boot")).extend("my_portal_page.mtron").toString();
    }

    function saveFail(message) {
        if (!saveError) return;
        saveError.textContent = message || "";
        saveError.hidden = !message;
    }

    function openSaveAs() {
        if (!saveDialog) return;
        saveVid.value = suggestPage();
        saveFail("");
        if (!saveDialog.open) saveDialog.showModal();
        saveVid.focus();
        saveVid.select();
    }

    function paintPage(text, view) {
        if (view === "json") {
            paint(out, text, "json");
            return;
        }
        paint(out, text, "res");
        annotateObjects(out, text, (obj) => openNested(obj));
    }

    /* the page view: [panel][mtron][json]. the tabs and the encoding panel are the
       shell's, so only the active instance paints them; a hidden instance just
       records the view it stands on, which activate() re-applies. */
    function show(view) {
        page.view = view;
        const isPanel = view === "panel";
        if (instance !== active) return;
        tabs.forEach((button) => button.setAttribute("aria-selected", String(button.dataset.pageView === view)));
        pagePanel.hidden = !isPanel;
        encoding.hidden = isPanel;
        if (isPanel) return;
        if (page.cache.has(view)) {
            paintPage(page.cache.get(view), view);
            return;
        }
        out.textContent = "reading " + page.PAGE + "…";
        const read = view === "json"
            ? pageRead("application/json", page.PAGE).then((value) => typeof value === "string" ? value : JSON.stringify(value, null, 2))
            : pageRead("application/x-mtron-ui", page.PAGE).then((value) => typeof value === "string" ? value : String(value));
        read.then((text) => {
            page.cache.set(view, text);
            if (instance === active && page.view === view) paintPage(text, view);
        }).catch((error) => {
            if (instance === active && page.view === view)
                out.textContent = String(error && error.message ? error.message : error);
        });
    }

    /* read one element as a leaf card or (a .multi-card) a group of cards */
    function readCard(el) {
        if (!el || !el.classList) return null;
        if (el.classList.contains("multi-card")) {
            const body = el.querySelector(".multi-card-body");
            return {
                label: el.dataset.label || null,
                col: Number(el.dataset.col) || 1,
                row: el.dataset.row != null ? (Number(el.dataset.row) || 1) : null,
                card: body ? readCards(body) : []
            };
        }
        if (!(el.dataset && el.dataset.tid)) return null;
        return {
            tid: el.dataset.tid,
            vid: el.dataset.vid || null,
            label: el.dataset.label || null,
            view: el.dataset.view || "panel",
            col: Number(el.dataset.col) || 1,
            row: el.dataset.row != null ? (Number(el.dataset.row) || 1) : null
        };
    }

    function readCards(container) {
        return Array.from(container.children).map(readCard).filter((card) => card != null);
    }

    /* the grid is the layout: a card with its element, in order (the sidepanel edits it) */
    function pageLayout() {
        if (!loadedGrid || loadedGrid.hidden) return [];
        return [...loadedGrid.children].map((el) => ({card: readCard(el), el: el})).filter((entry) => entry.card);
    }

    /* a card READ from the grid carries col/row; a page REC carries span => [col,row].
       a restore, an import and the sidepanel's [+] all mount the former, so it is
       converted here — without this a spanned card came back one column wide. */
    function asLayout(card) {
        if (!card) return null;
        const span = {col: Number(card.col) || 1, row: card.row == null ? null : Number(card.row) || 1};
        if (Array.isArray(card.card)) {
            return {
                label: card.label || null,
                span: span,
                card: card.card.map(asLayout).filter(Boolean)
            };
        }
        if (!card.tid) return null;
        return {
            tid: card.tid,
            vid: card.vid || null,
            label: card.label || null,
            view: card.view || "panel",
            span: span
        };
    }

    /* mount one card, after a given element or at the end */
    function mountCard(card, afterEl) {
        if (!loadedGrid || !card) return null;
        const el = mountLayoutCard(asLayout(card), loadedGrid);
        if (!el) return null;
        if (afterEl && afterEl.parentElement === loadedGrid) loadedGrid.insertBefore(el, afterEl.nextSibling);
        return el;
    }

    function removeCard(el) {
        if (el && el.parentElement) el.parentElement.removeChild(el);
        return !!el;
    }

    function applyCards(cards) {
        if (!loadedGrid) return 0;
        loadedGrid.textContent = "";
        (cards || []).map(asLayout).filter(Boolean).forEach((card) => mountLayoutCard(card, loadedGrid));
        return cards ? cards.length : 0;
    }

    let connection;
    let explicitPage = false;
    let retry;
    let lastPage;
    let sentLayout;
    function pageText() {
        return "portal_page::[title=>" + quote(String(page.title || "metatron"))
            + ",layout=>[" + pageCards().map(serializeCard).join(",") + "]]";
    }
    function sendLayout() {
        if (!connection?.address || connection.socket.readyState !== 1) return;
        const layout = pageText();
        if (layout === sentLayout) return;
        sentLayout = layout;
        pageEval(layout + ".to(" + angleQuoted(connection.address + "/page") + ")").then(reply => {
            if (/^fail::/.test(String(reply))) throw new Error(reply);
        }).catch(error => { sentLayout = null; instance.console.line("err", String(error)); });
    }
    function connectPortal() {
        if (connection && connection.socket.readyState < 2) {
            if (instance.main.dataset.session) sendLayout();
            return;
        }
        let initialized = false;
        connection = openSession(instance.wsBase, pageEval, async (snapshot, address) => {
            const first = !initialized;
            if (first) {
                initialized = true;
                instance.renderers = new Map();
                instance.panelLibrary = null;
                const library = snapshot.at("library").at("js");
                const localRenderers = canLoadRenderers(instance);
                if (localRenderers && library.isStr()) {
                    try {
                        instance.panelLibrary = await MtronObjPanels.loadLibrary(library.js);
                    } catch (error) { instance.console.line("err", "portal panel library: " + error.message); }
                }
                const renderers = snapshot.at("renderer");
                if (localRenderers && renderers.isRec()) for (const [tid, implementations] of renderers.js) {
                    const js = implementations.at("js");
                    if (!js.isStr() && !js.isBytes()) continue;
                    const source = js.isStr() ? js.js : new TextDecoder().decode(js.js);
                    try {
                        instance.renderers.set(String(tid), MtronObjPanels.sourcePanel(source));
                    } catch (error) { instance.console.line("err", String(tid) + ": " + error.message); }
                }
                instance.main.dataset.session = address;
                instance.console.line("sys", "portal session " + angleQuoted(address));
            }
            const state = snapshot.at("page");
            if (first && useBrowserLayout(state.isRec(), explicitPage, params.get("snapshot"))) {
                const layout = pageCards();
                applyCards(layout);
                sendLayout();
                return;
            }
            if (!state.isRec()) return;
            const spelling = writeObj(state);
            if (spelling !== lastPage) {
                const config = plain(state);
                if (!Array.isArray(config.layout)) return;
                page.title = String(config.title || "metatron");
                for (const el of instance.main.children) el.hidden = el !== loadedGrid;
                loadedGrid.replaceChildren();
                page.ready = true;
                config.layout.forEach(item => mountLayoutCard(item, loadedGrid));
                lastPage = spelling;
                sentLayout = pageText();
            }
            for (const el of loadedGrid.querySelectorAll(".obj-card[data-vid]")) {
                const key = cardKey(el.dataset.vid);
                const record = snapshot.at("card").at(key);
                const cardAddress = address + "/card/" + key;
                el.dataset.sessionCard = cardAddress;
                const label = el.querySelector(".obj-card-vid");
                if (label) label.title = cardAddress;
                CARDS.get(el)?.sessionCard(record, cardAddress);
            }
        }, error => instance.console.line("err", String(error)), params.get("snapshot"));
        connection.socket.addEventListener("close", event => {
            initialized = false;
            delete instance.main.dataset.session;
            lastPage = sentLayout = null;
            clearTimeout(retry);
            if (event.code !== 4004 && event.code !== 3000) retry = setTimeout(connectPortal, 4000);
        });
    }

    function pageCards() {
        if (loadedGrid && !loadedGrid.hidden) {
            return readCards(loadedGrid);
        }
        const cards = BEFORE.map((entry) => ({...entry}));
        $$(".obj-card", pinned).forEach((root) => {
            if (!root.dataset.tid) return;
            cards.push({
                tid: root.dataset.tid,
                vid: root.dataset.vid || null,
                label: root.dataset.label || null,
                view: root.dataset.view || "panel",
                col: Number(root.dataset.col) || 1,
                row: root.dataset.row != null ? (Number(root.dataset.row) || 1) : null
            });
        });
        AFTER.forEach((entry) => cards.push({...entry}));
        return cards;
    }

    /* a layout entry: a leaf obj_card (tid/vid) or a group (card => [cards]) */
    function mountLayoutCard(rec, parent) {
        if (!rec) return null;
        if (Array.isArray(rec.card)) return mountMultiCard(rec, parent);
        const tid = rec.tid ? String(rec.tid) : null;
        const cvid = rec.vid ? String(rec.vid) : null;
        if (!tid) return null;
        const known = KNOWN[tid];
        const cardTid = known ? known[0] : tid;
        const cardVid = cvid || (known ? known[1] : null);
        const span = spanOf(rec.span);
        const view = wordOf(rec.view) || "panel";
        if (cardVid) {
            return mountPinnedObjCard({tid: cardTid, vid: cardVid, card: rec,
                address: instance.main.dataset.session ? instance.main.dataset.session + "/card/" + cardKey(cardVid) : null, raw: ""}, {
                label: rec.label ? String(rec.label) : tid,
                view: view,
                col: span.col,
                row: span.row,
                instance: instance,
                parent: parent
            });
        }
        const objCard = $$("[data-tid]", instance.main).find((el) => el.dataset.tid === cardTid);
        if (!objCard) return null;
        const label = rec.label ? String(rec.label) : (objCard.dataset.label || tid);
        const heading = objCard.querySelector("header h2");
        if (heading) heading.textContent = label;
        objCard.dataset.label = label;
        applySpan(objCard, span.col, span.row);
        parent.appendChild(objCard);
        return objCard;
    }

    /* a group of cards under one collapsible header; its body is a nested 4-col
       grid, so each child card's own span still applies within the group */
    function mountMultiCard(rec, parent) {
        const root = document.createElement("section");
        root.className = "multi-card";
        const span = spanOf(rec.span || {col: 4});
        applySpan(root, span.col, span.row);
        root.dataset.label = rec.label ? String(rec.label) : "";

        const head = document.createElement("header");
        head.className = "multi-card-head";
        const toggle = document.createElement("button");
        toggle.type = "button";
        toggle.className = "multi-card-toggle";
        toggle.textContent = "▾";
        toggle.title = "collapse";
        const title = document.createElement("span");
        title.className = "multi-card-title";
        title.textContent = rec.label ? String(rec.label) : "group";
        head.appendChild(toggle);
        head.appendChild(title);
        root.appendChild(head);

        const body = document.createElement("div");
        body.className = "multi-card-body";
        root.appendChild(body);

        head.addEventListener("click", () => {
            const collapsed = body.hidden;
            body.hidden = !collapsed;
            toggle.textContent = collapsed ? "▾" : "▸";
            toggle.title = collapsed ? "collapse" : "expand";
        });

        (rec.card || []).forEach((child) => mountLayoutCard(child, body));
        parent.appendChild(root);
        return root;
    }

    async function loadPage(source, explicit = false) {
        /* a load mounts and restores: while it runs (and briefly after) a grid change is
           the page arriving, not the user editing it */
        page.ready = false;
        page.loading = true;
        clearTimeout(page.loadTimer);
        let vid = String(source == null ? "" : source).trim();
        if (vid.charAt(0) === "<" && vid.charAt(vid.length - 1) === ">") vid = vid.slice(1, -1);
        try {
            const url = new URL(source, location.href);
            const named = url.searchParams.get("vid");
            if (named) vid = named;
            if (vid.charAt(0) === "<" && vid.charAt(vid.length - 1) === ">") vid = vid.slice(1, -1);
        } catch (ignored) {
        }
        /* the vid is used exactly as given: mfs:boot/... is the mfs scheme, not the /mfs space path.
           the INSTANCE is asked for the page object first — an older deployment names its
           source tree fs: where the current one says mfs:, so both spellings are tried — and
           when the machine has no page of its own the LOCAL machine's page is inherited (a
           layout the machine can then adopt by saving). when nothing answers, the app's
           built-in layout (the static page) carries the page. */
        const swapped = /^mfs:/.test(vid) ? "fs:" + vid.slice(4)
            : /^fs:/.test(vid) ? "mfs:" + vid.slice(3) : null;
        const spellings = swapped ? [vid, swapped] : [vid];
        const attempts = [];
        spellings.forEach((spelling) => attempts.push({origin: "instance", vid: spelling}));
        spellings.forEach((spelling) => attempts.push({origin: "local", vid: spelling}));
        let last = null;
        let config = null;
        let loaded = null;
        let sourceText = null;
        for (const attempt of attempts) {
            try {
                const raw = attempt.origin === "local"
                    ? await localRead("application/x-mtron", attempt.vid)
                    : await pageRead("application/x-mtron", attempt.vid);
                sourceText = String(raw == null ? "" : raw).trim();
                if (!sourceText || sourceText === "noobj" || /^fail::/.test(sourceText))
                    throw new Error(sourceText || "noobj");
                const value = plain(parseValue(sourceText));
                if (!value || !value.layout) throw new Error("no portal_page object at " + attempt.vid);
                config = value;
                loaded = attempt;
                break;
            } catch (error) {
                last = error;
            }
        }
        if (!config) {
            if (!explicit && !connection) connectPortal();
            throw last || new Error("no page at " + vid);
        }
        explicitPage = explicit;
        const layout = Array.isArray(config.layout) ? config.layout : [];
        loadedGrid.textContent = "";
        layout.forEach((rec) => mountLayoutCard(rec, loadedGrid));
        Array.from(instance.main.children).forEach((el) => {
            if (el !== loadedGrid) el.hidden = true;
        });
        loadedGrid.hidden = false;
        /* the machine's page as it mounts: what a browser copy is compared to */
        page.fileLayout = readCards(loadedGrid);
        page.fileCards = JSON.stringify(page.fileLayout);
        page.PAGE = loaded.origin === "local" ? vid : loaded.vid;
        page.origin = loaded.origin;
        page.sourceText = sourceText;
        page.sourceHash = hashText(sourceText);
        /* the page mounted against THIS instance: make it the active one so the
           shell's chrome (and the console panel's #console-card) are this machine's */
        activate(instance);
        sync();
        if (config.title) {
            page.title = String(config.title);
            page.docTitle = page.title;
            if (instance === active) document.title = page.docTitle;
            /* the machine's hostname prefixes the page title: "booger - metatron" */
            readJsonOn(instance, "::net/host").then((hostName) => {
                const name = String(hostName == null ? "" : hostName).trim();
                if (name && name !== "noobj" && !/^fail::/.test(name)) {
                    page.docTitle = name + " - " + page.title;
                    /* the title is the tab's PLACE (host/frame), never the old
                       "host - page" banner: hand it back to refreshPlace, which
                       knows the frame as well as the name */
                    if (instance === active) refreshPlace();
                }
            }).catch(() => {});
        }
        page.cache.clear();
        if (page.view !== "panel") show(page.view);
        /* the browser may hold this page's edited layout: it comes back here */
        restoreBrowser().then(() => {
            page.ready = true;
            connectPortal();
            clearTimeout(page.loadTimer);
            page.loadTimer = setTimeout(() => {
                page.loading = false;
            }, 800);
        });
    }

    /* a leaf card or a group back to its obj_card::[…] spelling */
    function serializeCard(card) {
        if (card.card) {
            const parts = [];
            if (card.label) parts.push("label=>" + quote(String(card.label)));
            if (card.col > 1 || card.row != null) {
                const sp = [];
                if (card.col > 1) sp.push("col=>" + card.col);
                if (card.row != null) sp.push("row=>" + card.row);
                parts.push("span=>[" + sp.join(",") + "]");
            }
            parts.push("card=>[" + card.card.map(serializeCard).join(",") + "]");
            return "obj_card::[" + parts.join(",") + "]";
        }
        const parts = ["tid=>" + angleQuoted(card.tid)];
        if (card.vid) parts.push("vid=>" + angleQuoted(card.vid));
        if (card.label) parts.push("label=>" + quote(String(card.label)));
        if (card.view && card.view !== "panel") parts.push("view=>" + card.view);
        if (card.col > 1 || card.row != null) {
            const sp = [];
            if (card.col > 1) sp.push("col=>" + card.col);
            if (card.row != null) sp.push("row=>" + card.row);
            parts.push("span=>[" + sp.join(",") + "]");
        }
        return "obj_card::[" + parts.join(",") + "]";
    }

    async function savePage(destination) {
        const vid = String(destination == null ? page.PAGE : destination);
        if (pageSave && instance === active) {
            pageSave.disabled = true;
            pageSave.textContent = "saving…";
        }
        try {
            const layout = pageCards().map(serializeCard);
            const value = "[title=>" + quote(String(page.title)) + ",layout=>[" + layout.join(",") + "]]";
            const expr = angleQuoted(vid) + " -> portal_page::" + value;
            const result = await pageEval(expr);
            const text = String(result == null ? "" : result);
            if (/^fail::/.test(text)) throw new Error(text);
            page.origin = "instance";   // the machine holds its own page now
            page.cache.clear();
            if (pageSave && instance === active) pageSave.textContent = "saved";
            if (page.view !== "panel") show(page.view);
            return true;
        } catch (error) {
            if (pageSave && instance === active) pageSave.textContent = "save failed";
            line("err", "page save: " + (error && error.message ? error.message : error));
            return false;
        } finally {
            if (pageSave && instance === active) {
                pageSave.disabled = false;
                setTimeout(updateSaveButton, 1500);
            }
        }
    }

    /* the save-as dialog is the shell's: it opens for the active instance and
       writes through that instance's own socket */
    function submitSaveAs(value) {
        const vid = String(value == null ? "" : value).trim().replace(/^</, "").replace(/>$/, "");
        if (!vid) {
            saveFail("a save location is required");
            return Promise.resolve(false);
        }
        if (isDefaultPage(vid)) {
            saveFail("that is the default page — choose another location");
            return Promise.resolve(false);
        }
        saveFail("");
        return savePage(vid).then((ok) => {
            if (!ok) return false;
            page.PAGE = vid;
            sync();
            if (page.view !== "panel") show(page.view);
            if (saveDialog) saveDialog.close();
            return true;
        });
    }

    /* ── the browser's copy of this page ───────────────────────────────────
       the grid IS the page, so every change to it (add, remove, drag, resize) is the
       layout: it is written to IndexedDB, debounced, and the next visit restores it.
       a copy records the machine page's source hash, so a page that CHANGED on the
       machine wins over the copy (and the copy becomes that page's layout). */
    const browserKey = () => String(instance.wsBase) + " " + String(page.PAGE || "");
    let saveTimer = null;
    function saveBrowser() {
        /* an edit is a change AFTER the page settled: the mount and the restore are the
           page arriving, and they must not mark the layout as edited here */
        const fromLoad = page.loading || !page.ready;
        clearTimeout(saveTimer);
        saveTimer = setTimeout(() => {
            const cards = readCards(loadedGrid);
            if (!fromLoad) sendLayout();
            if (!cards.length) return;
            writePage(browserKey(), {
                cards: cards,
                page: page.PAGE || null,
                machine: instance.name,
                sourceHash: page.sourceHash || null,
                saved: Date.now()
            }).then(() => {
                if (!fromLoad && active === instance) {
                    page.localEdit = Date.now();
                    sync();
                }
            }).catch(() => {
            });
        }, 400);
    }

    async function restoreBrowser() {
        let saved = null;
        try {
            saved = await readPage(browserKey());
        } catch (ignored) {
            return false;
        }
        if (!saved || !Array.isArray(saved.cards) || !saved.cards.length) return false;
        if (saved.sourceHash && page.sourceHash && saved.sourceHash !== page.sourceHash) {
            saveBrowser();
            return false;
        }
        /* the copy may simply BE the machine's page (written from it): then there is
           nothing to restore, and the bar must not claim the layout came from here */
        if (page.fileCards && JSON.stringify(saved.cards) === page.fileCards) return false;
        /* A COPY FROM A SHRUNKEN RENDER IS DISCARDED. a restore used to mount read cards
           into the page's rec shape, which lost every LEAF span; a GROUP kept col 4 anyway
           (mountMultiCard defaults to four), so the artefact looks like: leaves all one
           column, groups fine. a copy in that shape, on a page whose own leaves span wider,
           is that artefact — the page wins and the copy is rewritten from it. */
        const leaves = (cards) => (cards || []).flatMap((card) => (Array.isArray(card.card) ? leaves(card.card) : [card]));
        const leafCols = (cards) => leaves(cards).map((card) => Number(card.col) || 1);
        const copyLeaves = leafCols(saved.cards);
        const pageLeaves = leafCols(page.fileLayout);
        if (copyLeaves.length && copyLeaves.every((col) => col === 1) && pageLeaves.some((col) => col > 1)) {
            saveBrowser();
            return false;
        }
        loadedGrid.textContent = "";
        saved.cards.map(asLayout).filter(Boolean).forEach((card) => mountLayoutCard(card, loadedGrid));
        page.restored = saved.saved || Date.now();
        sync();
        line("sys", "layout restored from this browser · " + new Date(page.restored).toLocaleString());
        return true;
    }

    /* THE LAYOUT IS WHICH CARDS SIT WHERE: a card added, removed or moved (a child of the grid or of a group's
       body) and a card's span or address (its data-* attributes). A panel drawing inside its card changes the
       card's content, not the page; counted, every poll marked the page "edited here" and rewrote its copy. */
    const layoutChanged = (record) => !record.target.closest(".popup-out") && (record.type === "attributes"
        || record.target === loadedGrid || record.target.classList.contains("multi-card-body"));
    if (loadedGrid && typeof MutationObserver === "function") {
        new MutationObserver((records) => {
            if (records.some(layoutChanged)) saveBrowser();
        }).observe(loadedGrid, {
            childList: true,
            subtree: true,
            attributes: true,
            attributeFilter: ["data-col", "data-row", "data-tid", "data-vid"]
        });
    }

    Object.assign(page, {
        loadPage: loadPage,
        show: show,
        sync: sync,
        savePage: savePage,
        openSaveAs: openSaveAs,
        submitSaveAs: submitSaveAs,
        readOnly: readOnly,
        /* the layout is the grid: the sidepanel reads it, adds to it and removes from it */
        cards: () => pageCards(),
        layout: () => pageLayout(),
        mountCard: mountCard,
        removeCard: removeCard,
        applyCards: applyCards,
        /* the boot's fallback page has no machine page to hash against: still offer the copy */
        restoreBrowser: restoreBrowser
    });
    return page;
}

/* ── the page card's chrome (the shell) ───────────────────────────────────
   the view tabs, the save button and the save-as dialog are one page's, and they
   always drive the ACTIVE instance's page. */
$$(".page-tabs .popup-tab").forEach((button) => button.addEventListener("click", () => {
    if (active) active.page.show(button.dataset.pageView);
}));
(function wirePageChrome() {
    const pageSave = $("#page-save");
    if (pageSave) pageSave.addEventListener("click", () => {
        if (!active) return;
        if (active.page.readOnly()) active.page.openSaveAs();
        else active.page.savePage(active.page.PAGE);
    });
    const saveForm = $("#save-as-form");
    if (saveForm) saveForm.addEventListener("submit", (ev) => {
        ev.preventDefault();
        if (active) active.page.submitSaveAs($("#save-as-vid").value);
    });
    const saveCancel = $("#save-as-cancel");
    if (saveCancel) saveCancel.addEventListener("click", () => {
        const dialog = $("#save-as");
        if (dialog) dialog.close();
    });
})();

/* ── open: a page from this machine's file systems ────────────────────────
   the fsspace panel mounts in the dialog with a SELECT hook, so a click picks an
   address and reads nothing; the dialog's open button loads what was picked. the
   tree starts at the directory of the page on screen, and its space picker is the
   list the page discovered when it loaded (api.fsspaces). */
(function wireOpenPage() {
    const trigger = $("#page-open");
    const dialog = $("#open-page");
    if (!trigger || !dialog) return;
    const host = $("#open-page-tree");
    const chosen = $("#open-page-path");
    const ok = $("#open-page-ok");
    let selected = null;

    const reset = () => {
        selected = null;
        if (host) host.textContent = "";
        if (ok) ok.disabled = true;
        if (chosen) chosen.textContent = "no page chosen";
    };

    trigger.addEventListener("click", async () => {
        if (!active) return;
        reset();
        if (!dialog.open) dialog.showModal();
        const factory = MtronObjPanels.resolve("/m/sys/space/fsspace");
        const page = String(active.page.PAGE || "");
        const at = f(page);
        const dir = at.segmentLength() > 1 ? at.retract(1).toString() : ".";
        const panel = await factory({
            tid: "/m/sys/space/fsspace",
            vid: dir,
            raw: ""
        }, {
            mtron: (expr) => evalMtronOn(active, expr),
            fsspaces: () => active.fsspaces || [],
            select: (uri) => {
                selected = uri;
                if (ok) ok.disabled = false;
                if (chosen) chosen.textContent = uri;
            }
        });
        if (host) host.appendChild(panel);
    });

    const cancel = $("#open-page-cancel");
    if (cancel) cancel.addEventListener("click", () => {
        dialog.close();
        reset();
    });
    dialog.addEventListener("close", reset);

    const form = $("#open-page-form");
    if (form) form.addEventListener("submit", (ev) => {
        ev.preventDefault();
        const uri = selected;
        if (!uri || !active) return;
        dialog.close();
        reset();
        active.page.loadPage(uri, true).catch((error) => {
            line("err", "page load: " + (error && error.message ? error.message : error));
        });
    });
})();

/* ── the layout sidepanel: the cluster's pages as one project tree ────────
   a row per open machine (an accordion), its cards beneath it and a group's cards
   under the group. a card name opens that card's modal on its OWN machine; [+]
   adds a card after a row and [−] removes one; export/import carry every machine's
   page as one document. a machine still persists its own page through save as…,
   which is the write path that exists. */
(function wireLayoutPanel() {
    /* THE CHROME MAY BE OLDER THAN THIS SCRIPT: a cached shell or a machine whose
       image predates the panel has no #sidepanel, no layout button and no dialog, so
       they are CREATED here when missing instead of the feature depending on markup
       that a deployment may not carry yet. */
    function buildChrome() {
        const aside = document.createElement("aside");
        aside.className = "sidepanel";
        aside.id = "sidepanel";
        aside.setAttribute("aria-label", "page layout");
        const head = document.createElement("header");
        head.className = "sidepanel-head";
        const h2 = document.createElement("h2");
        h2.textContent = "layout";
        const count = document.createElement("span");
        count.className = "sidepanel-count";
        count.id = "sidepanel-count";
        const shut = document.createElement("button");
        shut.type = "button";
        shut.className = "ghost";
        shut.id = "sidepanel-close";
        shut.title = "close the layout panel";
        shut.textContent = "\u00d7";
        head.appendChild(h2);
        head.appendChild(count);
        head.appendChild(shut);
        const treeBox = document.createElement("div");
        treeBox.className = "sidepanel-tree";
        treeBox.id = "sidepanel-tree";
        const foot = document.createElement("footer");
        foot.className = "sidepanel-foot";
        [["layout-export", "export", "every machine's page as one document"],
         ["layout-import", "import", "load a document back into the cluster"],
         ["layout-forget", "forget", "drop this browser's copy of the page"]].forEach(([id, label, title]) => {
            const button = document.createElement("button");
            button.type = "button";
            button.className = "ghost";
            button.id = id;
            button.textContent = label;
            button.title = title;
            foot.appendChild(button);
        });
        aside.appendChild(head);
        aside.appendChild(treeBox);
        aside.appendChild(foot);
        document.body.appendChild(aside);
        /* a shell older than this script gets the same mark in the same place: ☰ leads
           the header, it does not sit among the page's actions */
        const button = document.createElement("button");
        button.type = "button";
        button.className = "page-menu";
        button.id = "page-layout";
        button.textContent = "\u2630";
        button.title = "layout · the page as a project tree";
        button.setAttribute("aria-label", "layout");
        button.setAttribute("aria-controls", "sidepanel");
        const inner = document.querySelector(".topbar-inner");
        if (inner) inner.insertBefore(button, inner.firstChild);
        else document.body.appendChild(button);
        return aside;
    }

    if (!$("#sidepanel")) buildChrome();
    const panel = $("#sidepanel");
    const tree = $("#sidepanel-tree");
    const toggle = $("#page-layout");
    const closeBtn = $("#sidepanel-close");
    if (!panel || !tree || !toggle) return;
    const STORE = "metatron.layout.cluster";
    const folded = new Set();

    const span = (el, cls, value) => {
        const out = document.createElement("span");
        out.className = cls;
        if (value != null) out.textContent = value;
        el.appendChild(out);
        return out;
    };
    const action = (label, cls, title, act) => {
        const button = document.createElement("button");
        button.type = "button";
        button.className = cls;
        button.textContent = label;
        if (title) button.title = title;
        button.addEventListener("click", (ev) => {
            ev.stopPropagation();
            ev.preventDefault();
            if (act) act();
        });
        return button;
    };
    const nameOf = (card) => card.label
        || (card.tid ? f(card.tid).name() : (Array.isArray(card.card) ? "group" : "card"));

    function openCard(instance, card) {
        if (!card || (!card.tid && !card.vid)) return;
        const reveal = () => inspectReference({
            tid: card.tid || null,
            vid: card.vid || null,
            raw: String(card.vid || card.tid || ""),
            shortTid: nameOf(card)
        });
        if (active && active.name === instance.name) reveal();
        else Promise.resolve(activateEndpoint(instance.wsBase)).then(reveal).catch(reveal);
    }

    /* one inline form: "tid" or "tid@vid" */
    function addForm(instance, afterEl, anchor) {
        const form = document.createElement("form");
        form.className = "side-add";
        const input = document.createElement("input");
        input.type = "text";
        input.className = "side-add-input";
        input.placeholder = "tid@vid or address?subq";
        input.title = "a card is an object: give its type and address as tid@vid";
        input.spellcheck = false;
        input.autocapitalize = "off";
        input.dataset.history = "layout.add";
        const ok = action("add", "side-add-ok", "add this card", null);
        ok.type = "submit";
        const note = document.createElement("span");
        note.className = "side-add-note";
        form.appendChild(input);
        form.appendChild(ok);
        form.appendChild(action("×", "side-mini", "cancel", () => form.remove()));
        form.appendChild(note);
        anchor.appendChild(form);
        input.focus();
        form.addEventListener("submit", (ev) => {
            ev.preventDefault();
            const raw = input.value.trim();
            if (!raw) return;
            const at = raw.indexOf("@");
            const subscription = at < 0 && raw.endsWith("?subq");
            const tid = subscription ? "/m/rec" : (at > 0 ? raw.slice(0, at) : raw).trim();
            const vid = subscription ? raw : (at > 0 ? raw.slice(at + 1).trim() || null : null);
            if (!tid) return;
            /* a card without a vid only mounts when the page already knows its tid (a
               static card); otherwise there is no address for the machine to read */
            const el = instance.page.mountCard({tid: tid, vid: vid, label: null, view: subscription ? "mtron" : "panel", col: 1, row: null}, afterEl);
            if (!el) {
                note.textContent = vid ? "cannot mount " + tid : "needs a vid";
                return;
            }
            render();
        });
    }

    function cardRow(instance, card, el, depth) {
        const row = document.createElement("div");
        row.className = "side-card";
        row.dataset.depth = String(depth || 0);
        const line = document.createElement("div");
        line.className = "side-card-line";
        line.appendChild(action(nameOf(card), "side-card-name",
            [card.tid, card.vid].filter(Boolean).join("  ") || nameOf(card), () => openCard(instance, card)));
        line.appendChild(action("+", "side-mini", "add a card after this one", () => addForm(instance, el, row)));
        line.appendChild(action("\u2212", "side-mini", "remove this card", () => {
            instance.page.removeCard(el);
            render();
        }));
        row.appendChild(line);
        if (Array.isArray(card.card) && card.card.length) {
            const kids = document.createElement("div");
            kids.className = "side-group";
            row.appendChild(kids);
            const body = el ? el.querySelector(".multi-card-body") : null;
            card.card.forEach((kid, index) => {
                kids.appendChild(cardRow(instance, kid, body ? body.children[index] : null, depth + 1));
            });
        }
        return row;
    }

    function render() {
        tree.textContent = "";
        /* the roster's machines are rows too: a machine that is not open yet says so and
           opens on click (the server tab knows how to connect it) */
        const tabs = [...document.querySelectorAll(".server-tab[data-name]")].map((tab) => tab.dataset.name);
        const names = [...new Set([...INSTANCES.keys(), ...tabs])].sort();
        let cards = 0;
        names.forEach((name) => {
            const instance = INSTANCES.get(name);
            if (!instance) {
                const closed = document.createElement("details");
                closed.className = "side-instance side-closed";
                const summary = document.createElement("summary");
                summary.className = "side-instance-row";
                span(summary, "side-name", name);
                span(summary, "side-count", "not open");
                closed.appendChild(summary);
                summary.addEventListener("click", () => {
                    const tab = [...document.querySelectorAll(".server-tab[data-name]")]
                        .find((el) => el.dataset.name === name);
                    if (tab) tab.click();
                    /* the machine's page loads asynchronously: the tree follows it in */
                    setTimeout(render, 1200);
                });
                tree.appendChild(closed);
                return;
            }
            const row = document.createElement("details");
            row.className = "side-instance";
            row.open = !folded.has(name);
            const summary = document.createElement("summary");
            summary.className = "side-instance-row";
            span(summary, "side-name", name);
            const entries = instance.page.layout ? instance.page.layout() : [];
            cards += entries.length;
            span(summary, "side-count", String(entries.length));
            row.appendChild(summary);
            row.addEventListener("toggle", () => {
                if (row.open) folded.delete(name);
                else folded.add(name);
            });
            const list = document.createElement("div");
            list.className = "side-cards";
            row.appendChild(list);
            entries.forEach((entry) => list.appendChild(cardRow(instance, entry.card, entry.el, 0)));
            list.appendChild(action("+ add a card", "side-add-row", "add a card to this page",
                () => addForm(instance, null, list)));
            tree.appendChild(row);
        });
        if (!names.length) {
            const empty = document.createElement("div");
            empty.className = "side-empty";
            empty.textContent = "no machine open";
            tree.appendChild(empty);
        }
        const count = $("#sidepanel-count");
        if (count) {
            count.textContent = names.length + " machines · " + cards + " cards";
            count.title = count.textContent;
        }
    }

    /* the document is the browser's copy of the cluster: each machine persists its
       own page through save as… */
    function clusterDoc() {
        const doc = {layout: "metatron-cluster-page", saved: new Date().toISOString(), machines: {}};
        INSTANCES.forEach((instance, name) => {
            doc.machines[name] = {
                page: instance.page.PAGE || null,
                cards: instance.page.cards ? instance.page.cards() : []
            };
        });
        return doc;
    }

    const dialog = $("#cluster-dialog");
    const area = $("#cluster-text");
    const note = $("#cluster-note");
    const ok = $("#cluster-ok");
    const copy = $("#cluster-copy");
    const error = $("#cluster-error");
    let mode = "export";

    function openCluster(next) {
        mode = next;
        const title = $("#cluster-title");
        if (title) title.textContent = next === "export" ? "cluster layout" : "import cluster layout";
        if (note) note.textContent = next === "export"
            ? "every open machine's page, as one document. copy it, or keep it in this browser."
            : "paste a cluster document; every machine present here takes its cards back.";
        if (ok) ok.textContent = next === "export" ? "save" : "apply";
        if (copy) copy.hidden = next !== "export";
        if (error) error.hidden = true;
        if (area) {
            const saved = localStorage.getItem(STORE);
            area.value = next === "export" ? JSON.stringify(clusterDoc(), null, 2) : (saved || "");
        }
        if (dialog && !dialog.open) dialog.showModal();
    }

    const show = (open) => {
        panel.classList.toggle("open", open);
        /* the mark says whether the panel it leads is showing */
        toggle.setAttribute("aria-expanded", String(open));
        if (open) render();
    };

    toggle.addEventListener("click", () => show(!panel.classList.contains("open")));
    if (closeBtn) closeBtn.addEventListener("click", () => show(false));
    const exportBtn = $("#layout-export");
    const importBtn = $("#layout-import");
    const forgetBtn = $("#layout-forget");
    if (exportBtn) exportBtn.addEventListener("click", () => openCluster("export"));
    if (importBtn) importBtn.addEventListener("click", () => openCluster("import"));
    /* the browser copy is the one thing the user cannot see: let them drop it */
    if (forgetBtn) forgetBtn.addEventListener("click", async () => {
        if (!active) return;
        const page = active.page;
        try {
            await forgetPage(String(active.wsBase) + " " + String(page.PAGE || ""));
        } catch (ignored) {
        }
        page.localEdit = 0;
        page.restored = 0;
        render();
        if (page.loadPage) page.loadPage(page.PAGE);
        line("sys", "browser copy dropped · the machine's page is shown");
    });
    const cancel = $("#cluster-cancel");
    if (cancel) cancel.addEventListener("click", () => {
        if (dialog) dialog.close();
    });
    if (copy) copy.addEventListener("click", () => {
        if (!area) return;
        const done = () => {
            if (note) note.textContent = "copied.";
        };
        if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText(area.value).then(done, done);
        else {
            area.select();
            done();
        }
    });
    const form = $("#cluster-form");
    if (form) form.addEventListener("submit", (ev) => {
        ev.preventDefault();
        if (!area) return;
        if (mode === "export") {
            localStorage.setItem(STORE, area.value);
            if (dialog) dialog.close();
            return;
        }
        try {
            const doc = JSON.parse(area.value);
            const machines = doc.machines || {};
            let applied = 0;
            Object.keys(machines).forEach((name) => {
                const instance = INSTANCES.get(name);
                if (!instance || !instance.page.applyCards) return;
                instance.page.applyCards(machines[name].cards || []);
                applied += 1;
            });
            localStorage.setItem(STORE, area.value);
            if (error) error.hidden = true;
            if (dialog) dialog.close();
            render();
            line("sys", "cluster layout: " + applied + " machine(s) applied");
        } catch (problem) {
            if (error) {
                error.hidden = false;
                error.textContent = "not a cluster document: " + (problem && problem.message ? problem.message : problem);
            }
        }
    });
    /* a page may reload on its own (activate, save): keep the tree current */
    document.addEventListener("metatron:frame", () => {
        if (panel.classList.contains("open")) render();
    });
})();

/* ── the obj modal's corner: drag it to make the dialog bigger ────────────
   the dialog is an overlay, so a resize only needs its width and height; the size is
   remembered per browser, because a person who enlarges an obj's card wants it that
   size next time too. the grip is created here, so a shell older than this script
   still gets one. */
(function wirePopupResize() {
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
})();
