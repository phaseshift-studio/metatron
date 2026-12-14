/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

// ── module pages ─────────────────────────────────────────────────────────────
// A module page (ModulePageGenerator writes lib/<org>/<module>/index.html)
// frames the module's own reference, doc/<module>.doc.html, under the site
// header. The reference is a standalone page with its own stylesheet, and the
// frame keeps it apart from the site's. This script blends the reference into the
// page (its page background cleared, so the site's shows through, and its top
// spacing dropped for the site's own) and sizes each frame to the document it
// holds, so the page scrolls once, under the sticky header, instead of nesting a
// second scrollbar. The frame and the page come from the same site, so the frame's
// document can be styled and measured; where it cannot (a page opened from
// file://), the reference keeps its own look and the frame the height metatron.css
// gives it.

(function () {
    "use strict";

    // Blend the reference into the page. It paints its own page background, black under a
    // red glow with a dot grid: clear it, and give its root the frame's color-scheme, since a
    // browser backs a frame whose color-scheme differs from its document's (the reference
    // declares dark, the site nothing) with an opaque canvas, which would hide the site's
    // background anyway. The atmospheric backdrop lives in body::before/after — hide those
    // too, or the frame paints a rectangular copy of the site backdrop around the inner page.
    // It also opens with its own top padding and heading margin: drop them, so the space
    // under the header is the site's own, as on every other page. The site's stylesheet asks
    // the root for a vertical scrollbar; inside a frame sized to its document that becomes a
    // second scrollbar in the middle of the page, so clear the reference root's overflow too.
    function blend(frame, doc) {
        if (doc.getElementById("module-doc-blend")) return;
        var style = doc.createElement("style");
        style.id = "module-doc-blend";
        style.textContent = ":root { color-scheme: " + window.getComputedStyle(frame).colorScheme + " !important; }"
            + " html, body { background: transparent !important; }"
            + " body::before, body::after { display: none !important; }"
            + " html { overflow: hidden !important; }"
            + " main { padding-top: 0 !important; }"
            + " body > :first-child, main > :first-child { margin-top: 0 !important; }";
        (doc.head || doc.documentElement).appendChild(style);
    }

    // The height of the reference's own box, not its scrollHeight: the root's scrollHeight is
    // never less than the frame's viewport, so a frame sized by it could grow but never shrink
    // (narrow the window, widen it again, and the old height stays as blank space).
    function fit(frame) {
        var doc = frame.contentDocument;
        if (!doc || !doc.documentElement) return;
        frame.style.height = Math.ceil(doc.documentElement.getBoundingClientRect().height) + "px";
    }

    function show(frame) {
        var doc = frame.contentDocument;
        if (doc && doc.documentElement) {
            blend(frame, doc);
            fit(frame);
            // fonts and late layout grow the document after load
            if (doc.body && window.ResizeObserver) {
                new window.ResizeObserver(function () { fit(frame); }).observe(doc.body);
            }
        }
        frame.style.visibility = "";
    }

    document.querySelectorAll("iframe.module-doc").forEach(function (frame) {
        var doc = frame.contentDocument;
        // a cached reference can finish loading before this deferred script runs
        if (doc && doc.readyState === "complete" && doc.URL !== "about:blank") {
            show(frame);
        } else {
            // hidden until it is blended, so the reference never flashes black
            frame.style.visibility = "hidden";
        }
        frame.addEventListener("load", function () { show(frame); });
    });
})();
