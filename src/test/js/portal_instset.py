"""Keep the generated /m reference usable before offscreen code and math render."""
from pathlib import Path
import re
import subprocess
import sys
import tempfile

SITE = Path(__file__).resolve().parents[3] / "docs/website"
reference = (SITE / "instset/m.html").read_text()
main = re.search(r"<main\b.*?</main>", reference, re.S)[0]
head = f"""<!doctype html><meta charset="utf-8">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src file: 'unsafe-inline'; style-src 'unsafe-inline'">
<script src="{SITE.as_uri()}/highlight/highlight.min.js"></script>
<script src="{SITE.as_uri()}/highlight/languages/mtron.min.js"></script>
<script src="{SITE.as_uri()}/js/metatron.js"></script>
<body><pre><code class="language-mtron" id="outside">1</code></pre>"""

check = r"""
<script>
// Drive visibility explicitly so the test has no dependency on frame timing or the CDN.
const watched = new Map();
window.IntersectionObserver = class {
    constructor(callback) { this.callback = callback; }
    observe(target) { watched.set(target, this.callback); }
    unobserve(target) { watched.delete(target); }
};
window.bootstrap = {Tooltip: class {}};
const copied = [];
hljs.addPlugin({'after:highlightElement': ({el}) => copied.push(el)});
hljs.highlightAll();
window.addEventListener('DOMContentLoaded', () => {
    const code = document.querySelector('main pre code');
    if (!document.querySelector('#outside[data-highlighted]')) throw Error('outside reference');
    if (document.getElementById('instset-subnav')) {
        if (copied.length !== 1) throw Error('eager highlighting');
        if (watched.has(document.querySelector('.mtron-inline code'))) throw Error('inline copy button');
        const signature = document.querySelector('.clickable-signature code');
        const math = [...document.querySelectorAll('dialog .algebra-theory-desc')]
            .find(el => el.textContent.includes('\\('));
        const typeset = [];
        window.MathJax.typesetPromise = elements => typeset.push(...elements);
        window.MathJax.startup.pageReady();
        for (const target of [signature, math]) {
            const notify = watched.get(target);
            notify([{target, isIntersecting: false}]);
        }
        if (copied.length !== 1 || typeset.length) throw Error('offscreen work');
        for (const target of [signature, math]) {
            watched.get(target)([{target, isIntersecting: true}]);
            if (watched.has(target)) throw Error('duplicate work on return');
        }
        if (copied.length !== 2 || copied[1] !== signature || !signature.dataset.highlighted ||
            typeset.length !== 1 || typeset[0] !== math || code.dataset.highlighted)
            throw Error('wrong blocks rendered');
    } else if (!code.dataset.highlighted || window.MathJax) {
        throw Error('ordinary page changed');
    }
    document.body.textContent = 'passed';
});
</script>"""

with tempfile.TemporaryDirectory() as tmp:
    page = Path(tmp) / "instset.html"
    for body in (main, '<main><pre><code class="language-mtron">1</code></pre></main>'):
        page.write_text(head + body + check)
        result = subprocess.run([sys.argv[1], "--headless", "--no-sandbox", "--disable-gpu",
                                 "--dump-dom", page.as_uri()], capture_output=True, text=True, timeout=30, check=True)
        assert "<body>passed" in result.stdout, result.stderr[-1500:]
