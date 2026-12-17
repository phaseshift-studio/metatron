/* the page object (one per machine, held by its portal session), its chrome and open… */
import { f } from '../sdk/furi.js';
import { angleQuoted, deref, parse as parseValue, plain, quote, wrapUri, write as writeObj } from '../sdk/obj_mtron_serializer.js';
import * as MtronObjPanels from '../ui/mtron-obj-panels.js';
import { forgetPage, hash as hashText, readPage, writePage } from './browser-pages.js';
import { params, urlOf } from './config.js';
import { line } from './console.js';
import { $, $$ } from './dom.js';
import { paint } from './highlight.js';
import { PAGE_PANEL } from './instances.js';
import { applySpan, spanOf, wordOf } from './layout.js';
import { openNested } from './modal.js';
import { CARDS, annotateObjects } from './obj-card.js';
import { mountPinnedObjCard } from './pinned.js';
import { openSession } from './portal-session.js';
import { decodeOn, evalMtronOn, readFreshOn, readPrettyOn } from './readers.js';
import { active } from './state.js';

/* a card READ from the grid carries col/row; a page REC carries span => [col,row].
   a restore, an import and the sidepanel's [+] all mount the former, so it is
   converted here — without this a spanned card came back one column wide. A card keeps the id its session minted
   (the name of its record, card/<id>), so an edit never re-mints it. */
export function asLayout(card) {
    if (!card) return null;
    const span = {col: Number(card.col) || 1, row: card.row == null ? null : Number(card.row) || 1};
    if (Array.isArray(card.card)) {
        return {
            id: card.id || null,
            label: card.label || null,
            span: span,
            card: card.card.map(asLayout).filter(Boolean)
        };
    }
    if (!card.tid) return null;
    return {
        id: card.id || null,
        tid: card.tid,
        vid: card.vid || null,
        label: card.label || null,
        view: card.view || "panel",
        span: span
    };
}

