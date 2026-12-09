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
// frame keeps it apart from the site's. This script sizes each frame to the
// document it holds, so the page scrolls once, under the sticky header, instead
// of nesting a second scrollbar. The frame and the page come from the same site,
// so the frame's document can be measured; where it cannot (a page opened from
// file://), the frame keeps the height metatron.css gives it.

(function () {
    "use strict";

    function fit(frame) {
        var doc = frame.contentDocument;
        if (!doc || !doc.documentElement) return;
        frame.style.height = doc.documentElement.scrollHeight + "px";
    }

    function watch(frame) {
        fit(frame);
        // fonts and late layout grow the document after load
        var doc = frame.contentDocument;
        if (doc && doc.body && window.ResizeObserver) {
            new ResizeObserver(function () { fit(frame); }).observe(doc.body);
        }
    }

    document.querySelectorAll("iframe.module-doc").forEach(function (frame) {
        frame.addEventListener("load", function () { watch(frame); });
        // a cached reference can finish loading before this deferred script runs
        var doc = frame.contentDocument;
        if (doc && doc.readyState === "complete" && doc.URL !== "about:blank") watch(frame);
    });
})();
