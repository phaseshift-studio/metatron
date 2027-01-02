"""Check published Library links and collection colors even when opened from disk."""
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile

SITE = Path(__file__).resolve().parents[3] / "docs/website"
index = (SITE / "tractatus/index.html").read_text()
grid = index.split("<main", 1)[1].split("</main>", 1)[0]
script = (SITE / "js/metatron.js").read_text()
styles = (SITE / "css/metatron.css").read_text()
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
    const chapters = [...document.querySelectorAll('.tutorial-grid a[href]:not([aria-disabled="true"])')];
    const first = links.shift();
    if (first.textContent !== "All chapters" || !first.href.endsWith("/tractatus/index.html"))
        throw Error("missing index");
    if (!chapters.length || links.length !== chapters.length) throw Error("chapter count");
    chapters.forEach((chapter, i) => {
        const link = links[i];
        if (link.textContent !== chapter.textContent || !link.getClientRects().length ||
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
        const accent = {
            book: "#5d4000", "diagram-3": "#53327b", flask: "#005348",
            files: root.getPropertyValue("--mred").trim(), "journal-text": "#762b00", boxes: "#064685"
        }[collection];
        if (root.getPropertyValue("--collection-heading").trim() !== accent)
            throw Error("section palette " + collection);
        const sample = document.createElement("span");
        sample.style.color = accent;
        document.body.append(sample);
        const expected = matchMedia("(prefers-contrast: more)").matches ? color : getComputedStyle(sample).color;
        for (const heading of document.querySelectorAll("main :is(h1, h2, h3, h4, h5, h6)")) {
            if (getComputedStyle(heading).color !== expected) throw Error("heading " + heading.outerHTML);
        }
    } else if (root.getPropertyValue("--collection")) throw Error("collection color outside the Library");
    document.body.textContent = "passed";
});
"""
check = "const highlights = " + json.dumps(highlights).replace("<", r"\u003c") + ";" + check
with tempfile.TemporaryDirectory() as tmp:
    for path, collection in [
        ("index.html", None),
        ("tractatus/type.html", "book"),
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
        page.write_text('<!doctype html><meta charset="utf-8"><style>' + styles + '</style><script>' +
                        script + '</script><body>' + nav + '<main' + grid + (title[0] if title else '') + headings +
                        '</main><script>const collection = ' + json.dumps(collection) + ';' + check + '</script>')
        result = subprocess.run([sys.argv[1], "--headless", "--no-sandbox", "--disable-gpu", "--dump-dom",
                                 page.as_uri()], capture_output=True, text=True, timeout=30, check=True)
        assert "<body>passed</body>" in result.stdout, (path, result.stderr[-1000:])
