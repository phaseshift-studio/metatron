"""Check the generated theory pages and their offline interactions with bin/test/portal-browser."""
from collections import defaultdict
from html import unescape
from pathlib import Path
import re
import subprocess
import sys
import tempfile
from urllib.parse import urlsplit, parse_qs

SITE = Path(__file__).resolve().parents[3] / "docs/website"
THEORY = SITE / "theory"
pages = {p.name: p.read_text().split('<div class="theory-doc">', 1)[1].split("</main>")[0]
         for p in THEORY.glob("*.html")}
assert len(pages) >= 26, "missing theory pages"
overview = (SITE / "instset/index.html").read_text().split("<main", 1)[1].split("</main>")[0]
tree = overview.split('class="legend-index legend-left theory-tree"', 1)[1].split("</nav>", 1)[0]
expected = re.findall(r'<li data-entry id="([^"]+)"', pages["index.html"])
assert re.findall(r'href="../theory/([^"]+)\.html"', tree) == expected
for page, count, label in [("index", len(expected), "theories"), ("laws", pages["laws.html"].count("<section data-entry"), "laws"),
                           ("types", pages["types.html"].count("<section data-entry"), "types")]:
    assert f'href="../theory/{page}.html">{count} {label}</a>' in overview
assert "<details open>" in tree, "the hierarchy must also be available without JavaScript"
targets = defaultdict(set)
for name, html in pages.items():
    assert "fail::" not in html and not re.search(r"\b(Can I|What can I|How do I)\b", html), name
    if name == "index.html":
        descriptions = re.findall(r'<li data-entry[^>]*><div><a[^>]*>[^<]+</a><span>([^<]+)</span>', html)
        assert descriptions and all(d[0].islower() and not d.endswith('.') for d in descriptions)
    if 'data-example=' in html:
        assert html.index('complete mtron definition') < html.index('data-example='), name
        question = re.search(r'data-example="[^"]+" hidden><h2>([^<]+)', html)[1]
        assert question[0].islower() and question.endswith('?'), name
    for link in re.findall(r'href="([^"]+)"', html):
        url = urlsplit(unescape(link))
        target = (THEORY / url.path).resolve()
        assert target.is_file(), (name, link)
        if url.fragment:
            targets[target].add(url.fragment)
        if url.query and target.parent == THEORY:
            args = parse_qs(url.query)
            binding = f'data-carrier="{args["type"][0]}" data-form="{args["form"][0]}"'
            assert binding in pages[target.name], (name, link)
for path, anchors in targets.items():
    missing = anchors - set(re.findall(r'\bid="([^"]+)"', path.read_text()))
    assert not missing, (path, missing)

checks = {
    "index": """
        const filter = document.querySelector('input');
        filter.value = 'directed labeled';
        filter.dispatchEvent(new Event('input'));
        if (document.querySelectorAll('li:not([hidden])').length !== 3) throw Error('ancestry');
    """,
    "monoid": """
        const select = document.querySelector('#instances select');
        const current = () => document.querySelector('[data-carrier]:not([hidden])');
        if (current().dataset.form !== 'mul_monoid') throw Error('deep link');
        const operation = document.querySelector('.controls select');
        operation.selectedIndex = 0;
        operation.dispatchEvent(new Event('change'));
        if (current().dataset.carrier !== '/m/str' || !current().querySelector('.check button')) throw Error('string');
        if (!document.querySelector('.figure-area').textContent.includes('≠')) throw Error('counterexample');
        if (!document.querySelector('.rewrites .interpretation').textContent.includes("plus('')")) throw Error('identity');
        const include = document.querySelector('#instances input');
        if (include.checked || !select.querySelector('option[hidden]')) throw Error('inherited forms');
        include.click();
        if (select.querySelector('option[hidden]')) throw Error('inherited forms unavailable');
        select.value = '/m/code · add_monoid';
        select.dispatchEvent(new Event('change'));
        if (!document.querySelector('#unit .interpretation').textContent.includes('branch(end())')) throw Error('instruction identity');
    """,
    "poset": """
        if (!document.querySelector('#poset .interpretation').textContent.includes('id().apply(')) throw Error('instruction value');
    """,
    "right_monoid_action": """
        if (document.querySelector('.figure-area .math').textContent !== '4 → 6 → 9') throw Error('additive action');
    """,
    "directed_graph": """
        if (!document.querySelector('#instances a[href*="directed_labeled_graph.html?type="]')) throw Error('model through refinement');
        const [edges, start, step] = document.querySelectorAll('.controls select');
        const output = () => document.querySelector('.figure-area .math').textContent;
        if (output() !== 'out(A) = B, B') throw Error(output());
        edges.value = 'loop';
        step.value = 'incE';
        step.dispatchEvent(new Event('change'));
        if (output() !== 'incE(A) = e₁, e₁') throw Error(output());
        step.value = 'inV';
        step.dispatchEvent(new Event('change'));
        if (output() !== 'inV(e₁) = A') throw Error(output());
    """
}
with tempfile.TemporaryDirectory() as tmp:
    # Load the real contents script and styles. The page legend normally hides inactive branches.
    overview_check = """
    document.addEventListener("DOMContentLoaded", () => {
        const tree = document.querySelector(".theory-tree details");
        const summary = tree.querySelector("summary");
        if (tree.open !== matchMedia("(min-width: 1400px)").matches) throw Error("initial state");
        if (getComputedStyle(summary).pointerEvents === "none") throw Error("disabled summary");
        if (tree.open) summary.click();
        if (tree.open) throw Error("cannot collapse");
        summary.click();
        if (!tree.open || [...tree.querySelectorAll("a")].some(a => !a.getClientRects().length))
            throw Error("hidden refinement");
        document.body.textContent = "passed";
    });
    """
    page = Path(tmp) / "overview.html"
    styles = "".join((SITE / "css" / css).read_text() for css in ("bootstrap.min.css", "metatron.css", "instset_doc.css"))
    page.write_text('<!doctype html><meta charset="utf-8"><style>' + styles + '</style><script>' +
                    (SITE / "js/metatron.js").read_text() + '</script><body><main' + overview +
                    '</main><script>' + overview_check + '</script>')
    for width in (1440, 390):
        result = subprocess.run([sys.argv[1], "--headless", "--no-sandbox", "--disable-gpu", "--dump-dom",
                                 f"--window-size={width},850", page.as_uri()], capture_output=True, text=True,
                                timeout=30, check=True)
        assert "<body>passed</body>" in result.stdout, (width, result.stderr[-1000:])

    for name, check in checks.items():
        page = Path(tmp) / (name + ".html")
        page.write_text('<!doctype html><meta charset="utf-8"><body><div class="theory-doc">' +
                        pages[page.name] + '<script>' + (SITE / "js/theory.js").read_text() +
                        '</script><script>' + check + 'document.body.textContent = "passed";</script>')
        result = subprocess.run([sys.argv[1], "--headless", "--no-sandbox", "--disable-gpu", "--dump-dom",
                                 page.as_uri() + "?type=%2Fm%2Fint&form=mul_monoid"],
                                capture_output=True, text=True, timeout=30, check=True)
        assert "<body>passed</body>" in result.stdout, (name, result.stderr[-1400:])
