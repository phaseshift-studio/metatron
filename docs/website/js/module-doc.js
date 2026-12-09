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
// frame keeps it apart from the site's. This script clears the reference's page
// background, so the site's background shows through the frame, and sizes each
// frame to the document it holds, so the page scrolls once, under the sticky
// header, instead of nesting a second scrollbar. The frame and the page come from
// the same site, so the frame's document can be styled and measured; where it
// cannot (a page opened from file://), the reference keeps its own background and
// the frame the height metatron.css gives it.

(function () {
    "use strict";

    // The reference paints its own page background, black under a red glow. Clear it,
    // and give its root the frame's color-scheme: a browser backs a frame whose
    // color-scheme differs from its document's (the reference declares dark, the site
    // nothing) with an opaque canvas, which would hide the site's background anyway.
    function clear(frame, doc) {
        if (doc.getElementById("module-doc-clear")) return;
        var style = doc.createElement("style");
        style.id = "module-doc-clear";
        style.textContent = ":root { color-scheme: " + window.getComputedStyle(frame).colorScheme
            + " !important; } html, body { background: transparent !important; }";
        (doc.head || doc.documentElement).appendChild(style);
    }

    function fit(frame) {
        var doc = frame.contentDocument;
        if (!doc || !doc.documentElement) return;
        frame.style.height = doc.documentElement.scrollHeight + "px";
    }

    function show(frame) {
        var doc = frame.contentDocument;
        if (doc && doc.documentElement) {
            clear(frame, doc);
            fit(frame);
            // fonts and late layout grow the document after load
            if (doc.body && window.ResizeObserver) {
                new ResizeObserver(function () { fit(frame); }).observe(doc.body);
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
            // hidden until its background is cleared, so the reference never flashes black
            frame.style.visibility = "hidden";
        }
        frame.addEventListener("load", function () { show(frame); });
    });
})();
