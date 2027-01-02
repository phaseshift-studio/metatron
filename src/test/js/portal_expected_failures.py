"""Exercise expected failures with the site's syntax highlighting and both listing formats."""
from pathlib import Path
import subprocess
import sys
import tempfile

SITE = Path(__file__).resolve().parents[3] / "docs/website"
page = f"""<!doctype html><meta charset="utf-8">
<link rel="stylesheet" href="{SITE.as_uri()}/css/metatron.css">
<script src="{SITE.as_uri()}/highlight/highlight.min.js"></script>
<script src="{SITE.as_uri()}/highlight/languages/mtron.min.js"></script>
<script src="{SITE.as_uri()}/js/metatron.js"></script>
<body>
<div hidden class="expected-failure-4 expected-failure-7"></div>
<pre><code class="language-mtron">mtron&gt; 1
==&gt;1
mtron&gt; 1 + a
==&gt;fail::[first
    continuation]
mtron&gt; 2 + a
==&gt;fail::[second]
mtron&gt; 3 + a
==&gt;fail::[unexpected]</code></pre>
<div class="listingblock nowrap expected-failure-2"><div class="content">
<pre><code class="language-mtron">mtron&gt; 4 + a
==&gt;fail::[adoc]</code></pre></div></div>
<pre class="expected-failure-1"><code class="language-mtron">fail::[table]</code></pre>
<pre><code class="language-mtron">==&gt;fail::[unmarked]</code></pre>"""

check = """
<script>
const blocks = [...document.querySelectorAll('code')];
const original = blocks.map(code => code.textContent);
window.addEventListener('DOMContentLoaded', () => {
    const expected = [['==>fail::[first', '==>fail::[second'], ['==>fail::[adoc]'], ['fail::[table]'], []];
    blocks.forEach((code, i) => {
        const marks = code.querySelectorAll('.expected-failure');
        if (!code.dataset.highlighted || marks.length !== expected[i].length) throw Error('markers ' + i);
        if (code.textContent !== original[i]) throw Error('changed transcript ' + i);
        marks.forEach((mark, j) => {
            const range = document.createRange();
            range.selectNodeContents(code);
            range.setStartAfter(mark);
            if (!range.toString().startsWith(expected[i][j])) throw Error('misplaced marker');
            if (mark.title !== 'expected' || mark.getAttribute('aria-label') !== 'expected failure' ||
                mark.getAttribute('role') !== 'img' || !mark.offsetWidth ||
                getComputedStyle(mark, '::before').content === 'none') throw Error('missing label or icon');
        });
    });
    document.body.textContent = 'passed';
});
</script>"""

with tempfile.TemporaryDirectory() as tmp:
    html = Path(tmp) / "expected.html"
    html.write_text(page + check)
    result = subprocess.run([sys.argv[1], "--headless", "--no-sandbox", "--disable-gpu",
                             "--dump-dom", html.as_uri()], capture_output=True, text=True, timeout=30, check=True)
    assert "<body>passed" in result.stdout, result.stderr[-1500:]
