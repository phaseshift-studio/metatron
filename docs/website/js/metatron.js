(function () {
    "use strict";
    // STICK NAVBAR
    window.addEventListener('scroll', function () {
        var scrolled = window.scrollY > 300;
        document.querySelectorAll('.sticky-top').forEach(function (el) {
            if (scrolled) {
                el.classList.add('shadow-sm');
                el.style.top = '0px';
            } else {
                el.classList.remove('shadow-sm');
                el.style.top = '-100px';
            }
        });
        document.querySelectorAll('.back-to-top').forEach(function (el) {
            el.classList.toggle('show', scrolled);
        });
    });
    // A large instruction set has thousands of code fragments and equations.
    // Prepare each once as it approaches the viewport, including newly opened dialogs.
    function nearViewport(render) {
        const observer = new IntersectionObserver(entries => {
            const visible = [];
            for (const entry of entries) {
                if (!entry.isIntersecting) continue;
                observer.unobserve(entry.target);
                visible.push(entry.target);
            }
            if (visible.length) render(visible);
        }, { rootMargin: '600px 0px' });
        return observer;
    }

    function observeMath() {
        const observer = nearViewport(elements => window.MathJax.typesetPromise(elements));
        const text = document.createTreeWalker(document.querySelector('main'), NodeFilter.SHOW_TEXT);
        while (text.nextNode()) {
            const node = text.currentNode;
            if (!node.data.includes('\\(') && !node.data.includes('\\[')) continue;
            if (!node.parentElement.closest('code, pre:not(.mathjax_process), script, style')) {
                observer.observe(node.parentElement);
            }
        }
    }

    document.addEventListener('DOMContentLoaded', function () {
        if (!document.getElementById('instset-subnav') || typeof IntersectionObserver === 'undefined') return;
        // The header appends the async MathJax script during this same event.
        if (!window.MathJax) window.MathJax = { startup: { pageReady: observeMath } };

        // Limit highlightAll before its window listener runs. The copy plugin
        // reads layout after each block, even for inline links with hidden buttons.
        if (typeof hljs === 'undefined') return;
        hljs.configure({ cssSelector: 'pre code:not(main code)' });
        const observer = nearViewport(blocks => blocks.forEach(code => hljs.highlightElement(code)));
        for (const code of document.querySelectorAll('main pre code')) {
            // Reserve the final line height before following a deep link.
            code.classList.add('hljs');
            if (!code.closest('.mtron-inline')) observer.observe(code);
        }
    });

    // The preprocessor records physical result lines, never the error text.
    // Run after highlight.js has replaced the transcript with syntax spans.
    window.addEventListener('DOMContentLoaded', function () {
        for (const block of document.querySelectorAll('[class*="expected-failure-"]')) {
            // AsciiDoc puts roles on the listing. Markdown keeps the fence intact
            // and puts the same roles on a hidden element immediately before it.
            const listing = block.hidden ? block.nextElementSibling : block;
            const code = listing?.querySelector('code.language-mtron');
            if (!code) continue;
            const text = document.createTreeWalker(code, NodeFilter.SHOW_TEXT);
            const marks = [];
            let line = 1;
            let start = true;
            while (text.nextNode()) {
                const node = text.currentNode;
                for (let i = 0; i < node.length; i++) {
                    if (start && block.classList.contains('expected-failure-' + line)) marks.push([node, i]);
                    start = node.data[i] === '\n';
                    if (start) line++;
                }
            }
            // Split from the end so earlier offsets in the same text node stay valid.
            code.classList.add('has-expected-failure');
            for (const [node, offset] of marks.reverse()) {
                const mark = document.createElement('span');
                mark.className = 'expected-failure';
                mark.setAttribute('role', 'img');
                mark.setAttribute('aria-label', 'expected failure');
                mark.title = 'expected failure';
                node.splitText(offset).before(mark);
            }
        }
    });

    // SYNTAX HIGHLIGHTING IN <code> SNIPPETS
    // (pages that do not ship highlight.js — e.g. 404.html — must still run the rest of this file)
    if (typeof hljs !== 'undefined') hljs.highlightAll();

    document.addEventListener('DOMContentLoaded', function () {
        // BACK TO TOP
        document.querySelectorAll('.back-to-top').forEach(function (el) {
            el.addEventListener('click', function (e) {
                e.preventDefault();
                window.scrollTo({ top: 0, behavior: 'smooth' });
            });
        });

        // Initialize tooltips
        document.querySelectorAll('[data-bs-toggle="tooltip"]').forEach(function (el) {
            new bootstrap.Tooltip(el);
        });

        // LECTURE SEARCH FILTERING
        var search = document.getElementById('lecture-search');
        var clearSearch = document.getElementById('clear-search');

        if (search) {
            search.addEventListener('keyup', function () {
                var rawValue = search.value.toLowerCase();

                // Show/hide clear button
                if (clearSearch) {
                    clearSearch.style.display = rawValue.length > 0 ? '' : 'none';
                }

                // Tokenize search input (respecting quotes for multi-word tokens)
                var tokens = [];
                var regex = /[^\s"']+|"([^"]*)"|'([^']*)'/g;
                var match;
                while ((match = regex.exec(rawValue)) !== null) {
                    // Get the captured group if it was quoted, otherwise the full match
                    tokens.push(match[1] || match[2] || match[0]);
                }

                document.querySelectorAll('.tutorial-grid button').forEach(function (btn) {
                    var btnText = btn.textContent.toLowerCase();
                    var selector = btn.getAttribute('data-bs-target');
                    var target = selector ? document.querySelector(selector) : null;
                    var contentText = target ? target.textContent.toLowerCase() : '';
                    var fullSearchableText = btnText + " " + contentText;

                    var toggle = true;
                    if (tokens.length > 0) {
                        for (var i = 0; i < tokens.length; i++) {
                            if (fullSearchableText.indexOf(tokens[i]) === -1) {
                                toggle = false;
                                break;
                            }
                        }
                    }

                    btn.style.display = toggle ? '' : 'none';
                });
            });
        }

        // Clear search button functionality
        if (clearSearch) {
            clearSearch.addEventListener('click', function () {
                clearSearch.style.display = 'none';
                if (search) {
                    search.value = '';
                    search.dispatchEvent(new Event('keyup'));
                    search.focus();
                }
            });
        }

        var customDocs = document.getElementById('custom-docs');
        var pdfExport = document.getElementById('pdf-export-container');

        // REORDER PANELS BY CLICK ORDER
        document.querySelectorAll('.tutorial-grid button').forEach(function (btn) {
            btn.addEventListener('click', function () {
                var selector = btn.getAttribute('data-bs-target');
                var target = selector ? document.querySelector(selector) : null;

                // Move the element to the end of the container
                // to ensure it appears in the order it was clicked.
                if (target && customDocs) {
                    customDocs.appendChild(target);
                }

                // Hide tooltip when button is clicked (to avoid it staying on screen)
                var tooltip = bootstrap.Tooltip.getInstance(btn);
                if (tooltip) tooltip.hide();

                // Show PDF export button and the custom-docs panel when a tutorial is active
                // We use setTimeout to allow Bootstrap to start the collapse animation/state change
                var checkVisibility = function () {
                    var anyVisible = document.querySelector('#custom-docs .collapse.show, #custom-docs .collapse.collapsing');
                    if (anyVisible) {
                        if (pdfExport) pdfExport.style.display = '';
                        if (customDocs) customDocs.style.display = '';
                    } else {
                        if (pdfExport) pdfExport.style.display = 'none';
                        if (customDocs) customDocs.style.display = 'none';
                    }
                };

                // Check multiple times to catch state transitions
                setTimeout(checkVisibility, 50);
                setTimeout(checkVisibility, 250);
                setTimeout(checkVisibility, 500);
            });
        });

        // HANDLE URL FRAGMENTS (HASH) FOR DIRECT TUTORIAL ACCESS
        var handleHash = function () {
            var hash = window.location.hash;
            if (!hash || hash.length <= 1) return;

            var fragment = decodeURIComponent(hash.substring(1));

            // ── Case 1: Fragment matches an element ID on the page ──
            var targetEl = document.getElementById(fragment);
            if (targetEl) {
                // Find the enclosing .collapse panel (if any)
                var panel = targetEl.closest('.collapse');
                if (panel) {
                    var panelId = panel.id; // e.g. "card-0"
                    // Open the panel by clicking its grid button
                    var btn = document.querySelector('.tutorial-grid button[data-bs-target="#' + panelId + '"]');
                    if (btn && btn.getAttribute('aria-expanded') === 'false') {
                        btn.click();
                    }
                }
                // Scroll to the target after the collapse animation completes
                // (or immediately if no panel was opened)
                var delay = panel ? 650 : 100;
                setTimeout(function () {
                    if (customDocs) customDocs.style.display = '';
                    if (pdfExport) pdfExport.style.display = '';
                    window.scrollTo({
                        top: targetEl.getBoundingClientRect().top + window.pageYOffset - 120,
                        behavior: 'smooth'
                    });
                }, delay);
                return;
            }

            // ── Case 2: Fragment matches a card panel ID directly ──
            if (/^card-\d+$/.test(fragment)) {
                var cardBtn = document.querySelector('.tutorial-grid button[data-bs-target="#' + fragment + '"]');
                if (cardBtn && cardBtn.getAttribute('aria-expanded') === 'false') {
                    cardBtn.click();
                    setTimeout(function () {
                        if (customDocs) customDocs.style.display = '';
                        if (pdfExport) pdfExport.style.display = '';
                        if (customDocs) {
                            window.scrollTo({
                                top: customDocs.getBoundingClientRect().top + window.pageYOffset - 100,
                                behavior: 'smooth'
                            });
                        }
                    }, 600);
                }
                return;
            }

            // ── Case 3: Fragment matches a tutorial name (legacy behavior) ──
            var tutorialName = fragment.toLowerCase();
            var found = false;
            var buttons = document.querySelectorAll('.tutorial-grid button');
            for (var i = 0; i < buttons.length; i++) {
                var btnText = buttons[i].textContent.trim().toLowerCase();
                // Match by exact name or slugified name (replace spaces with dashes)
                if (btnText === tutorialName || btnText.replace(/\s+/g, '-') === tutorialName || btnText.replace(/\s+/g, '') === tutorialName) {
                    // Only click if it's not already open (aria-expanded="false")
                    if (buttons[i].getAttribute('aria-expanded') === 'false') {
                        buttons[i].click();
                    }

                    found = true;
                    break;
                }
            }

            if (found) {
                // Smooth scroll to the custom-docs area after a short delay
                setTimeout(function () {
                    if (customDocs && (customDocs.offsetWidth > 0 || customDocs.offsetHeight > 0)) {
                        window.scrollTo({
                            top: customDocs.getBoundingClientRect().top + window.pageYOffset - 100,
                            behavior: 'smooth'
                        });
                    }
                }, 600);
            }
        };

        // Run on load
        handleHash();

        // Also run when hash changes without page reload
        window.addEventListener('hashchange', handleHash);

        if (customDocs) {
            // Handle close button click to update container visibility
            customDocs.addEventListener('click', function (e) {
                var close = e.target.closest('.btn-close');
                if (!close) return;

                e.preventDefault();
                e.stopPropagation();

                // Find the ID of the collapse panel this close button belongs to
                var targetId = close.getAttribute('data-bs-target');

                // Find the corresponding grid button that toggles this panel
                // and trigger a click on it to ensure both the panel closes
                // and the button's 'active' state (if any) is updated.
                // We search in .tutorial-grid to find the button with the same data-bs-target
                var gridBtn = document.querySelector('.tutorial-grid button[data-bs-target="' + targetId + '"]');
                if (gridBtn) gridBtn.click();

                // Hide tooltip when close button is clicked
                var tooltip = bootstrap.Tooltip.getInstance(close);
                if (tooltip) tooltip.hide();
            });

            // Handle copy URL button click
            customDocs.addEventListener('click', function (e) {
                var copy = e.target.closest('.btn-copy-url');
                if (!copy) return;

                e.preventDefault();
                e.stopPropagation();

                var panel = copy.closest('.collapse');
                var panelId = panel ? panel.id : '';
                var gridBtn = document.querySelector('.tutorial-grid button[data-bs-target="#' + panelId + '"]');
                var tutorialName = gridBtn ? gridBtn.textContent.trim() : '';

                // Construct the full URL with the fragment
                var hash = tutorialName.replace(/\s+/g, '-').toLowerCase();
                var url = window.location.origin + window.location.pathname + window.location.search + '#' + hash;

                // Copy to clipboard
                var temp = document.createElement('input');
                document.body.appendChild(temp);
                temp.value = url;
                temp.select();
                document.execCommand('copy');
                temp.remove();

                // Show feedback via tooltip
                var tooltip = bootstrap.Tooltip.getOrCreateInstance(copy);
                var originalTitle = copy.getAttribute('data-bs-original-title') || copy.getAttribute('title') || '';
                tooltip.setContent({ '.tooltip-inner': 'copied' });
                tooltip.show();
                setTimeout(function () {
                    tooltip.hide();
                    tooltip.setContent({ '.tooltip-inner': originalTitle });
                }, 2000);
            });
        }

        // Legacy redirect from the hash-only home page
        if (window.location.hash.substring(1) === "1") {
            window.location.href = "tractatus/index.html";
        }

        // FEATURE GRID INTERACTIONS
        document.addEventListener('click', function (e) {
            var zoomable = e.target.closest('.zoomable');
            if (zoomable) {
                zoomable.classList.toggle('zoomed');
            }
        });

        document.addEventListener('click', function (e) {
            var trigger = e.target.closest('.feature-modal-trigger');
            if (!trigger) return;
            var flipBox = trigger.closest('.flip-box');
            if (!flipBox) return;
            var title = flipBox.querySelector('.feature-title-src');
            var icon = flipBox.querySelector('.feature-icon-src');
            var content = flipBox.querySelector('.feature-modal-content');
            modalPanel(
                title ? title.textContent : '',
                icon ? icon.textContent : '',
                content ? content.innerHTML : ''
            );
        });
    });
})();

function slideShowPage(id) {
    window.location.href = id === 0 ? "index.html" : "tractatus/index.html";
}

function modalPanel(title, icon, htmlBody) {
    // Move modal to body to escape stacking context traps
    // (e.g., #content { position: relative; z-index: 1 } would otherwise
    // trap the modal's z-index below the backdrop's, rendering it unclickable)
    const panel = document.getElementById('modalPanel');
    if (panel && panel.parentElement !== document.body) {
        document.body.appendChild(panel);
    }

    // Destroy any existing modal instance to avoid state issues
    const existingModal = panel ? bootstrap.Modal.getInstance(panel) : null;
    if (existingModal) {
        existingModal.dispose();
    }
    // Defense in depth: ensure no leftover backdrop or body state
    document.querySelectorAll('.modal-backdrop').forEach(function (el) {
        el.remove();
    });
    document.body.classList.remove('modal-open');

    if (panel) {
        panel.innerHTML = `
    <div class="modal-dialog modal-dialog-centered modal-lg">
        <div class="modal-content bg-secondary text-light">
            <div class="modal-header border-bottom border-primary">
                <div class="bg-dark d-flex flex-shrink-0 align-items-center justify-content-center me-3" style="width: 50px; height: 50px;">
                    <img src="${icon}" alt="${title}" width="32" height="32" class="icon-color">
                </div>
                <h4 class="modal-title text-uppercase">${title}</h4>
                <button type="button" class="btn-close btn-close-white" data-bs-dismiss="modal" aria-label="Close"></button>
            </div>
            <div class="modal-body">
                ${htmlBody}
            </div>
        </div>
    </div>
`;

        // Create a new modal instance and show it
        const modal = new bootstrap.Modal(panel, {
            backdrop: true,
            keyboard: true
        });
        modal.show();
    }
}

function featurePanel(id) {
    const el = document.getElementById(id);
    if (!el) return;

    const title = el.getAttribute('data-title');
    const icon = el.getAttribute('data-icon');
    const backImage = el.getAttribute('data-back-image');
    const front = el.querySelector('.feature-front');
    const modal = el.querySelector('.feature-modal');
    const frontHTML = front ? front.innerHTML : '';
    const modalHTML = modal ? modal.innerHTML : '';

    const wrapper = document.createElement('div');
    wrapper.innerHTML = `
<div id="${id}" class="col-lg-4 col-md-6 wow fadeInUp flip-box" data-wow-delay="0.1s">
   <div class="flip-box-inner">
      <div class="flip-box-front">
         <div class="service-item position-relative overflow-hidden bg-secondary d-flex h-100 p-1 ps-1">
            <div class="bg-dark d-flex flex-shrink-0 align-items-center justify-content-center"
               style="width: 60px; height: 60px;">
               <img src="${icon}" alt="${title}" width="32" height="32"
                  class="icon-color">
            </div>
            <div class="ps-2 p-3">
               <h3 class="text-uppercase mb-4">${title}</h3>
               ${frontHTML}
            </div>
         </div>
      </div>
      <div class="flip-box-back">
        <div class="d-flex justify-content-center align-items-center overflow-hidden bg-secondary h-100">
            <div class="row">
                <a class="feature-modal-trigger" href="javascript:void(0);">
                    <img src="${backImage}" alt="${title}" class="icon-color" width="100%" height="100%"/>
                </a>
            </div>
            <div class="row">
                <div class="col position-absolute bottom-0 end-0 d-flex justify-content-center">
                    <a class="feature-modal-trigger" href="javascript:void(0);">learn more</a>
                </div>
            </div>
        </div>
        <div class="feature-modal-content" style="display:none;">
            ${modalHTML}
        </div>
        <div class="feature-icon-src" style="display:none;">${icon}</div>
        <div class="feature-title-src" style="display:none;">${title}</div>
      </div>
   </div>
</div>
`;
    el.replaceWith(wrapper.firstElementChild);
}

// DOCUMENT CONTENTS (Legend): the legend's details list opens as a rail where the margin
// is wide (metatron.css draws it beside the text column), and the rail marks the section being read, opening its
// subsections only. Narrower, it stays the closed "Contents" line above the prose.
(function () {
    "use strict";
    var contents = function () {
        var nav = document.querySelector('nav.legend-index');
        if (!nav) return;
        var details = nav.querySelector('details');
        var wide = window.matchMedia('(min-width: 1400px)');
        var fit = function () { details.open = wide.matches; };
        fit();
        if (wide.addEventListener) wide.addEventListener('change', fit);
        // The overview's refinement tree links to other pages, not sections of this one.
        if (nav.classList.contains('theory-tree')) return;
        var items = Array.prototype.slice.call(nav.querySelectorAll('li'));
        var heads = items.map(function (li) {
            var a = li.querySelector('a');
            return a ? document.getElementById(decodeURIComponent(a.hash.slice(1))) : null;
        });
        // each entry's top-level entry, so a section opens with its subsections
        var owner = [];
        items.forEach(function (li, i) {
            owner.push(0 === i || li.classList.contains('legend-lvl-2') ? i : owner[i - 1]);
        });
        nav.classList.add('legend-spy');
        var current = -1;
        var mark = function () {
            var at = 0;
            heads.forEach(function (h, i) {
                if (h && h.getBoundingClientRect().top < 140) at = i;
            });
            if (at === current) return;
            current = at;
            items.forEach(function (li, i) {
                li.classList.toggle('legend-active', i === at);
                li.classList.toggle('legend-open', owner[i] === owner[at]);
            });
        };
        var queued = false;
        // capture: the page may scroll in an inner element rather than the window; a short timer, not a frame, so a
        // page that paints no frames (a hidden pane) still marks
        document.addEventListener('scroll', function () {
            if (queued) return;
            queued = true;
            setTimeout(function () {
                queued = false;
                mark();
            }, 60);
        }, {capture: true, passive: true});
        mark();
    };
    // this file loads in the page's head, before the article it reads
    if ('loading' === document.readyState) document.addEventListener('DOMContentLoaded', contents);
    else contents();
})();

// THE CALLOUT LINKS (Marko, 2026-12-13): a callout's title gets the link the footer gives each heading, an
// a.heading-anchor that copies the address of its place and shows the footer's "Link copied" toast, so a reader can
// share a link into the middle of an article. A callout takes its id from its title (box-<title>) unless its <aside>
// names one, and the footer's navigateToHash scrolls to it at load.
(function () {
    "use strict";
    var slug = function (text) {
        return text.normalize('NFKD').replace(/[\u0300-\u036f]/g, '').toLowerCase()
            .replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '');
    };
    var links = function () {
        document.querySelectorAll('.article-body aside.deep-dive, .article-body aside.margin-footnote, .markdown-body aside.deep-dive').forEach(function (aside) {
            // the title is a paragraph of bold text alone, so a box opening on a bold run-in has none
            var line = aside.querySelector(':scope > p:first-child');
            var title = line && line.querySelector(':scope > strong');
            if (!title || line.textContent.trim() !== title.textContent.trim()) return;
            if (!aside.id) {
                var id = 'box-' + slug(title.textContent);
                for (var n = 2; document.getElementById(id); n++) id = 'box-' + slug(title.textContent) + '-' + n;
                aside.id = id;
            }
            var anchor = document.createElement('a');
            anchor.className = 'heading-anchor bi bi-link-45deg';
            anchor.href = '#' + aside.id;
            anchor.title = 'Copy link to this section';
            anchor.setAttribute('aria-label', 'Copy link to section');
            anchor.addEventListener('click', function (e) {
                e.preventDefault();
                var url = window.location.origin + window.location.pathname + '#' + aside.id;
                var copied = function () {
                    anchor.classList.add('copied');
                    var toast = document.querySelector('.heading-toast');
                    if (toast) {
                        toast.classList.add('show');
                        setTimeout(function () { toast.classList.remove('show'); }, 1800);
                    }
                    setTimeout(function () { anchor.classList.remove('copied'); }, 1500);
                };
                (navigator.clipboard ? navigator.clipboard.writeText(url) : Promise.reject()).then(copied).catch(function () {
                    var tmp = document.createElement('input');
                    tmp.value = url;
                    document.body.appendChild(tmp);
                    tmp.select();
                    document.execCommand('copy');
                    document.body.removeChild(tmp);
                    copied();
                });
            });
            line.appendChild(anchor);
        });
    };
    // this file loads in the page's head, before the article it reads
    if ('loading' === document.readyState) document.addEventListener('DOMContentLoaded', links);
    else links();
})();

