"""Exercise the standalone module reference with bin/test/portal-browser."""
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[3]
PAGE = ROOT / "lib/phaseshift/geo/doc/geo.doc.html"
SCRIPT = ROOT / "src/main/resources/studio/phaseshift/metatron/isa/m/mach/type/instset/module.js"

CHECK = """
<script>
const reference = document.querySelector("details.module-reference");
const resources = document.querySelector("header details.module-resources");
const toggle = resources.querySelector("summary");
if (resources.open || toggle.textContent !== "module resources") throw Error("resources menu");
toggle.click();
const links = Array.from(resources.querySelectorAll("a"));
for (const href of ["../geo.instset.mtron", "../geo.svg", "geo.doc.md", "geo.doc.html",
                    "../test/geo.test.mtron", "../test/invalid.test.mtron"]) {
    if (!links.some(a => a.getAttribute("href") === href && a.getClientRects().length))
        throw Error("missing resource " + href);
}
links[0].focus();
links[0].dispatchEvent(new KeyboardEvent("keydown", {key: "Escape", bubbles: true}));
if (resources.open || document.activeElement !== toggle) throw Error("Escape");
toggle.click();
reference.querySelector("summary").click();
if (resources.open || !reference.open) throw Error("reference disclosure");
const groups = reference.querySelector(".module-groups");
const rows = Array.from(groups.querySelectorAll("[data-name]"));
if (!rows.length || rows.length !== Number(reference.querySelectorAll("summary b")[1].textContent))
    throw Error("instruction count");
for (const key of ["name", "rng", "dom"]) {
    const button = reference.querySelector("[data-by=" + key + "]");
    if (!button.getClientRects().length) throw Error("hidden " + key);
    button.click();
    const active = reference.querySelectorAll("[aria-pressed=true]");
    if (active.length !== 1 || active[0] !== button) throw Error("selection " + key);
    const labels = new Set(rows.map(row => row.dataset[key]));
    const remaining = new Set(rows);
    let heading;
    for (const child of groups.children) {
        if (child.tagName === "H3") {
            heading = child.textContent;
            if (!labels.delete(heading)) throw Error("unexpected heading " + heading);
        } else if (!remaining.delete(child) || child.dataset[key] !== heading) {
            throw Error("invalid instruction under " + heading);
        }
    }
    if (labels.size || remaining.size) throw Error("missing groups or rows for " + key);
}
document.body.textContent = "module reference passed";
</script>
"""

with tempfile.TemporaryDirectory() as tmp:
    html = PAGE.read_text()
    assert SCRIPT.read_text().strip() in html, "regenerate the geo page with mdoc"
    offline = """<meta http-equiv="Content-Security-Policy"
        content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:">"""
    page = Path(tmp) / "reference.html"
    page.write_text(html.replace("<head>", "<head>" + offline).replace("hljs.highlightAll();", "").replace("</body>", CHECK + "</body>"))
    result = subprocess.run([sys.argv[1], "--headless", "--no-sandbox", "--disable-gpu",
                             "--dump-dom", page.as_uri()], capture_output=True, text=True, timeout=30, check=True)
    assert "<body>module reference passed" in result.stdout, result.stderr[-1500:]
