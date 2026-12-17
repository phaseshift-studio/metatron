/* a card on the page: the obj card in an article of its own, movable and resizable */
import { plain, write as writeObj } from '../sdk/obj_mtron_serializer.js';
import { activate } from './instances.js';
import { applySpan, makeDraggable, makeResizable } from './layout.js';
import { inspectReference, modalHost } from './modal.js';
import { CARDS, emptyObjCard, inspectObjCard, objCardTabTo, setObjCardView } from './obj-card.js';
import { active } from './state.js';

/* one pinned card factory: the dialog's pin and a loaded page's cards both use it.
   `opts.instance` names the machine the card reads from — a page's cards belong to
   their own instance, the dialog's to whichever machine is active. */
export function mountPinnedObjCard(env, options) {
    const opts = options || {};
    const owner = opts.instance || active;
    const root = document.createElement("article");
    root.className = "obj-card";
    root.dataset.tid = env.tid || "";
    root.dataset.vid = env.vid || "";
    if (env.card && env.card.id) root.dataset.cardId = String(env.card.id);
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
        '<button type="button" class="obj-card-expand" title="open in the obj modal · shift-click for a new tab" aria-label="expand">⛶</button>' +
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
        openObject: (obj, options) => inspectReference({
            tid: obj.tid,
            vid: obj.vid,
            raw: obj.raw,
            shortTid: obj.shortTid,
            isType: obj.isType
        }, options)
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
        }, {newTab: ev.shiftKey});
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
