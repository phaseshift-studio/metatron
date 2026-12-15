/*
 * the portal's entry point: the shell's wiring, in the order the page needs it, then the boot. every other module
 * in app/ touches the DOM only when one of its functions runs, so node imports them for tests; this one is the
 * browser's.
 */
import { installActions, showPending } from './actions.js';
import { bootBase, metaContent, params } from './config.js';
import { installConsoleKeys } from './console.js';
import { $ } from './dom.js';
import { installFieldHistory } from './field-history.js';
import { loadHighlighter } from './highlight.js';
import { activate, authorityOf, createInstance, initShell, loadServers, refresh } from './instances.js';
import { initModal } from './modal.js';
import { wireOpenPage, wirePageChrome } from './page.js';
import { wirePanelList } from './panel-menu.js';
import { wireLayoutPanel } from './sidepanel.js';

/* the shell first: <main> is cloned before anything is printed into it */
initShell();
initModal();
installConsoleKeys();
installFieldHistory();
installActions();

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

/* the page arrives with the machine's portal session: the page its portal names, unless the url (?page=) or the
   deployment (metatron:page) asks for another one, which the session then holds. a machine that answers no portal
   session says so in the console instead of leaving an empty grid */
home.page.connect(params.get("page") || params.get("vid") || metaContent("metatron:page") || null);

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

wirePanelList();
wirePageChrome();
wireOpenPage();
wireLayoutPanel();
