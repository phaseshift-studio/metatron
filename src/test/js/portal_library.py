"""The Library lists the published Tractatus grid even when opened from disk."""
from pathlib import Path
import re
import subprocess
import sys
import tempfile

SITE = Path(__file__).resolve().parents[3] / "docs/website"
index = (SITE / "tractatus/index.html").read_text()
grid = index.split("<main", 1)[1].split("</main>", 1)[0]
script = (SITE / "js/metatron.js").read_text()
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
    document.body.textContent = "passed";
});
"""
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
