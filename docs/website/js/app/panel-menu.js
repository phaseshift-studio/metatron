/* the panel registry on the header: every panel type the page can wear, and its code */
import { ICONS } from '../ui/mtron-dom.js';
import * as MtronObjPanels from '../ui/mtron-obj-panels.js';
import { $ } from './dom.js';
import { HL } from './highlight.js';
import { active } from './state.js';

/* ── the panel registry, on the header ────────────────────────────────────
   the wrench mark beside ☰ opens the list of every panel type js/ui/mtron-obj-panels.js
   registers — one row per panel, its tid and the aliases it also answers to. the list is
   built when the mark opens, so it is what the page registered at that moment; it closes
   on a click away or Escape, as the servers' menus do. */
export function wirePanelList() {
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
                aliases.title = "also registered as " + entry.aliases.join(", ");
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
}
