/*
 * mtron-panels — the domain view of an object, keyed by its type (tid).
 *
 * The CARD is the widget: it always carries the object's `mtron` (x-mtron-ui) and
 * `json` views. A registered PANEL adds a third view and becomes the default one —
 * `[panel][mtron][json]`. The mapping is type -> panel, walked from the exact tid
 * through its parents, so a panel for `/m/instset` also serves `/m/instset/foo`.
 *
 * A panel factory is `(env, api) -> HTMLElement | Promise<HTMLElement>`, where `env` is
 * `{tid, vid, raw}` (and `value` when the card's session record holds one) and `api` is the
 * card's machine (app/portal.js mountObjPanel): reads of its value (`json`, `pretty`, `read`,
 * `readAs`), evaluations (`mtron` and `data`, both standing where the tab stands; `mtronApart`
 * for a long call on its own lane; `eval` on the console's session), navigation (`open`,
 * `view`, `frame`) and `signal`, which aborts when the card lets the panel go. A panel must
 * not own sockets or dialogs; it renders the object and stops there.
 *
 * ES module: a panel touches the DOM only when its factory runs, so node imports
 * this file for tests.
 */
import { parse, write, quote, deref, plain, writeCodeForm, angleQuoted, FORMS, FULL_FORM, nextForm, generateInstHead } from '../sdk/obj_mtron_serializer.js';
import { f, topLevelQuestion } from '../sdk/furi.js';
import { parse as envelope } from '../sdk/mtron-envelope.js';
import { toElement, iconButton, ICONS } from './mtron-dom.js';
import { typesetMath } from './mathjax.js';
import { explanationModel, explainExtension, explainBadge } from './explain-flow.js';
import { topologyGraph, topologyLayout, topologyElement, endpointOf, hostPortOf } from './net-topology.js';
import { StartLess } from '../sdk/mfluent.js';
import { Inst, Str, fromJSON } from '../sdk/mtron-obj.js';

