"""Check published Library links and collection colors even when opened from disk."""
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile

SITE = Path(__file__).resolve().parents[3] / "docs/website"
index = (SITE / "tractatus/index.html").read_text()
publication = json.loads((SITE.parent / "published-tractatus.json").read_text())
book = re.search(r"<main\b.*?</main>", index, re.S)[0]
script = (SITE / "js/metatron.js").read_text()
styles = (SITE / "css/metatron.css").read_text() + (SITE / "css/theory.css").read_text()
highlights = [entry for entry in json.loads((SITE.parent / "published-highlights.json").read_text())
              if entry.get("enabled", True)]
for entry in highlights:
    target = SITE / "skills" / entry["skill"] / "references" / (entry["slug"] + ".html")
    assert target.is_file(), target
check = """
document.addEventListener("DOMContentLoaded", () => {
    document.querySelector(".library > button").click();
    if (document.querySelector("#collection-book").hidden)
        document.querySelector('[aria-controls="collection-book"]').click();
    const links = [...document.querySelectorAll("#collection-book a")];
    const chapters = [...document.querySelectorAll('.tractatus-chapters a[href]')];
    const first = links.shift();
    if (first.textContent !== "Table of Contents" || !first.href.endsWith("/tractatus/index.html"))
        throw Error("missing index");
    if (links.length !== chapters.length) throw Error("chapter count");
    chapters.forEach((chapter, i) => {
        const link = links[i];
        if (link.textContent !== chapter.querySelector(".chapter-key").textContent || !link.getClientRects().length ||
            link.href !== new URL(chapter.getAttribute("href"), first.href).href)
            throw Error("chapter " + chapter.textContent);
    });
    const feature = document.querySelector('[aria-labelledby="isa_dropdown"] > li:first-child');
    const overview = feature.nextElementSibling.querySelector("a");
    if (overview.href !== new URL("../instset/index.html", first.href).href) throw Error("overview");
    document.querySelector('[aria-controls="collection-diagram-3"]').click();
    const theories = document.querySelector("#collection-diagram-3");
    const indexes = [...feature.querySelectorAll("a")];
    const entries = [...theories.querySelectorAll("a")];
    if (indexes.length !== 3 || entries.length !== 8) throw Error("theory links");
    ["index", "laws", "types", "monoid", "semilattice", "ring", "poset", "directed_graph"].forEach((page, i) => {
        const url = new URL("../theory/" + page + ".html", first.href);
        if (entries[i].href !== url.href || !entries[i].getClientRects().length ||
            (i < 3 && indexes[i].href !== url.href)) throw Error("theory " + page);
    });
    document.querySelector('[aria-controls="collection-flask"]').click();
    const skills = document.querySelector("#collection-flask .library-list");
    const stars = [...skills.querySelectorAll(":scope > .skill-highlight a")];
    if (stars.length !== highlights.length) throw Error("highlight count");
    if (skills.querySelector(".skill-highlight ~ li:not(.skill-highlight)")) throw Error("highlight order");
    highlights.forEach(({skill, slug, title}, i) => {
        const link = stars[i];
        const url = new URL("../skills/" + skill + "/references/" + slug + ".html", first.href);
        if (link.href !== url.href || link.textContent !== "★" + (title ?? slug) ||
            !link.getClientRects().length || !link.querySelector('[aria-hidden="true"]'))
            throw Error("highlight " + slug);
    });
    // Switching to Skills above must leave the page in its original collection.
    for (const panel of document.querySelectorAll(".library-panel")) {
        const color = getComputedStyle(panel.querySelector("header strong")).color;
        const list = getComputedStyle(panel.querySelector(".library-list"));
        if (list.scrollbarWidth !== "thin" || !list.scrollbarColor.startsWith(color + " "))
            throw Error("list scrollbar " + panel.id);
    }
    const root = getComputedStyle(document.documentElement);
    if (collection) {
        const color = getComputedStyle(document.querySelector("#collection-" + collection + " header strong")).color;
        if (root.scrollbarWidth !== "thin" || !root.scrollbarColor.startsWith(color + " "))
            throw Error("page scrollbar " + collection);
        const [tint, border, headingColor, link, pastel] = {
            book: ["#1d1404", "#402b00", "#5d4000", "#b17d00", "#d7bb88"],
            "diagram-3": ["#181222", "#36244f", "#53327b", "#9a6cd6", "#c3a4ed"],
            flask: ["#031a16", "#003830", "#005348", "#009d8a", "#83ccc3"],
            files: ["#22100d", "#4f1e15", root.getPropertyValue("--mred").trim(), "#d65c47", "#f18179"],
            "journal-text": ["#22110a", "#4d200a", "#b86b36", "#d3612a", "#ee9977"],
            boxes: ["#0b1624", "#0f3054", "#064685", "#3789e4", "#89b8e8"]
        }[collection];
        const sample = document.createElement("span");
        document.body.append(sample);
        function rgb(hex) {
            sample.style.color = hex;
            return getComputedStyle(sample).color;
        }
        const contrast = matchMedia("(prefers-contrast: more)").matches;
        const expected = contrast ? color : rgb(headingColor);
        const ink = contrast ? color : rgb(link);
        const line = contrast ? color : rgb(border);
        if (color !== rgb(pastel) || getComputedStyle(document.querySelector("main p a")).color !== ink ||
            getComputedStyle(document.querySelector("main hr")).color !== line ||
            root.getPropertyValue("--collection-tint").trim() !== tint)
            throw Error("page palette " + collection);
        if (document.querySelector(".theory-doc")) {
            const style = (selector, pseudo) => getComputedStyle(document.querySelector(".theory-doc " + selector), pseudo);
            const branch = style(".refinements a");
            const tab = style("nav [aria-current]");
            const input = style(".filter input");
            if (branch.color !== ink || branch.filter !== "none" || tab.color !== ink || !tab.boxShadow.includes(ink) ||
                style("nav code span").color !== color || style("nav").borderBottomColor !== line ||
                style(".refinements ul").borderLeftColor !== line ||
                style(".refinements ul li > div", "::before").borderTopColor !== line ||
                input.backgroundColor !== rgb(tint) || input.borderColor !== line)
                throw Error("theory tree palette");
        }
        for (const heading of document.querySelectorAll("main :is(h1, h2, h3, h4, h5, h6)")) {
            if (getComputedStyle(heading).color !== expected) throw Error("heading " + heading.outerHTML);
        }
    } else if (root.getPropertyValue("--collection")) throw Error("collection color outside the Library");
    document.body.textContent = "passed";
});
"""
check = "const highlights = " + json.dumps(highlights).replace("<", r"\u003c") + ";" + check
contents = re.search(r'<ol class="tractatus-chapters".*?</ol>', book, re.S)[0]
with tempfile.TemporaryDirectory() as tmp:
    # Test the actual front matter with the site's layout constraints, including the narrow phone case.
    page = Path(tmp) / "book.html"
    navbar = re.search(r"<nav\b.*?</nav>", index, re.S)[0]
    page.write_text('<!doctype html><html class="library-page" data-library="tractatus"><meta charset="utf-8">' +
                    '<style>' + (SITE / "css/bootstrap.min.css").read_text() + styles + '</style><script>' +
                    script + '</script><body>' + navbar + book + '<script>const publication = ' +
                    json.dumps(publication).replace("<", r"\u003c") + """;
        document.addEventListener("DOMContentLoaded", () => {
            const rows = [...document.querySelectorAll(".tractatus-chapters > li")];
            const title = getComputedStyle(document.querySelector("#book-title"));
            if (rows.length !== publication.length || title.textShadow !== "none" || title.color !== "rgb(215, 187, 136)")
                throw Error("book title");
            rows.forEach((row, i) => {
                const {slug, title = slug, desc, enabled = true} = publication[i];
                const link = row.querySelector("a[href]");
                if (row.querySelector(".chapter-key").textContent !== title || row.querySelector(":scope > * > span:first-child").textContent !== desc)
                    throw Error("chapter order or label " + slug);
                if (enabled ? link?.getAttribute("href") !== slug + ".html" : link || !row.querySelector('[aria-disabled="true"]'))
                    throw Error("chapter publication state " + slug);
                if (row.scrollWidth > row.clientWidth + 1) throw Error("chapter layout " + slug);
            });
            if (innerWidth === 1024) {
                const menu = document.querySelector('[aria-labelledby="isa_dropdown"]');
                if (menu.getBoundingClientRect().right > document.documentElement.clientWidth)
                    throw Error("instruction sets menu outside viewport");
            }
            const columns = new Set(rows.map(row => row.offsetLeft));
            if (columns.size !== (innerWidth >= 992 ? 2 : 1) || document.querySelector("main").scrollWidth > innerWidth)
                throw Error("book columns");
            document.body.textContent = "passed";
        });
        </script>""")
    for width in (1440, 1024, 390, 320):
        result = subprocess.run([sys.argv[1], "--headless", "--no-sandbox", "--disable-gpu", "--dump-dom",
                                 f"--window-size={width},850", page.as_uri()], capture_output=True, text=True,
                                timeout=30, check=True)
        assert "<body>passed</body>" in result.stdout, (width, result.stderr[-1000:])

    for path, collection in [
        ("index.html", None),
        ("tractatus/type.html", "book"),
        ("theory/index.html", "diagram-3"),
        ("theory/monoid.html", "diagram-3"),
        ("theory/field.html", "diagram-3"),
        ("skills/metatron/references/m-instset-metatron.html", "flask"),
        ("articles/span-and-point-coefficient-algebra.html", "files"),
        ("journal/hes-seen-the-grid.html", "journal-text"),
        ("apps/git-graph.html", "boxes"),
    ]:
        source = (SITE / path).read_text()
        nav = re.search(r"<nav\b.*?</nav>", source, re.S)[0]
        title = re.search(r"<h1\b.*?</h1>", source.split("<main", 1)[1], re.S)
        page = Path(tmp) / path
        page.parent.mkdir(parents=True, exist_ok=True)
        headings = '<div class="markdown-body"><h2>Section</h2><h3>Topic</h3><h4>Detail</h4><h5>Item</h5><h6>Note</h6></div>'
        headings += '<p><a href="#sample">sample</a></p><hr>'
        if path == "theory/index.html":
            # The footer syntax highlighter wraps the path in a blue token.
            tree = source.split('<div class="theory-doc">', 1)[1].split('</main>', 1)[0]
            headings += '<div class="theory-doc">' + tree.replace(
                '<code>/m/theory</code>', '<code><span class="hljs-mtron-nanorc-blue">/m/theory</span></code>')
        page.write_text('<!doctype html><meta charset="utf-8"><style>' + styles + '</style><script>' +
                        script + '</script><body>' + nav + '<main>' + contents + (title[0] if title else '') + headings +
                        '</main><script>const collection = ' + json.dumps(collection) + ';' + check + '</script>')
        result = subprocess.run([sys.argv[1], "--headless", "--no-sandbox", "--disable-gpu", "--dump-dom",
                                 page.as_uri()], capture_output=True, text=True, timeout=30, check=True)
        assert "<body>passed</body>" in result.stdout, (path, result.stderr[-1000:])
