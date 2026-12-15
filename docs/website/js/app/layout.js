/* a card's span on the grid, and moving and resizing cards */
import { plain } from '../sdk/obj_mtron_serializer.js';

/* ── card span ──────────────────────────────────────────────────────────
   a obj_card's span is [col=>n,row=>n]; a field the page leaves out is
   the UI's choice (1). the grid is 4 columns, so col is clamped to it. */
export function spanOf(value) {
    const rec = value && value.isRec ? plain(value) : (value && typeof value === "object" ? value : {});
    return {
        col: Math.max(1, Math.min(4, Number(rec.col) || 1)),
        row: rec.row == null ? null : Math.max(1, Number(rec.row) || 1)
    };
}

export function wordOf(value) {
    if (value == null) return null;
    const p = plain(value);
    return p == null ? null : String(p);
}

/* one place that turns a col/row pair into the grid placement */
export function applySpan(el, col, row) {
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
export const isGroupCard = (el) => !!(el && el.classList && el.classList.contains("multi-card"));

/* exchange two cards' places. a comment marks the first one's spot, so adjacent
   siblings and different parents both come out right. */
export function swapNodes(a, b) {
    if (!a || !b || a === b || !a.parentNode || !b.parentNode) return;
    const marker = document.createComment("swap");
    a.parentNode.insertBefore(marker, a);
    b.parentNode.insertBefore(a, b);
    marker.parentNode.insertBefore(b, marker);
    marker.remove();
}

export function nearestObjCard(grid, root, x, y) {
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

export function makeDraggable(root) {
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

export function makeResizable(root) {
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