// The generated menus are the catalog. Keep the original links and the skills accordion.
(function () {
    'use strict';
    function theoryList(index) {
        const list = document.createElement('ul');
        const indexes = document.createElement('li');
        indexes.className = 'theory-indexes';
        list.append(indexes);
        for (const [page, label] of [
            ['index', 'theory hierarchy'],
            ['laws', 'laws of computation'],
            ['types', 'types and their theories']
        ]) {
            const link = document.createElement('a');
            link.href = new URL(page + '.html', index.href).href;
            link.textContent = label;
            indexes.append(link);
        }
        const heading = document.createElement('li');
        heading.className = 'library-label';
        heading.textContent = 'start with a question';
        list.append(heading);
        for (const [name, question] of [
            ['monoid', 'when can a reduction be split into parts?'],
            ['semilattice', 'when can duplicate values be ignored?'],
            ['ring', 'how can an earlier contribution be canceled?'],
            ['poset', 'must every pair of values be comparable?'],
            ['directed_graph', 'how does a loop contribute to degree?']
        ]) {
            const row = document.createElement('li');
            const link = document.createElement('a');
            link.href = new URL(name + '.html', index.href).href;
            link.className = 'dropdown-item';
            const code = document.createElement('code');
            code.textContent = name;
            link.append(question, code);
            row.append(link);
            list.append(row);
        }
        return list;
    }

    function library() {
        const root = document.querySelector('.navbar .library');
        if (!root) return;
        const nav = root.parentElement;
        const trigger = root.querySelector('button');
        const browser = root.querySelector('#library-browser');
        const desktop = matchMedia('(min-width: 992px)');
        const books = nav.querySelector('a[href$="tractatus/index.html"]');
        const theories = nav.querySelector('a[href$="theory/index.html"]');
        const collections = [
            [books, 'The Tractatus', 'A treatise', 'book', 'tractatus'],
            [theories, 'Algebraic Theories', '/m/theory', 'diagram-3', 'theory'],
            [nav.querySelector('#skills_dropdown'), 'Agent Skills', 'A laboratory manual', 'flask', 'skills'],
            [nav.querySelector('#articles-dropdown'), 'Articles', 'A collection of papers', 'files', 'articles'],
            [nav.querySelector('#journal-dropdown'), 'Journal', 'A field notebook', 'journal-text', 'journal'],
            [nav.querySelector('#apps-dropdown'), 'Applications', 'A workshop', 'boxes', 'apps']
        ];
        const entries = [];
        let active;
        let closeTimer;
        function mark(list) {
            for (const link of list.querySelectorAll('a:not(.article-format)')) {
                if (link.pathname === location.pathname) link.setAttribute('aria-current', 'page');
            }
        }
        function select(entry) {
            active = entry;
            for (const item of entries) {
                item.button.setAttribute('aria-expanded', String(item === entry));
                item.panel.hidden = item !== entry;
            }
        }
        for (const [source, title, subtitle, icon, palette] of collections) {
            if (!source) continue;
            const original = source.closest('li');
            const button = document.createElement('button');
            const panel = document.createElement('section');
            const id = 'collection-' + icon;
            button.type = 'button';
            button.className = 'library-choice';
            button.setAttribute('aria-controls', id);
            button.innerHTML = '<i aria-hidden="true" class="bi bi-' + icon + '"></i>' + title;
            panel.className = 'library-panel dropdown-menu-dark';
            panel.id = id;
            panel.setAttribute('aria-label', title);
            panel.innerHTML = '<header><strong>' + title + '</strong><em>' + subtitle + '</em></header>';
            for (const el of [button, panel]) el.dataset.library = palette;
            let list = source === theories ? theoryList(source) : original.querySelector('ul');
            if (source === books) {
                list ??= document.createElement('ul');
                list.hidden = false;
                books.className = 'dropdown-item';
                books.textContent = 'Table of Contents';
                const index = document.createElement('li');
                index.append(books);
                list.prepend(index);
            }
            list.className = 'library-list';
            list.removeAttribute('aria-labelledby');
            mark(list);
            panel.append(list);
            browser.append(button, panel);
            if (source !== theories) original.remove();
            const entry = { button, panel, source, list, palette };
            entries.push(entry);
            button.addEventListener('pointerenter', e => {
                if (!desktop.matches || e.pointerType !== 'mouse') return;
                if (active?.panel.contains(document.activeElement)) button.focus({ preventScroll: true });
                select(entry);
            });
            button.addEventListener('click', () => select(!desktop.matches && active === entry ? null : entry));
        }
        const collection = entries.find(e => e.list.querySelector('[aria-current]')) ||
            entries.find(e => {
                const first = e.list.querySelector('a');
                if (!first) return false;
                const base = e.source.id === 'skills_dropdown' ? '../' : '.';
                return location.pathname.startsWith(new URL(base, first.href).pathname);
            });
        // The page keeps its own color while the reader browses other collections.
        if (collection) {
            document.documentElement.classList.add('library-page');
            document.documentElement.dataset.library = collection.palette;
        }
        const current = collection || entries.find(e => e.source.id === 'articles-dropdown') || entries[0];
        let pinned = false;
        function open() {
            clearTimeout(closeTimer);
            if (!browser.hidden) return;
            browser.hidden = false;
            trigger.setAttribute('aria-expanded', 'true');
            select(current);
            const here = current.list.querySelector('[aria-current]');
            if (here && here.offsetTop + here.offsetHeight > current.list.clientHeight) current.list.scrollTop = Math.max(0, here.offsetTop - current.list.clientHeight / 2);
        }
        function close() {
            pinned = false;
            browser.hidden = true;
            trigger.setAttribute('aria-expanded', 'false');
        }
        // Bootstrap dropdowns opened by click must not sit on top of the Library.
        root.addEventListener('pointerenter', () => {
            for (const other of nav.querySelectorAll('.dropdown-toggle.show')) {
                window.bootstrap?.Dropdown.getInstance(other)?.hide();
            }
        });
        root.hidden = false;
        nav.classList.add('has-library');
        root.addEventListener('pointerenter', e => {
            if (desktop.matches && e.pointerType === 'mouse') open();
        });
        root.addEventListener('pointerleave', () => {
            if (desktop.matches && !root.matches(':focus-within')) closeTimer = setTimeout(close, 150);
        });
        trigger.addEventListener('click', e => {
            if (browser.hidden) {
                open();
                pinned = true;
            } else if (!desktop.matches || !e.detail || pinned) close();
            else pinned = true;
        });
        document.addEventListener('pointerdown', e => { if (!root.contains(e.target)) close(); });
        desktop.addEventListener('change', close);
        nav.addEventListener('pointerover', e => {
            if (desktop.matches && !root.contains(e.target) && e.target.closest('.nav-link')) close();
        });
        root.addEventListener('focusout', e => { if (e.relatedTarget && !root.contains(e.relatedTarget)) close(); });
        root.addEventListener('keydown', e => {
            if (e.key === 'Escape') {
                close();
                trigger.focus();
                return;
            }
            if (e.key === 'ArrowLeft' && active?.panel.contains(e.target)) {
                e.preventDefault();
                active.button.focus();
                return;
            }
            const index = entries.findIndex(item => item.button === e.target);
            if (index < 0 && e.target !== trigger) return;
            if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
                e.preventDefault();
                open();
                const step = e.key === 'ArrowDown' ? 1 : -1;
                const next = index < 0 ? current : entries[(index + step + entries.length) % entries.length];
                select(next);
                next.button.focus();
            } else if (e.key === 'ArrowRight' && index >= 0) {
                select(entries[index]);
                active.list.querySelector('a')?.focus();
            }
        });
    }
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', library);
    else library();
})();