/* a leaf card or a group back to its obj_card::[…] spelling; its id is a uri (Marko, 2026-12-16: "uri, not str") */
export function serializeCard(card) {
    const id = card.id ? ["id=>" + wrapUri(f(String(card.id)))] : [];
    if (card.card) {
        const parts = [...id];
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
    const parts = [...id, "tid=>" + angleQuoted(card.tid)];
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

/* a page as the machine reads it: a portal_page of its title and its cards (as the grid reads them), the text both
   the session's copy and save as… write */
export function pageSpelling(title, cards) {
    return "portal_page::[title=>" + quote(String(title || "metatron")) + ",layout=>[" + cards.map(serializeCard).join(",") + "]]";
}

/* ── the page object: one per instance ────────────────────────────────────
   each machine wears its own portal_page, and the page lives in the machine: the portal session (one record per
   open /portal socket, PortalSpace) holds it, the grid mounts what the session holds and sends every edit back, and
   save as… writes it to an address the person chooses. the browser never names a page by a scheme it guesses: a
   session opens on the page its portal names (default_page), and the session says which page that was. the chrome
   (the topbar view tabs, the save button, the save dialog, the mtron/json view) is the shell's, and always
   describes the ACTIVE instance. ?page=<vid> (or metatron:page) opens a page in place of the session's. */
export function createPage(instance) {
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
        /* the address the page came from (the session's default_page), or was last opened from or saved to: what
           save as… offers. null while the machine has named none */
        source: null,
        title: "metatron",
        docTitle: "metatron",
        view: "panel",
        cache: new Map(),
        loadedGrid: loadedGrid,
        pinned: pinned
    };

    function pageEval(expr) {
        return evalMtronOn(instance, expr);
    }

    /* the session that holds this machine's page, while one is open */
    function session() {
        return instance.main.dataset.session || null;
    }

    /* the shell's page chrome — the bar's address and the save button, active only. the bar marks an EDIT made
       here since the page arrived: that is knowable. save as… is what writes it to the machine. */
    function sync() {
        if (instance !== active) return;
        const barVid = $(".page-vid");
        if (barVid) {
            const at = session();
            barVid.textContent = (page.source || (at ? "session " + f(at).name() : "no portal session"))
                + (page.localEdit ? "  ·  edited here · unsaved" : (page.restored ? "  ·  restored from this browser" : ""));
            barVid.title = [
                at ? "the page lives in the portal session " + at : instance.name + " opened no portal session",
                page.source ? "opened from " + page.source : null,
                page.localEdit ? "edited in this browser · " + new Date(page.localEdit).toLocaleString() : null
            ].filter(Boolean).join("\n");
        }
        if (pageSave) pageSave.title = "write this page to an address on " + instance.name;
    }

    function saveFail(message) {
        if (!saveError) return;
        saveError.textContent = message || "";
        saveError.hidden = !message;
    }

    /* save as… asks where: the page's own address is offered, and the person decides */
    function openSaveAs() {
        if (!saveDialog) return;
        saveVid.value = page.source || "";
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
        annotateObjects(out, text, (obj, options) => openNested(obj, options));
    }

    /* the page view: [panel][mtron][json] — the session's page as the machine writes it. the tabs and the encoding
       panel are the shell's, so only the active instance paints them; a hidden instance just records the view it
       stands on, which activate() re-applies. */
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
        const at = session();
        if (!at) {
            out.textContent = instance.name + " opened no portal session";
            return;
        }
        out.textContent = "reading " + at + "/page…";
        const read = (view === "json" ? readFreshOn(instance, "application/json", String(f(at).extend("page")))
            : readPrettyOn(instance, String(f(at).extend("page")), true))
            .then((value) => typeof value === "string" ? value : JSON.stringify(value, null, 2));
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
                id: el.dataset.cardId || null,
                label: el.dataset.label || null,
                col: Number(el.dataset.col) || 1,
                row: el.dataset.row != null ? (Number(el.dataset.row) || 1) : null,
                card: body ? readCards(body) : []
            };
        }
        if (!(el.dataset && el.dataset.tid)) return null;
        return {
            id: el.dataset.cardId || null,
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

    /* the page's console: the console card the layout holds names the console obj, whose header is the banner */
    function consoleVid() {
        const card = loadedGrid && loadedGrid.querySelector('.obj-card[data-tid="/m/sys/ui/console"]');
        return card && card.dataset.vid ? card.dataset.vid : null;
    }

    /* A MOUNT THE PAGE MAKES IS THE PAGE ARRIVING, never an edit made here: while it settles, the grid's observer
       does not take its changes for one (a session's page, an opened page, a restored copy) */
    function arriving(mount) {
        page.loading = true;
        clearTimeout(page.loadTimer);
        try {
            mount();
        } finally {
            page.loadTimer = setTimeout(() => {
                page.loading = false;
            }, 800);
        }
    }

    /* a page rec's cards become the grid: the page's own console card hosts the terminal, so the shell's static
       sections step aside */
    function mountPage(config) {
        page.title = String(config.title || "metatron");
        page.docTitle = page.title;
        for (const el of instance.main.children) el.hidden = el !== loadedGrid;
        loadedGrid.replaceChildren();
        (Array.isArray(config.layout) ? config.layout : []).forEach((rec) => mountLayoutCard(rec, loadedGrid));
        page.cache.clear();
        if (page.view !== "panel") show(page.view);
        sync();
    }

    let connection;
    /* a page the person asked for (?page=, metatron:page, open…) before the session answered: it opens in place of
       the session's page */
    let pendingOpen = null;
    let retry;
    let lastPage;
    let sentLayout;
    function pageText() {
        return pageSpelling(page.title, pageCards());
    }
    function sendLayout() {
        if (!connection?.address || connection.socket.readyState !== 1) return;
        const layout = pageText();
        if (layout === sentLayout) return;
        sentLayout = layout;
        pageEval(layout + ".to(" + angleQuoted(String(f(connection.address).extend("page"))) + ")").then(reply => {
            if (/^fail::/.test(String(reply))) throw new Error(reply);
        }).catch(error => { sentLayout = null; instance.console.line("err", String(error)); });
    }

    /* each card on the grid takes its record in the session (its value, for a ?subq card), named by the card's id */
    function bindCards(snapshot, address) {
        for (const el of loadedGrid.querySelectorAll("[data-card-id]")) {
            const key = el.dataset.cardId;
            const record = snapshot.at("card").at(key);
            const cardAddress = String(f(address).extend("card").extend(key));
            el.dataset.sessionCard = cardAddress;
            const label = el.querySelector(".obj-card-vid");
            if (label) label.title = cardAddress;
            CARDS.get(el)?.sessionCard(record, cardAddress);
        }
    }

    function connectPortal() {
        if (connection && connection.socket.readyState < 2) {
            if (session()) sendLayout();
            return;
        }
        let initialized = false;
        connection = openSession(instance.wsBase, pageEval, async (snapshot, address) => {
            const first = !initialized;
            const state = snapshot.at("page");
            if (first) {
                initialized = true;
                instance.renderers = new Map();
                instance.panelLibrary = null;
                const library = snapshot.at("library").at("js");
                if (library.isStr()) {
                    try {
                        instance.panelLibrary = await MtronObjPanels.loadLibrary(library.js);
                    } catch (error) { instance.console.line("err", "portal panel library: " + error.message); }
                }
                const renderers = snapshot.at("renderer");
                if (renderers.isRec()) for (const [tid, implementations] of renderers.js) {
                    const js = implementations.at("js");
                    if (!js.isStr() && !js.isBytes()) continue;
                    const source = js.isStr() ? js.js : new TextDecoder().decode(js.js);
                    try {
                        instance.renderers.set(String(tid), MtronObjPanels.sourcePanel(source));
                    } catch (error) { instance.console.line("err", String(tid) + ": " + error.message); }
                }
                instance.main.dataset.session = address;
                const opened = snapshot.at("default_page");
                const sessionSource = opened.isUri() ? String(opened.js) : null;
                /* A RECONNECT IS NO PAGE LOAD. the console keeps its lines, and a page the person chose (opened, saved
                   elsewhere, edited here) stays on screen for the new session to take; only the session's own page,
                   untouched, gives way to the new session's page (a machine restarted on another boot shows its own) */
                if (page.ready) {
                    instance.console.line("sys", "portal session " + angleQuoted(address));
                    if (page.localEdit || page.source !== sessionSource) {
                        sendLayout();
                        bindCards(snapshot, address);
                        return;
                    }
                } else {
                    page.source = sessionSource;
                    let unopened = null;
                    if (pendingOpen) {
                        const source = pendingOpen;
                        pendingOpen = null;
                        try {
                            await openPage(source);
                            return;
                        } catch (error) {
                            /* an address with no page opens nothing: the session's own page stays, and says why */
                            unopened = "page open: " + (error && error.message ? error.message : error);
                        }
                    }
                    return mountFirst(snapshot, address, state, unopened);
                }
            }
            if (!state.isRec()) return;
            const spelling = writeObj(state);
            if (spelling !== lastPage) {
                const config = plain(state);
                if (!Array.isArray(config.layout)) return;
                arriving(() => mountPage(config));
                page.ready = true;
                lastPage = spelling;
                sentLayout = pageText();
            }
            bindCards(snapshot, address);
        }, error => instance.console.line("err", String(error)), params.get("snapshot"), (text) => decodeOn(instance, text));
        connection.socket.addEventListener("close", event => {
            initialized = false;
            delete instance.main.dataset.session;
            lastPage = sentLayout = null;
            clearTimeout(retry);
            if (event.code !== 4004 && event.code !== 3000) retry = setTimeout(connectPortal, 4000);
            else instance.console.line("sys", "no portal session on " + instance.name + " (" + event.code + ")");
            sync();
        });
    }

    /* the page load's first session: its page mounts, the console prints its preamble (then why a page asked for
       could not open), this browser's copy of an edit made here comes back, and the cards take their records */
    async function mountFirst(snapshot, address, state, unopened) {
        if (state.isRec()) {
            const spelling = writeObj(state);
            arriving(() => mountPage(plain(state)));
            lastPage = spelling;
            sentLayout = pageText();
            page.sourceHash = hashText(spelling);
            page.fileLayout = readCards(loadedGrid);
            page.fileCards = JSON.stringify(page.fileLayout);
        }
        instance.console.header();
        if (unopened) instance.console.line("err", unopened);
        /* a named snapshot owns its layout; otherwise this browser's copy of an edit made here comes back,
           said after the preamble so the preamble never wipes it */
        if (state.isRec() && !params.get("snapshot") && await restoreBrowser()) sendLayout();
        page.ready = true;
        bindCards(snapshot, address);
    }

    /* open the page at an address: it replaces the session's page, and the session holds it from then on */
    async function openPage(source) {
        let vid = String(source == null ? "" : source).trim();
        try {
            const named = urlOf(vid).searchParams.get("vid");
            if (named) vid = named;
        } catch (ignored) {
            /* an address, not a url */
        }
        vid = vid.replace(/^</, "").replace(/>$/, "");
        if (!vid) return;
        if (!session()) {
            pendingOpen = vid;
            connectPortal();
            return;
        }
        const text = String((await pageEval(deref(vid))) || "").trim();
        if (!text || text === "noobj" || /^fail::/.test(text)) throw new Error(/^fail::/.test(text) ? text : "no page at " + vid);
        const config = plain(parseValue(text));
        if (!config || !Array.isArray(config.layout)) throw new Error("no portal_page at " + vid);
        arriving(() => mountPage(config));
        page.source = vid;
        page.sourceHash = null;
        page.fileLayout = readCards(loadedGrid);
        page.fileCards = JSON.stringify(page.fileLayout);
        page.ready = true;
        sendLayout();
        instance.console.header();
        sync();
    }

    /* the session's page as the machine holds it, mounted again: what forget shows */
    function reload() {
        lastPage = null;
        if (connection && connection.socket.readyState === 1) connection.refresh();
        else connectPortal();
    }

    function pageCards() {
        return readCards(loadedGrid && !loadedGrid.hidden ? loadedGrid : pinned);
    }

    /* a layout entry: a leaf obj_card (tid/vid) or a group (card => [cards]) */
    function mountLayoutCard(rec, parent) {
        if (!rec) return null;
        if (Array.isArray(rec.card)) return mountMultiCard(rec, parent);
        const tid = rec.tid ? String(rec.tid) : null;
        const cardVid = rec.vid ? String(rec.vid) : null;
        if (!tid) return null;
        const span = spanOf(rec.span);
        const view = wordOf(rec.view) || "panel";
        if (cardVid) {
            return mountPinnedObjCard({tid: tid, vid: cardVid, card: rec,
                address: session() && rec.id ? String(f(session()).extend("card").extend(String(rec.id))) : null, raw: ""}, {
                label: rec.label ? String(rec.label) : tid,
                view: view,
                col: span.col,
                row: span.row,
                instance: instance,
                parent: parent
            });
        }
        /* a card with no address can only be a section the shell itself carries (the console's) */
        const objCard = $$("[data-tid]", instance.main).find((el) => el.dataset.tid === tid);
        if (!objCard) return null;
        const label = rec.label ? String(rec.label) : (objCard.dataset.label || tid);
        const heading = objCard.querySelector("header h2");
        if (heading) heading.textContent = label;
        if (rec.id) objCard.dataset.cardId = String(rec.id);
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
        if (rec.id) root.dataset.cardId = String(rec.id);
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


    /* write the page to an address on the machine: the grid as it stands, as a portal_page */
    async function savePage(destination) {
        const vid = String(destination == null ? "" : destination).trim().replace(/^</, "").replace(/>$/, "");
        if (pageSave && instance === active) {
            pageSave.disabled = true;
            pageSave.textContent = "saving…";
        }
        try {
            const text = String((await pageEval(angleQuoted(vid) + " -> " + pageText())) ?? "");
            if (/^fail::/.test(text)) throw new Error(text);
            page.source = vid;
            page.localEdit = 0;
            page.restored = 0;
            page.cache.clear();
            if (pageSave && instance === active) pageSave.textContent = "saved";
            if (page.view !== "panel") show(page.view);
            sync();
            return true;
        } catch (error) {
            if (pageSave && instance === active) pageSave.textContent = "save failed";
            line("err", "page save: " + (error && error.message ? error.message : error));
            return false;
        } finally {
            if (pageSave && instance === active) {
                pageSave.disabled = false;
                setTimeout(() => {
                    pageSave.textContent = "save as…";
                }, 1500);
            }
        }
    }

    /* the save-as dialog is the shell's: it opens for the active instance and writes through that instance's own
       socket */
    function submitSaveAs(value) {
        const vid = String(value == null ? "" : value).trim().replace(/^</, "").replace(/>$/, "");
        if (!vid) {
            saveFail("a save location is required");
            return Promise.resolve(false);
        }
        saveFail("");
        return savePage(vid).then((ok) => {
            if (ok && saveDialog) saveDialog.close();
            return ok;
        });
    }

    /* ── the browser's copy of this page ───────────────────────────────────
       the grid IS the page, so every change to it (add, remove, drag, resize) is the layout: it goes to the
       session, and it is written to IndexedDB, debounced, so a reload brings an edit back. a copy records the
       hash of the session page it was made on, so a page that CHANGED on the machine wins over the copy (and the
       copy becomes that page's layout). */
    const browserKey = () => String(instance.wsBase) + " " + String(page.source || "");
    let saveTimer = null;
    function saveBrowser() {
        /* an edit is a change AFTER the page settled: a mount and a restore are the page arriving, and they must
           not mark the layout as edited here */
        const fromLoad = page.loading || !page.ready;
        clearTimeout(saveTimer);
        saveTimer = setTimeout(() => {
            const cards = readCards(loadedGrid);
            if (!fromLoad) sendLayout();
            if (!cards.length) return;
            writePage(browserKey(), {
                cards: cards,
                page: page.source || null,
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
        /* the copy may simply BE the session's page (written from it): then there is nothing to restore, and the
           bar must not claim the layout came from here */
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
        arriving(() => {
            loadedGrid.textContent = "";
            saved.cards.map(asLayout).filter(Boolean).forEach((card) => mountLayoutCard(card, loadedGrid));
        });
        page.restored = saved.saved || Date.now();
        sync();
        line("sys", "layout restored from this browser · " + new Date(page.restored).toLocaleString());
        return true;
    }

    /* drop this browser's copy and show the machine's page: the page at the address the session knows (the one it
       opened on, or the last one opened or saved), which replaces whatever the copy had sent the session; the
       session's own page when the machine named none */
    async function forget() {
        try {
            await forgetPage(browserKey());
        } catch (ignored) {
        }
        page.localEdit = 0;
        page.restored = 0;
        if (page.source) await openPage(page.source);
        else reload();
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
        /* open this machine's portal session, and the page asked for (?page=) in place of the session's */
        connect: (source) => {
            if (source) pendingOpen = String(source);
            connectPortal();
        },
        openPage: openPage,
        reload: reload,
        forget: forget,
        show: show,
        sync: sync,
        savePage: savePage,
        openSaveAs: openSaveAs,
        submitSaveAs: submitSaveAs,
        consoleVid: consoleVid,
        /* the layout is the grid: the sidepanel reads it, adds to it and removes from it */
        cards: () => pageCards(),
        layout: () => pageLayout(),
        mountCard: mountCard,
        removeCard: removeCard,
        applyCards: applyCards
    });
    return page;
}

/* ── the page card's chrome (the shell) ───────────────────────────────────
   the view tabs, the save button and the save-as dialog are one page's, and they
   always drive the ACTIVE instance's page. */
export function wirePageChrome() {
    $$(".page-tabs .popup-tab").forEach((button) => button.addEventListener("click", () => {
        if (active) active.page.show(button.dataset.pageView);
    }));
    const pageSave = $("#page-save");
    if (pageSave) pageSave.addEventListener("click", () => {
        if (active) active.page.openSaveAs();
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
}

/* ── open: a page from this machine's file systems ────────────────────────
   the fsspace panel mounts in the dialog with a SELECT hook, so a click picks an
   address and reads nothing; the dialog's open button loads what was picked. the
   tree starts at the directory of the page on screen, and its space picker is the
   list the page discovered when it loaded (api.fsspaces). */
export function wireOpenPage() {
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
        const page = String(active.page.source || "");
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
        active.page.openPage(uri).catch((error) => {
            line("err", "page open: " + (error && error.message ? error.message : error));
        });
    });
}
