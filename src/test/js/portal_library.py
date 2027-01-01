"""The Library lists published chapters and skill highlights even when opened from disk."""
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
    document.body.textContent = "passed";
});
"""
check = "const highlights = " + json.dumps(highlights).replace("<", r"\u003c") + ";" + check
with tempfile.TemporaryDirectory() as tmp:
    for path in ("index.html", "tractatus/type.html", "skills/metatron/references/m-instset-metatron.html"):
        source = (SITE / path).read_text()
        nav = re.search(r"<nav\b.*?</nav>", source, re.S)[0]
        page = Path(tmp) / path
        page.parent.mkdir(parents=True, exist_ok=True)
        page.write_text('<!doctype html><meta charset="utf-8"><script>' + script + '</script><body>' +
                        nav + '<main' + grid + '</main><script>' + check + '</script>')
        result = subprocess.run([sys.argv[1], "--headless", "--no-sandbox", "--disable-gpu", "--dump-dom",
                                 page.as_uri()], capture_output=True, text=True, timeout=30, check=True)
        assert "<body>passed</body>" in result.stdout, (path, result.stderr[-1000:])