// The Markdown stays linear until the browser can present each experiment in a native dialog.
(function () {
    "use strict";
    // Only plot complete answers of the requested shape. Other answers keep their terminal spelling.
    function plot(sample, kind) {
        if (!kind) return;
        const rows = sample.textContent.split('\n').map(line =>
            /^(?:\{(\d+)\})?(?:(\d+)|\[(-?\d+),(-?\d+)\])$/.exec(line));
        if (!rows.length || rows.length > 512 || rows.some(row => !row || (kind === 'points' ? !row[3] : !row[2]))) return;
        const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
        svg.setAttribute('viewBox', '0 0 216 160');
        function mark(tag, attrs) {
            const shape = document.createElementNS(svg.namespaceURI, tag);
            for (const [key, value] of Object.entries(attrs)) shape.setAttribute(key, value);
            svg.append(shape);
        }
        const counts = rows.map(row => Number(row[1] || 1));
        const peak = Math.max(...counts);
        if (!peak || !counts.every(Number.isSafeInteger)) return;
        if (kind === 'points') {
            const xs = rows.map(row => Number(row[3]));
            const ys = rows.map(row => Number(row[4]));
            if (![...xs, ...ys].every(Number.isSafeInteger)) return;
            const dx = Math.max(...xs) - Math.min(...xs);
            const dy = Math.max(...ys) - Math.min(...ys);
            const scale = 134 / Math.max(dx, dy, 1);
            const left = Math.min(...xs), top = Math.max(...ys);
            rows.forEach((row, i) => mark('circle', {
                cx: 108 + (xs[i] - left - dx / 2) * scale,
                cy: 80 + (top - ys[i] - dy / 2) * scale,
                r: Math.min(11, scale / 3) * Math.sqrt(counts[i] / peak)
            }));
        } else if (kind === 'counts') {
            const step = 210 / rows.length;
            counts.forEach((count, i) => {
                const height = Math.max(2, 128 * count / peak);
                mark('rect', {x: 3 + (i + .12) * step, y: 144 - height, width: .76 * step, height});
            });
        } else if (kind === 'binary') {
            const values = rows.map(row => Number(row[2]));
            if (!values.every(Number.isSafeInteger)) return;
            const digits = Math.max(...values).toString(2).length;
            const step = Math.min(140 / rows.length, 200 / digits);
            values.forEach((value, i) => {
                const bits = value.toString(2).padStart(digits, '0');
                const text = Array.from(bits).join('  ');
                mark('text', {x: 108, y: 80 + (i + .5 - rows.length / 2) * step,
                    'text-anchor': 'middle', 'dominant-baseline': 'central', 'font-size': step * .83});
                svg.lastChild.textContent = text;
            });
        } else return;
        sample.replaceChildren(svg);
    }

    function laboratories() {
        if (typeof HTMLDialogElement === 'undefined') return;
        const dialogs = new Map();
        for (const lab of document.querySelectorAll('.markdown-body laboratory')) {
            for (const experiment of lab.querySelectorAll(':scope > experiment')) {
                const heading = experiment.querySelector('h2,h3,h4,h5,h6');
                const title = experiment.getAttribute('name') || heading?.textContent;
                if (!title) continue;
                const number = String(dialogs.size + 1).padStart(2, '0');
                if (!experiment.id) experiment.id = 'experiment-' + number;
                const hash = '#' + encodeURIComponent(experiment.id);
                const preview = experiment.querySelector('[data-thumbnail]');
                const button = document.createElement('button');
                button.type = 'button';
                button.className = 'experiment-open';
                button.setAttribute('aria-haspopup', 'dialog');
                const sample = document.createElement('span');
                sample.className = 'experiment-sample';
                sample.setAttribute('aria-hidden', 'true');
                const answer = preview?.dataset.thumbnail || '';
                const drawing = answer.match(/^==>(?:pipe|histo|mtrx|pnt)_str::"""\n([\s\S]*?)\n\s*"""$/);
                if (answer.startsWith('==>pnt_str::')) sample.classList.add('experiment-points');
                sample.textContent = drawing ? drawing[1].replace(/^   /gm, '') : answer.replace(/^==>/gm, '');
                plot(sample, experiment.getAttribute('plot'));
                const label = document.createElement('span');
                label.className = 'experiment-label';
                label.dataset.number = number;
                label.textContent = title;
                button.append(sample, label);
                const dialog = document.createElement('dialog');
                dialog.className = 'experiment-dialog';
                dialog.setAttribute('aria-label', title);
                const close = document.createElement('button');
                close.type = 'button';
                close.className = 'experiment-close';
                close.setAttribute('aria-label', 'Close experiment');
                close.textContent = '×';
                dialog.append(close);
                if (!heading) {
                    const h = document.createElement('h3');
                    h.textContent = title;
                    dialog.append(h);
                }
                dialog.append(...experiment.childNodes);
                experiment.append(button, dialog);
                dialogs.set(hash, dialog);
                button.addEventListener('click', () => {
                    history.pushState(null, '', hash);
                    showExperiment();
                });
                close.addEventListener('click', () => dialog.close());
                dialog.addEventListener('close', () => {
                    if (location.hash === hash && !dialog.open)
                        history.replaceState(null, '', location.pathname + location.search);
                });
                dialog.addEventListener('click', event => {
                    if (event.target !== dialog) return;
                    const rect = dialog.getBoundingClientRect();
                    if (event.clientX < rect.left || event.clientX > rect.right ||
                        event.clientY < rect.top || event.clientY > rect.bottom) dialog.close();
                });
            }
        }
        function showExperiment() {
            for (const [hash, dialog] of dialogs) {
                if (hash !== location.hash && dialog.open) dialog.close();
                if (hash === location.hash && !dialog.open) {
                    dialog.showModal();
                    dialog.scrollTop = 0;
                }
            }
        }
        if (dialogs.size) {
            window.addEventListener('hashchange', showExperiment);
            showExperiment();
        }
    }
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', laboratories);
    else laboratories();
})();