const { from_, move_ } = StartLess;

    const panels = new Map();
    /* every registration, in the order the page made them: the list the page shows, which
       the map cannot answer alone — two types may share one factory (a space and a table
       space are one panel), and they are still two registered tids */
    const registrations = [];

    /* ONE PANEL PER TYPE. a type registers under its tid and, where answers spell it by
       name (`machine::[…]`), under that alias too. a second registration for any key is
       refused, never a silent replacement — two mcp_client panels once lived that way,
       and which one a card got depended on how its tid was spelled. */
    function register(tid, factory, ...aliases) {
        const keys = [tid, ...aliases];
        const taken = keys.find((key) => panels.has(key));
        if (taken) throw new Error("a panel is already registered for " + taken);
        keys.forEach((key) => panels.set(key, factory));
        registrations.push({tid, aliases: [...aliases], factory});
        return factory;
    }

    /* THE REGISTRY AS A LIST: one entry per registration — its tid, the aliases it also
       answers to, the card tabs it gives the panel ([panel] always, then the views it
       declares beside it — a space's [graph], a network's [topology]) and the factory that
       draws it — ordered by tid, so the page can show its panel types without knowing
       which type is which. */
    function registered() {
        return registrations
            .map(({tid, aliases, factory}) => ({
                tid,
                aliases: [...aliases],
                views: ["panel", ...Object.keys(factory.views || {})],
                name: factory.name || "",
                /* the function itself, so a caller can read its source on demand */
                factory
            }))
            .sort((left, right) => left.tid.localeCompare(right.tid));
    }

    function parentOf(tid) {
        if (!tid) return null;
        const uri = f(tid);
        return uri.segmentLength() > 1 ? uri.retract(1).toString() : null;
    }

    /** the nearest registered panel on the tid's chain; a rec whose tid has none — and none on
        its parents — wears the default rec panel. `base` is the base type the value spells. */
    function resolve(tid, base, session) {
        let at = tid;
        for (let guard = 0; at && guard < 40; guard += 1) {
            if (session?.has(at)) return session.get(at);
            if (panels.has(at)) return panels.get(at);
            at = parentOf(at);
        }
        if (base === "rec") return panels.get("/m/rec") || panels.get("rec") || null;
        return null;
    }

    function node(tag, cls, text) {
        const el = document.createElement(tag);
        if (cls) el.className = cls;
        if (text != null) el.textContent = text;
        return el;
    }

    function brief(value) {
        if (value == null) return "—";
        if (typeof value !== "object") return String(value);
        try {
            const text = JSON.stringify(value);
            return text.length > 150 ? text.slice(0, 149) + "…" : text;
        } catch (ignored) {
            return String(value);
        }
    }

    /* resolve a ~-written address against the current frame, a location (null and "::" are the
       root): ~::net at ::foo:: is ::foo::net and ~/x is ::foo::/x; at the root ::net and /x */
    function resolveFrame(vid, frame) {
        if (typeof vid !== "string" || vid.charAt(0) !== "~") return vid;
        const here = frame && frame !== "::" ? String(frame) : "";
        return vid.startsWith("~::") ? (here || "::") + vid.slice(3) : here + vid.slice(1);
    }

    /* a spinner + label for slow panel reads (schema discovery, table load) */
    function spinner(label) {
        const wrap = node("div", "tble-loading");
        wrap.appendChild(node("span", "tble-spinner"));
        wrap.appendChild(document.createTextNode(label || "loading…"));
        return wrap;
    }

    /* ── instset tables (type · inst · rewrite · const · sugar) ───────────
       the five tables an instset aggregates (InstSet's slots), shared by the instset panel's
       dropdowns. one read per table, over the x-mtron codec (entries come back as complete,
       unclipped signature strings; a sugar as its [token, instruction] declaration). */
    const SIG_TABLES = ["type", "inst", "rewrite", "const", "sugar"];

    function escapeArgs(args) {
        return args.replace(/[(){}[\]?@<>#&=-]/g, (c) => "%" + c.charCodeAt(0).toString(16).toUpperCase());
    }

    /* AN INSTRUCTION'S ADDRESS, built from the instruction, never read back from its text: its head
       as Java's generateInstHead writes one ({span}name{point}?rng<=dom: a side left out keeps the
       instruction's own default, so nothing is filled in) and its args as args=[…], for
       *<ping?time<=(uri::T)> is a parse error where *<ping?time<=&args=[uri::T]> reads the
       instruction. Named args (repeat({?}esc=>A{*}::T,code=>A{*}::T)) give their values, in the order
       Java's MInst.signature encodes them; each slot is written as the table spells it, where
       signature writes its type id. A sugar (!<#{?}>::T, *uri::T) is the instruction it stands for. */
    function instAddress(inst) {
        const head = generateInstHead(inst);
        const args = inst.args();
        const slots = args.isRec() ? [...args.js.values()] : (args.isLst() ? args.js : []);
        if (!slots.length) return head;
        return head + (topLevelQuestion(head) < 0 ? "?" : "&") + "args=[" + escapeArgs(slots.map((slot) => write(slot)).join(",")) + "]";
    }

    /* a row named by its address: a type, a rewrite rule, the instruction a sugar declares */
    const named = (name) => ({text: name, address: name});

    /* an x-mtron table entry as a row, the text it shows and the address it opens at: a type is
       its vid (its name), else its tid for a base type where tid == vid; an instruction is its head
       and args, since its body is no part of what it is called by; a const is a value at its vid
       (/m/math/pi), and one with no vid has no address, so it opens as itself */
    function signatureOf(obj) {
        if (obj.isType()) {
            const name = obj.vid ? obj.vid : obj.tid;
            return name ? named(name.toString()) : null;
        }
        if (obj.isInst()) return {text: write(new Inst(obj.js, obj.tid, obj.vid, null)), address: instAddress(obj)};
        return {text: write(obj), address: obj.vid ? obj.vid.toString() : null};
    }

    function signaturesOf(parsed) {
        if (!parsed || parsed.isNoObj()) return [];
        const out = [];
        /* A TABLE ANSWERS A REC: the rewrite table is { name => inst }, and each rule's
           body is code. writing the rec put every rule's code in ONE cell, and the
           highlighter hung on it — the browser froze on the [rewrite] click. the NAME is
           the signature; only non-inst values fall back to their written form. */
        if (parsed.isRec()) {
            for (const [key, value] of parsed.js) {
                if (value && value.isInst && value.isInst()) out.push(named(key.toString()));
                else {
                    const sig = signatureOf(value);
                    if (sig) out.push(sig);
                }
            }
            return out;
        }
        if (parsed.isLst() || parsed.isObjs()) {
            for (const obj of parsed.js) {
                const sig = signatureOf(obj);
                if (sig) out.push(sig);
            }
        } else {
            const sig = signatureOf(parsed);
            if (sig) out.push(sig);
        }
        return out;
    }

    /* THE SUGAR TABLE is [[token, instruction], …] (Sugar.declared: an infix token the parser rewrites
       into its instruction), one table per instset a union gathers. A row is the instruction, which
       opens and is documented as any inst is, with the token that stands for it. */
    function sugarsOf(value) {
        return [...value.stream()]
            .flatMap((table) => table.isLst() ? table.js : [])
            .filter((declaration) => declaration.isLst() && declaration.js.length === 2 && declaration.js[1].isUri())
            .map((declaration) => ({token: String(declaration.js[0].js).trim(), ...named(declaration.js[1].js.toString())}));
    }

    /* /m/instset — the pattern, the q table, the instsets it refers to, and the
       type/inst/rewrite/const/sugar tables the machine can be asked. */
    register("/m/instset", async function (env, api) {
        const box = node("div", "mpanel instset-panel");
        /* THE INSTSET IS THE MACHINE'S OWN DATA (x-mtron), not JSON: JSON drops tids and
           hands each q entry back as an object of plain strings, which is exactly the
           brace dump this panel used to print. the serializer keeps the types. */
        let rec = null;
        try {
            const text = String((await api.pretty()) || "").trim();
            if (text && text !== "noobj" && !/^fail::/.test(text)) rec = parse(text);
        } catch (ignored) {
        }
        if (!rec || !rec.isRec || !rec.isRec()) {
            box.appendChild(node("div", "mpanel-empty", "no instset value"));
            return box;
        }
        const at = (name) => rec.at(name).orElse(null);
        const head = node("div", "mpanel-head");
        head.appendChild(node("span", "mpanel-k", "instset"));
        head.appendChild(node("span", "mpanel-pattern", String(at("pattern") || "")));
        box.appendChild(head);
        const qrec = at("q");
        const q = qrec && qrec.isRec && qrec.isRec() ? [...qrec.js] : [];
        box.appendChild(node("div", "mpanel-count", q.length + (q.length === 1 ? " q" : " qs")));
        q.forEach(([key, value]) => {
            const row = node("div", "mpanel-row");
            row.appendChild(node("span", "mpanel-k", String(key)));
            const cell = node("span", "mpanel-v");
            const code = write(value);
            if (api && api.paint) api.paint(cell, code, "mtron");
            else cell.textContent = code;
            row.appendChild(cell);
            box.appendChild(row);
        });

        /* AN INSTSET THAT AGGREGATES REFERS TO OTHERS (reference => {/m, /m/sys, …}, import order its
           precedence): each opens its own instset card, named by the prefix that imports it (math => /m/math) */
        const references = [...rec.at("reference").stream()].filter((reference) => reference.isUri());
        if (references.length) {
            const prefixes = rec.at("prefix");
            const named = new Map(prefixes.isRec() ? [...prefixes.js].map(([name, target]) => [String(target.js), String(name)]) : []);
            box.appendChild(node("div", "mpanel-count", references.length + (references.length === 1 ? " reference" : " references")));
            const list = node("div", "instset-refs");
            references.forEach((reference) => {
                const address = reference.js.toString();
                const chip = node("button", "instset-ref", address);
                chip.type = "button";
                chip.title = "open the " + address + " instset";
                if (named.has(address)) chip.appendChild(node("span", "instset-ref-name", named.get(address)));
                chip.addEventListener("click", () => {
                    if (api && typeof api.open === "function")
                        api.open({tid: "/m/instset", vid: address, raw: "", shortTid: "instset"});
                });
                list.appendChild(chip);
            });
            box.appendChild(list);
        }

        /* the five tables: side-by-side heads, one shared drop-down */
        const tables = node("div", "instset-tables");
        const heads = node("div", "instset-table-heads");
        const drop = node("div", "instset-drop");
        drop.hidden = true;
        tables.appendChild(heads);
        tables.appendChild(drop);
        const sigCache = new Map();
        let activeKey = null;
        const vid = String((env && env.vid) || "~::instset").replace(/\/+$/, "");

        /* a table's rows, each the text it opens as and, for a sugar, the token that stands for it */
        function sigRead(key) {
            if (!sigCache.has(key))
                sigCache.set(key, from_(f(vid).extend(key)).apply(api).then((value) => key === "sugar"
                    ? sugarsOf(value) : signaturesOf(value)));
            return sigCache.get(key);
        }

        /* one row's doc/dec: evaluate the read and wear the answer as the
           standard object card (a docs::/decs:: rec is a read result with its
           own address) */
        function showRead(address, label) {
            /* *<plus?int<=int&args=[int]&decq>; an address with no query (a base type, /m/str{?})
               opens one, ?decq */
            const readExpr = deref(address + (topLevelQuestion(address) < 0 ? "?" : "&") + label + "q");
            const wear = (text) => {
                const clean = String(text == null ? "" : text).replace(/\u001b\[[0-9;?]*[ -/]*[@-~]/g, "");
                const opened = Object.assign({raw: clean, expr: readExpr}, envelope(clean) || {shortTid: label});
                opened.tid = label + "s";
                opened.isType = false;
                if (api && typeof api.open === "function") api.open(opened);
            };
            if (api && typeof api.mtron === "function")
                api.mtron(readExpr).then(wear).catch((problem) => wear(problem && problem.message ? problem.message : problem));
            else
                wear(readExpr);
        }

        SIG_TABLES.forEach((key) => {
            const toggle = node("button", "instset-table-head", key);
            toggle.type = "button";
            toggle.dataset.table = key;
            heads.appendChild(toggle);

            toggle.addEventListener("click", () => {
                const wasOpen = activeKey === key;
                activeKey = wasOpen ? null : key;
                heads.querySelectorAll("button").forEach((b) => b.classList.toggle("on", b.dataset.table === key && !wasOpen));
                if (wasOpen) {
                    drop.hidden = true;
                    drop.textContent = "";
                    return;
                }
                drop.hidden = false;
                drop.textContent = "";
                drop.appendChild(node("div", "instset-drop-empty", "reading " + vid + "/" + key + "…"));
                sigRead(key).then((list) => {
                    if (activeKey !== key) return;
                    drop.textContent = "";
                    if (!list.length) {
                        drop.appendChild(node("div", "instset-drop-empty", "the instset names no " + key));
                        return;
                    }
                    list.forEach(({text, token, address}) => {
                        const row = node("div", "instset-drop-row" + (token != null ? " sugar" : ""));
                        if (token != null) {
                            const glyph = node("span", "instset-sugar-token", token);
                            glyph.title = token + " is written for " + text;
                            row.appendChild(glyph);
                        }
                        const cell = node("button", "instset-drop-cell");
                        cell.type = "button";
                        cell.title = text + " · click to open";
                        cell.setAttribute("aria-label", "open " + text);
                        paintSig(cell, text);
                        cell.addEventListener("click", () => {
                            if (!api || !api.open) return;
                            /* the card stands on the row's address and is titled by its name; a row with
                               no address (a const with no vid) opens as the value it is */
                            if (!address) {
                                api.open({isType: false, raw: text, shortTid: key});
                                return;
                            }
                            let name = address;
                            try {
                                name = f(address).name() || address;
                            } catch (ignored) { /* an address the fURI cannot read titles itself */ }
                            api.open({isType: key === "type", vid: address, raw: "", shortTid: name});
                        });
                        row.appendChild(cell);
                        /* auxiliary actions wear the page-wide marks: book = ?docq, a*b = ?decq; a row
                           with no address has no doc to read */
                        if (address) ["docq", "decq"].forEach((kind) => {
                            const button = iconButton(kind, () => showRead(address, kind.slice(0, -1)));
                            if (button) row.appendChild(button);
                        });
                        drop.appendChild(row);
                    });
                }).catch((problem) => {
                    if (activeKey !== key) return;
                    drop.textContent = "";
                    drop.appendChild(node("div", "instset-drop-empty", String(problem && problem.message ? problem.message : problem)));
                });
            });
        });

        box.appendChild(tables);
        return box;
    });

    /* mcp_server — the server spec: the tools, resources and prompts it exposes.
       a tool's value is its inst signature (the address you would call), so the
       panel is a catalog, not a runner: running a tool is the client panel's job. */
    function mcpServerPanel(env, api) {
        const box = node("div", "mpanel mcp-server");
        const vid = env && env.vid;
        if (!vid) {
            box.appendChild(node("div", "mpanel-empty", "pin an mcp_server to see its catalog"));
            return box;
        }
        const readJson = (api && api.json) || (() => Promise.resolve(null));
        const head = node("div", "mpanel-head");
        head.appendChild(node("span", "mpanel-k", "mcp_server"));
        head.appendChild(node("span", "mpanel-pattern", vid));
        box.appendChild(head);
        const counts = node("div", "mpanel-count", "reading " + vid + "…");
        box.appendChild(counts);

        function entries(value) {
            if (value == null) return [];
            if (Array.isArray(value)) return value.map((item, index) => [String(index), item]);
            if (typeof value === "object") return Object.entries(value);
            return [[String(value), value]];
        }

        function short(value) {
            if (value == null) return "—";
            if (typeof value !== "object") return String(value);
            const text = value.desc || value.name || value.uri || value.text || "";
            return String(text);
        }

        function section(title, list, label, collapsed) {
            if (!list.length) return;
            let host = box;
            if (collapsed) {
                host = document.createElement("details");
                host.className = "mcp-server-section";
                const summary = document.createElement("summary");
                summary.textContent = title + " (" + list.length + ")";
                host.appendChild(summary);
            } else {
                const head = node("div", "mpanel-row mcp-server-section");
                head.appendChild(node("span", "mpanel-k", title));
                head.appendChild(node("span", "mpanel-v", String(list.length)));
                box.appendChild(head);
            }
            list.forEach(([key, value]) => {
                const row = node("div", "mpanel-row");
                row.appendChild(node("span", "mpanel-k", label ? label(key, value) : key));
                row.appendChild(node("span", "mpanel-v", short(value)));
                host.appendChild(row);
            });
            if (collapsed) box.appendChild(host);
        }

        /* THE CATALOG MAY BE MOUNTED UNDER ANOTHER ADDRESS: the card names the handler
           (::net/mcp_dsh_mirror) while the mcp_server value is bound by name in the root
           frame (mcp_dsh_mirror) — a noobj read falls back to that name. */
        const own = String(vid);
        const bare = own.replace(/^.*\//, "");
        const readCatalog = async () => {
            const value = await readJson();
            if (value && typeof value === "object") return value;
            if (bare && bare !== own && api && typeof api.read === "function") {
                const byName = await api.read(bare);
                if (byName && typeof byName === "object") return byName;
            }
            throw new Error("no mcp_server value at " + vid);
        };
        readCatalog().then((value) => {
            if (!value || typeof value !== "object") throw new Error("no mcp_server value at " + vid);
            const tools = entries(value.tool);
            const resources = entries(value.resource);
            const prompts = entries(value.prompt);
            counts.textContent = tools.length + " tools · " +
                resources.length + " resources · " + prompts.length + " prompts";
            section("tools", tools, (key) => key);
            section("resources", resources, (key, res) => (res && res.name) || key, true);
            section("prompts", prompts, (key, prompt) => (prompt && prompt.name) || key, true);
        }).catch((problem) => {
            counts.textContent = "cannot read " + vid + ": " +
                (problem && problem.message ? problem.message : problem);
        });
        return box;
    }

    register("/m/web/mcp/mcp_server", mcpServerPanel, "mcp_server");


    /* machine — the frame card: the machine stack (push/pop/move) plus the four
       component tiles of the frame the page is standing in. the frame is page state;
       every action is one framed expression, so the console and panels follow it. */
    function machinePanel(env, api) {
        const box = node("div", "mpanel machine-panel");
        const readJson = (api && api.read) || (() => Promise.resolve(null));
        const run = (api && api.eval) || (() => Promise.reject(new Error("no mtron connection")));
        const setFrame = (api && api.frame) || (() => { });
        const evalJson = (api && api.evalJson) || (() => Promise.resolve([]));
        let frame = (env && env.vid) || "::";
        let treeVids = ["::"];
        let treeToken = 0;
        let token = 0;

        const head = node("div", "mpanel-head");
        head.appendChild(node("span", "mpanel-k", "machine"));
        const vidLabel = node("span", "mpanel-pattern", frame);
        head.appendChild(vidLabel);
        box.appendChild(head);

        const stack = node("div", "machine-stack");
        stack.setAttribute("role", "tree");
        box.appendChild(stack);

        const form = document.createElement("form");
        form.className = "machine-push";
        const input = document.createElement("input");
        input.type = "text";
        input.placeholder = "push a frame… (blank mints one; a call runs as-is)";
        input.spellcheck = false;
        const push = document.createElement("button");
        push.type = "submit";
        push.className = "primary";
        push.textContent = "push";
        const pop = document.createElement("button");
        pop.type = "button";
        pop.className = "ghost";
        pop.textContent = "pop";
        form.appendChild(input);
        form.appendChild(push);
        form.appendChild(pop);
        box.appendChild(form);

        const tiles = node("div", "machine-tiles");
        box.appendChild(tiles);

        const note = node("p", "machine-note", "");
        note.hidden = true;
        box.appendChild(note);

        function base() {
            return frame === "::" ? "" : String(frame);
        }

        /* a machine's vid is a location, ::a::b:: (the root's ::): its ancestors are its labels' prefixes */
        function ancestors(vid) {
            const labels = String(vid || "::").split("::").filter(Boolean);
            const nodes = ["::"];
            let at = "::";
            labels.forEach((label) => { at += label + "::"; nodes.push(at); });
            return nodes;
        }

        function parentOf(vid) {
            const nodes = ancestors(vid);
            return nodes.length > 1 ? nodes[nodes.length - 2] : "::";
        }

        function fail(message) {
            note.hidden = !message;
            note.textContent = message || "";
        }

        /* the locations a machine answer names: :: and ::a::b::, never a type's :: (machine::[...]) */
        function uiVids(text) {
            return String(text == null ? "" : text).match(/(?<![\w:])::(?:[A-Za-z0-9_.-]+::)*(?![\w:\[])/g) || [];
        }

        async function childrenOf(vid) {
            const value = await evalJson("*<" + vid + "route>.dom()");
            if (value == null) return [];
            if (Array.isArray(value)) return value.map((kid) => String(kid));
            return [String(value)];
        }

        /* a node's children are its route table's keys, <location>route (ruling 15), read from any frame */
        async function loadTree() {
            const my = ++treeToken;
            const root = "::";
            const seen = new Set([root]);
            const vids = [root];
            const queue = [root];
            try {
                while (queue.length > 0) {
                    const parent = queue.shift();
                    const kids = await childrenOf(parent);
                    kids.forEach((kid) => {
                        if (kid && !seen.has(kid)) {
                            seen.add(kid);
                            vids.push(kid);
                            queue.push(kid);
                        }
                    });
                }
            } catch (problem) {
                vids.length = 0;
                ancestors(frame).forEach((vid) => vids.push(vid));
            }
            if (my !== treeToken) return;
            treeVids = vids;
            /* a frame popped elsewhere must not leave the page standing in it */
            if (!treeVids.includes(frame)) {
                const existing = ancestors(frame).slice().reverse().find((vid) => treeVids.includes(vid)) || "::";
                frame = existing;
                setFrame(frame);
                vidLabel.textContent = frame;
                load();
            }
            drawTree();
        }

        function siblingsOf(vid) {
            const parent = parentOf(vid);
            return treeVids.filter((other) => other !== "::" && parentOf(other) === parent).sort();
        }

        function isLastOf(vid) {
            const siblings = siblingsOf(vid);
            return siblings.length === 0 || siblings[siblings.length - 1] === vid;
        }

        /* the connected set: a │ for every ancestor branch that continues below this
           node, and a ├/└ elbow into the node itself. */
        function treePrefix(vid) {
            if (vid === "::") return "";
            const chain = ancestors(vid);
            let prefix = "";
            for (let level = 1; level < chain.length - 1; level += 1) {
                prefix += isLastOf(chain[level]) ? "   " : "│  ";
            }
            prefix += isLastOf(vid) ? "└─ " : "├─ ";
            return prefix;
        }

        function drawTree() {
            stack.textContent = "";
            const vids = (treeVids.length ? treeVids : ancestors(frame)).slice().sort();
            vids.forEach((vid) => {
                const button = document.createElement("button");
                button.type = "button";
                button.className = "machine-node" + (vid === frame ? " current" : "");
                button.dataset.vid = vid;
                const prefix = treePrefix(vid);
                if (prefix) {
                    const spine = node("span", "machine-spine", prefix);
                    spine.setAttribute("aria-hidden", "true");
                    button.appendChild(spine);
                }
                button.appendChild(node("span", "", vid));
                if (vid === "::") button.appendChild(node("span", "machine-tag", "root"));
                if (vid === frame) button.appendChild(node("span", "machine-tag", "current"));
                button.addEventListener("click", () => {
                    if (vid === frame) return;
                    run("move(<" + vid + ">).@~.vid()").then((text) => {
                        const landed = uiVids(text)[0] || vid;
                        frame = landed;
                        setFrame(frame);
                        vidLabel.textContent = frame;
                        loadTree();
                        load();
                    }).catch((problem) => fail(problem && problem.message ? problem.message : String(problem)));
                });
                stack.appendChild(button);
            });
        }

        function tile(item) {
            const el = node("button", "machine-tile");
            el.type = "button";
            el.appendChild(node("span", "machine-tile-label", item.label));
            const stats = [item.metric, item.sub, item.inherited ? "inherited" : null].filter(Boolean).join(" · ");
            el.appendChild(node("span", "machine-tile-metric", stats));
            el.title = "open " + item.label;
            el.addEventListener("click", () => {
                if (api && api.open)
                    api.open({tid: item.tid, vid: item.vid, raw: "", shortTid: item.label});
            });
            return el;
        }

        function setTiles(items) {
            tiles.textContent = "";
            items.forEach((item) => tiles.appendChild(tile(item)));
        }

        /* a frame's unions fall through to the enclosing machine; the rec read only
           shows the frame's own level, so an empty component is shown from the root.
           A component is a part of the machine (::a::net/peer, the root's ::net/peer) */
        async function effective(component, empty) {
            const here = base();
            const own = await readJson((here || "::") + component);
            if (!here || !empty(own)) return { value: own, inherited: false };
            return { value: await readJson("::" + component), inherited: true };
        }

        async function load() {
            const my = ++token;
            const here = base();
            fail("");
            try {
                const [processR, peerR, rosterR, listenerR, computerR, tracerR, instsetR] = await Promise.all([
                    effective("compiler/process", (value) => !value || !value.typer),
                    effective("net/peer", (value) => !value || !Object.keys(value).length),
                    /* read for whether the roster is the parent's: the network tile marks itself inherited */
                    effective("net/roster", (value) => !value || !value.machine),
                    /* the LISTENERS are the machine's own server sockets, not the roster's
                       discovery entries: the listener table (::net/listener) has one row
                       per bound socket, so its size is the count */
                    effective("net/listener", (value) => !value || !Object.keys(value).length),
                    effective("proc/comp", (value) => !value || !Object.keys(value).length),
                    effective("proc/tracer", (value) => !value || !value.stack),
                    effective("instset", (value) => !value || !Array.isArray(value.reference) || !value.reference.length)
                ]);
                if (my !== token) return;
                const process = processR.value;
                const peer = peerR.value;
                const listener = listenerR.value;
                const computer = computerR.value;
                const tracer = tracerR.value;
                const instset = instsetR.value;
                const checks = process?.typer?.check || {};
                const checksOn = Object.keys(checks).filter((key) => checks[key] === true).length;
                const stages = process
                    ? ["parser", "rewriter", "resolver", "typer"].filter((key) => process[key]).length
                    : 0;
                const peers = peer && typeof peer === "object" ? Object.keys(peer).length : 0;
                const listeners = listener && typeof listener === "object" ? Object.keys(listener).length : 0;
                const computers = computer && typeof computer === "object" ? Object.keys(computer).length : 0;
                const traceStacks = tracer && tracer.stack
                    ? Object.keys(tracer.stack).filter((key) => tracer.stack[key] === true).length
                    : 0;
                const sets = instset && Array.isArray(instset.reference) ? instset.reference.length : 0;
                const aliases = instset && instset.prefix && typeof instset.prefix === "object"
                    ? Object.keys(instset.prefix).length
                    : 0;
                setTiles([
                    { label: "instset", metric: sets + " sets", sub: aliases + " aliases", inherited: instsetR.inherited, tid: "/m/instset", vid: (here || "::") + "instset" },
                    { label: "compiler", metric: stages + " stages", sub: checksOn + "/" + (Object.keys(checks).length || 5) + " checks on", inherited: processR.inherited, tid: "/m/mach/component/compiler", vid: (here || "::") + "compiler" },
                    { label: "network", metric: peers + " peers", sub: listeners + " listeners", inherited: peerR.inherited || rosterR.inherited || listenerR.inherited, tid: "/m/mach/component/network", vid: (here || "::") + "net" },
                    { label: "processor", metric: computers + " computers", sub: traceStacks + " trace stacks", inherited: computerR.inherited || tracerR.inherited, tid: "/m/mach/component/processor", vid: (here || "::") + "proc" }
                ]);
            } catch (problem) {
                if (my !== token) return;
                fail("cannot read " + (here || "::") + ": " + (problem && problem.message ? problem.message : problem));
                setTiles([]);
            }
        }

        form.addEventListener("submit", (ev) => {
            ev.preventDefault();
            const raw = input.value.trim();
            fail("");
            /* THE FIELD TAKES A LABEL, A LOCATION OR A CALL: a bare label is a child here,
               push(<~::label::>), and a location (::a::b::, ~::b::) is pushed as written;
               an EMPTY field is push() — the machine mints a label; anything already
               written as a call (`push(c)`, a pasted expression) is evaluated as-is, not
               wrapped into a uri literal (that is the `push(<push(c)>)` parse error). */
            const made = !raw ? "push()" : (/[()<>\s]/.test(raw) ? raw
                : (/^~?::/.test(raw) ? "push(<" + raw + ">)" : "push(<~::" + raw + "::>)"));
            const expr = made.indexOf("@~.vid()") >= 0 ? made : made + ".@~.vid()";
            run(expr).then(async (text) => {
                if (/^fail::/.test(String(text))) {
                    fail(String(text));
                    return;
                }
                /* a frame's vid is a LOCATION: an `at` expression's answer or a quoted uri
                   is not one, and putting it in the frame would drag every later
                   evaluation (and the tab's title) to a place that is not a machine */
                const landed = uiVids(text).find((vid) => /^::(?:[A-Za-z0-9_.-]+::)*$/.test(vid));
                if (!landed) {
                    fail("push returned no usable frame: " + text);
                    return;
                }
                input.value = "";
                frame = landed;
                setFrame(frame);
                vidLabel.textContent = frame;
                await loadTree();
                load();
            }).catch((problem) => fail(problem && problem.message ? problem.message : String(problem)));
        });

        pop.addEventListener("click", () => {
            if (frame === "::") {
                fail("the root machine cannot be popped");
                return;
            }
            const before = frame;
            fail("");
            run("move(<" + before + ">).pop().@~.vid()").then(async (text) => {
                if (/^fail::/.test(String(text))) {
                    fail(String(text));
                    return;
                }
                const landed = uiVids(text)[0];
                if (!landed) {
                    fail("pop failed: " + text);
                    return;
                }
                frame = landed;
                setFrame(frame);
                vidLabel.textContent = frame;
                await loadTree();
                load();
            }).catch((problem) => fail(problem && problem.message ? problem.message : String(problem)));
        });

        (async () => {
            try {
                const current = uiVids(await run("@~.vid()"))[0];
                if (current) frame = current;
            } catch (ignored) { }
            setFrame(frame);
            vidLabel.textContent = frame;
            drawTree();
            loadTree();
            load();
        })();
        /* the tree and the tiles are the VM's; frames pushed from the console
           and the tile statistics must both stay fresh (the first load can miss
           while the reader socket is still connecting) — one refresh at a time,
           backing off when the machine is slow */
        pollPanel(box, async () => {
            await loadTree();
            await load();
        }, 8000, api.signal);
        return box;
    }

    register("/m/mach/machine", machinePanel, "machine");

    /* network — the machine's membership and reachability boundary: what it knows
       (the roster: discovery sources plus the machine authorities and the
       endpoints each reaches) and what it is connected to (the peers: origin,
       client and tools; the `#` route templates are rendered dimmed). */
    /* ── network helpers shared by the panel and the topology view ────────── */

    let toastEl = null;
    function toast(text) {
        if (toastEl && typeof toastEl.remove === "function") toastEl.remove();
        toastEl = node("div", "portal-toast");
        toastEl.setAttribute("role", "status");
        toastEl.textContent = text;
        if (document.body) document.body.appendChild(toastEl);
        /* it dissolves via its own animation; the node goes when the fade ends */
        toastEl.addEventListener("animationend", () => {
            if (toastEl && typeof toastEl.remove === "function") toastEl.remove();
            toastEl = null;
        });
        return toastEl;
    }

    /* THE PEER KEY A DIAL MINTS: the uri's authority as path segments —
         ws://ginger:8555/mtron  →  ws/ginger/8555/mtron
       (the host's dots become separators, the port keeps its place). the peer table's
       keys are this spelling. */
    function peerKeyOf(uri) {
        const text = String(uri || "").trim().replace(/^</, "").replace(/>$/, "");
        const match = /^([a-z][a-z0-9+.-]*):\/\/([^/?#]+)(.*)$/i.exec(text);
        if (!match) return null;
        const scheme = match[1].toLowerCase();
        const authority = match[2];
        const path = match[3].replace(/^\/+/, "");
        const cut = authority.lastIndexOf(":");
        const host = cut > 0 ? authority.slice(0, cut) : authority;
        const port = cut > 0 ? authority.slice(cut + 1) : "";
        return [scheme, host.split(".").join("/"), port, path].filter((part) => part !== "").join("/");
    }

    /* THE PREFIX WHOSE URI IS `uri`, FROM THE TABLE'S RANGE SIDE; null when none */
    async function prefixAt(uri, readTable) {
        try {
            const table = await readTable();
            if (!table || typeof table !== "object") return null;
            const hit = Object.entries(table).find(([, value]) => String(value).trim() === uri);
            return hit ? String(hit[0]) : null;
        } catch (ignored) {
            return null;
        }
    }

    /* A PEER ALREADY AT AN ENDPOINT — a TARGETED read, never the whole peer table (an mcp
       peer carries its resources, so the table is megabytes): the peer's key is the uri's
       path spelling, and a peer that exists answers its origin — the row the toast shows
       (`ws/ginger/8555/mtron => ws://ginger:8555`). */
    async function peerAt(uri, readOrigin) {
        const key = peerKeyOf(uri);
        if (!key) return null;
        try {
            const origin = await readOrigin(key);
            const where = origin == null ? "" : String(origin).trim();
            if (!where || where === "noobj") return null;
            return {key, where};
        } catch (ignored) {
            return null;
        }
    }

    /* WRITE THE PREFIX — ONE EXPRESSION ON EVERY MACHINE, the console's own:
         @~::net/prefix >>= +[//3 => ws://…]
       `~::net` is the frame the card reads in, so the write lands wherever the console
       stands; the caller passes the evaluator (api.eval on the console's session, api.mtron
       as the fallback). */
    async function addPrefixAt(prefix, uri, send) {
        /* the uri is ALWAYS angle-quoted: a . or a space in it would otherwise change
           what the bare token parses as */
        const expr = "@~::net/prefix >>= +[" + prefix + " => " + angleQuoted(uri) + "]";
        const text = String((await send(expr)) || "").trim();
        if (/^fail::/.test(text)) throw new Error(text);
        return text;
    }

    /* ASK FOR THE // PREFIX when a uri has none: a one-field modal. enter answers,
       escape (or a click outside) gives up. the answer is the `//`-prefixed key. */
    function askPrefix(uri) {
        return new Promise((resolve) => {
            const ask = node("dialog", "portal-ask");
            const form = node("form", "portal-ask-form");
            form.appendChild(node("div", "portal-ask-label", "no prefix for " + uri));
            /* THE // IS IN THE FIELD AND ALWAYS THERE: the text starts as //, the user
               types to the right of it, and the prefix cannot be deleted or replaced
               away — whatever is typed is the prefix's name */
            const input = node("input", "portal-ask-input");
            input.type = "text";
            input.autocomplete = "off";
            input.spellcheck = false;
            input.value = "//";
            const keepPrefix = () => {
                let value = String(input.value || "");
                if (value.startsWith("//")) return;
                value = "//" + value.replace(/^\/+/, "");
                input.value = value;
                if (typeof input.setSelectionRange === "function") input.setSelectionRange(value.length, value.length);
            };
            input.addEventListener("input", keepPrefix);
            input.addEventListener("keydown", (ev) => {
                /* the caret never eats into the prefix: backspace/delete at its edge is refused */
                const at = typeof input.selectionStart === "number" ? input.selectionStart : null;
                if (at == null || input.selectionStart !== input.selectionEnd) return;
                if (ev.key === "Backspace" && at <= 2) ev.preventDefault();
                if (ev.key === "Delete" && at < 2) ev.preventDefault();
            });
            form.appendChild(input);
            const hint = node("div", "portal-ask-hint", "enter adds the prefix · esc cancels");
            form.appendChild(hint);
            ask.appendChild(form);
            if (document.body) document.body.appendChild(ask);
            const done = (answer) => {
                try {
                    if (typeof ask.close === "function") ask.close();
                } catch (ignored) {
                }
                if (typeof ask.remove === "function") ask.remove();
                resolve(answer);
            };
            form.addEventListener("submit", (ev) => {
                ev.preventDefault();
                /* the // lives outside the field: strip one the user pasted (or typed)
                   so the key is always exactly one // + the name */
                const raw = String(input.value || "").trim().replace(/\s+/g, "").replace(/^\/\//, "");
                if (!raw) {
                    hint.textContent = "a prefix name is required — esc cancels";
                    return;
                }
                done("//" + raw);
            });
            ask.addEventListener("cancel", (ev) => {
                ev.preventDefault();
                done(null);
            });
            ask.addEventListener("click", (ev) => {
                if (ev.target === ask) done(null);
            });
            if (typeof ask.showModal === "function") ask.showModal();
            else ask.setAttribute("open", "");
            if (typeof input.focus === "function") input.focus();
            if (typeof input.setSelectionRange === "function") input.setSelectionRange(2, 2);
        });
    }

    /* THE TRANSPORT SAYS WHICH CLIENT THE ADDRESS IS FOR: a `mcp` endpoint is
       reached by mcp_client, a `ws` one by ws_client, and the modal shows the
       rec the machine builds for that host — mcp_client::[host=><ws://…>]. */
    const clientTypeOf = (transport, uri) => {
        const t = String(transport || "").toLowerCase();
        if (t === "mcp") return "mcp_client";
        if (t === "ws" || t === "wss") return "ws_client";
        const scheme = /^([a-z]+):\/\//i.exec(String(uri || ""));
        return (scheme ? scheme[1].toLowerCase() : "http") + "_client";
    };

    /* THE CLICK SHOWS: a red glow around the endpoint's text for a moment — the user
       knows the click was taken, whether it dials or answers an existing peer. the glow
       is a CSS animation; the class comes off when it ends (and re-runs on a re-click). */
    function flashUri(el) {
        if (!el || !el.classList) return;
        el.classList.remove("clicked");
        void el.offsetWidth;
        el.classList.add("clicked");
        el.addEventListener("animationend", () => el.classList.remove("clicked"), {once: true});
    }

    /* A MACHINE'S REACH IS NESTED: a protocol (mtron, mcp), each reachable over
       transports (ws, http, https), each transport at one or more uris. render that
       nesting — protocol, transport, uri — instead of flattening it into one line:
       "mtron / ws => ws://host:8555/mtron, mcp => https://…, ws://…, http://…". */
    function endpointRows(value, options) {
        options = options || {};
        const table = node("div", "network-endpoints");
        const line = (protocol, transport, uri) => {
            const el = node("div", "network-endpoint");
            el.appendChild(node("span", "network-protocol", protocol || ""));
            el.appendChild(node("span", "network-transport", transport || ""));
            const shown = uri == null ? "" : String(uri);
            const uriEl = node("span", "network-uri", shown);
            uriEl.title = shown;
            if (options.door && /^[a-z]+:\/\//i.test(shown) && !/[#{}]/.test(shown)) {
                const client = clientTypeOf(transport, shown);
                uriEl.classList.add("door");
                uriEl.title = options.title != null ? String(options.title)
                    : "open " + client + " for this address";
                uriEl.addEventListener("click", async (ev) => {
                    ev.stopPropagation();
                    flashUri(uriEl);
                    if (options.onPick) await options.onPick(shown, transport, uriEl);
                });
            }
            el.appendChild(uriEl);
            table.appendChild(el);
        };
        const uris = (target) => (Array.isArray(target) ? target : [target]).filter((uri) => uri != null);
        const isRec = (v) => v != null && typeof v === "object" && !Array.isArray(v);
        if (value == null) {
            line("", "", "");
            return table;
        }
        if (typeof value === "string") {
            line("", "", value);
            return table;
        }
        if (isRec(value)) {
            const entries = Object.entries(value);
            const protocols = entries.filter(([, transports]) => isRec(transports));
            if (protocols.length) {
                /* the protocol is written ONCE, beside its first transport: every
                   further line of that protocol leaves the cell blank, so the group
                   reads as "mtron: ws at …, mcp at …, …, …" */
                protocols.forEach(([protocol, transports]) => {
                    let named = false;
                    Object.entries(transports).forEach(([transport, target]) => {
                        let carried = false;
                        uris(target).forEach((uri) => {
                            line(named ? "" : protocol, carried ? "" : transport, uri);
                            named = true;
                            carried = true;
                        });
                    });
                });
                return table;
            }
            entries.forEach(([transport, target]) => {
                uris(target).forEach((uri) => line("", transport, uri));
            });
            return table;
        }
        uris(value).forEach((uri) => line("", "", uri));
        return table;
    }

    function networkPanel(env, api) {
        const box = node("div", "mpanel network-panel");
        /* THE CONSOLE'S EVALUATOR IS THE BOUND SESSION: evaluateThen frames every expression
           at the console's machine (`move(<frame>)..`), so a `~::net` read follows the page
           and switches over with it. a reader socket stays at the root — reading through
           api.mtron is why the panel always showed ::net. api.mtron is the fallback for a
           panel mounted without a console. the answers are still machine data (never JSON):
           JSON drops tids and hands every nested rec back as one string, which is why a
           roster row read as a brace dump instead of the endpoints the machine carries. */
        const evalMtron = (api && typeof api.eval === "function" ? api.eval : null)
            || (api && api.mtron) || (() => Promise.resolve(""));
        const evalData = (api && typeof api.data === "function") ? (expr) => api.data(String(expr)) : null;
        const declared = String((env && env.vid) || "::net");
        const dynamic = declared.charAt(0) === "~";
        /* keep the ~ so the network's parental-prefix inheritance resolves against
           the frame: an absolute ::a::b::net reads only the child's own slot, but
           the roster and peers are shared, so they live at the parent */
        const base = declared.replace(/\/+$/, "") || "::net";
        /* THE PARSED ANSWER, not its plain projection: a value that carries a type (a
           listener's server, a roster discovery) needs its tid, and plain() hands back the
           entries alone. no write() here — rendering an obj can resolve an auto inst. */
        /* ONE TYPED ANSWER: the data session answers the lossless JSON (every _tid/_vid/_value
           kept), decoded by the JS serializer's fromJSON — never mtron text, so no codec's
           string quoting is in the way. a panel mounted without that session parses the text
           codec's answer (the x-mtron machine form). a failure names the address, never null. */
        const readValue = async (expr, label) => {
            const text = String((await (evalData ? evalData(expr) : evalMtron(expr))) || "").trim();
            if (!text || text === "noobj" || text === "null") return null;
            if (!evalData) return parse(text);
            try {
                const parsed = fromJSON(JSON.parse(text));
                return parsed;
            } catch (problem) {
                throw new Error("cannot read " + (label || expr) + ": " + (problem && problem.message ? problem.message : problem));
            }
        };
        const readTyped = (vid) => readValue(deref(vid), vid);
        const readFresh = async (vid) => {
            const value = await readTyped(vid);
            return value == null || (value.isNoObj && value.isNoObj()) ? null : plain(value);
        };
        /* ── a peer's prefix ─────────────────────────────────────────────────────
           THE PREFIX TABLE MAPS A PREFIX TO A URI (`[//0 => ws://…]`): clicking a peer
           searches the table's RANGE side for the peer's own uri. a hit is reported as
           the row it is — `//0 => ws://…` — in a message that dissolves; a miss asks for
           a prefix and writes it in with the console's own update. */
        /* the network panel's read/find/dial helpers, shared with the topology view: its reads
           use the console's data session and its writes the console's bound evaluator */
        async function prefixFor(uri) {
            return prefixAt(uri, () => readFresh(base + "/prefix"));
        }
        async function peerFor(uri) {
            return peerAt(uri, (key) => readFresh(base + "/peer/" + key + "/origin"));
        }
        async function addPrefix(prefix, uri) {
            const send = (api && typeof api.eval === "function") ? api.eval : evalMtron;
            return addPrefixAt(prefix, uri, send);
        }

        let token = 0;

        const head = node("div", "mpanel-head");
        head.appendChild(node("span", "mpanel-k", "network"));
        const pattern = node("span", "mpanel-pattern", base);
        head.appendChild(pattern);
        const summary = node("span", "network-summary", "");
        head.appendChild(summary);
        box.appendChild(head);

        /* THE PREFIX TABLE COMES FIRST: it is the frame's own address book — the
           `authority => endpoint` rows a uri is resolved through (the table the
           network's prefixes() door answers), so it explains every row below it */
        const prefixHead = node("div", "network-section");
        box.appendChild(prefixHead);
        const prefixRows = node("div", "network-rows");
        box.appendChild(prefixRows);

        /* LISTENERS COME BEFORE THE PEERS: a listener is what this machine ANSWERS ON — its
           own sockets — where a peer is what it DIALED and the roster is what it merely
           knows. the table is read at ~::net/listener, the branch the level's sockets sit
           at, so a socket a parent opened lists here too. */
        const listenerHead = node("div", "network-section");
        box.appendChild(listenerHead);
        const listenerRows = node("div", "network-listeners");
        box.appendChild(listenerRows);

        /* peers before the roster: what this machine is CONNECTED to is more immediate
           than what it merely knows, and the prefix table above both explains them */
        const peerHead = node("div", "network-section");
        box.appendChild(peerHead);
        const peerRows = node("div", "network-peers");
        box.appendChild(peerRows);

        const knownHead = node("div", "network-section");
        box.appendChild(knownHead);
        const knownRows = node("div", "network-rows");
        box.appendChild(knownRows);

        function sectionHead(el, title, sub, count) {
            el.textContent = "";
            el.appendChild(node("span", "network-title", title));
            el.appendChild(node("span", "network-sub", sub));
            if (count != null) el.appendChild(node("span", "network-count", String(count)));
        }

        /* A DISCOVERY SOURCE: the roster's `discover` stream holds the protocols that fill
           the machine table (mdns_discovery today) — one row each, its name from the type
           it is (a discovery::T refinement) and the LED its status() answers. */
        function discoverRow(name, status) {
            const el = node("div", "mpanel-row");
            el.appendChild(node("span", "mpanel-k", "discover"));
            const cell = node("span", "mpanel-v");
            if (typeof status === "boolean") cell.appendChild(statusLed(status, "discovery source"));
            cell.appendChild(document.createTextNode(name));
            el.appendChild(cell);
            return el;
        }

        /* the roster rows: the shared endpoint nesting, with the network panel's dial as the
           door's click (a peer that is already there is reported, not dialed again) */
        function endpointsOf(value) {
            return endpointRows(value, {
                door: !!(api && typeof api.open === "function"),
                onPick: dialEndpoint
            });
        }

        async function dialEndpoint(shown, transport, uriEl) {
            /* A PEER THAT IS ALREADY THERE IS ANSWERED, NOT DIALED AGAIN — the same
               dissolving message the peer→prefix answer uses, showing the relation it
               already is: the peer's key and its origin
                 ws/ginger/8555/mtron => ws://ginger:8555 */
            const existing = await peerFor(shown);
            if (existing) {
                toast(existing.key + " => " + existing.where);
                return;
            }
            /* THE CONSOLE'S OWN IDIOM, verbatim:
                 map([host=><ws://…>].as(ws_client::T))
               `map` APPLIES the construction — that is what dials and mints the peer at the
               session's machine (`~::net/peer`). the bare literal
               `ws_client::[host=><…>]` only annotates: it answered the same rec and
               registered nothing (the difference Marko pointed at). NO MOVE: the JS session
               is bound to the machine the console moved to. */
            const client = clientTypeOf(transport, shown);
            const expr = "map([host=><" + shown + ">].as(" + client + "::T))";
            /* A DOOR DIALS — it does not open a modal: the construction registers the peer,
               then the panel re-reads so the new member shows up under `peer` straight away. */
            uriEl.classList.add("busy");
            try {
                /* THE ANSWER IS READ: a fail the machine answers is reported as a toast
                   instead of vanishing (the old catch-ignored swallowed it) */
                const answer = String((await evalMtron(expr)) || "").trim();
                if (/^fail::/.test(answer)) toast("dial failed: " + answer);
            } catch (problem) {
                toast("dial failed: " + (problem && problem.message ? problem.message : problem));
            }
            uriEl.classList.remove("busy");
            await load();
            document.dispatchEvent(new CustomEvent("metatron:network-changed"));
        }

        /* a row whose value is the endpoint nesting, not a one-line summary */
        function valueRow(label, value) {
            const el = node("div", "mpanel-row");
            el.appendChild(node("span", "mpanel-k", label));
            const cell = node("span", "mpanel-v");
            cell.appendChild(endpointsOf(value));
            el.appendChild(cell);
            return el;
        }

        function schemeOf(key, origin) {
            const match = typeof origin === "string" ? origin.match(/^([a-z]+):\/\//) : null;
            if (match) return match[1];
            return String(key).split("/")[0] || "";
        }

        /* A SOCKET'S ROUTES: the listener's route table is flat, <path> => target, the union
           of every sharing machine's routes (the per-level tables live under `machine` when
           a reader needs attribution). a socket with no table yet serves nothing. */
        function routeCountOf(value) {
            const route = value && typeof value === "object" ? value.route : null;
            if (!route || typeof route !== "object" || Array.isArray(route)) return 0;
            return Object.keys(route).length;
        }

        /* THE CARD A SOCKET OPENS is the one its server type has: the protocol the key starts
           with names that type — https serves through an http_server, wss through a
           ws_server. a protocol with no server card here opens nothing. */
        const SERVER_TIDS = {
            http: "/m/web/http/http_server",
            https: "/m/web/http/http_server",
            ws: "/m/web/ws/ws_server",
            wss: "/m/web/ws/ws_server",
            mqtt: "/m/iot/mqtt/mqtt_server",
            mqtts: "/m/iot/mqtt/mqtt_server"
        };

        /* A STATUS LED beside a name: green while its status() answers true, red while it
           answers false, and nothing when the machine did not answer (never a guess). */
        function statusLed(status, what) {
            const led = node("span", "network-led " + (status ? "up" : "bad"));
            led.title = status
                ? "status() is true — the " + what + " is live"
                : "status() is false — the " + what + " is not running";
            led.setAttribute("aria-label", status ? "live" : "not running");
            return led;
        }

        /* THE ROSTER'S DISCOVERY SOURCES: a stream of `discovery::T` values (mdns_discovery
           today). Their status() is called in ONE read — the machine applies it to every
           member of the stream — and the answers pair back with the names by position. Each
           is its own utility, so the names come from the stream's tids, never from the field. */
        async function readDiscoveryStatuses() {
            if (!api) return null;
            const expr = deref(base + "/roster/discover") + ".status()";
            try {
                const value = await readValue(expr, "discover status");
                if (!value) return null;
                const states = [...value.stream()]
                    .map((member) => (member && member.isBool && member.isBool() ? member.js : null));
                return states.length && states.every((state) => typeof state === "boolean") ? states : null;
            } catch (ignored) {
                return null;
            }
        }

        /* A SOCKET'S STATE, ONE READ FOR THE WHOLE TABLE: every listener answers status()
           (true while its socket is live, false once it has been released), and the machine
           can map the table in one expression — `*<~::net/listener> >-.-<[dom()=>rng().status()].sum()`
           — so a panel with four sockets pays one read, not four. A status table that will
           not read leaves the LEDs off; it must never fail the panel. */
        async function readStatuses() {
            if (!api) return null;
            const expr = deref(base + "/listener") + " >-.-<[dom()=>rng().status()].sum()";
            try {
                const value = plain(await readValue(expr, "listener status"));
                return value && typeof value === "object" && !Array.isArray(value) ? value : null;
            } catch (ignored) {
                return null;
            }
        }

        /* A LISTENER ANSWERS `status()` WHILE ITS SOCKET IS LIVE: true is up, false is a
           socket that has been released. The LED sits beside the name, and a status the
           machine did not answer leaves the name bare rather than guessing. */
        function listenerRow(key, value, status) {
            const member = value && typeof value === "object" ? value : {};
            const rowEl = node("div", "network-listener");
            const keyEl = node("span", "network-key");
            keyEl.title = key;
            if (typeof status === "boolean") keyEl.appendChild(statusLed(status, "socket"));
            keyEl.appendChild(node("span", "network-name", key));
            rowEl.appendChild(keyEl);
            /* the ORIGIN is the socket's own address (a bind wildcard, as the listener
               declares it), so it is the row's target cell, never the key repeated */
            const origin = member.origin == null ? "—" : String(member.origin);
            const originEl = node("span", "network-target", origin);
            originEl.title = origin;
            /* THE ORIGIN IS THE DOOR: a click opens the server card the socket speaks
               through, whose rows are this listener's route table — the network card itself
               has no room for every route, so the details stay one click away. */
            const serverTid = SERVER_TIDS[String(key).split("/")[0].toLowerCase()];
            if (serverTid && api && typeof api.open === "function") {
                /* the path keeps the `~` (at my current machine), never an absolute frame */
                const path = base + "/listener/" + key;
                originEl.classList.add("door");
                originEl.title = "open this listener's routes";
                originEl.addEventListener("click", (ev) => {
                    ev.stopPropagation();
                    api.open({tid: serverTid, vid: path, raw: "", shortTid: serverTid.split("/").pop()});
                });
            }
            rowEl.appendChild(originEl);
            const routes = routeCountOf(member);
            const note = routes === 0 ? "no routes" : routes + (routes === 1 ? " route" : " routes");
            const noteEl = node("span", "network-note", note);
            noteEl.title = note;
            rowEl.appendChild(noteEl);
            return rowEl;
        }

        function peerRow(key, value) {
            const member = value && typeof value === "object" ? value : {};
            const client = member.client && typeof member.client === "object" ? member.client : {};
            const template = String(key).includes("#");
            const rowEl = node("div", "network-peer" + (template ? " template" : ""));
            const keyEl = node("span", "network-key", key);
            keyEl.title = key;
            rowEl.appendChild(keyEl);
            /* the tag has a TRACK of its own, between key and target, so every row's tag
               starts at the same x instead of trailing the key's varying width */
            if (template) {
                rowEl.appendChild(node("span", "network-tag", "template"));
            } else {
                /* WHICH SIDE DIALED: Network.Helper.mintPeer records `host` only when the
                   call site HAS a dialable address, and leaves it null on the inbound side
                   (an ephemeral client port is not a place to dial back to). host present
                   = outgoing (we dialed), host absent = incoming (it dialed us). */
                const outbound = member.host != null;
                /* the class carries the panel's prefix: a bare `out`/`in` would collide
                   with the console's log-line tones (.out is a padded block) */
                const dir = node("span", "network-tag network-dir network-dir-" + (outbound ? "out" : "in"),
                    outbound ? "out" : "in");
                dir.title = outbound
                    ? "outgoing: this machine dialed the peer"
                    : "incoming: the peer dialed this machine (no dialable host)";
                rowEl.appendChild(dir);
            }
            const origin = member.origin || member.host || "—";
            const targetEl = node("span", "network-target", String(origin));
            targetEl.title = String(origin);
            rowEl.appendChild(targetEl);
            const tools = client.tool && typeof client.tool === "object" ? Object.keys(client.tool).length : 0;
            const noteEl = node("span", "network-note");
            const part = (el) => {
                if (noteEl.childNodes.length) noteEl.appendChild(document.createTextNode(" · "));
                noteEl.appendChild(el);
            };
            part(document.createTextNode(schemeOf(key, member.origin)));
            /* the tool count is COUNT + icon, not the words "6 tools": the note is a row of
               signs, and a wrench says it in less width than a word */
            if (tools) {
                const toolTag = node("span", "network-tools");
                toolTag.title = tools + (tools === 1 ? " tool" : " tools");
                toolTag.appendChild(node("span", "network-tools-count", String(tools)));
                const glyph = node("span", "network-tools-icon", "");
                glyph.innerHTML = ICONS.tools.mark;
                toolTag.appendChild(glyph);
                part(toolTag);
            }
            const host = client.host || member.host;
            if (!template && host && String(host) !== String(origin))
                part(document.createTextNode(String(host).replace(/^[a-z]+:\/\/[^/]+/, "")));
            rowEl.appendChild(noteEl);
            /* A PEER CAN BE HUNG UP: writing noobj at its key retracts the member (the
               socket closes, the supervisor stops redialing it) — the panel refreshes so
               the row goes away at once. the KEY is the row's own name. */
            /* a template (`http/#`) is a SURFACE, not a connection: retracting it would
               take the route template away, so it gets no hang-up */
            if (!template) {
                const close = node("button", "network-close", "×");
                close.type = "button";
                close.title = "close this connection";
                close.addEventListener("click", async (ev) => {
                    ev.stopPropagation();
                    close.disabled = true;
                    /* THE CLOSING RECIPE (Marko, fully tested):
                         move(<::a::>)..<::a::net/peer/<key>>.-<[_ * client.@_.>>=noobj,_.@_.>>=noobj]
                       (respelled for :: locations, slice (a2): a frame is ::a::, its network ::a::net)
                       `.-<[…]` applies the two writes to the member: its client first, then
                       the member itself. the spaces around `*` matter (multiply, not deref),
                       and the machine rides in the move so the write lands at that level.
                       At the root there is nothing to move: the absolute path is enough. */
                    const peerPath = base + "/peer/" + key;
                    const recipe = "<" + peerPath + ">.-<[_ * client.@_.>>=noobj,_.@_.>>=noobj]";
                    /* NO MOVE: the session stands at the machine; the `~` in the path says so */
                    const expr = recipe;
                    try {
                        await evalMtron(expr);
                    } catch (ignored) {
                    }
                    await load();
                    document.dispatchEvent(new CustomEvent("metatron:network-changed"));
                });
                rowEl.appendChild(close);
            }
            /* THE PEER'S ANALYSIS: the socket standing at its origin answers ?analq — a
               read, never a dial — and the modal wears it with the analysis panel */
            const chart = node("button", "network-chart", "📊");
            chart.type = "button";
            chart.title = "open this peer's analysis";
            chart.setAttribute("aria-label", "open this peer's analysis");
            chart.addEventListener("click", async (ev) => {
                ev.stopPropagation();
                /* THE SOCKET STANDING AT THE PEER'S ORIGIN answers ?analq (a read, never
                   a dial). If nothing answers there — a peer whose socket is not a local
                   server — the machine's own analysis is the honest fallback and the
                   modal says which one it is showing. */
                const origin = member.origin || member.host;
                const own = "~::net/analyzer/analysis";
                const read = async (expr) => {
                    try {
                        const text = String((await evalMtron(expr)) || "").trim();
                        return text && text !== "noobj" && !/^fail::/.test(text) ? text : "";
                    } catch (ignored) {
                        return "";
                    }
                };
                let address = origin ? String(origin).replace(/\/+$/, "") + "/#?analq" : own;
                let raw = origin ? await read(deref(address)) : "";
                if (!raw) {
                    address = own;
                    raw = await read(deref(own));
                }
                if (api && api.open)
                    api.open({tid: "/m/isa/mach/analysis", vid: address, raw, shortTid: "analysis"});
            });
            /* the note column is the INTERACTIONS column: what this peer offers (its tools)
               and what the page can ask of it (its analysis) live together */
            noteEl.appendChild(chart);
            /* THE PEER'S URI: the dialable endpoint (host), else the origin — an inbound
               peer has no dialable host, so its origin is the only uri it carries. the
               prefix table's RANGE side is searched for this uri when the row is clicked.
               the WHOLE row (the origin cell included) answers the prefix question — no
               part of the peer is a different door any more. */
            const uri = template ? null : String(client.host || member.host || member.origin || "");
            if (uri) {
                rowEl.classList.add("peer-prefix");
                rowEl.title = "find the // prefix for " + uri;
                rowEl.addEventListener("click", async (ev) => {
                    ev.stopPropagation();
                    try {
                        const prefix = await prefixFor(uri);
                        if (prefix) {
                            toast(prefix + " => " + uri);
                            return;
                        }
                        const entered = await askPrefix(uri);
                        if (!entered) return;
                        await addPrefix(entered, uri);
                        toast(entered + " => " + uri);
                        await load();
                        document.dispatchEvent(new CustomEvent("metatron:network-changed"));
                    } catch (problem) {
                        toast("prefix failed: " + (problem && problem.message ? problem.message : problem));
                    }
                });
            }
            return rowEl;
        }

        async function load() {
            const my = ++token;
            try {
                const network = await readFresh(declared);
                if (my !== token) return;
                if (network && typeof network === "object" && network.pattern) pattern.textContent = String(network.pattern);
                const prefixes = await readFresh(base + "/prefix");
                if (my !== token) return;
                const prefixRowsOf = prefixes && typeof prefixes === "object" ? Object.entries(prefixes) : [];
                sectionHead(prefixHead, "prefix", "resolved", prefixRowsOf.length);
                prefixRows.textContent = "";
                prefixRowsOf
                    .sort(([a], [b]) => String(a).localeCompare(String(b)))
                    .forEach(([key, value]) => prefixRows.appendChild(valueRow(String(key), value)));
                if (!prefixRowsOf.length) prefixRows.appendChild(node("div", "mpanel-empty", "no prefixes"));
                const listeners = await readFresh(base + "/listener");
                if (my !== token) return;
                const sockets = listeners && typeof listeners === "object" && !Array.isArray(listeners)
                    ? Object.entries(listeners) : [];
                const statuses = sockets.length ? await readStatuses() : null;
                if (my !== token) return;
                sectionHead(listenerHead, "listener", "bound", sockets.length);
                listenerRows.textContent = "";
                sockets
                    .sort(([a], [b]) => String(a).localeCompare(String(b)))
                    .forEach(([key, value]) => listenerRows.appendChild(listenerRow(String(key), value,
                        statuses && typeof statuses[String(key)] === "boolean" ? statuses[String(key)] : null)));
                if (!sockets.length) listenerRows.appendChild(node("div", "mpanel-empty", "no listeners"));
                /* THE ROSTER IS READ PARSED, NOT PLAIN: its `discover` field is a stream of
                   typed discovery values whose names live in their tids, and the machine
                   table is the one plain projection this panel needs. rendering the discover
                   values would resolve them; their status is ASKED for, one read for all. */
                const roster = await readTyped(base + "/roster");
                if (my !== token) return;
                const rec = roster && roster.isRec && roster.isRec() ? roster : null;
                const machineRec = rec ? rec.at("machine") : null;
                const machines = machineRec && machineRec.isRec && machineRec.isRec() ? plain(machineRec) : {};
                const discoverField = rec ? rec.at("discover") : null;
                /* one stream, one code path: a singleton arrives as its member, many as a
                   stream of members — either way each member is one discovery::T value */
                const discoveries = discoverField
                    ? [...discoverField.stream()]
                        .filter((obj) => obj && obj.isRec && obj.isRec())
                        .map((obj) => (obj.tid && obj.tid.name ? obj.tid.name() : "discovery"))
                    : [];
                const discoverStatuses = discoveries.length ? await readDiscoveryStatuses() : null;
                if (my !== token) return;
                /* the answers pair with the names by position; a mismatch is no basis for a LED */
                const states = discoverStatuses && discoverStatuses.length === discoveries.length
                    ? discoverStatuses : null;
                const authorities = Object.keys(machines).sort();
                knownRows.textContent = "";
                authorities.forEach((authority) => knownRows.appendChild(valueRow(authority, machines[authority])));
                /* discover is how the names got here, so it closes the section it explains */
                discoveries.forEach((name, index) =>
                    knownRows.appendChild(discoverRow(name, states ? states[index] : null)));
                if (!discoveries.length && !authorities.length) knownRows.appendChild(node("div", "mpanel-empty", "no roster"));
                sectionHead(knownHead, "roster", "known", authorities.length);

                const peers = await readFresh(base + "/peer");
                if (my !== token) return;
                const members = peers && typeof peers === "object" ? Object.entries(peers) : [];
                const connected = members.filter(([key]) => !String(key).includes("#"));
                const templates = members.filter(([key]) => String(key).includes("#"));
                /* the summary follows the section order below it: what is connected, then
                   what is known — each number stays with its own word. the listeners' count
                   rides on their own section head, so the narrow head keeps its room. */
                summary.textContent = connected.length + " connected · " + authorities.length + " known";
                sectionHead(peerHead, "peer", "connected", connected.length);
                peerRows.textContent = "";
                connected.forEach(([key, value]) => peerRows.appendChild(peerRow(key, value)));
                templates.forEach(([key, value]) => peerRows.appendChild(peerRow(key, value)));
                if (!members.length) peerRows.appendChild(node("div", "mpanel-empty", "no peers"));
            } catch (problem) {
                if (my !== token) return;
                summary.textContent = "—";
                listenerRows.textContent = "";
                knownRows.textContent = "";
                knownRows.appendChild(node("div", "mpanel-empty", "cannot read the network: " + (problem && problem.message ? problem.message : problem)));
                peerRows.textContent = "";
            }
        }

        sectionHead(prefixHead, "prefix", "resolved", null);
        sectionHead(listenerHead, "listener", "bound", null);
        sectionHead(knownHead, "roster", "known", null);
        sectionHead(peerHead, "peer", "connected", null);
        if (dynamic) {
            document.addEventListener("metatron:frame", (ev) => {
                if (!box.isConnected) return;
                load();
            }, {signal: api.signal});
        }
        load();
        /* the roster and the peers move; the api.read cache would pin them, so the
           poll takes the uncached socket read — one at a time, backing off when the
           machine is slow */
        /* a panel read is a COMPILE on the machine (0.3-0.6 s on a dev box, more when it is
           busy), so the tick is slow on purpose: the network's membership rarely changes,
           and one page polling it every 5 s is what kept a loaded machine behind */
        /* ONE MACHINE, SEVERAL MOUNTS: the card and the obj modal are two panels reading
           the same network, so a change seen by one is announced to all — otherwise a
           door dialed in the modal refreshes the modal but leaves the card's list stale
           (and vice versa). */
        document.addEventListener("metatron:network-changed", () => {
            if (box.isConnected) load();
        }, {signal: api.signal});
        pollPanel(box, () => load(), 12000, api.signal);
        return box;
    }

    /* A PANEL'S POLL MUST NEVER STACK: one read in flight, and when the machine is slow
       the next tick is pushed back (5 s → 10 s → 20 s → 40 s → 60 s) instead of queueing
       another read behind the one that is still running. a labouring machine otherwise
       drowns in its own polls — which is what "the page hangs" looks like. */
    function pollPanel(box, task, fast, signal) {
        const pace = fast || 5000;
        let delay = pace;
        let timer = null;
        let busy = false;
        const schedule = (wait) => {
            clearTimeout(timer);
            if (!(signal && signal.aborted)) timer = setTimeout(tick, wait);
        };
        const tick = async () => {
            /* A PANEL OFF SCREEN KEEPS ITS PLACE: its machine's tab is in the back, its card
               shows another view, or the page is hidden. it reads nothing until it is back,
               and only its signal (the card is gone) ends it. */
            if (busy || document.hidden || !box.isConnected) {
                schedule(delay);
                return;
            }
            busy = true;
            const began = Date.now();
            try {
                await task();
            } catch (ignored) {
                /* a panel read that fails is the machine's news to tell, not a crash */
            } finally {
                busy = false;
            }
            const spent = Date.now() - began;
            delay = spent > pace * 0.6 ? Math.min(delay * 2, 60000) : pace;
            schedule(delay);
        };
        if (signal) signal.addEventListener("abort", () => clearTimeout(timer), {once: true});
        /* a STAGGERED first tick: several panels mounting together would otherwise fire
           their first read in the same frame — the one burst a slowly-booting page pays
           for on every load */
        schedule(delay * (0.5 + Math.random()));
    }

    register("/m/mach/component/network", networkPanel, "network");

    /* THE NETWORK'S [topology] VIEW: who holds a live connection to whom, as the network's own
       door answers it (~::net/topology is [source => {peers}] in prefix names), drawn as a flow
       chart (net-topology.js). It reads where the console stands, as the panel does. The same
       answer draws the same picture, so a poll that brings it again changes nothing on screen,
       and a read that fails keeps the last picture and says so. A new picture also reads the
       network's prefix table, whose endpoints color the arrows and resolve another machine's names. */
    function networkTopologyPanel(env, api) {
        const box = node("div", "mpanel ntopo-panel");
        const network = f(String((env && env.vid) || "~::net"));
        const address = network.extend("topology");
        /* a network read from here (~::net) is read where the console stands */
        const here = network.machine()[0] === "~";
        const head = node("div", "mpanel-head");
        head.appendChild(node("span", "mpanel-k", "topology"));
        head.appendChild(node("span", "mpanel-pattern", address.toString()));
        const summary = node("span", "network-summary", "");
        head.appendChild(summary);
        box.appendChild(head);
        const stage = node("div", "ntopo-stage");
        box.appendChild(stage);
        /* THE ROSTER BELOW THE DRAWING: the machines this network knows, as compact pills.
           clicking one slides an endpoint picker up over the drawing; clicking an endpoint
           dials it and then asks for the // prefix that names it in the table — the network
           panel's two behaviors in one place, easier to reach while wiring machines together. */
        const rosterBox = node("div", "ntopo-roster");
        const rosterPills = node("div", "ntopo-roster-pills");
        rosterPills.setAttribute("role", "group");
        rosterPills.setAttribute("aria-label", "roster machines");
        const endpointSheet = node("div", "ntopo-endpoint-sheet");
        endpointSheet.hidden = true;
        endpointSheet.setAttribute("aria-hidden", "true");
        rosterBox.appendChild(rosterPills);
        rosterBox.appendChild(endpointSheet);
        rosterBox.hidden = true;
        box.appendChild(rosterBox);
        /* the table the drawing on screen was read with: the names it shows are its names */
        let prefixes = null;
        /* A CLICK OPENS THE MACHINE'S NETWORK on its own [topology] view, at its location's net part
           (//32 is //32::net, ::a::b:: is ::a::b::net). A NAME IS ITS ANSWERER'S: another machine's
           network (//0::net) names its peers in its own prefix table, so there a name opens by the
           endpoint that table gives it (ws://localhost:8555::net); an origin names itself anywhere. A
           name the table does not hold opens nothing, never a machine this one happens to call by it. */
        const networkVidOf = (name) => {
            let at = f(name);
            if (network.host()) {
                const endpoint = endpointOf(name, prefixes);
                if (!endpoint) return null;
                at = f(endpoint).origin();
            }
            return at.mult(f("::net")).toString();
        };
        const open = (api && typeof api.open === "function") ? (name) => {
            const vid = networkVidOf(name);
            if (!vid) return;
            api.open({tid: "/m/mach/component/network", vid, raw: "", shortTid: "network", view: "topology"});
        } : null;
        /* A DASHED (heard-only) NODE IS CHECKED BEFORE ITS CARD OPENS: the panel reads its
           network's topology first, as the card would. a read failure (or a network with no
           topology) becomes the page's temporary message instead of an erroring empty card; a
           network that actually reads still opens its topology view. */
        async function explainHeard(name) {
            const vid = networkVidOf(name);
            if (!vid) {
                toast("no endpoint names " + name);
                return;
            }
            const target = f(vid);
            const frame = (api && api.currentFrame) ? api.currentFrame() : null;
            const hereTarget = target.machine()[0] === "~";
            const at = target.extend("topology");
            try {
                const value = await (hereTarget && frame ? move_(f(frame)).from_(at) : from_(at)).apply(api);
                if (value && value.isFail && value.isFail()) {
                    toast(write(value));
                    return;
                }
                const targetGraph = topologyGraph(value);
                if (targetGraph && targetGraph.nodes.length) {
                    if (open) open(name);
                    else toast("no topology at " + at);
                    return;
                }
                toast("no topology at " + at);
            } catch (problem) {
                toast(String(problem && problem.message ? problem.message : problem));
            }
        }
        /* a read where the console stands: from here, it moves to the console's frame, as the panel's reads do */
        const read = (at) => {
            const frame = (api && api.currentFrame) ? api.currentFrame() : null;
            return (here && frame ? move_(f(frame)).from_(at) : from_(at)).apply(api);
        };
        /* dialing and prefix writes go through the console's session when it is bound, as the
           network panel's do; the reader socket's mtron is the fallback */
        const evalMtron = (api && typeof api.eval === "function" ? api.eval : null)
            || (api && api.mtron) || (() => Promise.resolve(""));
        const readFresh = async (at) => {
            const value = await read(at);
            return value == null || (value.isNoObj && value.isNoObj()) ? null : plain(value);
        };
        const peerFor = (uri) => peerAt(uri, (key) => readFresh(
            f(network.toString() + "/peer/" + key + "/origin")));
        const prefixFor = (uri) => prefixAt(uri, () => readFresh(network.extend("prefix")));
        const addPrefix = (prefix, uri) => addPrefixAt(prefix, uri, evalMtron);
        let drawn = null;
        let token = 0;
        let rosterTable = null;
        let rosterSignature = null;
        let selectedMachine = null;

        /* AN ENDPOINT PICK: make it a peer (dial it if it is not already there), then find or
           ask for the // prefix that names it in the prefix table. canceling the prefix prompt
           leaves the connection made. */
        async function pickEndpoint(uri, transport, uriEl) {
            try {
                const existing = await peerFor(uri);
                if (!existing) {
                    const client = clientTypeOf(transport, uri);
                    const expr = "map([host=><" + uri + ">].as(" + client + "::T))";
                    uriEl.classList.add("busy");
                    let refused = false;
                    try {
                        const answer = String((await evalMtron(expr)) || "").trim();
                        if (/^fail::/.test(answer)) {
                            toast("dial failed: " + answer);
                            refused = true;
                        }
                    } catch (problem) {
                        toast("dial failed: " + (problem && problem.message ? problem.message : problem));
                        refused = true;
                    } finally {
                        uriEl.classList.remove("busy");
                    }
                    if (refused) return;
                    await load();
                    document.dispatchEvent(new CustomEvent("metatron:network-changed"));
                }
                const prefix = await prefixFor(uri);
                if (prefix) {
                    toast(prefix + " => " + uri);
                    return;
                }
                const entered = await askPrefix(uri);
                if (!entered) return;
                await addPrefix(entered, uri);
                toast(entered + " => " + uri);
                /* a prefix colors an arrow and names a node even when the graph itself did not
                   change, so the drawing is read again from the new table */
                drawn = null;
                await load();
                document.dispatchEvent(new CustomEvent("metatron:network-changed"));
            } catch (problem) {
                toast("prefix failed: " + (problem && problem.message ? problem.message : problem));
            }
        }

        /* THE ROSTER: keys only, as pills; the selected pill slides up the endpoint picker.
           the selected machine and the sheet survive a poll; a machine that left the roster
           closes the picker. */
        function renderRoster(table) {
            rosterTable = table || {};
            const keys = Object.keys(rosterTable).sort();
            if (selectedMachine && !Object.prototype.hasOwnProperty.call(rosterTable, selectedMachine)) {
                selectedMachine = null;
            }
            const signature = JSON.stringify({keys, selected: selectedMachine, table: rosterTable});
            if (signature === rosterSignature) return;
            rosterSignature = signature;
            rosterBox.hidden = keys.length === 0;
            rosterPills.textContent = "";
            if (!keys.length) {
                endpointSheet.hidden = true;
                endpointSheet.classList.remove("open");
                endpointSheet.setAttribute("aria-hidden", "true");
                return;
            }
            keys.forEach((key) => {
                const open = selectedMachine === key;
                const pill = node("button", "ntopo-roster-pill" + (open ? " on" : ""), key);
                pill.type = "button";
                pill.title = key;
                pill.setAttribute("aria-expanded", String(open));
                pill.addEventListener("click", () => {
                    selectedMachine = selectedMachine === key ? null : key;
                    renderRoster(rosterTable);
                });
                rosterPills.appendChild(pill);
            });
            if (selectedMachine) {
                endpointSheet.textContent = "";
                const head = node("div", "ntopo-endpoint-head");
                head.appendChild(node("span", "ntopo-endpoint-title", "endpoints · " + selectedMachine));
                const close = node("button", "ntopo-endpoint-close", "×");
                close.type = "button";
                close.title = "close endpoints";
                close.setAttribute("aria-label", "close endpoints");
                close.addEventListener("click", () => {
                    selectedMachine = null;
                    renderRoster(rosterTable);
                });
                head.appendChild(close);
                endpointSheet.appendChild(head);
                endpointSheet.appendChild(node("div", "ntopo-endpoint-hint",
                    "pick an endpoint: it dials the peer and asks for its // prefix"));
                const value = rosterTable[selectedMachine];
                const noEndpoints = value == null
                    || (typeof value === "object" && !Array.isArray(value) && Object.keys(value).length === 0);
                if (noEndpoints) {
                    endpointSheet.appendChild(node("div", "mpanel-empty", "no endpoints"));
                } else {
                    const endpoints = endpointRows(value, {
                        door: !!api,
                        title: "connect to this endpoint and set its // prefix",
                        onPick: pickEndpoint
                    });
                    endpoints.classList.add("ntopo-endpoint-rows");
                    endpointSheet.appendChild(endpoints);
                }
                endpointSheet.hidden = false;
                endpointSheet.classList.add("open");
                endpointSheet.setAttribute("aria-hidden", "false");
            } else {
                endpointSheet.hidden = true;
                endpointSheet.classList.remove("open");
                endpointSheet.setAttribute("aria-hidden", "true");
            }
        }

        async function load() {
            const my = ++token;
            let value = null;
            let topologyProblem = null;
            try {
                value = await read(address);
            } catch (problem) {
                topologyProblem = problem;
            }
            if (my !== token) return;
            /* the roster is read for the picker whether the topology has machines or not: an
               empty drawing still lets a known endpoint be dialed and named. a failed roster
               read keeps the list already on screen. */
            try {
                const roster = await read(network.extend("roster"));
                if (my !== token) return;
                const rec = roster && roster.isRec && roster.isRec() ? roster : null;
                const machineRec = rec ? rec.at("machine") : null;
                const table = machineRec && machineRec.isRec && machineRec.isRec() ? plain(machineRec) : {};
                renderRoster(table);
            } catch (ignored) {
                if (my !== token) return;
            }
            if (topologyProblem) {
                summary.textContent = "not read: " + (topologyProblem && topologyProblem.message ? topologyProblem.message : topologyProblem);
                return;
            }
            const graph = topologyGraph(value);
            const machines = graph ? graph.nodes.length : 0;
            const dials = graph ? graph.links.reduce((sum, link) => sum + link.ab + link.ba, 0) : 0;
            summary.textContent = machines ? machines + (machines === 1 ? " machine · " : " machines · ")
                + dials + (dials === 1 ? " connection" : " connections") : "—";
            /* THE HOME NODE WEARS THE MACHINE'S HOST NAME: the answer names the frame's own
               machine by its address (::); the label the reader wants is what the network
               answers at ::net/host. an unread host leaves the name the answer gave it. */
            let host = null;
            if (machines) {
                try {
                    const name = await read(network.extend("host"));
                    if (name && !(name.isNoObj && name.isNoObj())) {
                        const text = String(write(name)).trim();
                        if (text && text !== "noobj") host = text;
                    }
                } catch (ignored) { /* keep the name the answer gave it */ }
                if (my !== token) return;
            }
            const signature = machines ? JSON.stringify({graph, host}) : write(value);
            if (signature === drawn) return;
            if (!machines) {
                drawn = signature;
                stage.textContent = "";
                /* a failure says what failed; anything else that is no topology says where it was asked */
                stage.appendChild(node("div", "mpanel-empty", value.isFail() ? write(value) : "no topology at " + address));
                return;
            }
            let table = null;
            try {
                table = await read(network.extend("prefix"));
            } catch (ignored) { /* no table: the arrows keep the plain color, another machine's names open nothing */ }
            if (my !== token) return;
            prefixes = table;
            drawn = signature;
            stage.textContent = "";
            const labels = host && graph.root != null ? {[graph.root]: host} : null;
            /* THE OTHER NODES NAME THEIR MACHINE TOO: under the prefix the small line is the
               hostname:port the prefix table gives that machine (//0 => ws://localhost:1111/mtron
               → localhost:1111); a machine with no endpoint has no such line. */
            const notes = {};
            graph.nodes.forEach((n) => {
                if (n.name === graph.root) return;
                const note = hostPortOf(endpointOf(n.name, table));
                if (note) notes[n.name] = note;
            });
            stage.appendChild(topologyElement(topologyLayout(graph, labels, notes), open, prefixes, explainHeard));
        }

        if (here) {
            document.addEventListener("metatron:frame", () => {
                if (box.isConnected) load();
            }, {signal: api.signal});
        }
        document.addEventListener("metatron:network-changed", () => {
            if (box.isConnected) {
                /* a prefix table or peer change redraws even when the topology answer itself
                   is the same (the arrow's transport and a node's note come from the table) */
                drawn = null;
                load();
            }
        }, {signal: api.signal});
        load();
        pollPanel(box, () => load(), 12000, api.signal);
        return box;
    }

    /* the network card's [topology] tab: the portal mounts it on first click, with the panel's api */
    networkPanel.views = {topology: networkTopologyPanel};

    /* wire — THE MESSAGES THEMSELVES. The network's meters answer "how much"
       (~::net/analyzer/analysis/wire); this answers "what": every round trip and every
       unsolicited frame the VM's sockets saw, one lane per peer. The door computes it from
       the wire's ring (Java-side, bounded), so the page reads a snapshot and never a store. */
    function wirePanel(env, api) {
        const box = node("div", "mpanel wire-panel");
        const evalJson = (api && api.evalJson) || (() => Promise.resolve(null));
        let painted = "";
        /* the card's folds survive a repaint, exactly as the analysis panel's do */
        const openState = new Map();
        const remember = (details, key) =>
            details.addEventListener("toggle", () => openState.set(key, details.open));

        const brief = (text, limit) => {
            const full = String(text == null ? "" : text).replace(/\s+/g, " ").trim();
            return full.length > limit ? full.slice(0, limit - 1) + "…" : full;
        };
        const lane = (peer, data) => {
            const details = document.createElement("details");
            details.className = "wire-lane";
            const laneKey = "lane:" + String(peer);
            details.open = openState.has(laneKey) ? openState.get(laneKey) : true;
            remember(details, laneKey);
            const rows = Array.isArray(data && data.row) ? data.row : (data && data.row ? [data.row] : []);
            const summary = document.createElement("summary");
            summary.className = "wire-lane-head";
            summary.appendChild(node("span", "wire-peer", peer));
            summary.appendChild(node("span", "wire-counts",
                (data && data.exchanges != null ? data.exchanges : rows.length) + " exchanges"));
            if (data && data.timeouts)
                summary.appendChild(node("span", "wire-timeouts", data.timeouts + " timeouts"));
            details.appendChild(summary);

            const body = node("div", "wire-lane-body");
            rows.forEach((entry) => {
                const outcome = String(entry.outcome || "");
                /* a received frame: this build spells its kind "recv", an older machine "push" */
                const received = outcome === "recv" || outcome === "push";
                const row = node("div", "wire-row");
                row.appendChild(node("span", "wire-outcome " + outcome, outcome));
                /* the elapsed is a time::T (`millis::3.0`), not a bare number; a frame that
                   ARRIVED was not timed here — the round trip it belongs to is the far side's */
                const elapsed = entry.elapsed;
                const unit = elapsed && typeof elapsed === "object"
                    ? String(elapsed.vid || elapsed.tid || "").split("/").pop() || "millis"
                    : "ms";
                const amount = elapsed && typeof elapsed === "object" ? elapsed.value : elapsed;
                row.appendChild(node("span", "wire-ms",
                    received ? "" : (amount != null ? amount : 0) + " " + unit));
                if (entry.tag) row.appendChild(node("span", "wire-tag", brief(entry.tag, 30)));
                /* DIRECTION, marked per cell as the analysis panel does: ↑ what this machine
                   SENT (a round trip's request), ↓ what it RECEIVED (the reply, or the frame
                   an inbound session was handed — a push carries its text in `reply`) */
                const request = node("span", "wire-req");
                if (entry.request) request.appendChild(node("span", "wire-arrow wire-sent", "\u2191"));
                request.appendChild(document.createTextNode(brief(entry.request, 70)));
                request.title = String(entry.request || "");
                row.appendChild(request);
                const reply = node("span", "wire-reply");
                if (entry.reply) reply.appendChild(node("span", "wire-arrow wire-recv", "\u2193"));
                reply.appendChild(document.createTextNode(brief(entry.reply, 70)));
                reply.title = String(entry.reply || "");
                row.appendChild(reply);
                body.appendChild(row);
            });
            details.appendChild(body);
            return details;
        };

        const load = async () => {
            try {
                const value = env && env.vid ? await evalJson(deref(env.vid)) : null;
                const text = JSON.stringify(value || {});
                if (text === painted) return;
                painted = text;
                const lanes = (value && value.peer) || {};
                const peers = Object.keys(lanes).sort();
                box.textContent = "";
                const head = node("div", "mpanel-head wire-head");
                head.appendChild(node("span", "mpanel-k", "wire"));
                head.appendChild(node("span", "wire-head-note",
                    peers.length + (peers.length === 1 ? " peer" : " peers")));
                if (value && value.paused) head.appendChild(node("span", "wire-paused", "paused"));
                if (value && value.dropped)
                    head.appendChild(node("span", "wire-dropped", value.dropped + " dropped"));
                head.appendChild(node("span", "wire-legend", "\u2191 sent \u00b7 \u2193 recv"));
                box.appendChild(head);
                if (!peers.length) {
                    box.appendChild(node("div", "mpanel-empty", "no exchanges seen"));
                    return;
                }
                peers.forEach((peer) => box.appendChild(lane(peer, lanes[peer])));
            } catch (problem) {
                box.textContent = "";
                box.appendChild(node("div", "mpanel-empty",
                    "cannot read the wire: " + (problem && problem.message ? problem.message : problem)));
            }
        };

        pollPanel(box, () => load(), 4000, api.signal);
        load();
        return box;
    }

    register("/m/mach/component/network/trace", wirePanel);

    /* agent — a name, a description, and the FEATURES attached to it. a feature is a
       TYPED REC in the agent's `feature` lst: its tid names the feature
       (`chat_feature::[model=>…,response=>…]`) and its fields are the hooks the machine
       calls (`on_before_chat`, `to`, `root`, …). the panel reads the WHOLE agent, one
       read per paint, over `api.mtron` — `api.pretty()` is the clipped ui form AND its
       reader caches per vid forever, so the reload after a write would paint the
       pre-write text.
       writes go through the address the card was opened on. the live agent's address is
       the RELATIVE name `dr` (drstynx.boot.mtron writes `agent::[…]@<dr>`), a copy is
       whatever address holds one; both spell the same inside `<…>`.
       ADD appends to the lst (the product concatenates: `lst * [x]`) and REMOVE retracts
       the member BY SLOT (`<vid>/feature/<i> -> noobj`). both re-read first, so the write
       is computed from the machine's current list, not from a stale paint. NEITHER writes
       the other members back: a read's text is not source — code comes back as
       `/m/inst(…)`/`λ` — so only the NEW text (typed by the human) or a slot address ever
       crosses back to the machine. */
    function agentPanel(env, api) {
        const box = node("div", "mpanel agent-panel");
        /* the card names the address; `<dr>` and `dr` are the same address, and the
           panel supplies the brackets around it */
        const vid = String((env && env.vid) || "").trim().replace(/^</, "").replace(/>$/, "");
        const transcript = node("div", "agent-transcript");
        let armed = null;

        const brief = (text, limit) => {
            const full = String(text == null ? "" : text).replace(/\s+/g, " ").trim();
            return full.length > limit ? full.slice(0, limit - 1) + "…" : full;
        };
        /* a rec field by name — the keys are fURIs, so match the bare name too */
        const fieldOf = (rec, name) => {
            let found = null;
            if (rec && rec.isRec && rec.isRec())
                rec.js.forEach((value, key) => {
                    if (String(key) === name || String(key).split("/").pop() === name) found = value;
                });
            return found;
        };
        /* a feature rec's name is its tid (`chat_feature::[…]`) */
        const memberName = (value) => (value && value.tid && value.tid.name() ? value.tid.name() : "feature");
        /* `feature` is a lst of typed recs — the tid names the feature, the rec's fields
           are its hooks. an empty feature is `[=>]`, so a feature may carry no hook. */
        const featuresOf = (rec) => {
            const list = fieldOf(rec, "feature");
            const members = list && Array.isArray(list.js) ? list.js
                : (list && list.isRec && list.isRec() ? [...list.js.values()] : []);
            return members.map((value) => ({
                name: memberName(value),
                hooks: value && value.isRec && value.isRec()
                    ? [...value.js.entries()].map(([key, hook]) => ({name: String(key), value: hook}))
                    : [],
                value: value
            }));
        };
        const readAgent = async () => {
            const text = String(vid ? await api.mtron(deref(vid)) : await api.pretty()).trim();
            if (!text || text === "noobj") throw new Error(vid ? "nothing at " + vid : "no address");
            if (/^fail::/.test(text)) throw new Error(text);
            return parse(text);
        };

        /* a write answers its value, or `fail::[…]` when the machine refused it — a
           refusal is painted, never swallowed: the reload would otherwise look like the
           edit simply did not take */
        let refusal = "";
        let attached = [];
        const run = async (write) => {
            const answer = String((await write) || "").trim();
            refusal = /^fail::/.test(answer) ? answer : "";
            return answer;
        };
        const writeField = (name, text) => api.mtron("@" + vid + "/" + name + " >>= " + quote(text));
        /* a chat answers the TURN, not just the words: `chat_result::[runtime=>…,
           time=>…,prompt=>…,chat=>'…',token=>[…],cost=>…]`. the panel speaks the `chat`
           field (what the model said); the whole answer stays as the bubble's title, so
           the turn's accounting is one hover away instead of in the transcript. */
        const replyText = (raw) => {
            if (!raw || raw === "noobj") return "(no answer)";
            if (/^fail::/.test(raw)) return "error: " + brief(raw, 400);
            try {
                const value = parse(raw);
                if (value && value.isRec && value.isRec()) {
                    const said = fieldOf(value, "chat");
                    return said == null ? raw : String(said);
                }
                if (value && value.isStr && value.isStr()) return String(value.js);
            } catch (ignored) {
            }
            return raw;
        };
        const addFeature = async (text) => {
            const trimmed = String(text || "").trim();
            if (!trimmed) return "";
            const rec = trimmed.charAt(0) === "[" ? trimmed : "[" + trimmed + "]";
            /* the read inside the update names the whole path — `*<vid/feature>`, never
               `*<vid>/feature`: the angle form closes the uri, so a trailing segment is a
               parse error */
            return api.mtron("@" + vid + "/feature >>= (*<" + vid + "/feature> * " + rec + ")");
        };
        /* the member leaves by ITS SLOT — `<vid>/feature/<i> -> noobj` is a machine-side
           retraction: the other members are untouched (writing the kept ones back would
           re-run each ctor on read text, which cannot carry code). a keyed rec-shaped
           `feature` is addressed by the member's name instead of its slot. */
        const removeFeature = async (name) => {
            const list = fieldOf(await readAgent(), "feature");
            if (list && Array.isArray(list.js)) {
                const slot = list.js.findIndex((value) => memberName(value) === name);
                if (slot < 0) return "";
                return api.mtron("<" + vid + "/feature/" + slot + "> -> noobj");
            }
            return api.mtron("<" + vid + "/feature/" + name + "> -> noobj");
        };

        const featureRow = (feature) => {
            const details = document.createElement("details");
            details.className = "agent-feature";
            details.open = false;
            const summary = document.createElement("summary");
            summary.className = "agent-feature-head";
            summary.appendChild(node("span", "agent-feature-name", feature.name));
            summary.appendChild(node("span", "agent-feature-count",
                feature.hooks.length + (feature.hooks.length === 1 ? " hook" : " hooks")));
            /* the remove is TWO-CLICK: the first arms the ×, the second writes. no
               confirm dialog — a panel owns no dialogs. */
            if (vid) {
                const remove = node("button", "agent-feature-remove", "×");
                remove.type = "button";
                remove.title = "remove this feature";
                remove.addEventListener("click", async (ev) => {
                    ev.preventDefault();
                    ev.stopPropagation();
                    if (armed !== feature.name) {
                        armed = feature.name;
                        remove.textContent = "×?";
                        remove.classList.add("armed");
                        return;
                    }
                    armed = null;
                    remove.disabled = true;
                    try {
                        await run(removeFeature(feature.name));
                    } finally {
                        await load();
                    }
                });
                summary.appendChild(remove);
            }
            details.appendChild(summary);
            const body = node("div", "agent-feature-body");
            const hooks = feature.hooks.slice().sort((a, b) => a.name.localeCompare(b.name));
            if (!hooks.length) body.appendChild(node("div", "mpanel-empty", "no hooks"));
            hooks.forEach((hook) => {
                const row = node("div", "agent-hook");
                row.appendChild(node("span", "agent-hook-name", hook.name));
                const codeText = write(hook.value);
                const code = node("span", "agent-hook-code", brief(codeText, 90));
                code.title = codeText;
                row.appendChild(code);
                body.appendChild(row);
            });
            details.appendChild(body);
            return details;
        };

        const load = async () => {
            box.textContent = "";
            armed = null;
            let rec = null;
            try {
                rec = await readAgent();
            } catch (problem) {
                box.appendChild(node("div", "mpanel-empty",
                    "cannot read the agent: " + (problem && problem.message ? problem.message : problem)));
                return;
            }
            const head = node("div", "mpanel-head agent-head");
            head.appendChild(node("span", "mpanel-k", "agent"));
            head.title = vid ? "editing the agent at " + vid : "no address — the agent is read-only here";
            const nameField = node("input", "agent-name");
            nameField.value = String(fieldOf(rec, "name") || "");
            nameField.title = "the agent's name";
            nameField.disabled = !vid;
            nameField.addEventListener("change", async () => {
                await run(writeField("name", nameField.value));
                await load();
            });
            head.appendChild(nameField);
            box.appendChild(head);
            if (refusal) box.appendChild(node("div", "mpanel-empty", brief(refusal, 300)));

            const descField = node("textarea", "agent-desc");
            descField.value = String(fieldOf(rec, "desc") || "");
            descField.title = "the agent's description";
            descField.rows = 2;
            descField.disabled = !vid;
            descField.addEventListener("change", async () => {
                await run(writeField("desc", descField.value));
                await load();
            });
            box.appendChild(descField);

            const features = featuresOf(rec);
            attached = features.map((feature) => feature.name);
            const section = node("div", "agent-section");
            section.appendChild(node("span", "agent-section-name", "feature"));
            section.appendChild(node("span", "agent-section-count", String(features.length)));
            box.appendChild(section);
            const list = node("div", "agent-features");
            features.forEach((feature) => list.appendChild(featureRow(feature)));
            if (!features.length) list.appendChild(node("div", "mpanel-empty", "no features"));
            box.appendChild(list);

            if (vid) {
                const adder = node("div", "agent-add");
                const input = node("textarea", "agent-add-input");
                input.rows = 2;
                input.placeholder = "name::[on_before_chat=>…] — a feature rec to attach";
                const add = node("button", "primary", "add feature");
                add.type = "button";
                add.addEventListener("click", async () => {
                    add.disabled = true;
                    try {
                        /* one feature per type: the rows are named by the member's tid, so a
                           second cost_feature would be indistinguishable from the first */
                        const name = (String(input.value || "").trim().match(/^\[?\s*([A-Za-z0-9_/.\-]+)\s*::/) || [])[1];
                        if (name && attached.indexOf(name) >= 0) {
                            refusal = name + " is already attached — one feature per type";
                            return;
                        }
                        await run(addFeature(input.value));
                    } finally {
                        input.value = "";
                        await load();
                    }
                });
                adder.appendChild(input);
                adder.appendChild(add);
                box.appendChild(adder);
            }

            const chatSection = node("div", "agent-section");
            chatSection.appendChild(node("span", "agent-section-name", "chat"));
            box.appendChild(chatSection);
            const chat = node("div", "agent-chat");
            chat.appendChild(transcript);
            if (vid) {
                const compose = node("div", "agent-compose");
                const message = node("textarea", "agent-message");
                message.rows = 3;
                message.placeholder = "say something to " + (nameField.value || "the agent") + "…";
                const send = node("button", "primary", "send");
                send.type = "button";
                const submit = async () => {
                    if (send.disabled) return;   /* a chat is already in flight */
                    const text = String(message.value || "").trim();
                    if (!text) return;
                    transcript.appendChild(node("div", "agent-said", text));
                    message.value = "";
                    const answer = node("div", "agent-answer", "thinking…");
                    transcript.appendChild(answer);
                    transcript.scrollTop = transcript.scrollHeight;
                    send.disabled = true;
                    try {
                        /* THE BOOT'S OWN CALL: `@dr.chat('…')`. a chat answers when the
                           model is done — minutes, not the page's 15 s read ceiling — so
                           it rides its own reader LANE (the page's polls stay unqueued)
                           with no timer at all: the socket closing is the only end. */
                        const expr = "@" + vid + ".chat(" + quote(text) + ")";
                        const raw = String((await (api.mtronApart
                            ? api.mtronApart(expr, 3, 0)
                            : api.mtron(expr))) || "").trim();
                        answer.textContent = replyText(raw);
                        answer.title = raw;
                    } catch (problem) {
                        answer.textContent = "error: " + (problem && problem.message ? problem.message : problem);
                    }
                    send.disabled = false;
                    transcript.scrollTop = transcript.scrollHeight;
                };
                send.addEventListener("click", submit);
                /* Ctrl/Cmd+Enter sends; plain Enter is a newline (multi-line messages). */
                message.addEventListener("keydown", (ev) => {
                    if (ev.key === "Enter" && (ev.ctrlKey || ev.metaKey)) {
                        ev.preventDefault();
                        submit();
                    }
                });
                compose.appendChild(message);
                compose.appendChild(send);
                chat.appendChild(compose);
            }
            box.appendChild(chat);
        };

        load();
        return box;
    }

    register("/m/ai/llm/agent", agentPanel);

    /* analysis — a meter rec as a table. Groups nest (wire => [recv, sent]), a leaf wears
       its kind and its reading: counter is a number, gauge a point-in-time, timer the
       count/total/min/max it keeps. */
    function analysisPanel(env, api) {
        const box = node("div", "mpanel analysis-panel");
        const vid = String((env && env.vid) || "::net/analyzer/analysis").trim();
        /* A POLL REBUILDS THE PANEL; THE HUMAN'S FOLDS ARE NOT THE DATA'S TO RESET.
           every toggle is remembered by key (a meter group's path, a lane's peer) and
           re-applied when the next poll re-renders the same tree. */
        const openState = new Map();
        const openOf = (key, fallback) => (openState.has(key) ? openState.get(key) : fallback);
        const remember = (details, key) =>
            details.addEventListener("toggle", () => openState.set(key, details.open));

        /* THE REC AND ITS TRACE IN ONE READ, as Marko's query gives them:
             *<vid>.-<[_,>>trace]  ==>  [analysis::[…], trace::[…]]
           the first element is the meters (peer gauge, wire counters), the second is the
           wire's window. One read, two sections. */
        const fieldOf = (rec, name) => {
            let found = null;
            if (rec && rec.isRec && rec.isRec())
                rec.js.forEach((value, key) => {
                    /* a key may arrive as the bare spelling or as a uri; the last segment is
                       the name either way */
                    if (String(key) === name || String(key).split("/").pop() === name) found = value;
                });
            return found;
        };
        const KINDS = ["counter", "gauge", "timer"];
        const kindOf = (value) => {
            const tid = String((value && value.tid) || "");
            const tidKind = tid.split("/").pop();
            if (KINDS.includes(tidKind)) return tidKind;
            const vidKind = String((value && value.vid) || "").split("/").pop();
            return KINDS.includes(vidKind) ? vidKind : null;
        };
        const reading = (value, kind) => {
            if (kind !== "timer") return write(value);
            const count = fieldOf(value, "count");
            const total = fieldOf(value, "total");
            const min = fieldOf(value, "min");
            const max = fieldOf(value, "max");
            return (count ? write(count) : "?") + " obs · total " + (total ? write(total) : "?")
                + " · min " + (min ? write(min) : "?") + " · max " + (max ? write(max) : "?");
        };
        const rowOf = (key, kind, text) => {
            const row = node("div", "analysis-row");
            row.appendChild(node("span", "analysis-key", String(key)));
            row.appendChild(node("span", "analysis-kind" + (kind ? " analysis-" + kind : ""), kind || ""));
            row.appendChild(node("span", "analysis-value", text));
            return row;
        };
        /* the meters: every leaf of the analysis rec, groups folded open one level */
        const meters = (root, rec, depth, path) => {
            if (!rec || !rec.isRec || !rec.isRec()) return;
            rec.js.forEach((value, key) => {
                const name = String(key);
                if (name === "trace") return;          // the window is drawn below
                const kind = kindOf(value);
                if (kind) {
                    root.appendChild(rowOf(name, kind, reading(value, kind)));
                    return;
                }
                if (value && value.isRec && value.isRec() && depth < 2) {
                    const key = "meter:" + (path || "") + "/" + name;
                    const details = document.createElement("details");
                    details.className = "analysis-group";
                    details.open = openOf(key, true);
                    remember(details, key);
                    const summary = document.createElement("summary");
                    summary.className = "analysis-group-head";
                    summary.textContent = name;
                    details.appendChild(summary);
                    const inner = node("div", "analysis-group-body");
                    meters(inner, value, depth + 1, (path || "") + "/" + name);
                    details.appendChild(inner);
                    root.appendChild(details);
                    return;
                }
                root.appendChild(rowOf(name, "", write(value)));
            });
        };
        /* the window: a lane per peer, a row per exchange */
        const trace = (root, rec) => {
            if (!rec || !rec.isRec || !rec.isRec()) {
                root.appendChild(node("div", "mpanel-empty", "no trace"));
                return;
            }
            const paused = fieldOf(rec, "paused");
            const dropped = fieldOf(rec, "dropped");
            const head = node("div", "mpanel-head wire-head");
            head.appendChild(node("span", "mpanel-k", "trace"));
            if (paused && paused.js === true) head.appendChild(node("span", "wire-paused", "paused"));
            if (dropped) head.appendChild(node("span", "wire-dropped", write(dropped) + " dropped"));
            head.appendChild(node("span", "wire-legend", "↑ sent · ↓ recv"));
            root.appendChild(head);
            const lanes = fieldOf(rec, "peer");
            let count = 0;
            if (lanes && lanes.isRec && lanes.isRec()) lanes.js.forEach(() => { count += 1; });
            if (!count) {
                root.appendChild(node("div", "mpanel-empty", "no exchanges seen"));
                return;
            }
            lanes.js.forEach((lane, peer) => {
                const laneKey = "lane:" + String(peer);
                const details = document.createElement("details");
                details.className = "wire-lane";
                details.open = openOf(laneKey, true);
                remember(details, laneKey);
                const summary = document.createElement("summary");
                summary.className = "wire-lane-head";
                summary.appendChild(node("span", "wire-peer", String(peer)));
                const exchanges = fieldOf(lane, "exchanges");
                const timeouts = fieldOf(lane, "timeouts");
                if (exchanges) summary.appendChild(node("span", "wire-counts", write(exchanges)
                    + (exchanges.js === 1 ? " exchange" : " exchanges")));
                if (timeouts && timeouts.js > 0)
                    summary.appendChild(node("span", "wire-timeouts", write(timeouts) + " timeouts"));
                details.appendChild(summary);
                const body = node("div", "wire-lane-body");
                const rows = fieldOf(lane, "row");
                /* a lane's rows are a lst: read its members, not `stream()` on the lst itself
                   (that yields the list once, which is the one-row-per-peer symptom) */
                const rowList = rows && rows.isLst && rows.isLst() ? rows.js : (rows ? [rows] : []);
                rowList.forEach((row) => {
                    /* ONE ROW, READ AS ITS OWN TEXT: `[seq=>2, tag=>'0x…', outcome=>'sent',
                       elapsed=>millis::36.0, request=>'…', reply=>"…"]` — regexes over the
                       written form are exact where walking the parsed rec surprised me. */
                    const rowText = write(row);
                    const pick = (name) => {
                        const quoted = new RegExp(name + "=>'((?:[^'\\\\]|\\\\.)*)'").exec(rowText);
                        if (quoted) return quoted[1];
                        const doubled = new RegExp(name + '=>"((?:[^"\\\\]|\\\\.)*)"').exec(rowText);
                        if (doubled) return doubled[1];
                        const bare = new RegExp(name + "=>([^,\\]]+)").exec(rowText);
                        return bare ? bare[1].trim() : "";
                    };
                    const line = node("div", "wire-row");
                    const outcome = pick("outcome");
                    /* a received frame: this build spells its kind "recv", an older machine "push" */
                    const received = outcome === "recv" || outcome === "push";
                    line.appendChild(node("span", "wire-outcome " + outcome, outcome));
                    /* a frame that ARRIVED was not timed here: its round trip is the far side's */
                    line.appendChild(node("span", "wire-ms", received ? "" : pick("elapsed")));
                    /* DIRECTION, marked per cell: ↑ what this machine SENT (the request),
                       ↓ what it RECEIVED (the reply, or an unsolicited push's frame) */
                    const requestText = pick("request");
                    const request = node("span", "wire-req");
                    if (requestText) request.appendChild(node("span", "wire-arrow wire-sent", "↑"));
                    request.appendChild(document.createTextNode(requestText.slice(0, 70)));
                    request.title = requestText;
                    line.appendChild(request);
                    const replyText = pick("reply");
                    const reply = node("span", "wire-reply");
                    if (replyText) reply.appendChild(node("span", "wire-arrow wire-recv", "↓"));
                    reply.appendChild(document.createTextNode(replyText.slice(0, 70)));
                    reply.title = replyText;
                    line.appendChild(reply);
                    body.appendChild(line);
                });
                details.appendChild(body);
                root.appendChild(details);
            });
        };

        const read = async (expr) => {
            const text = String((await api.mtron(expr)) || "").trim();
            if (!text || text === "noobj" || /^fail::/.test(text)) return null;
            try {
                return parse(text);
            } catch (ignored) {
                return null;
            }
        };
        const load = async () => {
            box.textContent = "";
            let analysis = null;
            let window = null;
            try {
                /* TWO READS, as the machine spells them:
                     *<vid>        the analysis rec (peer gauge, wire counters)
                     *<vid>/trace   the wire's window (lanes of exchanges) */
                analysis = await read(deref(vid));
                window = await read(deref(f(vid).extend("trace")));
            } catch (problem) {
                box.appendChild(node("div", "mpanel-empty",
                    "cannot read the analysis: " + (problem && problem.message ? problem.message : problem)));
                return;
            }
            if (!analysis && !window) {
                box.appendChild(node("div", "mpanel-empty", "no analysis"));
                return;
            }
            const head = node("div", "mpanel-head");
            head.appendChild(node("span", "mpanel-k", "analysis"));
            head.appendChild(node("span", "analysis-count", vid));
            box.appendChild(head);
            if (analysis && analysis.isRec && analysis.isRec()) meters(box, analysis, 0, "");
            else box.appendChild(node("div", "mpanel-empty", "no meters"));
            trace(box, window);
        };

        pollPanel(box, () => load(), 8000, api.signal);
        load();
        return box;
    }

    register("/m/isa/mach/analysis", analysisPanel, "analysis");

    /* memory — the machine's registered spaces: a gateway that lists every space
       at ::mem/space as an accordion (the space uri is the header); opening one
       reads the space obj and lays its key/value fields out as an objTree. */
    function memoryPanel(env, api) {
        const box = node("div", "mpanel memory-panel");
        const evalMtron = (api && api.mtron) || (() => Promise.resolve(""));
        const evalJson = (api && api.evalJson) || (() => Promise.resolve(null));
        const declared = String((env && env.vid) || "::mem");
        const dynamic = declared.charAt(0) === "~";
        let frame = (api && api.currentFrame) ? api.currentFrame() : null;

        /* PlatonicObj -> plain JS, exactly as the network panel reads its own data:
           x-mtron keeps the tids and rec structure that JSON would flatten. */

        /* one space, projected to a parse-friendly rec: {q => [tids], route => {k=>v}}.
           the projection drops the q-procs' inst bodies (their `<j>` Java closures), which
           the structural x-mtron serializer would otherwise carry and hang on. the q-proc
           name is the tid's last segment (`/m/qproc/incrq` -> `incrq`). read with the mtron
           parser, never JSON. */
        async function readSpace(vid) {
            const text = String((await evalMtron(deref(vid) + ".==[q => >-.tid()>-[,], route => __]")) || "").trim();
            if (!text) return null;
            try {
                return plain(parse(text));
            } catch (ignored) {
                return null;
            }
        }

        const show = (v) => {
            if (v == null) return "";
            if (typeof v === "string") return v;
            try { return JSON.stringify(v); } catch (ignored) { return String(v); }
        };

        /* a q-proc is a pill; clickable later, inert for now */
        function qButton(name) {
            const b = node("button", "memory-q", String(name));
            b.type = "button";
            b.title = String(name);
            return b;
        }

        /* the routing table: key => value */
        function routeTable(route) {
            const wrap = node("span", "memory-route");
            const entries = route && typeof route === "object" && !Array.isArray(route)
                ? Object.entries(route) : [];
            if (!entries.length) {
                wrap.appendChild(node("span", "mpanel-empty", "—"));
                return wrap;
            }
            entries.forEach(([key, value]) => {
                const entry = node("span", "memory-route-entry");
                entry.appendChild(node("span", "memory-route-k", String(key)));
                entry.appendChild(node("span", "memory-route-arrow", "=>"));
                entry.appendChild(node("span", "memory-route-v", show(value)));
                wrap.appendChild(entry);
            });
            return wrap;
        }

        /* A SPACE'S OWN TID, read only when a click asks for it: the list holds spaces of every
           kind, and a card needs the kind. the read answers the member tids — the space's and,
           for a patterned space, the plain rec it also holds ({/m/space/memspace, /m/rec}). */
        async function spaceType(vid) {
            try {
                const text = String((await evalMtron(deref(vid) + ".tid()")) || "").trim();
                if (!text || text === "noobj" || /^fail::/.test(text)) return null;
                const tids = [...parse(text).stream()]
                    .map((member) => member && member.isUri && member.isUri() ? String(member.js) : null)
                    .filter(Boolean);
                return tids.find((tid) => tid !== "/m/rec") || tids[0] || null;
            } catch (ignored) {
                return null;
            }
        }

        /* one space, tabulated: vid + its q-procs on the first line, its route below */
        function spaceRow(vid, data) {
            const block = node("div", "memory-space");
            const head = node("div", "memory-space-head");
            /* the vid is the button: a click opens the space obj's card, whose panel carries
               the [graph] action (the space panel, for a memspace) */
            const spaceButton = node("button", "memory-space-vid memory-space-open",
                String(vid == null ? "" : vid));
            spaceButton.type = "button";
            spaceButton.title = "open " + String(vid == null ? "" : vid);
            spaceButton.addEventListener("click", async (ev) => {
                ev.preventDefault();
                ev.stopPropagation();
                if (!api || typeof api.open !== "function") return;
                const tid = await spaceType(vid);
                api.open({tid: spacePanelTid(tid), vid: String(vid), raw: String(vid),
                    shortTid: tid ? f(tid).name() : null});
            });
            head.appendChild(spaceButton);
            const qs = node("span", "memory-q-row");
            /* `q` is already the projected tids (`/m/qproc/incrq`), so the name is the
               last path segment */
            const tids = (data && Array.isArray(data.q)) ? data.q : [];
            tids.forEach((tid) => {
                const name = String(tid == null ? "" : tid).split("/").pop();
                if (name) qs.appendChild(qButton(name));
            });
            head.appendChild(qs);
            block.appendChild(head);
            const routeRow = node("div", "memory-route-row");
            routeRow.appendChild(node("span", "memory-route-label", "route"));
            routeRow.appendChild(routeTable(data && data.route));
            block.appendChild(routeRow);
            return block;
        }

        /* read + render the spaces of one memory level into `into` */
        async function renderLevel(mem, into) {
            const raw = await evalJson(deref(mem) + ">>space.>>.vid()");
            const list = raw == null ? [] : (Array.isArray(raw) ? raw : [raw]);
            const vids = list.map((v) => String(v)).filter((v) => v && v !== "noobj").sort();
            const rows = await Promise.all(vids.map((vid) => readSpace(vid)));
            into.textContent = "";  // replace the "reading spaces…" spinner with the table
            if (!vids.length) {
                into.appendChild(node("div", "mpanel-empty", "no registered spaces"));
                return;
            }
            rows.forEach((data, i) => into.appendChild(spaceRow(vids[i], data)));
        }

        async function loadSpaces() {
            const mem = resolveFrame(declared, frame);
            box.textContent = "";
            box.appendChild(spinner("reading spaces…"));
            try {
                await renderLevel(mem, box);
                /* A CHILD MACHINE READS ITS ANCESTORS' MEMORY: ::a::b::c:: sees ::a::b::,
                   ::a:: and ::, one closed accordion per ancestor, read lazily on first open
                   (so opening the panel costs the one read the current level needs). */
                const here = String(mem).replace(/mem$/, "") || "::";
                const labels = here.split("::").filter(Boolean);
                const ancestors = [];
                for (let n = labels.length - 1; n >= 0; n--)
                    ancestors.push("::" + labels.slice(0, n).map((label) => label + "::").join(""));
                ancestors.forEach((ancestor) => {
                    const details = document.createElement("details");
                    details.className = "memory-parent";
                    details.open = false;
                    const summary = document.createElement("summary");
                    summary.className = "memory-space-head memory-parent-head";
                    summary.appendChild(node("span", "memory-parent-mark", "↖"));
                    summary.appendChild(node("span", "memory-parent-name", ancestor));
                    details.appendChild(summary);
                    const body = node("div", "memory-parent-body");
                    details.appendChild(body);
                    let loaded = false;
                    details.addEventListener("toggle", async () => {
                        if (!details.open || loaded) return;
                        loaded = true;
                        body.textContent = "";
                        body.appendChild(spinner("reading spaces…"));
                        try {
                            await renderLevel(ancestor + "mem", body);
                        } catch (problem) {
                            body.textContent = "";
                            body.appendChild(node("div", "mpanel-empty",
                                "cannot read " + ancestor + ": "
                                + (problem && problem.message ? problem.message : problem)));
                        }
                    });
                    box.appendChild(details);
                });
            } catch (problem) {
                box.textContent = "";
                box.appendChild(node("div", "mpanel-empty", "cannot read memory spaces: " + (problem && problem.message ? problem.message : problem)));
            }
        }

        if (dynamic) {
            document.addEventListener("metatron:frame", (ev) => {
                if (!box.isConnected) return;
                frame = ev.detail;
                loadSpaces();
            }, {signal: api.signal});
        }
        loadSpaces();

        return box;
    }

    register("/m/mach/component/memory", memoryPanel, "memory");


    /* the web surfaces: the server obj's own route table, not a probe. the obj's
       origin is a bind wildcard, so the live host is read from ::net/host; each route
       row's target is a metatron address — click it to resolve (read) the object it
       serves, and a mark beside it names the route's own endpoint (an http route opens
       it as a link, a ws or mqtt route copies the socket address). */
    async function resolveHost(api, origin) {
        try {
            const raw = await api.evalJson("*<::net/host>");
            const text = raw == null ? "" : String(raw).trim();
            if (text && text !== "noobj") return f(text);
        } catch (ignored) { /* no host — leave the header empty */ }
        const text = origin == null ? "" : String(origin).trim();
        if (text && text !== "_") {
            try { return f(text); } catch (ignored) { }
        }
        return null;
    }

    /* ── the abstract server panel ──────────────────────────────────────────
       EVERY *_server card is one panel: the socket's address in the head, one row per
       route, a door for each address a route serves, an endpoint mark beside it, and a
       structured tree for a route whose value holds a rec or a list. A concrete server
       names only its transport — scheme, default port, whether a browser can follow the
       address, whether the route may name a protocol client — and inherits the rest. */
    const SERVER_TRANSPORTS = {
        /* protocols: the route's value names an mcp server / the mtron repl, so the row
           opens that client. a broker's topics carry neither, so a broker sets none */
        http: {scheme: "http", port: 8777, navigable: true, protocols: true},
        ws: {scheme: "ws", port: 8555, navigable: false, protocols: true},
        mqtt: {scheme: "mqtt", port: 1883, navigable: false, protocols: false}
    };

    /* a value's text as a reader takes it: a uri bare (not as an <…> reference), a string
       as itself, every other type in its machine spelling */
    function valueText(value) {
        if (value == null || (value.isNoObj && value.isNoObj())) return "";
        if (value.isUri && value.isUri()) return String(value.js);
        if (value.isStr && value.isStr()) return String(value.js);
        return write(value);
    }

    /* a route target a click can resolve: an address is a uri or a string, never a structure */
    function addressOf(value) {
        if (value == null) return "";
        if (value.isUri && value.isUri()) return String(value.js);
        if (value.isStr && value.isStr()) return String(value.js);
        return "";
    }

    /* a value that is drawn as a tree rather than as text: a rec, or a list of values */
    function structuredValue(value) {
        return value != null && ((value.isRec && value.isRec()) || (value.isLst && value.isLst()));
    }

    /* a structured value's size in words: a rec's entries, a list's items */
    function sizeLabel(value) {
        if (value.isRec && value.isRec()) {
            const count = value.js && value.js.size != null ? value.js.size : 0;
            return count + (count === 1 ? " entry" : " entries");
        }
        const count = Array.isArray(value.js) ? value.js.length : 0;
        return "lst · " + count + (count === 1 ? " item" : " items");
    }

    /* a structured value's one-line label: a rec's type when it names one, then its size */
    function structuredLabel(value) {
        if (value.isRec && value.isRec()) {
            const type = value.tid && value.isBaseTid && !value.isBaseTid() ? value.tid.name() : null;
            return (type ? type + " · " : "") + sizeLabel(value);
        }
        return sizeLabel(value);
    }

    /* A STRUCTURED VALUE IS DRAWN AS ITS ENTRIES, not as one line of braces: the row that
       names it carries the label, and its own members sit under that row, indented one
       rule per level (a rec keyed by its keys, a list by its positions). the mqtt broker's
       $SYS state — a rec in a rec, with its queued packets in a list — is the deep case;
       any server's route table may hold one, so every server panel draws it the same.
       A LEAF THAT IS A CALL is an auto-resolving lambda (`!λmqtt_uptime?int<=(){<j>}`): its
       spelling is not its value, so the panel reads the leaf at its address (the machine
       resolves the lambda on read) and shows the value, with a refresh mark to ask again.
       `path` is the leaf's segments below the card's address, null when it has none. */
    function structuredRows(value, depth, path, readLeaf) {
        const block = node("div", depth > 0 ? "mpanel-tree-body" : null);
        const entries = value.isRec && value.isRec()
            ? [...value.js.entries()]
            : (Array.isArray(value.js) ? value.js.map((member, index) => [String(index), member]) : []);
        entries.forEach(([key, member]) => {
            const name = String(key);
            const row = node("div", "mpanel-row");
            row.appendChild(node("span", "mpanel-k", name));
            const cell = node("span", "mpanel-v");
            row.appendChild(cell);
            block.appendChild(row);
            /* an address is built of path segments: a key that is not one ends the path */
            const memberPath = path && /^[A-Za-z0-9_.+-]+$/.test(name) ? [...path, name] : null;
            if (structuredValue(member)) {
                cell.appendChild(node("span", "mpanel-tree-label", structuredLabel(member)));
                block.appendChild(structuredRows(member, depth + 1, memberPath, readLeaf));
            } else if (memberPath && member.isInst && member.isInst() && typeof readLeaf === "function") {
                const shown = node("span", "mpanel-leaf-value", "…");
                cell.appendChild(shown);
                const refresh = node("button", "mpanel-leaf-refresh", "↻");
                refresh.type = "button";
                refresh.title = "refresh this value";
                refresh.setAttribute("aria-label", "refresh " + name);
                const load = async () => {
                    shown.textContent = "…";
                    try {
                        const text = String((await readLeaf(memberPath)) || "").trim();
                        shown.textContent = text || "—";
                    } catch (ignored) {
                        shown.textContent = "—";
                    }
                };
                refresh.addEventListener("click", (ev) => {
                    ev.preventDefault();
                    ev.stopPropagation();
                    load();
                });
                cell.appendChild(refresh);
                load();
            } else {
                cell.textContent = brief(valueText(member));
            }
        });
        return block;
    }

    /* A LEAF INSIDE A STRUCTURED VALUE IS READ AT ITS OWN ADDRESS, below the value's: the
       machine resolves an auto-resolving lambda there, so a row shows the value it would
       otherwise spell as `!λ…`. null when the value has no address (raw text only). */
    function leafReader(vid, api) {
        if (!vid || !api || !api.mtron) return null;
        return async (segments) => {
            const address = [String(vid).replace(/\/+$/, ""), ...segments].join("/");
            const text = String((await api.mtron(deref(address))) || "").trim();
            return text === "noobj" ? "" : text;
        };
    }

    /* THE ADDRESS OF A STRUCTURED ROUTE TARGET: a route's value may also be a field of the
       card itself (the mqtt broker's $SYS/broker route IS its `SYS` field), and a field has
       a path a leaf can be read through — that is what makes its lambdas resolvable. A
       route target that names no field of the card has no address from here. */
    function segmentsOfField(rec, target) {
        if (!rec || !rec.isRec || !rec.isRec() || target == null) return null;
        for (const [key, value] of rec.js) {
            const name = String(key);
            if (!/^[A-Za-z0-9_.+-]+$/.test(name)) continue;
            let same = value === target;
            if (!same) {
                try { same = write(value) === write(target); } catch (ignored) { /* an unspellable field is no match */ }
            }
            if (same) return [name];
        }
        return null;
    }

    /* THE PORT A LISTENER IS BOUND TO, as its origin names it (a broker may bind 1885, not
       the 1883 default); the transport's default only when the origin names none */
    function listenerPort(origin, spec) {
        if (typeof origin === "string") {
            try {
                const declared = f(origin.replace(/^</, "").replace(/>$/, "")).port();
                if (declared >= 0) return declared;
            } catch (ignored) { /* an unspellable origin leaves the transport's default */ }
        }
        return spec.port;
    }

    /* THE ENDPOINT A ROUTE IS REACHED AT: the machine's host, the transport's scheme, the
       listener's own port, then the route. null while the card has no host to join. */
    function transportEndpoint(hostUri, transport, path, origin) {
        if (!hostUri) return null;
        const spec = SERVER_TRANSPORTS[transport] || SERVER_TRANSPORTS.http;
        const port = listenerPort(origin, spec);
        /* ::net/host answers a HOST LABEL, not a url — only the origin fallback arrives
           with an authority already */
        const base = hostUri.host() ? hostUri.origin() : f("").scheme(spec.scheme).host(hostUri.toString());
        return base.scheme(spec.scheme).port(port).extend(path).toString();
    }

    /* A SERVER CARD READS ITS OBJ OVER x-mtron, the machine form: complete and parseable,
       with the types (json drops them and hands structures back as plain objects; the ui
       form is clipped). one read per paint, at the address the card stands on. */
    async function serverPanel(title, env, api, transport) {
        const box = node("div", "mpanel");
        const head = node("div", "mpanel-head");
        head.appendChild(node("span", "mpanel-k", title));
        const host = node("span", "mpanel-pattern", "");
        head.appendChild(host);
        box.appendChild(head);

        const vid = env && env.vid;
        let rec = null;
        try {
            let text = "";
            if (vid && api && api.mtron) text = String((await api.mtron(deref(vid))) || "").trim();
            else if (env && env.raw) text = String(env.raw).trim();
            if (text && text !== "noobj" && !/^fail::/.test(text)) rec = parse(text);
        } catch (ignored) { /* a value the machine would not answer */ }
        if (!rec || !rec.isRec || !rec.isRec()) {
            box.appendChild(node("div", "mpanel-empty", "no server value"));
            return box;
        }
        /* THE SERVER MAY BE MOUNTED UNDER A LISTENER TABLE: the card's address names the
           listener's protocol (::net/listener/http), whose value is the nested table
           [<host> => [<port> => http_server::[…]]] — dig the server rec out of it. a card
           addressed straight at the server still answers itself. */
        const serverOf = (value, depth = 0) => {
            if (!value || !value.isRec || !value.isRec() || depth > 4) return null;
            const origin = value.at ? value.at("origin") : null;
            if (origin && !(origin.isNoObj && origin.isNoObj())) return value;
            for (const [, child] of value.js) {
                const found = serverOf(child, depth + 1);
                if (found) return found;
            }
            return null;
        };
        const mounted = serverOf(rec);
        if (mounted) rec = mounted;

        const origin = valueText(rec.at("origin")) || valueText(rec.at("host"));
        /* the host is read once up front so each route's endpoint mark is a real url */
        const hostUri = (api && api.evalJson) ? await resolveHost(api, origin) : null;
        if (hostUri) host.textContent = hostUri.toString();

        /* the transport names the client an endpoint is reached with. an http route is
           a url the browser can follow (globe → open in a tab); a ws or mqtt route is a
           socket address the browser cannot navigate, so its trailing mark copies it. */
        const spec = SERVER_TRANSPORTS[transport] || SERVER_TRANSPORTS.http;
        /* THE LISTENER'S ROUTE TABLE IS FLAT: <path> => target, the union of every sharing
           machine's routes; the per-level tables live under the listener's `machine` aspect */
        const route = rec.at("route");
        const entries = route && route.isRec && route.isRec() ? [...route.js] : [];
        if (!entries.length) box.appendChild(node("div", "mpanel-empty", "no routes"));

        /* click a route's target -> resolve it: read the object at that address
           and wear it as the standard card (shift-click opens it in a new tab) */
        const openTarget = (uri) => {
            const at = uri.toString();
            if (api && api.open) api.open({vid: at, raw: at, shortTid: uri.name() || at.split("/").pop() || at});
        };

        const readLeaf = leafReader(vid, api);

        /* AN MCP HANDLER OPENS A CLIENT, NOT THE HANDLER'S OWN ADDRESS: the value of a
           route like `/mcp => mcp_mtron` is an mcp server; the way a person drives it is
           an mcp_client of the same endpoint, so that is what the row opens (on the
           machine that serves this card, at this route's path). mcp rides http/ws, never
           the mqtt broker's topics. */
        const mcpHandler = (path, address) => {
            if (!/^mcp/i.test(address) && !/^\/mcp/.test(path)) return null;
            /* the mcp_client is built ON this machine (api.mtron) and dials this machine's
               own mcp listener, so the host is the loopback — never the browser's location
               (an alias like `local`) nor the machine's own name, which the listener may
               not be reachable at. the port is the listener's own: a server bound to 9777
               is dialed at 9777, never at the transport's default. */
            return "mcp_client::[host=><" + spec.scheme + "://localhost:" + listenerPort(origin, spec) + path + ">]";
        };

        /* AN MTRON HANDLER OPENS THE REPL, NOT THE HANDLER'S OWN ADDRESS: the value of a
           route like `/mtron => mtron_ws` names the mtron protocol over ws — the page's
           own console is what drives it, so the row opens the console. the bare handler
           symbol is not an address, so reading it would answer noobj. */
        const mtronHandler = (path, address) => {
            if (!/^mtron/i.test(address) && !/^\/mtron/.test(path)) return null;
            return "/m/sys/ui/console";
        };

        /* ONE ROUTE'S ROW (path => target, with its door/copy/link mark): the flat union
           `route` and each machine's own table under `machine` draw the same row. */
        const routeRow = (path, target) => {
            const row = node("div", "mpanel-row");
            row.appendChild(node("span", "mpanel-k", path));
            const v = node("span", "mpanel-v");
            const address = addressOf(target);
            const endpoint = transportEndpoint(hostUri, transport, path, origin);
            const client = spec.protocols ? mcpHandler(path, address) : null;
            const repl = spec.protocols && !client ? mtronHandler(path, address) : null;
            if (client) {
                const button = toElement(f(address), () => {
                    if (api && api.open) api.open({
                        tid: "/m/web/mcp/mcp_client",
                        vid: null,
                        raw: "",
                        shortTid: "mcp client",
                        expr: client
                    });
                }, "route-target mcp-route");
                button.textContent = brief(valueText(target));
                button.title = "open an mcp client of " + path + " to drive this server";
                v.appendChild(button);
            } else if (repl) {
                const button = node("button", "route-target", brief(valueText(target)));
                button.type = "button";
                button.title = "open the mtron repl for " + path + (endpoint ? " (" + endpoint + ")" : "");
                button.addEventListener("click", (ev) => {
                    ev.preventDefault();
                    ev.stopPropagation();
                    if (api && api.open) api.open({tid: repl, vid: null, raw: "", shortTid: "console"});
                });
                v.appendChild(button);
            } else if (structuredValue(target)) {
                /* a structured target wears its label here; its members follow the row,
                   one row each, indented (see structuredRows) */
                v.appendChild(node("span", "mpanel-tree-label", structuredLabel(target)));
            } else if (address) {
                const button = toElement(f(address), openTarget, "route-target");
                button.textContent = brief(valueText(target));
                v.appendChild(button);
            } else {
                v.textContent = brief(valueText(target));
            }
            if (endpoint) {
                if (!spec.navigable) {
                    /* a ws:// or mqtt:// url cannot be navigated, so the trailing mark
                       copies it (for bin/wsplus or another client) instead of opening it */
                    const copy = node("button", "route-globe", "\u{1F4CB}");
                    copy.type = "button";
                    copy.title = "copy " + spec.scheme + " address: " + endpoint;
                    copy.setAttribute("aria-label", "copy " + path + " " + spec.scheme + " address");
                    copy.addEventListener("click", async (ev) => {
                        ev.preventDefault();
                        ev.stopPropagation();
                        try {
                            await navigator.clipboard.writeText(endpoint);
                            copy.textContent = "\u2713";
                            copy.title = "copied " + endpoint;
                        } catch (ignored) {
                            copy.title = "clipboard unavailable";
                        }
                        setTimeout(() => {
                            copy.textContent = "\u{1F4CB}";
                            copy.title = "copy " + spec.scheme + " address: " + endpoint;
                        }, 1200);
                    });
                    v.appendChild(copy);
                } else {
                    /* a real <a> so the browser treats it as a link — right-click →
                       open in new tab, middle-click, native navigation */
                    const globe = node("a", "route-globe", "\u{1F310}");
                    globe.href = endpoint;
                    globe.target = "_blank";
                    globe.rel = "noopener noreferrer";
                    globe.title = endpoint;
                    globe.setAttribute("aria-label", "open " + path + " over " + spec.scheme);
                    v.appendChild(globe);
                }
            }
            row.appendChild(v);
            return row;
        };
        const addRoutes = (tableEntries) => {
            tableEntries.forEach(([key, target]) => {
                const path = String(key);
                box.appendChild(routeRow(path, target));
                if (structuredValue(target)) {
                    box.appendChild(structuredRows(target, 1, segmentsOfField(rec, target), readLeaf));
                }
            });
        };
        addRoutes(entries);
        /* THE LISTENER'S PER-MACHINE TABLES: `machine => [<level> => <routes>]` is the
           sibling of the flat union `route` — each machine that shares the socket keeps its
           own path => target table, keyed by the level's own address (`::net` at the root,
           `::a::b::net` in a child). the tree's SPINE IS THE MACHINE STACK — the address
           without the trailing net (`::`, `::a::`, `::a::b::`, `::c::d::e::`) — each stack
           under its prefix, the level's routes as its leaves. closed to start; a [+] opens
           the whole subtree. */
        const machineField = rec.at("machine");
        const machines = machineField && machineField.isRec && machineField.isRec() ? [...machineField.js] : [];
        if (machines.length) {
            const stackOf = (key) => String(key).trim().replace(/net$/, "").replace(/\/+$/, "") || "::";
            const segmentsOf = (stack) => String(stack).replace(/^::/, "").replace(/::$/, "").split("::").filter(Boolean);
            const parentOf = (stack) => {
                if (stack === "::") return null;
                const segs = segmentsOf(stack);
                return segs.length <= 1 ? "::" : "::" + segs.slice(0, -1).join("::") + "::";
            };
            const tableAt = new Map();
            const stacks = new Set();
            machines.forEach(([key, table]) => {
                const stack = stackOf(key);
                tableAt.set(stack, table && table.isRec && table.isRec() ? [...table.js] : []);
                /* every stack on the way keeps its place: ::a::b:: brings ::a:: in */
                const segs = segmentsOf(stack);
                for (let i = 1; i < segs.length; i++) stacks.add("::" + segs.slice(0, i).join("::") + "::");
                stacks.add(stack);
            });
            const nodeOf = (stack) => treeNode({
                label: stack,
                title: "the routes of " + stack,
                open: false,
                load: async () => {
                    const children = [...stacks]
                        .filter((s) => s !== stack && parentOf(s) === stack)
                        .sort((a, b) => a.localeCompare(b))
                        .map(nodeOf);
                    const leaves = [];
                    (tableAt.get(stack) || []).forEach(([path, target]) => {
                        leaves.push(routeRow(String(path), target));
                        if (structuredValue(target)) {
                            leaves.push(structuredRows(target, 1, segmentsOfField(rec, target), readLeaf));
                        }
                    });
                    return [...children, ...leaves];
                }
            });
            const tops = [...stacks].filter((s) => !stacks.has(parentOf(s))).sort((a, b) => a.localeCompare(b));
            tops.forEach((stack) => box.appendChild(nodeOf(stack)));
        }
        return box;
    }

    /* A CONCRETE SERVER NAMES ITS TRANSPORT AND NOTHING ELSE: the title is its type's own
       name, and the panel it inherits is the one above. */
    function registerServer(tid, transport, ...aliases) {
        const title = f(tid).name();
        return register(tid, (env, api) => serverPanel(title, env, api, transport), ...aliases);
    }

    registerServer("/m/web/http/http_server", "http");
    registerServer("/m/web/ws/ws_server", "ws");
    /* the mqtt broker's topics are the uris of the spaces it maintains, the broker's own
       $SYS/broker route rides in the table beside them, and its address is a socket no
       browser can open, so each row's trailing mark copies it */
    registerServer("/m/iot/mqtt/mqtt_server", "mqtt", "mqtt_server");

    /* ── a plain rec — the panel every unregistered rec type wears ──────────────
       the SAME tree the server panels draw: one row per entry, a nested rec or list folded
       under the row that names it, and a call leaf read at its address (with the refresh
       mark). a rec with no address still draws its entries — only their values need one.
       THE SPACE PANEL IS THIS VIEW: a space is a rec (pattern, q, route), and its card
       declares one more view — the [graph] tab that draws the subgraph its pattern covers. */
    async function recView(env, api, className, pick) {
        const box = node("div", "mpanel rec-panel" + (className ? " " + className : ""));
        const vid = env && env.vid ? String(env.vid) : "";

        /* A READ THROUGH A SPACE CAN COME BACK WRAPPED: `*::mem/space/usr/marko` answers
           `{memspace::[…]}`, a one-member objs (a coefficient on the address), whose member
           is the space. unwrap exactly that shape; a stream of many is left alone. */
        const unary = (value) => value && value.isObjs && value.isObjs() && value.js.length === 1
            ? value.js[0] : value;

        let rec = null;
        try {
            let text = "";
            if (vid && api && api.mtron) text = String((await api.mtron(deref(vid))) || "").trim();
            else if (env && env.raw) text = String(env.raw).trim();
            if (text && text !== "noobj" && !/^fail::/.test(text)) rec = (pick || unary)(parse(text));
        } catch (ignored) { /* a value the machine would not answer */ }

        const head = node("div", "mpanel-head");
        head.appendChild(node("span", "mpanel-k", (env && env.shortTid) || "rec"));
        head.appendChild(node("span", "mpanel-pattern", vid));
        box.appendChild(head);

        if (!rec || !rec.isRec || !rec.isRec()) {
            box.appendChild(node("div", "mpanel-empty", "no rec value"));
            return box;
        }
        box.appendChild(node("div", "mpanel-count", sizeLabel(rec)));
        box.appendChild(structuredRows(rec, 0, vid ? [] : null, leafReader(vid, api)));
        return box;
    }

    async function recPanel(env, api) {
        return recView(env, api, null, null);
    }

    register("/m/rec", recPanel, "rec");

    /* ── a space — the obj a memspace::T mounts, and the graph its card exposes ──
       the space's own view is the rec view (pattern, q, route …); its CARD declares one more
       view (spacePanel.views.graph), so the card grows a [graph] TAB beside panel/mtron/json
       that draws the uri subgraph the space's pattern covers. */
    async function spacePanel(env, api) {
        /* THE READ OF A SPACE ANSWERS TWO MEMBERS: the space obj (its tid, its vid) and the
           plain rec it holds — the pattern's {2} coefficient. Show the space: the member
           that is no base rec, or the first rec the read answers. */
        const spaceOf = (value) => {
            if (!value || !value.isObjs || !value.isObjs()) return value;
            const members = [...value.js].filter((member) => member && member.isRec && member.isRec());
            return members.find((member) => !member.isBaseTid()) || members[0] || value;
        };
        return recView(env, api, "space-panel", spaceOf);
    }

    register("/m/space/memspace", spacePanel, "memspace");
    /* EVERY SPACE OPENS AS A SPACE: a type with a panel of its own keeps it (a table space
       is its table grid, a file space its directory tree); one with none wears this view,
       and the memory list's click passes this pseudo tid in that case. */
    register("/m/space/space", spacePanel, "space");

    /* the panel a space's card wears: its own type when that type has a panel, the space
       panel otherwise (the memory list's vid click asks this) */
    const spacePanelTid = (tid) => tid && resolve(tid) ? tid : "/m/space/space";

    /* THE SPACE'S GRAPH, AS A CARD VIEW (the [graph] tab): the pattern a space declares and the
       tree of child uris it covers. Every node is a uri (its name opens that uri's card); a
       node's children are its `>>` — address arithmetic that enumerates the child uris
       without resolving a value, so opening a level reads addresses, not objects. The root
       opens so the first level is already visible. */
    async function spaceGraphPanel(env, api) {
        const box = node("div", "mpanel space-graph-panel");
        const vid = env && env.vid ? String(env.vid) : "";
        const head = node("div", "mpanel-head");
        const patternSpan = node("span", "mpanel-pattern", "");
        head.appendChild(patternSpan);
        box.appendChild(head);

        /* the pattern as the machine spells it at the space (`{2}/usr/marko/#`); without an
           address the card's own value carries it — the space rec's pattern, or a bare pattern */
        let pattern = "";
        try {
            if (vid && api && api.mtron) pattern = String((await api.mtron(deref(f(vid).extend("pattern")))) || "").trim();
        } catch (ignored) { /* a space whose pattern will not read */ }
        if (!pattern || pattern === "noobj" || /^fail::/.test(pattern)) {
            const raw = String((env && env.raw) || "").trim();
            try {
                const value = parse(raw);
                const members = value && value.isObjs && value.isObjs() ? [...value.js] : [value];
                const space = members.find((member) => member && member.isRec && member.isRec()
                    && !member.at("pattern").isNoObj());
                const at = space ? space.at("pattern") : null;
                /* a space rec carries its pattern; a bare spelling IS the pattern and is kept verbatim
                   (its coefficient too: `{2}/usr/marko/#`) */
                pattern = at ? (at.isUri && at.isUri() ? String(at.js) : String(at))
                    : value && (value.isUri || value.isStr) ? raw : "";
            } catch (ignored) { /* a text that is neither a space rec nor a pattern */ }
        }
        if (!pattern || pattern === "noobj" || /^fail::/.test(pattern)) {
            box.appendChild(node("div", "mpanel-empty", "no space pattern"));
            return box;
        }
        patternSpan.textContent = pattern;
        patternSpan.title = "the space's pattern";

        const root = patternRoot(pattern);
        const tree = node("div", "space-tree");
        tree.appendChild(spaceNode(root, api, true, root));
        box.appendChild(tree);
        return box;
    }

    /* THE CARD'S [graph] TAB lives on the panel: any card whose panel declares views grows a
       tab per view, and the portal mounts it lazily with the panel's own api and lifetime.
       Every space card declares it — the memory space, the table space, the file space. */
    spacePanel.views = {graph: spaceGraphPanel};

    /* the literal head a pattern covers: {2}/usr/marko/# → /usr/marko (a root catch-all
       keeps the one root segment; a full retract leaves the empty path, so it is rooted) */
    function patternRoot(pattern) {
        let source = String(pattern == null ? "" : pattern).trim().replace(/^\{[^}]*\}/, "").trim();
        try {
            const value = parse(source);
            if (value && value.isUri && value.isUri()) source = String(value.js);
            else if (value && value.isStr && value.isStr()) source = String(value.js);
        } catch (ignored) { /* an unparseable spelling: the text is kept, the wildcard stripped below */ }
        try {
            const at = f(source);
            const segments = at.pathString().split("/");
            if (segments[segments.length - 1] === "#" || segments[segments.length - 1] === "+") {
                const retracted = at.retract(1).toString();
                return retracted === "" ? "/" : retracted;
            }
            return at.toString();
        } catch (ignored) {
            return source.replace(/\/?[#+]$/, "") || "/";
        }
    }

    /* ONE [+] CLICK'S REACH: every node costs one read, so expanding a deep or busy space is
       bounded — what is past the budget stays collapsed and another [+] continues from there */
    const SPACE_EXPAND_BUDGET = 300;

    /* ONE NODE of the tree: its name opens the uri's card, its toggle reads its children,
       and its [+] reads the whole subtree under it. A node the read finds childless is a
       LEAF and stops being a disclosure: the absence of children IS the statement, so no
       line says "no children", no [+] offers a subtree that is not there, and no click
       opens an empty box. */
    /* A TREE NODE — the space [graph]'s disclosure, generalized: a labelled <details> whose
       children load on first open, a name that may open a card (no onOpen: the summary
       toggles), a [+] that walks the subtree inside the read budget, and a LEAF that stops
       being a disclosure when the load finds nothing under it. the classes are the space
       tree's (space-node…), so every tree wears the same look. */
    function treeNode({label, title, open = false, onOpen = null, load = null, budget = SPACE_EXPAND_BUDGET}) {
        const details = document.createElement("details");
        details.className = "space-node";
        details.open = !!open;
        const summary = document.createElement("summary");
        summary.className = "space-node-head";
        const name = node("button", "space-node-name", label);
        name.type = "button";
        if (title) name.title = title;
        name.addEventListener("click", (ev) => {
            if (typeof onOpen !== "function") return;   /* no card to open: the summary toggles */
            ev.preventDefault();
            ev.stopPropagation();
            onOpen();
        });
        summary.appendChild(name);
        const more = node("button", "space-node-expand", "+");
        more.type = "button";
        more.title = "expand this node and everything under it";
        more.addEventListener("click", (ev) => {
            ev.preventDefault();
            ev.stopPropagation();
            void expandAll(details, {left: budget});
        });
        summary.appendChild(more);
        details.appendChild(summary);
        const kids = node("div", "space-node-kids");
        details.appendChild(kids);
        /* THE LEAF ITSELF: only the load can say it (children are enumerated, never
           guessed), so the node loses its disclosure when the answer comes back empty */
        const leaf = () => {
            details.dataset.leaf = "true";
            details.open = false;
            more.hidden = true;
            kids.textContent = "";
        };
        /* the load is ONE promise per node: a toggle and a [+] await the same read */
        let loaded = null;
        const loadOnce = () => {
            if (loaded) return loaded;
            loaded = (async () => {
                kids.appendChild(node("div", "space-node-empty", "reading …"));
                try {
                    const children = (typeof load === "function" ? await load() : []) || [];
                    if (!children.length) {
                        leaf();
                        return;
                    }
                    kids.textContent = "";
                    children.forEach((child) => kids.appendChild(child));
                } catch (problem) {
                    kids.textContent = "";
                    kids.appendChild(node("div", "space-node-empty",
                        String(problem && problem.message ? problem.message : problem)));
                }
            })();
            return loaded;
        };
        /* expandAll walks a node's children through these two, so the tree needs no query */
        details.loadChildren = loadOnce;
        details.childList = kids;
        details.addEventListener("toggle", () => {
            /* a leaf has nothing to disclose: a stray toggle (a keyboard open, another
               [+]) closes it again instead of showing an empty level */
            if (details.dataset.leaf) {
                details.open = false;
                return;
            }
            if (details.open) loadOnce();
        });
        if (open) loadOnce();
        return details;
    }

    /* ONE NODE of the space tree: its name opens the uri's card, its toggle reads its
       children, and its [+] reads the whole subtree under it. */
    function spaceNode(uri, api, open, label) {
        const name = label || String(uri).split("/").filter(Boolean).pop() || String(uri);
        return treeNode({
            label: name,
            title: String(uri),
            open: !!open,
            onOpen: api && typeof api.open === "function"
                ? () => api.open({vid: String(uri), raw: String(uri), shortTid: name})
                : null,
            load: async () => (await spaceChildren(api, String(uri)))
                .map((child) => spaceNode(child, api, false, null))
        });
    }

    /* [+] ON A NODE: open it, read it, and do the same to every node under it — the whole
       subtree in one click, bounded by SPACE_EXPAND_BUDGET reads */
    async function expandAll(details, budget) {
        if (budget.left <= 0) return;
        budget.left -= 1;
        details.open = true;
        if (typeof details.loadChildren === "function") await details.loadChildren();
        const kids = details.childList;
        if (!kids) return;
        for (const child of [...kids.children]) {
            if (budget.left <= 0) return;
            /* a known leaf has no subtree to walk, and opening it would only re-close it */
            if (child.dataset && child.dataset.leaf) continue;
            if (typeof child.loadChildren === "function") await expandAll(child, budget);
        }
    }

    /* `<uri> >>` enumerates the child uris of an address — nothing is resolved — and an
       address with none answers noobj; one child answers the uri itself, many an objs */
    async function spaceChildren(api, uri) {
        if (!api || typeof api.mtron !== "function") return [];
        const text = String((await api.mtron(angleQuoted(uri) + " >>")) || "").trim();
        if (!text || text === "noobj") return [];
        if (/^fail::/.test(text)) throw new Error(text);
        return [...parse(text).stream()]
            .map((child) => child && child.isUri && child.isUri() ? String(child.js) : null)
            .filter(Boolean);
    }

    /* THE CONSOLE IS ONE ELEMENT WITH ONE OWNER. #console-card is the page's live
       terminal (its sockets and input are bound to it by id), so a view does not copy or
       gut it: the view MOVES THE ELEMENT and remembers where it came from, and hands it
       back there when the view goes away. Moving children was the old shape, and it lost
       them: the card and the modal each took the terminal from #console-card, so after a
       round trip the page's section was empty for good ("loads, then goes blank"). */
    register("/m/sys/ui/console", async function (env, api) {
        const box = node("div", "mpanel console-panel");
        const section = api.consoleElement || document.querySelector("#console-card");
        if (!section) {
            box.appendChild(node("div", "mpanel-empty", "no console"));
            return box;
        }
        let label = null;
        try {
            const value = await api.json();
            label = value && (value.header || value.title);
        } catch (ignored) { }
        /* where it lives right now: the card's panel, the modal's, or the page shell.
           the shell keeps #console-card HIDDEN until a view hosts it (the `hidden`
           attribute wins over any display rule), so hosting shows it and the hand-back
           restores the shell's own state */
        if (api.signal?.aborted) return box;
        const from = section.parentNode;
        const wasHidden = section.hidden;
        section.hidden = false;
        box.appendChild(section);
        const giveBack = () => {
            if (section.parentNode !== box || !from || !from.isConnected) return;
            from.appendChild(section);
            section.hidden = wasHidden;
        };
        /* the modal's close hands the terminal back only when the modal hosts it: this view
           renders in the page's card too, and there closing the modal over ANY object sent
           the card's terminal home hidden, so the console went blank until a reload */
        const dialog = document.querySelector("#popup");
        if (dialog) dialog.addEventListener("close", () => {
            if (dialog.contains(box)) giveBack();
        }, {once: true});
        const out = document.querySelector("#popup-out");
        if (out && typeof MutationObserver !== "undefined") {
            const watcher = new MutationObserver(() => {
                if (box.isConnected) return;
                watcher.disconnect();
                giveBack();
            });
            watcher.observe(out, {childList: true});
        }
        if (label) {
            const heading = box.querySelector(".console-head h2, h2");
            if (heading) heading.textContent = String(label);
        }
        return box;
    });

    /* ── tblespace: a spreadsheet over the sql tables ────────────────────────
       the space's schema (a wildcard read of <path>/+) lists one Type per table,
       and its vid is the table name; a table's rows (a wildcard read of
       <path>/<table>/+) are equal-sized recs, so the columns are the first
       row's keys. */
    /* a tblespace's schema read (*<space>/+) is an objs of rels: { vid => type, … },
       or one bare rel when there is a single table. the table name is the last path
       segment of each vid. */
    function schemaTableNames(text) {
        const source = String(text == null ? "" : text).trim();
        if (!source || source === "noobj") return [];
        const names = new Set();
        let depth = 0;
        let relDepth = null;
        let quote = null;
        for (let i = 0; i < source.length; i++) {
            const c = source[i];
            if (quote) { if (c === "\\") i++; else if (c === quote) quote = null; continue; }
            if (c === "'" || c === '"') { quote = c; continue; }
            if (c === "[" || c === "(" || c === "{") { depth++; continue; }
            if (c === "]" || c === ")" || c === "}") { depth--; continue; }
            if (c === "=" && source[i + 1] === ">") {
                if (relDepth === null) relDepth = depth;
                if (depth === relDepth) {
                    let start = i - 1;
                    while (start >= 0 && /\s/.test(source[start])) start--;
                    const end = start + 1;
                    while (start >= 0 && source[start] !== "{" && source[start] !== ",") start--;
                    let vid = source.slice(start + 1, end).trim();
                    if (vid.charAt(0) === "<" && vid.charAt(vid.length - 1) === ">") vid = vid.slice(1, -1);
                    const segs = vid.split("/").filter(Boolean);
                    if (segs.length) names.add(segs[segs.length - 1]);
                }
                i++;
            }
        }
        return Array.from(names);
    }

    /* ── an mcp client: drive an mcp server by hand ──────────────────────────
       the client's rec carries its TOOLS (name => tool::T, each holding the parameter
       rec the server announced), and a tool is called by applying the instruction it
       holds. The client does NOT carry resources or prompts — the mcp SERVER does
       (mcp_server::[tool, resource, prompt]) and nothing connects them through to the
       client yet — so those two menus are placeholders that say exactly that. */
    /* one probe batch per machine, cached: which prefix each rewrite rule lives under.
       the batch is capped as a whole (a slow machine leaves the flat table in place
       instead of holding the panel), and it borrows the background reader. */
    const PROFILE_PREFIXES = new Map();
    const PROFILE_RECENT = new Map();
    /* ONE PROFILE PER EXPRESSION AT A TIME: a second click while the first run is still
       in flight joins it instead of starting a second 20x chain on the machine */
    const PROFILE_INFLIGHT = new Map();
    /* how long a profile snapshot may be reused (close/reopen) before a fresh one is read */
    const PROFILE_TTL = 10000;
    function profilePrefixMap(api) {
        const apart = api && typeof api.mtronApart === "function" ? api.mtronApart : api.mtron;
        const key = String((api && api.instance) || "");
        if (PROFILE_PREFIXES.has(key)) return PROFILE_PREFIXES.get(key);
        const paths = (text) => {
            const seen = new Set();
            (String(text == null ? "" : text).match(/\/[A-Za-z0-9_.\/-]+/g) || []).forEach((path) => seen.add(path));
            return [...seen];
        };
        const cap = (promise) => Promise.race([
            promise.catch(() => ""),
            new Promise((resolve) => setTimeout(() => resolve(""), 2500))
        ]);
        const pending = (async () => {
            const map = new Map();
            const sets = paths(String((await cap(apart("*<::instset/reference>"))) || ""));
            /* four lanes: the probes are independent reads, so they need not queue */
            const answers = await Promise.all(sets.map((set, index) =>
                cap(apart(deref(f(set).extend("inst/rewrite/+")), index))));
            answers.forEach((answer) => {
                paths(answer).forEach((vid) => {
                    /* a vid carries its signature as a query: the address is the path */
                    const path = vid.split("?")[0];
                    if (!/\/inst\/rewrite\/[^/]+$/.test(path)) return;
                    map.set(f(path).name(), f(path).retract(1).toString());
                });
            });
            return map;
        })();
        PROFILE_PREFIXES.set(key, pending);
        return pending;
    }

    /* ── profile_report::T — where the time went ────────────────────────────────────
       the machine's own timings: a min/max per stage (rewrite, resolve, apply), the
       resolve and apply sub-stages with their share of their stage, every rewrite rule
       with the sizes it saw and what it cost, the per-instruction table, the flow and
       cache counters — and the machine's rendered `>>format` text, the same table the
       console prints. read by address when the card has one, else from the expression
       the card was opened with (how a compiler's profile mark opens it). */
    /* THE PANEL MOUNTS AT ONCE and fills when the machine answers. profile() runs the
       chain about twenty times, and a slow machine must not leave the card sitting on
       "panel…" with no sign of life: the box (and its heartbeat) is on screen while the
       read is in flight. */
    register("/m/report/profile_report", (env, api) => {
        const box = node("div", "mpanel prof-panel");
        const note = node("div", "mpanel-empty", "reading the profile …");
        box.appendChild(note);
        const source = env.vid ? deref(env.vid) : String(env.expr || env.raw || "").trim();
        if (!source) {
            note.textContent = "no profile to read";
            return box;
        }
        fillProfile(env, api, box, note, source);
        return box;
    });

    async function fillProfile(env, api, box, note, source) {
        const field = (rec, name) => (rec ? rec.at(name).orElse(null) : null);
        /* THE PROFILE READ RIDES A BACKGROUND LANE (the profile itself and the format button's >>format): on the
           page's shared chain it queues behind the panels' polls */
        const read = (expr, lane) => (api && typeof api.mtronApart === "function")
            ? api.mtronApart(expr, lane)
            : (api && typeof api.mtron === "function" ? api.mtron(expr) : Promise.resolve(""));
        const num = (obj) => {
            if (obj == null || (obj.isNoObj && obj.isNoObj())) return null;
            const n = Number(obj.js);
            return Number.isFinite(n) ? n : null;
        };
        const ms = (value) => (value == null ? "—" : value.toFixed(3));
        const pct = (value) => (value == null ? "" : value.toFixed(1) + "%");
        let profile = null;
        /* the snapshot's key, hoisted: the shelf countdown below reads the same entry */
        let cacheKey = "";
        try {
            /* PROFILE() IS THE EXPENSIVE HALF: it runs the chain ~20 times, and on a busy
               machine that is seconds. say so while it works instead of a bare "reading…". */
            const started = Date.now();
            const heartbeat = setInterval(() => {
                const seconds = Math.round((Date.now() - started) / 1000);
                note.textContent = "profiling … " + seconds + " s (the machine runs the chain about twenty times)";
            }, 1500);
            /* never the reason a node test run (or a closed tab) stays alive */
            if (heartbeat && typeof heartbeat.unref === "function") heartbeat.unref();
            /* OPENING THE SAME PANEL AGAIN IS NOT A REASON TO RUN THE PROFILER AGAIN: the
               rec is a snapshot, so a fresh one is reused for ten seconds — close, reopen,
               and the panel comes back without touching the machine. */
            cacheKey = String((api && api.instance) || "") + " " + source;
            const cached = PROFILE_RECENT.get(cacheKey);
            let text = "";
            try {
                if (cached && Date.now() - cached.at < PROFILE_TTL) {
                    text = cached.text;
                } else {
                    let pending = PROFILE_INFLIGHT.get(cacheKey);
                    if (!pending) {
                        pending = read(source, 0).then((answer) => String(answer || "").trim());
                        PROFILE_INFLIGHT.set(cacheKey, pending);
                        pending.then(() => PROFILE_INFLIGHT.delete(cacheKey),
                            () => PROFILE_INFLIGHT.delete(cacheKey));
                    }
                    text = await pending;
                    if (text) PROFILE_RECENT.set(cacheKey, {at: Date.now(), text: text});
                }
            } finally {
                clearInterval(heartbeat);
            }
            const value = parse(text);
            profile = value && value.isRec && value.isRec() ? value
                : (value ? [...value.stream()].find((m) => m.isRec()) || null : null);
        } catch (problem) {
            note.textContent = "cannot read the profile: " + (problem && problem.message ? problem.message : problem);
            return box;
        }
        if (!profile) {
            note.textContent = "no profile at " + source;
            return box;
        }
        note.remove();

        const head = node("div", "prof-head");
        head.appendChild(node("span", "prof-title", "profiling"));
        const machine = field(profile, "machine");
        if (machine) head.appendChild(node("span", "prof-machine", String(machine)));
        const insts = num(field(profile, "insts"));
        if (insts != null) head.appendChild(node("span", "prof-insts", insts + " insts"));
        box.appendChild(head);

        const section = (title) => {
            box.appendChild(node("div", "prof-sec", title));
        };
        const tableOf = (headers, rows) => {
            const table = node("table", "prof-table");
            const thead = document.createElement("thead");
            const hr = document.createElement("tr");
            headers.forEach((label) => hr.appendChild(node("th", "", label)));
            thead.appendChild(hr);
            table.appendChild(thead);
            const tbody = document.createElement("tbody");
            rows.forEach((cells) => {
                const tr = document.createElement("tr");
                cells.forEach((cell, index) => {
                    const td = node("td", index ? "prof-num" : "prof-k");
                    /* a cell that carries an element is a uri the machine named */
                    if (cell && cell.nodeType === 1) td.appendChild(cell);
                    else td.textContent = String(cell == null ? "—" : cell);
                    tr.appendChild(td);
                });
                tbody.appendChild(tr);
            });
            table.appendChild(tbody);
            return table;
        };

        /* EVERY URI IS CLICKABLE: a rule and an instruction are named by uri, so their
           names open like the table's uri cells do (shift-click goes to a new tab, alt-click
           to ?docq) */
        const uriLink = (text, vid) => {
            const label = String(text == null ? "" : text);
            const button = node("button", "prof-ref", label);
            button.type = "button";
            button.title = vid + " · click to open · shift-click for a new tab · alt-click for ?docq";
            button.addEventListener("click", (ev) => {
                if (ev.altKey) api.open({vid: vid + "?docq", shortTid: "docs"});
                else api.open({vid: vid, raw: vid});
            });
            return button;
        };

        /* stages: a min and a max each */
        const stage = field(profile, "stage");
        const stages = stage && stage.isRec && stage.isRec() ? [...stage.js] : [];
        if (stages.length) {
            section("stages");
            box.appendChild(tableOf(["stage", "min (ms)", "max (ms)"],
                stages.map(([key, value]) => [key.toString(), ms(num(field(value, "min"))), ms(num(field(value, "max")))])));
        }

        /* a sub-stage table: value + its share of the stage */
        const subStages = (rec, title) => {
            const entries = rec && rec.isRec && rec.isRec() ? [...rec.js] : [];
            if (!entries.length) return;
            section(title);
            const total = entries.reduce((sum, [, value]) => sum + (num(value) || 0), 0);
            box.appendChild(tableOf([title, "avg (ms)", "share"],
                entries.map(([key, value]) => {
                    const time = num(value);
                    return [key.toString(), ms(time), total ? pct((100 * (time || 0)) / total) : ""];
                })));
        };
        subStages(field(profile, "resolve"), "resolve sub-stages");
        subStages(field(profile, "apply"), "apply sub-stages");

        /* REWRITE RULES: drawn FLAT at once, then folded by prefix if the machine's own
           rewrite tables answer — the fold never sits on the render path. A rule's name is
           relative, so the instset reference lists the sets, each set's `inst/rewrite/+`
           answers its rules' vids, and a vid's retract(1) is the accordion key
           (/m/db/grph/inst/rewrite for gremlin_where). The probes ride a reader of their
           own (mtronApart) with a cap, so they cannot stall the page or the panel. */
        const rewrite = field(profile, "rewrite");
        const rules = rewrite ? field(rewrite, "rules") : null;
        const ruleRows = rules && rules.isLst && rules.isLst() ? [...rules.js] : [];
        if (ruleRows.length) {
            section("rewrite rules");
            const entries = ruleRows
                .map((rule) => ({
                    name: String(field(rule, "name") || "?"),
                    in: num(field(rule, "in")),
                    out: num(field(rule, "out")),
                    time: num(field(rule, "time"))
                }))
                .sort((a, b) => (b.time || 0) - (a.time || 0));
            const flat = tableOf(["rule", "insts in", "insts out", "time (ms)"],
                entries.map((rule) => [uriLink(rule.name, rule.name), rule.in, rule.out, ms(rule.time)]));
            box.appendChild(flat);
            /* THE PROBES ASK FOR PATHS THAT MAY NOT EXIST (a set without rewrite rules),
               and every such read fails and prints its apply stack at the machine's
               console. so folding is ASKED FOR: the flat table is what opening the panel
               costs, and the accordion is one deliberate click. */
            const foldBtn = node("button", "ghost", "fold by prefix");
            foldBtn.type = "button";
            foldBtn.title = "group the rules by the instruction set that owns them (reads the machine's rewrite tables)";
            box.appendChild(foldBtn);
            foldBtn.addEventListener("click", () => {
                foldBtn.remove();
                const folding = node("div", "prof-note", "folding by prefix…");
                box.appendChild(folding);
                profilePrefixMap(api).then((prefixByRule) => {
                folding.remove();
                if (!flat.isConnected || !prefixByRule.size) return;
                const groups = new Map();
                entries.forEach((rule) => {
                    const prefix = prefixByRule.get(rule.name) || "—";
                    if (!groups.has(prefix)) groups.set(prefix, []);
                    groups.get(prefix).push({
                        name: rule.name,
                        vid: prefixByRule.get(rule.name) ? prefix + "/" + rule.name : rule.name,
                        in: rule.in, out: rule.out, time: rule.time
                    });
                });
                const ordered = [...groups.entries()]
                    .map(([prefix, rows]) => ({
                        prefix: prefix, rows: rows,
                        time: rows.reduce((sum, row) => sum + (row.time || 0), 0)
                    }))
                    .sort((a, b) => b.time - a.time);
                const holder = node("div", "prof-rules");
                ordered.forEach((group) => {
                    const fold = document.createElement("details");
                    fold.className = "prof-group";
                    /* the biggest spender starts open; the rest are one click away */
                    fold.open = group === ordered[0];
                    const head = document.createElement("summary");
                    head.className = "prof-group-head";
                    head.appendChild(node("span", "prof-group-name", group.prefix));
                    head.appendChild(node("span", "prof-group-meta",
                        group.rows.length + (group.rows.length === 1 ? " rule" : " rules") + " · " + ms(group.time) + " ms"));
                    fold.appendChild(head);
                    fold.appendChild(tableOf(["rule", "insts in", "insts out", "time (ms)"],
                        group.rows.map((rule) => [uriLink(rule.name, rule.vid), rule.in, rule.out, ms(rule.time)])));
                    holder.appendChild(fold);
                });
                flat.replaceWith(holder);
                }).catch(() => {
                    folding.remove();
                });
            });
            const total = rewrite ? field(rewrite, "total") : null;
            if (total) {
                box.appendChild(node("div", "prof-note",
                    "total · insts in " + (num(field(total, "in")) ?? "—")
                    + " · out " + (num(field(total, "out")) ?? "—")
                    + " · " + ms(num(field(total, "time"))) + " ms"));
            }
        }

        /* the per-instruction table: what each instruction moved */
        const perInst = field(profile, "per_inst");
        const instRows = perInst && perInst.isLst && perInst.isLst() ? [...perInst.js] : [];
        if (instRows.length) {
            section("per instruction");
            box.appendChild(tableOf(["instruction", "monad in", "coeff in", "monad out", "coeff out", "time (ms)"],
                instRows.map((row) => [
                    uriLink(String(field(row, "name") || "?"), String(field(row, "name") || "?")),
                    num(field(row, "monad_in")), num(field(row, "c_in")),
                    num(field(row, "monad_out")), num(field(row, "c_out")),
                    ms(num(field(row, "time")))
                ])));
        }

        /* flow and cache: one line each */
        const flow = field(profile, "flow");
        if (flow) {
            section("flow");
            box.appendChild(node("div", "prof-note",
                "monads " + (num(field(flow, "monads")) ?? "—")
                + " · coeff-sum " + (num(field(flow, "c_sum")) ?? "—")
                + " · compression " + (num(field(flow, "compression")) ?? "—")
                + " · processors " + (num(field(flow, "processors")) ?? "—")));
        }
        const cache = field(profile, "cache");
        if (cache) {
            section("cache");
            const hit = num(field(cache, "hit_rate"));
            box.appendChild(node("div", "prof-note",
                "hits " + (num(field(cache, "hits")) ?? "—")
                + " · misses " + (num(field(cache, "misses")) ?? "—")
                + " · hit rate " + (hit == null ? "—" : (hit * 100).toFixed(1) + "%")));
        }

        /* the machine's own rendering, exactly the text the console's `>>format` prints —
           asked for, not fetched on open: one more run of the profiler for a table the
           panel already draws is the last thing a busy machine needs */
        section("format");
        const formatBox = node("pre", "prof-format", "");
        formatBox.hidden = true;
        const formatBtn = node("button", "ghost", "format");
        formatBtn.type = "button";
        formatBtn.title = "the machine's own text table (>>format)";
        formatBtn.addEventListener("click", async () => {
            formatBtn.disabled = true;
            formatBtn.textContent = "formatting…";
            try {
                const text = String((await read(env.vid ? deref(env.vid) + ">>format" : source + ">>format", 1)) || "").trim();
                const value = parse(text);
                formatBox.textContent = value && value.isStr && value.isStr() ? value.js : text;
                formatBox.hidden = false;
                formatBtn.remove();
            } catch (problem) {
                formatBox.textContent = "no formatted table: " + (problem && problem.message ? problem.message : problem);
                formatBox.hidden = false;
                formatBtn.disabled = false;
                formatBtn.textContent = "format";
            }
        });
        box.appendChild(formatBtn);
        box.appendChild(formatBox);
        note.remove();
        /* the snapshot's shelf life, counting down in the panel: a profile is a moment,
           and the panel reuses it for a few seconds so close/reopen costs nothing */
        const stamp = PROFILE_RECENT.get(cacheKey);
        if (stamp) {
            const shelf = node("div", "prof-note prof-shelf", "");
            box.insertBefore(shelf, box.firstChild);
            const paint = () => {
                const left = Math.max(0, Math.ceil((PROFILE_TTL - (Date.now() - stamp.at)) / 1000));
                shelf.textContent = left > 0
                    ? "snapshot · reusable for " + left + " s"
                    : "snapshot expired — reopening reads a fresh profile";
                if (left <= 0) clearInterval(tick);
            };
            const tick = setInterval(paint, 1000);
            /* never the reason a node test run (or a closed tab) stays alive */
            if (tick && typeof tick.unref === "function") tick.unref();
            paint();
        }
    }

    async function mcpClientPanel(env, api) {
        const box = node("div", "mpanel mcp-panel");
        const note = node("div", "mpanel-empty", "reading the client …");
        box.appendChild(note);
        /* the client is read by ADDRESS when the card has one, else the expression the
           card was opened with constructs it (how a server's handler opens this card) */
        const source = env.vid ? deref(env.vid) : String(env.expr || env.raw || "").trim();
        if (!source) {
            note.textContent = "no client to read";
            return box;
        }
        const field = (rec, name) => (rec ? rec.at(name).orElse(null) : null);
        let client = null;
        try {
            const text = String((await api.mtron(source)) || "").trim();
            const value = parse(text);
            client = value && value.isRec && value.isRec() ? value
                : (value ? [...value.stream()].find((m) => m.isRec()) || null : null);
        } catch (problem) {
            note.textContent = "cannot read the client: " + (problem && problem.message ? problem.message : problem);
            return box;
        }
        if (!client) {
            note.textContent = "no client at " + source;
            return box;
        }
        note.remove();

        const head = node("div", "mcp-head");
        const dot = node("span", "mcp-dot");
        const state = field(client, "status");
        const up = state && state.isBool && state.isBool() ? !!state.js : true;
        dot.classList.add(up ? "up" : "bad");
        dot.title = up ? "the client's health check answers" : "the client's health check does not answer";
        head.appendChild(dot);
        const host = field(client, "host");
        let address = env.vid ? String(env.vid) : "";
        head.appendChild(node("span", "mcp-title", address || "mcp client"));
        if (host) head.appendChild(node("span", "mcp-host", String(host)));
        box.appendChild(head);
        /* A TOOL IS CALLED THROUGH THE CLIENT'S ADDRESS (docs/skills: mcp_client tool
           invocation is `/usr/ai/mcp/a/tool/<name>/inst(args)`), so a client that only
           exists as an expression is written to one address, once, on the first call.
           The write is a REFERENCE (`.to(<uri>)`): `@` only anchors a value to a name
           and writes nothing, so `…@/usr/ai/mcp/<name>` left the address empty and the
           first call answered `unable to locate inst-f`. */
        const connect = async () => {
            if (address) return address;
            const name = String(host || "client").replace(/^[a-z]+:\/\//i, "").replace(/[^A-Za-z0-9.]+/g, "-");
            address = "/usr/ai/mcp/" + name;
            await api.mtron(source + ".to(" + address + ")");
            head.querySelector(".mcp-title").textContent = address;
            return address;
        };

        /* tools: one collapsible row each, with an input per parameter the tool announced */
        const tools = field(client, "tool");
        const toolsBox = node("div", "mcp-tools");
        const entries = tools && tools.isRec && tools.isRec() ? [...tools.js] : [];
        toolsBox.appendChild(node("div", "mcp-sec", "tools · " + entries.length));
        if (!entries.length) toolsBox.appendChild(node("div", "mpanel-empty", "this client announced no tools"));
        entries.forEach(([key, spec]) => {
            const name = key.toString();
            const desc = field(spec, "desc");
            const row = document.createElement("details");
            row.className = "mcp-tool";
            const summary = document.createElement("summary");
            summary.className = "mcp-tool-row";
            summary.appendChild(node("span", "mcp-tool-name", name));
            if (desc) summary.appendChild(node("span", "mcp-tool-desc", String(desc)));
            row.appendChild(summary);
            const body = node("div", "mcp-tool-body");
            row.appendChild(body);
            /* the parameter rec: name => description (the server's own words) */
            const params = field(spec, "arg");
            const names = params && params.isRec && params.isRec() ? [...params.js.keys()].map((k) => k.toString()) : [];
            const inputs = new Map();
            const form = node("form", "mcp-call");
            names.forEach((param) => {
                const wrap = node("label", "mcp-arg");
                wrap.appendChild(node("span", "mcp-arg-name", param));
                const input = document.createElement("input");
                input.type = "text";
                input.className = "mcp-arg-input";
                input.spellcheck = false;
                input.placeholder = String(field(params, param) || "mtron value");
                wrap.appendChild(input);
                inputs.set(param, input);
                form.appendChild(wrap);
            });
            const call = node("button", "primary mcp-call-btn", "call");
            call.type = "submit";
            form.appendChild(call);
            const answer = node("pre", "mcp-answer", "");
            answer.hidden = true;
            body.appendChild(form);
            body.appendChild(answer);
            form.addEventListener("submit", async (ev) => {
                ev.preventDefault();
                /* a tool's instruction declares NAMED arguments (the parameter rec the
                   server announced), so the call passes them by name. each value ships as
                   its mtron TEXT: `code=>'1.plus(2)'`, a quoted str the tool re-reads as a
                   program — a bare `1.plus(2)` would desugar into an inst chain, not the
                   str the tool's code parameter takes. */
                const literal = (value) => "'" + String(value).replace(/\\/g, "\\\\").replace(/'/g, "\\'")
                    .replace(/\n/g, "\\n").replace(/\r/g, "\\r") + "'";
                const named = names
                    .map((param) => [param, String(inputs.get(param).value).trim()])
                    .filter(([, value]) => value !== "")
                    .map(([param, value]) => param + "=>" + literal(value));
                /* the tool is applied ON the client's path — the client is only a transport */
                answer.hidden = false;
                answer.textContent = "calling " + name + " …";
                try {
                    const where = await connect();
                    const expr = where + "/tool/" + name + "/inst(" + named.join(",") + ")";
                    const text = String((await api.mtron(expr)) || "").trim();
                    highlightCode(answer, text || "(no answer)");
                } catch (problem) {
                    answer.textContent = "fail: " + (problem && problem.message ? problem.message : problem);
                }
            });
            toolsBox.appendChild(row);
        });
        box.appendChild(toolsBox);

        /* resources: the client lists its server's resources onto its `resource` rec, so they
           show the way tools do — one row per resource, naming it and its address. */
        const resources = field(client, "resource");
        const resourceEntries = resources && resources.isRec && resources.isRec() ? [...resources.js] : [];
        const resourcesBox = node("div", "mcp-resources");
        resourcesBox.appendChild(node("div", "mcp-sec", "resources · " + resourceEntries.length));
        if (!resourceEntries.length)
            resourcesBox.appendChild(node("div", "mpanel-empty", "this client announced no resources"));
        resourceEntries.forEach(([key, spec]) => {
            const name = field(spec, "name");
            const desc = field(spec, "desc");
            const uriText = field(spec, "uri");
            const label = name && String(name).trim() ? String(name) : String(key);
            const uri = uriText ? String(uriText) : String(key);
            const row = node("div", "mcp-tool mcp-resource");
            const button = document.createElement("button");
            button.type = "button";
            button.className = "mcp-resource-row";
            button.title = "open " + uri;
            button.appendChild(node("span", "mcp-tool-name", label));
            if (desc) button.appendChild(node("span", "mcp-tool-desc", String(desc)));
            button.addEventListener("click", async (ev) => {
                const newTab = !!ev.shiftKey;
                button.disabled = true;
                try {
                    /* the client answers MCP resources/read by the resource's uri; a markdown
                       resource opens its markdown::T card, whose panel lays out the title, the
                       description and the body (converted to html by the machine) */
                    const where = await connect();
                    const expr = where + "/resources/read(uri=>" + angleQuoted(uri) + ")";
                    /* the resource read answers as the lossless json, so a markdown body's own
                       """ runs and newlines do not have to survive the x-mtron reader */
                    let value = null;
                    try {
                        value = await api.evalJson(expr);
                    } catch (ignored) {
                    }
                    const content = value && typeof value === "object" ? value.text : null;
                    const mime = value && typeof value === "object" ? value.mimeType : null;
                    const markdownish = !mime || /markdown/i.test(String(mime)) || /\.md$/i.test(uri);
                    if (typeof content === "string" && markdownish) {
                        api.open({tid: "/m/web/mime/markdown", raw: mtronStringLiteral(content),
                            value: new Str(content, f("str"), null),
                            shortTid: label, expr, view: "panel"}, {newTab});
                    } else {
                        const text = String((await api.mtron(expr)) || "").trim();
                        api.open({raw: text || "no content", shortTid: label, expr, view: "mtron"}, {newTab});
                    }
                } catch (problem) {
                    api.open({raw: "fail: " + (problem && problem.message ? problem.message : problem),
                        shortTid: label, view: "mtron"}, {newTab});
                } finally {
                    button.disabled = false;
                }
            });
            row.appendChild(button);
            resourcesBox.appendChild(row);
        });
        box.appendChild(resourcesBox);

        /* prompts: the SERVER has them, the client does not carry them yet — a placeholder
           that says so, so the shape of the panel is already right when it connects */
        const section = node("div", "mcp-sec", "prompts");
        const pick = document.createElement("select");
        pick.className = "mcp-pick";
        pick.disabled = true;
        pick.title = "mcp_server::[prompt] · not connected to the client yet";
        const option = document.createElement("option");
        option.textContent = "— mcp_server::[prompt] · not connected to the client yet —";
        pick.appendChild(option);
        const line = node("div", "mcp-placeholder");
        line.appendChild(pick);
        box.appendChild(section);
        box.appendChild(line);
        return box;
    }

    register("/m/web/mcp/mcp_client", mcpClientPanel, "mcp_client");

    /* ── markdown::T — a markdown document laid out as the docs site lays it out ──────────────
       the front matter names it (name / description) apart from the body; the body goes through
       the machine's markdown→html converter, then the portal's highlight.js grammars run over
       its fenced code blocks. the html is stripped of scripts and event handlers before it
       enters the page, so a resource from a remote server cannot inject behavior here. */

    function markdownFrontMatter(text) {
        const source = String(text == null ? "" : text).replace(/^\uFEFF/, "");
        const open = /^---[ \t]*\r?\n/.exec(source);
        if (!open) return {title: "", description: "", body: source};
        const rest = source.slice(open[0].length);
        const close = /(^|\r?\n)---[ \t]*(?:\r?\n|$)/.exec(rest);
        if (!close) return {title: "", description: "", body: source};
        const block = rest.slice(0, close.index);
        const body = rest.slice(close.index + close[0].length).replace(/^\s+/, "");
        const fields = {};
        const lines = block.split(/\r?\n/);
        for (let i = 0; i < lines.length; i += 1) {
            const match = /^([A-Za-z0-9_-]+):(?:[ \t]+(.*))?$/.exec(lines[i]);
            if (!match) continue;
            const key = match[1].toLowerCase();
            let value = (match[2] || "").trim();
            if (/^[|>][+-]?$/.test(value)) {
                const folded = value[0] === ">";
                const blockLines = [];
                let j = i + 1;
                while (j < lines.length && (/^[ \t]+\S/.test(lines[j]) || lines[j].trim() === "")) {
                    blockLines.push(lines[j]);
                    j += 1;
                }
                i = j - 1;
                const indents = blockLines.filter((line) => line.trim())
                    .map((line) => line.match(/^[ \t]*/)[0].length);
                const indent = indents.length ? Math.min(...indents) : 0;
                const clean = blockLines.map((line) => line.trim() ? line.slice(indent) : "");
                if (!folded) {
                    value = clean.join("\n").trim();
                } else {
                    const paragraphs = [];
                    let joined = [];
                    clean.forEach((line) => {
                        if (!line.trim()) {
                            if (joined.length) {
                                paragraphs.push(joined.join(" "));
                                joined = [];
                            }
                        } else {
                            joined.push(line.trim());
                        }
                    });
                    if (joined.length) paragraphs.push(joined.join(" "));
                    value = paragraphs.join("\n");
                }
            } else {
                value = value.replace(/^(["'])([\s\S]*)\1$/, "$2");
            }
            fields[key] = value;
        }
        return {title: fields.name || fields.title || "",
            description: fields.description || fields.desc || "", body: body};
    }

    /* a str literal the portal's JS reader reads back: escaping carries newlines and both quotes,
       so a markdown document holding its own """ runs cannot close the literal early. (The
       machine's string reader does not decode \n escapes; conversion uses quote's real newlines.) */
    function mtronStringLiteral(text) {
        return "'" + String(text).replace(/\\/g, "\\\\").replace(/'/g, "\\'")
            .replace(/\n/g, "\\n").replace(/\r/g, "\\r").replace(/\t/g, "\\t") + "'";
    }

    function markdownFirstHeading(body) {
        const heading = /^#{1,6}[ \t]+(.+?)[ \t]*#*[ \t]*$/m.exec(String(body || ""));
        return heading ? heading[1].trim() : "";
    }

    async function markdownText(env, api) {
        if (env && env.value && env.value.isStr && env.value.isStr())
            return String(env.value.js == null ? "" : env.value.js);
        if (env && env.vid && api && typeof api.json === "function") {
            try {
                const value = await api.json();
                if (typeof value === "string") return value;
            } catch (ignored) {
            }
        }
        const raw = env && env.raw != null ? String(env.raw) : "";
        if (!raw) return "";
        try {
            const parsed = parse(raw);
            if (parsed && parsed.isStr && parsed.isStr()) return String(parsed.js == null ? "" : parsed.js);
        } catch (ignored) {
        }
        return raw;
    }

    /* the machine's html is markup, not script: dangerous elements go, then event handlers and
       script-bearing urls go, before any node reaches the page */
    function markdownMountHtml(container, html) {
        const template = document.createElement("template");
        if (template && "content" in template) {
            template.innerHTML = html;
            const content = template.content;
            content.querySelectorAll("script,style,iframe,object,embed,link,meta,form,button,textarea,select,base")
                .forEach((el) => el.remove());
            content.querySelectorAll("input").forEach((el) => {
                if (String(el.getAttribute("type") || "").toLowerCase() !== "checkbox") el.remove();
            });
            content.querySelectorAll("*").forEach((el) => {
                [...el.attributes].forEach((attr) => {
                    const name = attr.name.toLowerCase();
                    const value = String(attr.value || "").trim();
                    if (name.startsWith("on") || name === "style" || name === "srcdoc") {
                        el.removeAttribute(attr.name);
                    } else if ((name === "href" || name === "src" || name === "xlink:href")
                            && /^(?:javascript:|vbscript:|data:text\/html|data:image\/svg\+xml)/i.test(value)) {
                        el.removeAttribute(attr.name);
                    }
                });
            });
            while (content.firstChild) container.appendChild(content.firstChild);
        } else {
            container.innerHTML = html;
        }
    }

    function highlightMarkdownCode(root) {
        const hljs = typeof window !== "undefined" ? window.hljs : null;
        if (!hljs || !hljs.getLanguage || !root || !root.querySelectorAll) return;
        root.querySelectorAll("pre code").forEach((code) => {
            if (!code.classList || code.classList.contains("hljs")) return;
            const match = /(?:^|\s)language-([A-Za-z0-9_+-]+)/.exec(String(code.className || ""));
            if (!match) return;
            const language = match[1].toLowerCase();
            if (language === "none" || language === "text" || !hljs.getLanguage(language)) return;
            try {
                code.innerHTML = hljs.highlight(code.textContent, {language, ignoreIllegals: true}).value;
                code.classList.add("hljs");
            } catch (ignored) {
            }
        });
        root.querySelectorAll("code:not([class])").forEach((code) => {
            if (code.parentElement && code.parentElement.tagName === "PRE") return;
            if (!hljs.getLanguage("mtron") || (code.classList && code.classList.contains("hljs"))) return;
            try {
                code.innerHTML = hljs.highlight(code.textContent, {language: "mtron", ignoreIllegals: true}).value;
                code.classList.add("hljs");
            } catch (ignored) {
            }
        });
    }

    async function markdownPanel(env, api) {
        const box = node("div", "mpanel md-panel");
        const text = await markdownText(env, api);
        const parsed = markdownFrontMatter(text);
        const heading = parsed.title
            || (env && env.shortTid ? String(env.shortTid) : "")
            || markdownFirstHeading(parsed.body);
        if (heading || parsed.description) {
            const head = node("div", "md-head");
            if (heading) head.appendChild(node("h2", "md-title", heading));
            if (parsed.description) head.appendChild(node("p", "md-desc", parsed.description));
            box.appendChild(head);
        }
        if (!parsed.body.trim()) {
            if (!box.childElementCount) box.appendChild(node("div", "mpanel-empty", "empty markdown document"));
            return box;
        }
        const body = node("div", "md-body");
        box.appendChild(body);
        let html = "";
        try {
            /* the lossless json answer, not x-mtron: a markdown doc carries its own """ runs and
               newlines, which the x-mtron reader may not read back. the body is a typed
               markdown literal, not .as(markdown::T): at a moved frame that cast also matches
               the llm skill reader (markdown -> skill), leaving a skill rec with no html.
               quote() writes the body's real newlines: the machine's reader does not decode \n */
            const value = await api.evalJson("markdown::" + quote(parsed.body) + ".as(html::T)");
            if (typeof value === "string") html = value;
            else if (value && value.isStr && value.isStr()) html = String(value.js == null ? "" : value.js);
        } catch (ignored) {
        }
        if (html) {
            const fragment = /^\s*<html>\s*<body>([\s\S]*)<\/body>\s*<\/html>\s*$/.exec(html);
            markdownMountHtml(body, fragment ? fragment[1] : html);
            typesetMath(body, html);
            const paintCode = () => highlightMarkdownCode(body);
            paintCode();
            if (api && api.signal && typeof document.addEventListener === "function")
                document.addEventListener("metatron:highlighter", paintCode, {once: true, signal: api.signal});
        } else {
            body.appendChild(node("pre", "md-plain", parsed.body));
        }
        return box;
    }

    register("/m/web/mime/markdown", markdownPanel, "markdown");

    async function tblespacePanel(env, api) {
        const box = node("div", "mpanel tblespace");
        /* the space is read in the machine's own form (application/x-mtron) and taken
           apart with the obj serializer, not a json codec: a read of a space answers a
           STREAM of its instances, and a one-instance stream comes back as the instance
           itself, so the pattern is a field of the rec we hold either way. */
        let data = "";
        try {
            if (!env.vid) throw new Error("no address");
            const text = String((await api.mtron(deref(env.vid))) || "").trim();
            const value = parse(text);
            const members = value ? [...value.stream()] : [];
            const patternKey = (rec) => rec && rec.isRec && rec.isRec()
                && [...rec.js.keys()].find((key) => key.toString() === "pattern");
            const space = members.find((rec) => patternKey(rec) !== undefined) || members[0] || null;
            const pattern = space ? space.at("pattern").orElse(null) : null;
            data = pattern ? String(pattern).replace(/\/#.*$/, "").replace(/\/+$/, "") : "";
        } catch (ignored) { }
        if (!data) {
            box.appendChild(node("div", "mpanel-empty", "no table path"));
            return box;
        }

        const pick = document.createElement("select");
        pick.className = "tble-pick";
        pick.appendChild(new Option("choose a table…", ""));
        const grid = node("div", "tble-grid");
        grid.appendChild(spinner("discovering tables…"));
        try {
            const schemaText = await api.mtron(deref(f(data).extend("+/")));
            const tables = schemaTableNames(schemaText);
            grid.textContent = "";
            tables.forEach((name) => pick.appendChild(new Option(name, name)));
            grid.appendChild(node("div", "tble-empty", tables.length ? "pick a table" : "no tables"));
        } catch (problem) {
            grid.textContent = "";
            grid.appendChild(node("div", "tble-empty", "cannot read schema: " + (problem && problem.message ? problem.message : problem)));
        }
        /* PAGING: a table read is a stream, and `.range(offset, count)` takes a window of
           it — offset is the index of the first row, count how many to take. the pager
           stays hidden until a table is picked, and hides again for a hand-written
           expression (it no longer describes what the grid shows). */
        const page = {name: null, offset: 0, size: 10, count: 0, last: true};
        const pager = node("div", "tble-pager");
        const prevPage = node("button", "ghost tble-page", "\u2039");
        prevPage.type = "button";
        prevPage.title = "previous rows";
        const pageLabel = node("span", "tble-page-label", "");
        const nextPage = node("button", "ghost tble-page", "\u203a");
        nextPage.type = "button";
        nextPage.title = "next rows";
        const pageSize = document.createElement("select");
        pageSize.className = "tble-page-size";
        pageSize.title = "rows per page";
        [10, 25, 50, 100].forEach((count) => pageSize.appendChild(new Option(String(count), String(count))));
        pageSize.value = String(page.size);
        pager.appendChild(prevPage);
        pager.appendChild(pageLabel);
        pager.appendChild(nextPage);
        pager.appendChild(pageSize);
        pager.hidden = true;

        function paintPager() {
            if (!page.name) {
                pageLabel.textContent = "";
            } else if (page.count) {
                pageLabel.textContent = "rows " + (page.offset + 1) + "\u2013" + (page.offset + page.count);
            } else {
                pageLabel.textContent = "no rows at " + page.offset;
            }
            prevPage.disabled = !page.name || page.offset <= 0;
            nextPage.disabled = !page.name || page.last;
        }

        box.appendChild(pick);
        box.appendChild(pager);
        box.appendChild(grid);

        /* the mtron expression bar — pre-filled with the read that populated the
           grid; edit + Enter re-evaluates it (filter, delete, insert, drop, …). */
        const expr = document.createElement("input");
        expr.type = "text";
        expr.className = "tble-expr";
        expr.spellcheck = false;
        expr.autocomplete = "off";
        expr.placeholder = "mtron — e.g. *<path>/<table>/+";
        box.appendChild(expr);

        /* one cell: an auto-at reference becomes a clickable button (opens the
           popup, where it can be pinned); an array is its elements in a row; a
           plain value is text. */
        /* the vid a cell opens: a uri's path, or an !@/!* auto-reference's target. */
        function refVid(obj) {
            if (obj == null) return null;
            if (obj.isUri && obj.isUri()) {
                /* a plain uri is a reference; a refined uri (datetime, …) is a
                   scalar value, not a target to open */
                if (obj.isBaseTid && !obj.isBaseTid()) return null;
                return obj.js.toString();
            }
            if (obj.isInst && obj.isInst()) {
                const text = String(write(obj)).trim();
                const m = /^![@*]\s*(.+)$/.exec(text);
                if (!m) return null;
                let t = m[1].trim();
                if (t.charAt(0) === "<" && t.charAt(t.length - 1) === ">") t = t.slice(1, -1);
                return t;
            }
            return null;
        }

        /* the display text of a cell value — scalars plain, uri unbracketed,
           poly compact via the faithful serializer. */
        function cellText(obj) {
            if (obj == null || (obj.isNoObj && obj.isNoObj())) return "noobj";
            if ((obj.isInt && obj.isInt()) || (obj.isReal && obj.isReal()) || (obj.isBool && obj.isBool())) return String(obj.js);
            if (obj.isStr && obj.isStr()) return obj.js;
            if (obj.isUri && obj.isUri()) {
                if (obj.isBaseTid && !obj.isBaseTid()) return write(obj);
                return obj.js.toString();
            }
            if (obj.isBytes && obj.isBytes()) return "0x" + Array.from(obj.js).map((b) => b.toString(16).padStart(2, "0")).join("");
            const s = write(obj);
            return s.length > 150 ? s.slice(0, 149) + "…" : s;
        }

        function renderCell(obj) {
            if (obj == null || (obj.isNoObj && obj.isNoObj())) return document.createTextNode("noobj");
            if (obj.isLst && obj.isLst()) {
                const span = node("span", "tble-cell");
                obj.js.forEach((item, i) => {
                    if (i) span.appendChild(document.createTextNode(" · "));
                    span.appendChild(renderCell(item));
                });
                return span;
            }
            const vid = refVid(obj);
            if (vid) {
                let label = vid.split("/").pop() || vid;
                let title = vid;
                if (obj.isInst && obj.isInst()) {
                    const ref = String(write(obj)).trim();
                    label = ref.slice(0, 2) + label;
                    title = ref;
                }
                const b = node("button", "tble-ref", label);
                b.type = "button";
                b.title = title + " · click to open · shift-click for a new tab · alt-click for ?docq";
                b.addEventListener("click", (ev) => {
                    if (ev.altKey) {
                        api.open({ vid: vid + "?docq", shortTid: "docs" });
                    } else {
                        api.open({ vid: vid, raw: write(obj) });
                    }
                });
                return b;
            }
            const span = node("span", "tble-cell tble-plain");
            span.textContent = cellText(obj);
            span.title = "click to inspect";
            span.addEventListener("click", () => openCell(obj));
            return span;
        }

        /* a cell opens its value as an obj modal: a uri opens the obj at that vid;
           a plain value opens its raw value with its tid (e.g. /m/str). */
        function openCell(obj) {
            if (obj == null || (obj.isNoObj && obj.isNoObj())) {
                api.open({raw: "noobj"});
                return;
            }
            const vid = refVid(obj);
            if (vid) {
                api.open({vid: vid, raw: write(obj)});
                return;
            }
            const tid = obj.tid ? String(obj.tid) : null;
            const path = tid ? "/m/" + tid : null;
            api.open({raw: write(obj), shortTid: path ? "value " + path : "value"});
        }

        function renderGrid(result) {
            let rows = null;
            if (result && result.isLst && result.isLst())
                rows = result.js;
            else if (result && result.isRec && result.isRec())
                rows = [result];
            if (!rows || !rows.length) {
                grid.textContent = "";
                grid.appendChild(node("div", "tble-empty", result == null || (result.isNoObj && result.isNoObj()) ? "noobj" : cellText(result)));
                return;
            }
            const columns = [...rows[0].js.keys()].map((k) => k.toString());
            const table = node("table", "tble-sheet");
            const thead = document.createElement("thead");
            const hr = document.createElement("tr");
            hr.appendChild(node("th", "tble-idx", "#"));
            columns.forEach((col) => hr.appendChild(node("th", "", col)));
            thead.appendChild(hr);
            table.appendChild(thead);
            const tbody = document.createElement("tbody");
            rows.forEach((row, idx) => {
                const cells = new Map([...row.js.entries()].map(([k, v]) => [k.toString(), v]));
                const tr = document.createElement("tr");
                tr.appendChild(node("td", "tble-idx", String(idx + 1)));
                columns.forEach((col) => {
                    const td = document.createElement("td");
                    td.appendChild(renderCell(cells.get(col) || null));
                    tr.appendChild(td);
                });
                tbody.appendChild(tr);
            });
            table.appendChild(tbody);
            grid.textContent = "";
            grid.appendChild(table);
        }

        async function runExpr(source) {
            source = String(source == null ? "" : source).trim();
            if (!source) return;
            grid.textContent = "";
            grid.appendChild(spinner("loading…"));
            let result;
            let raw = null;
            try {
                raw = await api.mtron(source);
                /* the x-mtron answer is already the machine's text: it is read, never
                   unwrapped from another codec */
                const text = String(raw == null ? "" : raw).trim();
                if (!text) throw new Error("no answer");
                result = parse(text);
            } catch (problem) {
                grid.textContent = "";
                const detail = raw == null ? "null" : String(raw).slice(0, 120);
                grid.appendChild(node("div", "tble-empty", String(problem && problem.message ? problem.message : problem) + " — raw: " + detail));
                return;
            }
            /* the pager's idea of the end: a page shorter than the page size is the last */
            page.count = result && result.isLst && result.isLst() ? result.js.length
                : (result && result.isRec && result.isRec() ? 1 : 0);
            page.last = page.count < page.size;
            paintPager();
            renderGrid(result);
        }

        /* one table, one window of it: the range is the read's own suffix */
        function loadTable(name, offset) {
            page.name = name;
            page.offset = Math.max(0, Number(offset) || 0);
            const source = deref(f(data).extend(name).extend("+")) + ".range(" + page.offset + "," + page.size + ")";
            expr.value = source;
            pager.hidden = false;
            paintPager();
            runExpr(source);
        }

        prevPage.addEventListener("click", () => {
            if (page.name) loadTable(page.name, Math.max(0, page.offset - page.size));
        });
        nextPage.addEventListener("click", () => {
            if (page.name) loadTable(page.name, page.offset + page.size);
        });
        pageSize.addEventListener("change", () => {
            page.size = Number(pageSize.value) || 10;
            if (page.name) loadTable(page.name, 0);
        });

        expr.addEventListener("keydown", (ev) => {
            if (ev.key === "Enter") {
                ev.preventDefault();
                /* a hand-written read is its own view: the pager would be lying */
                page.name = null;
                pager.hidden = true;
                paintPager();
                runExpr(expr.value);
            }
        });

        pick.addEventListener("change", () => { if (pick.value) loadTable(pick.value, 0); });
        return box;
    }

    register("/m/db/tble/space/tblespace", tblespacePanel);
    /* a table space is a space: its card grows the same [graph] tab */
    tblespacePanel.views = {graph: spaceGraphPanel};

    /* ── type::T — a type's definition: its refinement, desc, predicate,
       constructor and examples. the ?docq data is read field-by-field with
       >> projections, so nothing here parses the doc rec. the predicate's
       fields come from the serializer: parse the isa([…]) code and read its
       rec argument — key (fURI) and the field's type, written back to text. */
    function predicateFields(code) {
        if (!code || code === "noobj") return [];
        const inst = parse(code);
        if (!inst || !inst.isInst()) return [];
        const rec = inst.arg(0);
        if (!rec || !rec.isRec()) return [];
        return [...rec.js.entries()].map(([k, v]) => ({key: k.toString(), type: write(v)}));
    }

    /* highlight code text with the mtron grammar, plain text when hljs is absent */
    function highlightCode(el, text) {
        if (window.hljs && window.hljs.getLanguage && window.hljs.getLanguage("mtron")) {
            try {
                el.innerHTML = window.hljs.highlight(text, {language: "mtron", ignoreIllegals: true}).value;
                typesetMath(el, text);
                return;
            } catch (ignored) { }
        }
        el.textContent = text;
        typesetMath(el, text);
    }

    /* the four presentation forms by name, parallel to FORMS */
    const FORM_LABELS = ["full", "short", "typed", "bare"];
    function formLabel(form) {
        const i = FORMS.indexOf(form);
        return i >= 0 ? FORM_LABELS[i] : FORM_LABELS[0];
    }

    /* render code/signature text in one of the FORMS. no gesture here — the
       toggle is an explicit control (shift/alt/ctrl clicks are the browser's on
       selectable text), so a caller cycles the form itself and re-renders. */
    function paintCode(el, text, form) {
        let shown = String(text == null ? "" : text);
        try { shown = writeCodeForm(shown, form || FORMS[2]); } catch (ignored) { }
        highlightCode(el, shown);
    }

    function paintSig(el, text) {
        /* PLAIN, NOT HIGHLIGHTED: a signature is a uri — `name?rng=…&args=[…]` — and the
           mtron grammar's regexes do not terminate on those spellings (the renderer
           crashed on the [rewrite] click, whose table is 23 of them). the cell reads the
           same in the mono font, and the full signature is its title. */
        el.textContent = String(text == null ? "" : text);
    }

    register("type", async function (env, api) {
        const box = node("div", "mpanel type-panel");
        const vid = String((env && env.vid) || "").trim();
        if (!vid) { box.appendChild(node("div", "mpanel-empty", "no type address")); return box; }

        const [decon, doc] = await Promise.all([
            (api && api.evalJson ? api.evalJson(deref(vid) + ".as(rec::T)") : Promise.resolve(null)).catch(() => null),
            (api && api.evalJson ? api.evalJson(deref(f(vid).q("docq", "")) + ".-<[>>desc,>>args.>-.as(lst::T).>-[,],>>example]") : Promise.resolve(null)).catch(() => null)
        ]);

        const refined = decon && decon.tid ? String(decon.tid).trim() : "";
        const fullVid = decon && decon.vid ? String(decon.vid).trim() : "";
        if (fullVid && api && api.at) api.at(fullVid);
        const ctorText = decon && decon.ctor ? String(decon.ctor).trim() : "";
        const predCode = decon && decon.pred && decon.pred.code ? String(decon.pred.code) : "";
        const predicate = predicateFields(predCode);
        const desc = Array.isArray(doc) ? String(doc[0] == null ? "" : doc[0]).trim() : "";
        const argPairs = Array.isArray(doc) && Array.isArray(doc[1]) ? doc[1] : [];
        const examples = Array.isArray(doc) && Array.isArray(doc[2]) ? doc[2] : [];
        const name = String(vid.split("/").pop() || vid);

        const head = node("div", "type-head");
        head.appendChild(node("span", "type-title", name + "::T"));
        if (refined && refined !== name) {
            head.appendChild(node("span", "type-refines", "refines"));
            const ref = node("button", "type-refines-link", refined);
            ref.type = "button";
            ref.title = "open " + refined;
            ref.addEventListener("click", () => {
                if (api && api.open)
                    api.open({isType: true, vid: refined, raw: refined, shortTid: refined.split("/").pop() || refined});
            });
            head.appendChild(ref);
        }
        box.appendChild(head);

        if (desc && desc !== "noobj") {
            const p = node("p", "type-desc", desc);
            typesetMath(p, desc);
            box.appendChild(p);
        }

        if (predicate.length) {
            box.appendChild(node("div", "type-section", "predicate"));
            const table = node("table", "type-pred");
            const tbody = document.createElement("tbody");
            predicate.forEach((field) => {
                const tr = document.createElement("tr");
                const kd = node("td", "type-pred-key", "");
                paintSig(kd, field.key);
                const td = node("td", "type-pred-type", "");
                paintSig(td, field.type);
                const dd = node("td", "type-pred-desc", "");
                const pair = argPairs.find((p) => Array.isArray(p) && String(p[0]) === field.key);
                dd.textContent = pair && pair.length > 1 ? String(pair[1]) : "";
                tr.appendChild(kd);
                tr.appendChild(td);
                tr.appendChild(dd);
                tbody.appendChild(tr);
            });
            table.appendChild(tbody);
            box.appendChild(table);
        }

        if (ctorText && ctorText !== "noobj") {
            box.appendChild(node("div", "type-section", "constructor"));
            const ctor = node("pre", "type-ctor", "");
            paintSig(ctor, ctorText);
            box.appendChild(ctor);
        }

        if (examples.length) {
            box.appendChild(node("div", "type-section", "example(s)"));
            const ul = node("ul", "type-examples");
            examples.forEach((ex) => {
                const li = document.createElement("li");
                paintSig(li, String(ex));
                ul.appendChild(li);
            });
            box.appendChild(ul);
        }

        return box;
    });

    /* ── docs::T — the documentation attached to an obj (?docq). read the same
       ?docq answer as JSON (desc/dom/rng are str, args a rec of key=>str, example
       a lst of str) and lay it out like the type card's doc half. */
    register("docs", async function (env, api) {
        const box = node("div", "mpanel docs-panel");
        const expr = String((env && env.expr) || "").trim();
        if (!expr) { box.appendChild(node("div", "mpanel-empty", "no doc read")); return box; }

        /* x-mtron is the model (convention 14). the card usually carries the ?docq
           answer already, so prefer it; only a bare expr costs a read. the parsed
           rec is flattened into the same shape the JSON codec used to answer, so
           the layout below is unchanged. */
        let clean = String((env && env.raw) || "").replace(/\u001b\[[0-9;?]*[ -/]*[@-~]/g, "").trim();
        if (!clean && env && env.expr) {
            const text = await (api && api.mtron ? api.mtron(env.expr) : Promise.resolve("")).catch(() => "");
            clean = String(text == null ? "" : text).replace(/\u001b\[[0-9;?]*[ -/]*[@-~]/g, "").trim();
        }
        if (!clean || clean === "noobj") { box.appendChild(node("div", "mpanel-empty", "no documentation")); return box; }

        const flat = (obj) => {
            if (!obj || obj.isNoObj()) return "";
            if (obj.isStr()) return obj.js;
            if (obj.isUri()) return obj.js.toString();
            return write(obj);
        };
        const parsed = parse(clean);
        const doc = parsed.isRec() ? Object.fromEntries([...parsed.js.entries()].map(([k, v]) => {
            if (v.isRec()) return [k.toString(), Object.fromEntries([...v.js.entries()].map(([k2, v2]) => [k2.toString(), flat(v2)]))];
            if (v.isLst()) return [k.toString(), v.js.map(flat)];
            return [k.toString(), flat(v)];
        })) : null;
        if (!doc || typeof doc !== "object") { box.appendChild(node("div", "mpanel-empty", "no documentation")); return box; }

        const desc = doc.desc != null ? String(doc.desc).trim() : "";
        if (desc && desc !== "noobj") {
            const p = node("p", "docs-desc", desc);
            typesetMath(p, desc);
            box.appendChild(p);
        }

        const dom = doc.dom != null ? String(doc.dom).trim() : "";
        const rng = doc.rng != null ? String(doc.rng).trim() : "";
        if (dom || rng) {
            const sig = node("div", "docs-sig");
            if (dom) sig.appendChild(node("span", "docs-sig-dom", dom));
            if (dom && rng) sig.appendChild(node("span", "docs-sig-arrow", "<="));
            if (rng) sig.appendChild(node("span", "docs-sig-rng", rng));
            box.appendChild(sig);
        }

        if (doc.args && typeof doc.args === "object") {
            const entries = Object.entries(doc.args);
            if (entries.length) {
                box.appendChild(node("div", "type-section", "arguments"));
                const table = node("table", "type-pred");
                const tbody = document.createElement("tbody");
                entries.forEach(([key, value]) => {
                    const tr = document.createElement("tr");
                    const kd = node("td", "type-pred-key", "");
                    paintSig(kd, key);
                    const dd = node("td", "type-pred-desc", String(value == null ? "" : value));
                    tr.appendChild(kd);
                    tr.appendChild(dd);
                    tbody.appendChild(tr);
                });
                table.appendChild(tbody);
                box.appendChild(table);
            }
        }

        if (Array.isArray(doc.example) && doc.example.length) {
            box.appendChild(node("div", "type-section", "example(s)"));
            const ul = node("ul", "type-examples");
            doc.example.forEach((ex) => {
                const li = document.createElement("li");
                paintSig(li, String(ex));
                ul.appendChild(li);
            });
            box.appendChild(ul);
        }

        return box;
    });

    /* ── decs::T — the algebraic declaration attached to an obj (?decq). the
       facets are obj/theory/law/inverse/…, each holding a type or code, so they
       are read as x-mtron (not JSON, which drops type values) and split on the
       rec's top-level arrows. */
    register("decs", async function (env, api) {
        const box = node("div", "mpanel decs-panel");
        /* the raw ?decq answer is already on the card (env.raw, read by showRead);
           re-reading env.expr here is a second round-trip, so prefer the raw text */
        let clean = String((env && env.raw) || "").replace(/\u001b\[[0-9;?]*[ -/]*[@-~]/g, "").trim();
        if (!clean && env && env.expr) {
            const text = await (api && api.mtron ? api.mtron(env.expr) : Promise.resolve("")).catch(() => "");
            clean = String(text == null ? "" : text).replace(/\u001b\[[0-9;?]*[ -/]*[@-~]/g, "").trim();
        }
        if (!clean || clean === "noobj") { box.appendChild(node("div", "mpanel-empty", "no declaration")); return box; }

        const decs = parse(clean);
        if (!decs.isRec()) {
            /* not a rec of key=>value facets — a type can be its own decs —
               so show the declaration as-is */
            const raw = node("pre", "type-ctor", "");
            paintSig(raw, clean);
            box.appendChild(raw);
            return box;
        }

        /* browse like the web: evaluate an expression, parse its envelope, and open
           the result as a fresh modal obj card. every uri — key, tid, or leaf value —
           routes through this */
        const browse = (expr) => {
            (api && api.mtron ? api.mtron(expr) : Promise.resolve(""))
                .then((text) => {
                    const clean = String(text == null ? "" : text).replace(/\u001b\[[0-9;?]*[ -/]*[@-~]/g, "").trim();
                    if (!clean) return;
                    const env = Object.assign({raw: clean, expr: expr}, envelope(clean) || {shortTid: expr.split("/").pop() || expr});
                    if (api && api.open) api.open(env);
                }).catch(() => { });
        };

        /* render the rec tree recursively: one key per line, nested recs indented,
           a typed rec's tid beside its key. every uri is a clickable button */
        const render = (parent, obj, depth) => {
            const items = obj.isRec() ? [...obj.js.entries()] : obj.js.map((v, i) => [f(String(i)), v]);
            for (const [k, v] of items) {
                const row = node("div", "decs-row");
                row.style.paddingLeft = (depth * 14) + "px";
                /* toElement makes the button but not its text — set it, like
                   mtron-dom.js's clickable() does */
                const keyEl = toElement(k, (uri) => browse(String(uri)), "obj-link decs-key");
                keyEl.textContent = k.toString();
                row.appendChild(keyEl);
                if (v.isRec() || v.isLst()) {
                    if (v.isRec() && v.tid && !v.isBaseTid()) {
                        const tidEl = toElement(v.tid, (uri) => browse(String(uri)), "obj-link decs-tid");
                        tidEl.textContent = v.tid.toString();
                        row.appendChild(tidEl);
                    }
                    parent.appendChild(row);
                    render(parent, v, depth + 1);
                } else {
                    const expr = write(v);
                    const btn = node("button", "decs-val", expr);
                    btn.type = "button";
                    btn.title = "evaluate " + expr;
                    btn.addEventListener("click", () => browse(expr));
                    row.appendChild(btn);
                    parent.appendChild(row);
                }
            }
        };
        render(box, decs, 0);

        return box;
    });

/* ── compiler::T — the machine's lowering axis, source text to code::T ─────
   a tree: parse → resolve (selector/binder) → rewrite. each stage shows the
   code at that point; the rewrite stage lists the registered rewriters, and
   only those whose application changed the resolved code. everything reads
   application/x-mtron and parses it with the serializer — JSON drops tids. */
function compilerPanel(env, api) {
    const box = node("div", "mpanel compiler-panel");

    const form = node("form", "compiler-form");
    const input = document.createElement("input");
    input.type = "text";
    input.className = "compiler-expr";
    input.spellcheck = false;
    input.autocapitalize = "off";
    input.autocomplete = "off";
    /* the compiler's opening example: a chain with a reducer and an identity, so the
       stages show a mapper, a combiner and an id in one compile */
    input.placeholder = "1.plus(2).minus(2).mult(1).id()";
    input.value = "1.plus(2).minus(2).mult(1).id()";
    const runBtn = node("button", "primary compiler-run", "compile");
    runBtn.type = "submit";
    const formBtn = node("button", "ghost compiler-form-btn", formLabel(FULL_FORM));
    formBtn.type = "button";
    formBtn.title = "cycle the code name form (full → short → typed → bare)";
    /* auxiliary: the page's explain mark, not a word — compile is the main action */
    const explainBtn = iconButton("explain", () => {
        const expr = input.value.trim();
        if (!expr) return;
        /* the panel reads env.expr, so it is handed the explain chain */
        api.open({tid: "/m/report/explain_report", vid: null, raw: "", shortTid: "explain_report", expr: expr + ".explain()"});
    });
    explainBtn.disabled = true;
    explainBtn.classList.add("compiler-explain");
    /* the same chain, timed: the profile mark joins the explain mark, and the panel it
       opens behaves the same way (read the rec, table by table, plus `>>format`) */
    const profileBtn = iconButton("profile", () => {
        const expr = input.value.trim();
        if (!expr) return;
        api.open({tid: "/m/report/profile_report", vid: null, raw: "", shortTid: "profile_report", expr: expr + ".profile()"});
    });
    if (profileBtn) {
        profileBtn.disabled = true;
        profileBtn.classList.add("compiler-profile");
    }
    form.appendChild(input);
    form.appendChild(formBtn);
    form.appendChild(runBtn);
    form.appendChild(explainBtn);
    if (profileBtn) form.appendChild(profileBtn);
    box.appendChild(form);

    /* WHICH COMPONENTS THIS MACHINE COMPOSES: ~::compiler/process names the parser, rewriter,
       resolver (and its selector/binder) and typer in use — each a rec whose TYPE is
       the implementation (mtron_parser, scoring_resolver, specificity_selector,
       generic_binder, fixpoint_rewriter, typer). shown as a small list above the
       compile tree and echoed beside each stage's rail. */
    const components = node("div", "compiler-components");
    box.appendChild(components);
    const impl = {};
    const componentsReady = (async () => {
        try {
            const text = String((await api.mtron("*<~::compiler/process>")) || "").trim();
            const rec = text ? parse(text) : null;
            const at = (obj, name) => (obj ? obj.at(name).orElse(null) : null);
            const nameOf = (obj) => {
                if (!obj || !obj.tid) return null;
                try {
                    return String(obj.tid.name());
                } catch (ignored) {
                    return null;
                }
            };
            const resolver = at(rec, "resolver");
            /* ONE WRAPPING STRIP, NOT A TWO-COLUMN TABLE: the card is four grid columns
               wide for the code, and a name/impl pair per row left most of that width
               blank. the components flow inline and wrap only when the card is narrow. */
            const base = String((env && env.vid) || "~::compiler").replace(/\/+$/, "");
            /* every pair OPENS the component it names: the modal reads that address and
               shows the rec (mtron/json), the same card any other uri gets */
            const pair = (label, value, sub, path) => {
                const el = node("span", "compiler-component" + (sub ? " sub" : ""));
                el.appendChild(node("span", "compiler-component-name", label));
                el.appendChild(node("span", "compiler-component-impl", value));
                const vid = path ? base + "/process/" + path : null;
                if (vid && api && typeof api.open === "function") {
                    el.classList.add("openable");
                    el.title = "open " + vid;
                    el.addEventListener("click", () => api.open({
                        vid: vid,
                        raw: deref(vid),
                        shortTid: label,
                        expr: deref(vid)
                    }));
                }
                return el;
            };
            const top = (label, value) => {
                if (!value) return false;
                impl[label] = value;
                components.appendChild(pair(label, value, false, label));
                return true;
            };
            const separator = () => {
                if (components.children.length) components.appendChild(node("span", "compiler-sep", "·"));
            };
            top("parser", nameOf(at(rec, "parser")));
            separator();
            top("rewriter", nameOf(at(rec, "rewriter")));
            separator();
            const third = top("resolver", nameOf(resolver));
            /* the resolver's parts sit in one parenthesised group after it */
            const selector = nameOf(at(resolver, "selector"));
            const binder = nameOf(at(resolver, "binder"));
            if (third && (selector || binder)) {
                const group = node("span", "compiler-subgroup");
                group.appendChild(node("span", "compiler-paren", "("));
                if (selector) {
                    impl.selector = selector;
                    group.appendChild(pair("selector", selector, true, "resolver/selector"));
                    if (binder) group.appendChild(node("span", "compiler-sep", "·"));
                }
                if (binder) {
                    impl.binder = binder;
                    group.appendChild(pair("binder", binder, true, "resolver/binder"));
                }
                group.appendChild(node("span", "compiler-paren", ")"));
                components.appendChild(group);
            }
            separator();
            top("typer", nameOf(at(rec, "typer")));
            if (components.lastChild && components.lastChild.classList.contains("compiler-sep"))
                components.lastChild.remove();
        } catch (ignored) {
            /* no composition to show: the tree still compiles */
        }
    })();

    const tree = node("div", "compiler-tree");
    box.appendChild(tree);

    let busy = false;
    let currentForm = FULL_FORM;

    formBtn.addEventListener("click", () => {
        currentForm = nextForm(currentForm);
        formBtn.textContent = formLabel(currentForm);
        Array.from(tree.querySelectorAll(".cnode-code")).forEach((pre) => {
            if (pre.dataset.mtronText != null) paintCode(pre, pre.dataset.mtronText, currentForm);
        });
    });

    /* one mtron expression, read as x-mtron and parsed (never JSON) */
    function evalObj(expr) {
        return api.mtron(expr).then((text) => parse(String(text == null ? "" : text).trim()));
    }

    /* the code::T inside a pipeline result — each stage answers a lst [code] */
    function codeOf(obj) {
        if (obj && obj.isLst() && obj.js.length === 1) obj = obj.js[0];
        return obj;
    }
    function textOf(obj) {
        const c = codeOf(obj);
        return c ? write(c) : "";
    }

    /* escape a source expression into an mtron '…' string */
    function quote1(s) {
        return "'" + String(s).replace(/\\/g, "\\\\").replace(/'/g, "\\'") + "'";
    }

    function head(mark, label) {
        const h = node("div", "cnode-head");
        h.appendChild(node("span", "cnode-mark", mark));
        /* the rail is one line wide: a stage named by a uri (a rewrite rule) shows the
           uri's NAME — its last segment — and the full uri is the hover title. the uri
           class answers the name, so no path slicing here. */
        const full = String(label == null ? "" : label);
        const named = full.includes("/") ? f(full).name() : "";
        const shown = named || full;
        const span = node("span", "cnode-label", shown);
        if (shown !== full) span.title = full;
        h.appendChild(span);
        /* the RAIL stays a name column: an implementation suffix here widened the rail past
           the label and ellipsized it (resolver → "resolv…"). the implementation is the
           components list above the tree. */
        return h;
    }
    /* a stage's code, with the `?` that opens its explanation: every code::T in
       the tree is one click from its table (and its topology) */
    function code(text) {
        const wrap = node("div", "cnode-code-wrap");
        const pre = node("pre", "cnode-code", "");
        pre.dataset.mtronText = text;
        paintCode(pre, text, currentForm);
        wrap.appendChild(pre);
        const badge = explainBadge(text, api);
        if (badge) wrap.appendChild(badge);
        return wrap;
    }
    /* A STAGE'S NAME IS A LEFT RAIL, NOT A ROW: parser, resolver, selector and binder
       each spent a whole line on a word, above the block they denote. the head and the
       content share one row now (one child sits beside the head, several sit in the
       bordered column), so the vertical space belongs to code and not to labels. */
    function branch(h, kids) {
        const root = node("div", "cnode cnode-inline");
        root.appendChild(h);
        if (kids && kids.length === 1) {
            root.appendChild(kids[0]);
        } else if (kids && kids.length) {
            const wrap = node("div", "cnode-kids");
            kids.forEach((k) => wrap.appendChild(k));
            root.appendChild(wrap);
        }
        return root;
    }

    /* THE RAIL IS AS WIDE AS THE WIDEST NAME IN ITS COLUMN. a fixed rail spent the
       difference between "parser" and a rewrite rule's name on every row: the selector's
       code began 350px into the panel because three 160px rails were stacked above it. a
       column measures its own rows once and hands them one width, so the codes still line
       up and the blank rail is gone. */
    function fitRails(root) {
        const columns = [root, ...root.querySelectorAll(".cnode-kids")];
        columns.forEach((column) => {
            const rows = [...column.children].filter((el) => el.classList.contains("cnode-inline"));
            let widest = 0;
            rows.forEach((row) => {
                const head = row.querySelector(":scope > .cnode-head");
                if (!head) return;
                const gap = parseFloat(getComputedStyle(head).gap || "0") || 0;
                let width = 0;
                [...head.children].forEach((part) => {
                    /* a label is ellipsized by its rail, so its RECT lies about the text */
                    width += part.classList.contains("cnode-label") ? part.scrollWidth : part.getBoundingClientRect().width;
                });
                width += gap * Math.max(0, head.children.length - 1);
                widest = Math.max(widest, width);
            });
            if (widest) column.style.setProperty("--cnode-rail", Math.ceil(widest) + "px");
        });
    }

    async function compile() {
        const expr = input.value.trim();
        if (!expr || busy) return;
        busy = true;
        runBtn.disabled = true;
        input.disabled = true;
        tree.textContent = "";
        const status = node("div", "compiler-status", "compiling …");
        tree.appendChild(status);

        try {
            await componentsReady;
            const src = "[" + quote1(expr) + "]";

            /* 1. parse — present it the moment it lands */
            const parsed = await evalObj(src + "==[!*<::compiler/process/parser>]");
            const parsedText = textOf(parsed);
            tree.appendChild(branch(head("_", "parser"), [code(parsedText || "noobj")]));
            explainBtn.disabled = false;   /* it compiled: now it can be explained */
            if (profileBtn) profileBtn.disabled = false;

            /* 2. resolve */
            status.textContent = "resolving …";
            const resolved = await evalObj(src + "==[!*<::compiler/process/parser>]==[!*<::compiler/process/resolver>]");
            const resolvedText = textOf(resolved);
            /* the binder node reads the component's own map once the resolve has
               run: GenericBinder publishes nothing (its map is local to apply), so
               the node says what it found and what the map would be */
            const binderKids = node("div", "binder-kids");
            tree.appendChild(branch(head("|_", "resolver"), [
                branch(head("|__", "selector"), [code(resolvedText || "noobj")]),
                branch(head("|__", "binder"), [binderKids])
            ]));
            binderKids.appendChild(node("div", "compiler-status", "reading the binder …"));
            api.mtron("*<~::compiler/process/resolver/binder/generic_binding>").then((text) => {
                binderKids.textContent = "";
                const rows = binderRows(text);
                if (rows.length) {
                    binderKids.appendChild(binderTable(rows));
                } else {
                    binderKids.appendChild(node("div", "cnode-empty",
                        "no generic bound — this chain bound no generic (the binder publishes what its last "
                        + "resolve deduced at ~::compiler/process/resolver/binder/generic_binding)"));
                }
            }).catch((error) => {
                binderKids.textContent = "";
                binderKids.appendChild(node("div", "cnode-empty", String(error && error.message ? error.message : error)));
            });

            /* 3. the registered rewriters */
            status.textContent = "reading rewriters …";
            const rewriterObj = await evalObj("*<::instset/rewrite>");
            const names = [];
            if (rewriterObj && rewriterObj.isLst()) {
                rewriterObj.js.forEach((e) => {
                    if (e && e.isInst()) {
                        const n = e.name() ? e.name().toString() : null;
                        if (n) names.push(n);
                    }
                });
            }

            /* the top status has served its purpose; the rewrite churn lives
               inside the rewriter node — where the rules will land — so the
               panel does not jump */
            status.remove();

            /* 4. rewrite — a rule is shown the moment it changes the code */
            const rwRoot = node("div", "cnode");
            rwRoot.appendChild(head("|_", "rewriter"));
            const rwKids = node("div", "cnode-kids");
            rwRoot.appendChild(rwKids);
            tree.appendChild(rwRoot);

            const churn = node("div", "compiler-status", "");
            rwKids.appendChild(churn);

            let changedCount = 0;
            if (resolvedText) {
                for (let i = 0; i < names.length; i++) {
                    const name = names[i];
                    churn.textContent = "rewrite " + (i + 1) + "/" + names.length + " · " + name + " …";
                    try {
                        const out = await evalObj("[" + resolvedText + "]==[!*" + name + "]");
                        const outText = textOf(out);
                        if (outText && outText !== "noobj" && !/^fail::/.test(outText) && outText !== resolvedText) {
                            rwKids.appendChild(branch(head("|_", name), [code(outText)]));
                            changedCount += 1;
                        }
                    } catch (ignored) {
                        /* a rule that will not apply is not an error */
                    }
                }
            }
            churn.remove();
            if (changedCount === 0) {
                rwKids.appendChild(node("div", "cnode-empty", "no rewrite changed the resolved code"));
            }
            fitRails(tree);
        } catch (error) {
            status.remove();
            /* a client-side failure is not a machine `fail::` — say what stopped */
            const detail = error && error.message ? error.message : String(error);
            tree.appendChild(node("div", "compiler-status", "compile stopped: " + detail));
        } finally {
            busy = false;
            runBtn.disabled = false;
            input.disabled = false;
        }
    }

    form.addEventListener("submit", (ev) => {
        ev.preventDefault();
        compile();
    });

    return box;
}

/* ── the binder's map — a rec of generic => type, as rows ────────────────────
   the binder works with a Map<fURI,fURI> (A => int, B => str): an all-caps
   generic name bound to the type it met. GenericBinder publishes what its last
   resolve deduced into its own rec (ScoringResolver mints one binder per
   compiler), read at ~::compiler/process/resolver/binder/generic_binding. */
function binderRows(text) {
    const source = String(text == null ? "" : text).trim();
    if (!source || source === "noobj") return [];
    /* the reader loops on a truncated spelling (a half-written `[A=>`), and this
       reads whatever an opt-in probe chose to publish — so only a rec that closes
       is handed to it. */
    if (!/[[{]/.test(source) || !/[\]}]$/.test(source)) return [];
    let rec = null;
    try {
        rec = parse(source);
    } catch (ignored) {
        return [];
    }
    if (!rec || !rec.isRec()) return [];
    return [...rec.js.entries()].map(([key, value]) => ({
        key: key.toString(),
        /* a bound generic names a TYPE, so a uri value reads as `int::T` */
        value: value && value.isUri() ? value.js.toString() + "::T" : (value && value.isStr() ? value.js : write(value))
    }));
}

/* the rows as a table: the generic on the left, the type it bound on the right */
function binderTable(rows) {
    const table = node("table", "type-pred binder-table");
    const tbody = document.createElement("tbody");
    rows.forEach((row) => {
        const tr = document.createElement("tr");
        const key = node("td", "type-pred-key", "");
        paintSig(key, row.key);
        tr.appendChild(key);
        tr.appendChild(node("td", "type-pred-desc", "=> " + row.value));
        tbody.appendChild(tr);
    });
    table.appendChild(tbody);
    return table;
}

/* ── fsspace::T — the machine's file system as a directory tree ─────────────
   LISTED BY ADDRESS, NEVER DEREFERENCED: a directory is
       <mfs:path>.{0,2}>>.take(n)
   — the space's uri spine, ONE read for the ground, its children and its
   grandchildren. so a child that has children is a DIRECTORY, and the rows are
   names only: nothing here reads an obj, and listing therefore never evaluates a
   file. a click is the only read, and a file that is a program is evaluated by it.

   THE SPACE'S NAME IS THE MACHINE'S: booger names its file system mfs:, ginger and
   chibi fs:. the page discovers the machine's fsspaces when it loads (api.fsspaces)
   and this panel offers them; a bare path is prefixed with the chosen scheme. */
function fsspacePanel(env, api) {
    const box = node("div", "mpanel fs-panel");
    const spaces = (api && api.fsspaces ? api.fsspaces() : []) || [];
    const schemeOf = (uri) => {
        const at = String(uri || "").indexOf(":");
        return at > 0 ? String(uri).slice(0, at) : null;
    };
    let scheme = schemeOf(env && env.vid) || (spaces[0] && spaces[0].scheme) || "mfs";

    /* the parent of an address on the spine: one segment up, or the space root (scheme:.) */
    const parentOf = (uri) => {
        const text = String(uri);
        const at = text.indexOf(":");
        const name = text.slice(0, at);
        const path = text.slice(at + 1).replace(/\/+$/, "");
        if (!path || path === ".") return null;
        const cut = path.lastIndexOf("/");
        return name + ":" + (cut > 0 ? path.slice(0, cut) : ".");
    };

    const picker = spaces.length ? document.createElement("select") : null;
    if (picker) {
        picker.className = "fs-space";
        picker.title = "this machine's file systems";
        spaces.forEach((space) => {
            const option = document.createElement("option");
            option.value = space.scheme;
            option.textContent = space.scheme + ":  " + (space.root || space.vid || "");
            picker.appendChild(option);
        });
        picker.value = scheme;
        picker.addEventListener("change", () => {
            scheme = picker.value;
            show(".");
        });
        box.appendChild(picker);
    }

    const form = node("form", "fs-path");
    const input = document.createElement("input");
    input.type = "text";
    input.spellcheck = false;
    input.autocapitalize = "off";
    input.dataset.history = "fs.path";
    input.placeholder = "boot/space/web";
    const go = node("button", "primary fs-go", "go");
    go.type = "submit";
    form.appendChild(input);
    form.appendChild(go);
    box.appendChild(form);
    const note = node("div", "fs-note", "");
    box.appendChild(note);
    const body = node("div", "fs-body");
    box.appendChild(body);

    const groundOf = (given) => {
        const text = String(given == null ? "" : given).trim();
        if (/^[a-z]+:/.test(text)) {
            scheme = schemeOf(text) || scheme;
            return text;
        }
        return scheme + ":" + (text || ".");
    };

    /* one spine read, ONE HOP: the ground and its children, as addresses. `{0,2}` is NOT
       used here: it walks INTO a file (default.mtron/title), which parses the file —
       listing must never do that. so a listing is names only, and whether an entry is a
       directory is asked per click, with the same one-hop read. */
    const spine = async (uri) => {
        try {
            const text = String((await api.mtron("<" + uri + ">.{0,1}>>.take(600)")) || "").trim();
            if (!text || text === "noobj" || /^fail::/.test(text)) return null;
            const value = parse(text);
            if (!value) return null;
            const members = [...value.stream()];
            return members.map((m) => m && m.isUri && m.isUri() ? m.js.toString() : String(m));
        } catch (ignored) {
            return null;
        }
    };

    /* the last path segment; a child of the space root has none, so the name is what
       follows the scheme (mfs:boot -> boot) */
    const nameOf = (uri) => f(uri).name();

    const entriesOf = async (uri) => {
        const all = await spine(uri);
        if (!all) return null;
        return all
            .filter((child) => child !== uri && parentOf(child) === uri)
            .map((child) => ({uri: child, name: nameOf(child)}))
            .filter((row) => row.name && row.name.charAt(0) !== ".")
            .sort((a, b) => a.name.localeCompare(b.name));
    };

    /* a directory's own one-hop spine holds more than itself; a file's holds only the file.
       the read is the same shape as a listing, so asking costs no parse. */
    const holdsEntries = async (uri) => {
        const all = await spine(uri);
        return !!all && all.length > 1;
    };

    const pick = (row, uri, name) => {
        if (api.select) {
            const tree = row.closest(".fs-tree");
            if (tree) tree.querySelectorAll(".fs-entry.picked").forEach((picked) => picked.classList.remove("picked"));
            row.classList.add("picked");
            api.select(uri);
            return;
        }
        if (api.open) api.open({vid: uri, raw: uri, shortTid: name});
    };

    const rowFor = (name, uri) => {
        const row = node("div", "fs-entry");
        /* a NAME decides first: an entry with an extension is a FILE, never probed, so a
           click on a page is a pick and not a read. a dotless entry is asked once, when
           it is clicked, because only a read can tell a directory from a leaf. */
        if (name.includes(".")) row.dataset.kind = "file";
        const line = node("button", "fs-row", "");
        line.type = "button";
        line.appendChild(node("span", "fs-name", name));
        const children = node("div", "fs-children");
        row.appendChild(line);
        row.appendChild(children);
        let grown = false;
        line.addEventListener("click", async () => {
            if (row.dataset.kind === "file") {
                pick(row, uri, name);
                return;
            }
            if (row.dataset.kind === "dir") {
                row.classList.toggle("open");
                return;
            }
            line.classList.add("busy");
            const dir = await holdsEntries(uri);
            line.classList.remove("busy");
            if (!dir) {
                row.dataset.kind = "file";
                pick(row, uri, name);
                return;
            }
            row.dataset.kind = "dir";
            row.classList.add("open");
            if (grown) return;
            grown = true;
            const rows = await entriesOf(uri);
            if (!rows) {
                children.appendChild(node("div", "mpanel-empty", "no listing"));
                return;
            }
            if (!rows.length) {
                children.appendChild(node("div", "mpanel-empty", "empty directory"));
                return;
            }
            rows.forEach((child) => children.appendChild(rowFor(child.name, child.uri)));
        });
        return row;
    };

    const show = async (given) => {
        const uri = groundOf(given);
        input.value = uri;
        body.textContent = "";
        note.textContent = "listing " + uri + " …";
        const rows = await entriesOf(uri);
        body.textContent = "";
        if (!rows) {
            note.textContent = "";
            body.appendChild(node("div", "mpanel-empty", "no listing at " + uri));
            return;
        }
        note.textContent = rows.length + " entries · addresses only; a click expands or picks";
        if (!rows.length) {
            body.appendChild(node("div", "mpanel-empty", "empty directory"));
            return;
        }
        const tree = node("div", "fs-tree");
        rows.forEach((row) => tree.appendChild(rowFor(row.name, row.uri)));
        body.appendChild(tree);
    };

    form.addEventListener("submit", (ev) => {
        ev.preventDefault();
        show(input.value.trim() || ".");
    });

    return show(env && env.vid ? env.vid : ".").then(() => box);
}

/* ── /m/code — a code::T card ───────────────────────────────────────────────
   a text dump never names its type, so the `?` mark belongs only to explicit code
   interaction panels; a code CARD is already that surface, and there the way to
   explain is a plain button rather than a small mark. the code is drawn in the
   compiler's own form, so a stage and a card read alike. */
function codePanel(env, api) {
    const box = node("div", "mpanel code-panel");

    const head = node("div", "code-head");
    head.appendChild(node("span", "code-kind", "code"));
    box.appendChild(head);

    const explain = node("button", "primary code-explain", "explain");
    explain.type = "button";
    explain.disabled = true;
    explain.title = "explain this code";
    let text = "";
    explain.addEventListener("click", () => {
        if (!text || !api.open) return;
        api.open({tid: "/m/report/explain_report", vid: null, raw: "", shortTid: "explain_report", expr: text + ".explain()"});
    });
    head.appendChild(explain);

    const body = node("div", "code-content");
    box.appendChild(body);

    const show = (code) => {
        text = String(code == null ? "" : code).trim();
        body.textContent = "";
        explain.disabled = !text || text === "noobj";
        if (!text || text === "noobj") {
            body.appendChild(node("div", "mpanel-empty", "no code"));
            return;
        }
        const pre = node("pre", "code-body", "");
        paintCode(pre, text, FULL_FORM);
        body.appendChild(pre);
    };

    /* the card may arrive with its code as text (a badge, a stage) or by address */
    const raw = String(env && env.raw ? env.raw : "").trim();
    if (raw) {
        show(raw);
        return box;
    }
    if (env && env.vid) {
        body.appendChild(node("div", "mpanel-empty", "reading " + env.vid + "…"));
        return Promise.resolve(api.mtron(deref(env.vid)))
            .then((value) => show(value))
            .catch((error) => {
                body.textContent = "";
                body.appendChild(node("div", "mpanel-empty", String(error && error.message ? error.message : error)));
                return box;
            });
    }
    show("");
    return box;
}

/* ── explain_report::T — explain() as a table, its extensions as widgets ───────
   the machine answers explain() with [format, desc, per_inst, ext?]: per_inst is
   the COMPILED chain (the table), desc.rewrite is the SUBMITTED expression's own
   explanation (the second view), and each ext/<name> rec belongs to an extension
   such as topology or equation, rendered from its format or by a registered widget. the
   panel only READS and renders — it never mints an explanation, so the console
   stays the one place an expression is evaluated. */
function explanationPanel(env, api) {
    const box = node("div", "mpanel explain-panel");

    /* the card is a TOOL, not a view of a stored obj: an explanation exists only
       once explain() runs, so the panel carries the expression and asks for one,
       exactly as the compiler card carries the expression it lowers. a card opened
       from a console answer arrives with that answer's expression already in it. */
    const form = node("form", "exp-tool");
    const input = document.createElement("input");
    input.type = "text";
    input.spellcheck = false;
    input.autocapitalize = "off";
    input.autocomplete = "off";
    input.placeholder = "1.plus(2)   ·   start?hop=2(0).{0,10}plus(1).sum()";
    const runButton = node("button", "primary exp-run", "explain");
    runButton.type = "submit";
    form.appendChild(input);
    form.appendChild(runButton);
    box.appendChild(form);
    const content = node("div", "exp-content");
    box.appendChild(content);

    /* the expression a card was opened FROM: an explain() chain minus its marker */
    const sourceOf = (expr) => {
        const text = String(expr == null ? "" : expr).trim();
        const cut = text.lastIndexOf(".explain()");
        return cut > 0 ? text.slice(0, cut).trim() : text;
    };

    /* the machine form is the complete one (the ui form clips, json drops tid/vid):
       read the obj by its vid when it has one, re-run the console's own expression
       when it has not, and fall back to the answer's text. */
    const readOne = async () => {
        /* a card the PAGE mounts stands on a machine address (~, ., /.): a root rec
           is not an explanation, and reading one whole is pointless and expensive,
           so only a real address is asked. */
        const rootAddress = /^(~|\.|\/\.|\/)$/;
        const attempts = [];
        if (env.vid && !rootAddress.test(String(env.vid).trim()))
            attempts.push(() => api.mtron(deref(env.vid)));
        if (env.expr) attempts.push(() => api.mtron(String(env.expr)));
        if (env.raw) attempts.push(() => Promise.resolve(env.raw));
        for (const attempt of attempts) {
            try {
                const text = String((await attempt()) || "").trim();
                if (!text || text === "noobj" || /^fail::/.test(text)) continue;
                const model = explanationModel(parse(text));
                if (model) return model;
            } catch (ignored) { /* the next source may answer */ }
        }
        return null;
    };

    const COLS = ["op", "dom", "rng", "args", "f", "desc", "c_dom", "c_rng", "c_out"];
    let model = null;
    let busy = false;

    function td(value, cls) {
        const cell = document.createElement("td");
        if (cls) cell.className = cls;
        cell.textContent = value == null ? "" : String(value);
        return cell;
    }

    /* a dom/rng the machine records as noobj is OMITTED from the rec (domRngValue drops a
       least count of 0), and reading that absent key answers noobj{0} — metatron's own
       spelling. the cell shows it rather than a glyph of mine. */
    function typeCell(value) {
        if (value) return td(value, "exp-type-cell");
        return td("noobj{0}::T", "exp-type-cell");
    }

    /* a coefficient as the rec records it: the LEAST COUNT it admits, so a {*} or
       a {0,3} in the terminal table may read as {0} here; absent is the machine's noobj */
    function coefCell(value) {
        if (value) return td(value, "exp-coef-cell");
        return td("noobj", "exp-coef-cell");
    }

    function argsCell(row) {
        const cell = td(null, "exp-args-cell");
        if (!row.args) return cell;
        const button = document.createElement("button");
        button.type = "button";
        button.className = "exp-args";
        button.textContent = row.args;
        button.title = "click to open these args as a card";
        button.addEventListener("click", (ev) => {
            ev.stopPropagation();
            if (api.open) api.open({tid: null, vid: null, raw: row.args, shortTid: "args"});
        });
        cell.appendChild(button);
        return cell;
    }

    function tableOf(m) {
        const wrap = node("div", "exp-table-wrap");
        const table = document.createElement("table");
        table.className = "exp-table";
        const thead = document.createElement("thead");
        const headRow = document.createElement("tr");
        COLS.forEach((col) => {
            const th = document.createElement("th");
            th.textContent = col;
            if (col === "desc") th.title = "the instruction's form (Inst.Form)";
            if (col.indexOf("c_") === 0) th.title = "the least count explain() records; the terminal table can show a wider coefficient ({*}, {0,3})";
            headRow.appendChild(th);
        });
        thead.appendChild(headRow);
        table.appendChild(thead);
        const tbody = document.createElement("tbody");
        m.rows.forEach((row) => {
            const tr = document.createElement("tr");
            tr.appendChild(td(row.op, "exp-op"));
            tr.appendChild(typeCell(row.dom));
            tr.appendChild(typeCell(row.rng));
            tr.appendChild(argsCell(row));
            tr.appendChild(td(row.f, "exp-f"));
            tr.appendChild(td(row.form, "exp-form"));
            tr.appendChild(coefCell(row.cDom));
            tr.appendChild(coefCell(row.cRng));
            tr.appendChild(coefCell(row.cOut));
            tr.addEventListener("click", () => tr.classList.toggle("sel"));
            tbody.appendChild(tr);
        });
        table.appendChild(tbody);
        wrap.appendChild(table);
        return wrap;
    }

    /* one section per extension the machine attached; a registered renderer draws
       it, and an unknown one still shows its rec rather than disappearing */
    function mountExtensions() {
        const exts = node("div", "exp-exts");
        if (!model.ext.length) {
            exts.appendChild(node("div", "exp-noext", "no explain extensions — a chain that fans out nowhere has no topology"));
            return exts;
        }
        model.ext.forEach((entry) => {
            const section = node("section", "exp-ext");
            const head = node("div", "exp-ext-head");
            head.appendChild(node("span", "exp-ext-name", entry.name));
            head.appendChild(node("span", "exp-ext-kind", "extension"));
            section.appendChild(head);
            const factory = explainExtension(entry.name);
            if (!factory) {
                const formatted = entry.rec && entry.rec.at ? entry.rec.at("format").orElse(null) : null;
                section.appendChild(node("pre", "exp-raw", formatted && formatted.isStr() ? formatted.js : write(entry.rec)));
            } else {
                try {
                    Promise.resolve(factory(entry.rec, api, {model: model, env: env}))
                        .then((rendered) => {
                            if (rendered) section.appendChild(rendered);
                        })
                        .catch((error) => {
                            section.appendChild(node("div", "mpanel-empty", String(error && error.message ? error.message : error)));
                        });
                } catch (error) {
                    section.appendChild(node("div", "mpanel-empty", String(error && error.message ? error.message : error)));
                }
            }
            exts.appendChild(section);
        });
        return exts;
    }

    /* one explanation, rendered: the desc head, the view switch, the table and its
       extensions. called for the card's own answer and again for every expression a
       reader asks through the field. */
    function render(loaded) {
        model = loaded;
        content.textContent = "";
        if (!model) {
            content.appendChild(node("div", "mpanel-empty", "no explanation — type an expression above and press explain"));
            return;
        }
        const head = node("div", "exp-head");
        const type = node("span", "exp-type");
        /* an absent desc.dom/rng is the machine's noobj{0}: show its spelling, not a glyph */
        type.appendChild(node("code", "exp-dom", model.desc.dom || "noobj{0}::T"));
        type.appendChild(node("span", "exp-arrow", "→"));
        type.appendChild(node("code", "exp-rng", model.desc.rng || "noobj{0}::T"));
        head.appendChild(type);
        head.appendChild(node("span", "exp-insts", (model.desc.insts == null ? model.rows.length : model.desc.insts) + " insts"));
        content.appendChild(head);

        const views = node("div", "exp-views");
        const body = node("div", "exp-body");
        const tabs = [];
        const show = (name) => {
            const which = name === "submitted" && model.submitted ? model.submitted : model;
            tabs.forEach((tab) => tab.setAttribute("aria-selected", String(tab.dataset.expView === name)));
            body.replaceChildren(tableOf(which));
        };
        const addTab = (name, label, enabled) => {
            const tab = document.createElement("button");
            tab.type = "button";
            tab.className = "exp-tab";
            tab.dataset.expView = name;
            tab.textContent = label;
            tab.disabled = !enabled;
            tab.addEventListener("click", () => show(name));
            views.appendChild(tab);
            tabs.push(tab);
        };
        addTab("compiled", "compiled", true);
        addTab("submitted", "submitted", !!model.submitted);
        content.appendChild(views);
        content.appendChild(body);
        content.appendChild(mountExtensions());
        show("compiled");
    }

    /* ask the machine to explain the field's expression */
    async function explainFrom(expr) {
        const source = sourceOf(expr);
        if (!source || busy) return;
        busy = true;
        runButton.disabled = true;
        input.disabled = true;
        content.textContent = "";
        content.appendChild(node("div", "compiler-status", "explaining " + source + " …"));
        try {
            const text = String((await api.mtron(source + ".explain()")) || "").trim();
            if (!text || text === "noobj" || /^fail::/.test(text)) throw new Error(text || "no answer");
            const next = explanationModel(parse(text));
            if (!next) throw new Error("not an explanation: " + text.slice(0, 120));
            render(next);
        } catch (error) {
            content.textContent = "";
            content.appendChild(node("div", "mpanel-empty", String(error && error.message ? error.message : error)));
        } finally {
            busy = false;
            runButton.disabled = false;
            input.disabled = false;
        }
    }

    form.addEventListener("submit", (ev) => {
        ev.preventDefault();
        explainFrom(input.value);
    });

    /* a console answer seeds the field with the expression it explained */
    const seeded = sourceOf(env.expr);
    if (seeded) input.value = seeded;
    return readOne().then((loaded) => {
        render(loaded);
        return box;
    });
}

register("/m/sys/space/fsspace", fsspacePanel, "fsspace");
/* a file space is a space: its card grows the same [graph] tab */
fsspacePanel.views = {graph: spaceGraphPanel};

register("/m/code", codePanel, "code");

register("/m/report/explain_report", explanationPanel, "explain_report");

register("/m/mach/component/compiler", compilerPanel, "compiler");

/* ── a card's code from the machine ───────────────────────────────────────
   the portal space keeps card code by type (/portal/card/<tid> => [js => <source address>]), and a session pins
   each source when it opens: the page compiles the source into a factory that is called with the same (env, api) a
   panel gets. a source is a function expression; a file ends its statement with `;`, which is not the
   expression's. */
function sourcePanel(source) {
    const body = source.replace(/[\s;]+$/, "");
    return new Function("env", "api", "return (" + body + ")(env, api);");
}

// The version held by a session is a module value. Its relative imports still
// resolve beside the installed panel module, exactly as in the static import.
async function loadLibrary(source) {
    const absolute = source.replace(/^(import\s+[^\n]+?\sfrom\s+)(['"])(\.{1,2}\/[^'"]+)\2/gm,
        (_, head, delimiter, specifier) => head + JSON.stringify(new URL(specifier, import.meta.url).href));
    const url = URL.createObjectURL(new Blob([absolute], {type: "text/javascript"}));
    try {
        const library = await import(url);
        if (typeof library.resolve !== "function" || typeof library.registered !== "function")
            throw new Error("a panel library must export resolve and registered");
        return library;
    } finally {
        URL.revokeObjectURL(url);
    }
}

export { loadLibrary, sourcePanel, register, registered, resolve, pollPanel, binderRows, transportEndpoint, SERVER_TRANSPORTS };
