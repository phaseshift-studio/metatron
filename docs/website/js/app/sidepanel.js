/* the layout sidepanel: every open machine's page as one project tree */
import { f } from '../sdk/furi.js';
import { line } from './console.js';
import { $ } from './dom.js';
import { INSTANCES, activateEndpoint } from './instances.js';
import { inspectReference } from './modal.js';
import { active } from './state.js';

/* one inline card entry: "tid", "tid@vid", or an address with ?subq (a subscription card).
   answers the mountCard record, or null when there is no type to mount */
export function parseCardSpec(raw) {
    const text = String(raw == null ? "" : raw).trim();
    if (!text) return null;
    const at = text.indexOf("@");
    const subscription = at < 0 && text.endsWith("?subq");
    const tid = subscription ? "/m/rec" : (at > 0 ? text.slice(0, at) : text).trim();
    const vid = subscription ? text : (at > 0 ? text.slice(at + 1).trim() || null : null);
    if (!tid) return null;
    return {tid: tid, vid: vid, view: subscription ? "mtron" : "panel"};
}

/* ── the layout sidepanel: the cluster's pages as one project tree ────────
   a row per open machine (an accordion), its cards beneath it and a group's cards
   under the group. a card name opens that card's modal on its OWN machine; [+]
   adds a card after a row and [−] removes one; export/import carry every machine's
   page as one document. a machine still persists its own page through save as…,
   which is the write path that exists. */
export function wireLayoutPanel() {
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
            const spec = parseCardSpec(input.value);
            if (!spec) return;
            /* a card without a vid only mounts when the page already knows its tid (a
               static card); otherwise there is no address for the machine to read */
            const el = instance.page.mountCard({...spec, label: null, col: 1, row: null}, afterEl);
            if (!el) {
                note.textContent = spec.vid ? "cannot mount " + spec.tid : "needs a vid";
                return;
            }
            render();
        });
    }

    function cardRow(instance, card, el, depth) {
        const row = document.createElement("div");
        row.className = "side-card";
        row.dataset.depth = String(depth || 0);
        const lineEl = document.createElement("div");
        lineEl.className = "side-card-line";
        lineEl.appendChild(action(nameOf(card), "side-card-name",
            [card.tid, card.vid].filter(Boolean).join("  ") || nameOf(card), () => openCard(instance, card)));
        lineEl.appendChild(action("+", "side-mini", "add a card after this one", () => addForm(instance, el, row)));
        lineEl.appendChild(action("\u2212", "side-mini", "remove this card", () => {
            instance.page.removeCard(el);
            render();
        }));
        row.appendChild(lineEl);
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
                page: instance.page.source || null,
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
    /* the browser's store may be full or disabled: the dialog still opens and applies */
    const readCluster = () => {
        try {
            return localStorage.getItem(STORE) || "";
        } catch (ignored) {
            return "";
        }
    };
    const writeCluster = (text) => {
        try {
            localStorage.setItem(STORE, text);
        } catch (ignored) {
        }
    };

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
            const saved = readCluster();
            area.value = next === "export" ? JSON.stringify(clusterDoc(), null, 2) : saved;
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
        await active.page.forget();
        render();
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
            writeCluster(area.value);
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
            writeCluster(area.value);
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
}
