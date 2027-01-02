"""Check Quick Start's generated motif tables at the width beside the contents margin."""
from pathlib import Path
import re
import subprocess
import sys
import tempfile

SITE = Path(__file__).resolve().parents[3] / "docs/website"
start = (SITE / "start.html").read_text()
heading = re.search(r'<h2 id="sec-quick-start".*?</h2>', start, re.S)[0]
tables = re.findall(r'<table class="tableblock .*?</table>', start, re.S)
assert len(tables) >= 3
listing = next(block for block in re.findall(r'<pre\b.*?</pre>', start, re.S)
               if 'int{+}::T.explain()&gt;&gt;format' in block)
page = f"""<!doctype html><meta charset="utf-8">
<link rel="stylesheet" href="{SITE.as_uri()}/css/bootstrap.min.css">
<link rel="stylesheet" href="{SITE.as_uri()}/css/metatron.css">
<script src="{SITE.as_uri()}/highlight/highlight.min.js"></script>
<script src="{SITE.as_uri()}/highlight/languages/mtron.min.js"></script>
<body><main style="width: 976px">{heading}{''.join(tables[:3])}
<div id="examples" style="width: 36rem">{listing}<pre><code class="language-mtron">1+2</code></pre></div>
</main>
<script>
document.querySelectorAll('pre code').forEach(el => hljs.highlightElement(el));
const examples = document.querySelector('#examples');
const [long, short] = examples.querySelectorAll('pre');
const code = long.querySelector('code');
if (getComputedStyle(code).whiteSpace !== 'pre' || getComputedStyle(long).overflowX !== 'auto')
    throw Error('long expression wrapped or clipped');
long.scrollLeft = long.scrollWidth;
if (!long.scrollLeft || examples.scrollWidth > examples.clientWidth)
    throw Error('the code block must scroll independently');
if (short.scrollWidth !== short.clientWidth) throw Error('short listing overflow');
for (const table of document.querySelectorAll('table')) {{
    if (table.rows[0].cells[3].offsetWidth < table.offsetWidth / 4)
        throw Error('cramped description');
    for (const row of table.tBodies[0].rows) {{
        const input = row.cells[1].querySelector('code');
        const output = row.cells[2].querySelector('code');
        if (getComputedStyle(input).whiteSpace !== 'pre') throw Error('wrapped input');
        if (!output) continue;
        if (output.scrollWidth > output.clientWidth) throw Error('clipped output');
        const line = parseFloat(getComputedStyle(output).lineHeight);
        const lines = output.textContent.split('\\n');
        if (lines.every(s => s.length <= 10) && output.offsetHeight > (lines.length + 0.5) * line)
            throw Error('wrapped short output');
        if (output.textContent.includes('@/')) {{
            const address = output.lastElementChild;
            if (!address.textContent.startsWith('@/') || address.offsetHeight > 1.5 * line)
                throw Error('split address');
        }}
    }}
}}
document.body.textContent = 'passed';
</script>"""
with tempfile.TemporaryDirectory() as tmp:
    html = Path(tmp) / "start.html"
    html.write_text(page)
    result = subprocess.run([sys.argv[1], "--headless", "--no-sandbox", "--disable-gpu",
                             "--dump-dom", html.as_uri()], capture_output=True, text=True, timeout=30, check=True)
    assert "<body>passed" in result.stdout, result.stderr[-1200:]
