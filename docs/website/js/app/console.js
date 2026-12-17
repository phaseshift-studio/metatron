/* the console: one socket per machine, one answer per frame, in order */
import { f } from '../sdk/furi.js';
import * as MtronEnvelope from '../sdk/mtron-envelope.js';
import { Session, codecUrl } from '../sdk/mtron-session.js';
import { angleQuoted, deref, parse as parseValue } from '../sdk/obj_mtron_serializer.js';
import { paint } from './highlight.js';
import { instanceIsLocal, paintBoot } from './instances.js';
import { inspectReference, openNested } from './modal.js';
import { annotateObjects } from './obj-card.js';
import { answerTextOn, evalMtronOn, renamedOn } from './readers.js';
import { active } from './state.js';

/* ── console: one socket per instance, one answer per frame, in order ─────
   every connected machine's console is live at once: its own socket, output,
   history, references and machine frame. the ACTIVE instance's console is what
   the module-level names below (line, run, evaluateThen) drive, so the page
   code and the panels keep calling them unchanged. */

export function shortVid(vid) {
    if (!vid) return "(no vid)";
    return vid.length > 30 ? "…" + vid.slice(-27) : vid;
}

export function createConsole(instance) {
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
            annotateObjects(el, text, (obj, options) => openNested(obj, options));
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

    /* a newer preamble supersedes one still reading: only the latest prints */
    let preamble = 0;
    async function header() {
        /* the console's whole preamble: its banner (the console object's own header),
           what goes in and what comes out, and the portal session the page lives in. it
           is read on the instance's readers, never the console's session, whose answers
           are printed as results */
        const ticket = ++preamble;
        out.textContent = "";
        /* the console obj is the one the page's console card names; before a page arrives there is none yet */
        const consoleVid = instance.page ? instance.page.consoleVid() : null;
        if (consoleVid) try {
            const text = String((await evalMtronOn(instance, deref(f(consoleVid).extend("header")))) || "").trim();
            if (ticket !== preamble) return;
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
            if (ticket !== preamble) return;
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
        if (ticket !== preamble) return;
        line("sys", "in " + instance.inMime + "  ·  out " + instance.outMime);
        if (instance.main.dataset.session) line("sys", "portal session " + angleQuoted(instance.main.dataset.session));
    }

    function framePrefix() {
        /* TWO DOTS, NOT ONE: a move quotes the frame and the next expression continues
           with `..` — `move(</a>).ws_client::[…]` is a parse error, `move(</a>)..…` is
           the code it names (Marko's rule: the parser's move seam is `..`).
           ALWAYS FRAMED, `::` INCLUDED: a session keeps the machine its last frame ended
           in (the server adopts each frame's landing), so returning the console to the
           root moves the session back, and every read the page makes states the tab's
           place the same way (framed()). */
        return "move(" + angleQuoted(REPL.frame || "::") + ")..";
    }

    /* one expression, moved to the console's frame, on the console's session (30 s), answered as the text a person
       reads: laid out in the page from the x-mtron+json the session answers (the one format), or, when the person
       picked another output format, that format as the machine wrote it */
    function evaluateThen(expr) {
        return session.request(framePrefix() + String(expr == null ? "" : expr), 30000)
            .then((text) => instance.outMime === "application/x-mtron+json" ? answerTextOn(instance, text) : text)
            .then((shown) => {
                renamedOn(instance).catch(() => {});
                return shown;
            });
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
            chip.addEventListener("click", (ev) => inspectReference(env, {newTab: ev.shiftKey}));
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
export const line = (kind, text) => {
    if (active) active.console.line(kind, text);
};
export const evaluateThen = (expr) => active.console.evaluateThen(expr);
export const run = (expr, echo) => active.console.run(expr, echo);

/* the console's input, output and history are per instance; only the keyboard
   shortcut is the page's: "/" focuses whichever machine's console is on screen */
export function installConsoleKeys() {
    document.addEventListener("keydown", (ev) => {
        const tag = (document.activeElement || {}).tagName || "";
        const typing = /^(INPUT|TEXTAREA|SELECT)$/.test(tag);
        if (ev.key === "/" && !typing && active) {
            ev.preventDefault();
            active.expr.focus();
        }
    });
}
