"""Run with bin/test/portal-browser, or python3 src/test/js/portal_markdown.py <chrome-headless-shell>."""
import functools
import http.server
import pathlib
import subprocess
import sys
import tempfile
import threading

ROOT = pathlib.Path(__file__).resolve().parents[3]

PAGE = r"""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<link rel="stylesheet" href="/css/portal.css">
<script src="/highlight/highlight.min.js"></script>
<script src="/highlight/languages/mtron.min.js"></script>
<script src="/highlight/languages/json.min.js"></script>
<script src="/highlight/languages/java.min.js"></script>
<script src="/highlight/languages/bash.min.js"></script>
<script src="/highlight/languages/javascript.min.js"></script>
</head>
<body>
<div id="host"></div>
<script>
window.MathJax = {startup: {typeset: false}, typesetPromise: () => {
    window.__typeset = (window.__typeset || 0) + 1;
    return Promise.resolve();
}};
window.addEventListener("error", (event) => {
    if (!document.body.dataset.markdownCard)
        document.body.dataset.markdownCard = "error: " + (event.message || event.error
            || (event.target && (event.target.src || event.target.href)) || "unknown");
}, true);
window.addEventListener("unhandledrejection", (event) => {
    if (!document.body.dataset.markdownCard)
        document.body.dataset.markdownCard = "rejection: " + (event.reason && event.reason.message ? event.reason.message : event.reason);
});
setTimeout(() => {
    if (!document.body.dataset.markdownCard) document.body.dataset.markdownCard = "timeout";
}, 15000);
</script>
<script type="module">
import { resolve } from "/js/ui/mtron-obj-panels.js";
import { parse, quote } from "/js/sdk/obj_mtron_serializer.js";
const verdict = (text) => { if (!document.body.dataset.markdownCard) document.body.dataset.markdownCard = text; };
const run = async () => {
try {
    const markdown = "---\nname: Fascinations\ndescription: |\n  One line\n  two line\n---\n\n"
        + "# Heading\n\nSome **body** and \\(x\\).\n\n```mtron\n1.plus(2)\n```\n";
    const html = '<h1>Heading</h1><p>Some <strong>body</strong> and \\(x\\).</p>'
        + '<pre><code class="language-mtron">1.plus(2)</code></pre>'
        + '<script>window.__bad = 1<\/script><img src="data:image/gif;base64,R0lGODlhAQABAAD/ACwAAAAAAQABAAACADs=" onerror="window.__bad = 2">';
    let expression = "";
    const panel = await resolve("/m/web/mime/markdown")({
        tid: "/m/web/mime/markdown", raw: quote(markdown), value: parse(quote(markdown)),
        shortTid: "fascinations"
    }, {
        evalJson: (expr) => { expression = expr; return Promise.resolve(html); }
    });
    document.querySelector("#host").appendChild(panel);
    await new Promise((resolve) => setTimeout(resolve, 50));
    const title = document.querySelector(".md-title");
    const desc = document.querySelector(".md-desc");
    const body = document.querySelector(".md-body");
    if (!title || title.textContent !== "Fascinations") return verdict("title: " + (title && title.textContent));
    if (getComputedStyle(title).color !== "rgb(122, 37, 24)") return verdict("title color: " + getComputedStyle(title).color);
    if (!desc || !/One line\s+two line/.test(desc.textContent)) return verdict("desc: " + (desc && desc.textContent));
    if (!expression.startsWith("markdown::") || !expression.endsWith(".as(html::T)")
        || expression.includes(".as(markdown::T)") || !expression.includes("# Heading\n\nSome **body**"))
        return verdict("not the typed markdown literal with real newlines converted to html: " + expression);
    if (expression.includes("Fascinations")) return verdict("front matter went into the body");
    if (!body || !body.querySelector("h1") || body.querySelector("h1").textContent !== "Heading")
        return verdict("the rendered heading is missing");
    if (!getComputedStyle(body).fontFamily.includes("IBM Plex Sans"))
        return verdict("body font: " + getComputedStyle(body).fontFamily);
    if (getComputedStyle(body.querySelector("h1")).color !== "rgb(122, 37, 24)")
        return verdict("heading color: " + getComputedStyle(body.querySelector("h1")).color);
    if (!body.querySelector("strong") || body.querySelector("strong").textContent !== "body")
        return verdict("the rendered emphasis is missing");
    if (body.querySelector("script") || body.querySelector("img[onerror]") || window.__bad !== undefined)
        return verdict("unsafe html reached the panel");
    const code = body.querySelector("pre code");
    if (!code || !code.classList.contains("hljs")) return verdict("the code block was not highlighted");
    if (!code.querySelector("span")) return verdict("the code block has no highlight spans");
    if (!window.__typeset) return verdict("the latex typesetter was not run");
    verdict("ok");
} catch (error) {
    verdict("threw: " + (error && error.message ? error.message : error));
}
};
run();
</script>
</body>
</html>"""


class Site(http.server.SimpleHTTPRequestHandler):
    def do_GET(self):
        if self.path.split("?", 1)[0] != "/markdown-check":
            return super().do_GET()
        body = PAGE.encode()
        self.send_response(200)
        self.send_header("Content-Type", "text/html")
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        pass


def run(engine, port):
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as profile:
        result = subprocess.run([engine, "--no-sandbox", "--headless", "--disable-gpu",
                                 "--user-data-dir=" + profile, "--virtual-time-budget=20000", "--dump-dom",
                                 f"http://127.0.0.1:{port}/markdown-check"],
                                capture_output=True, text=True, check=True, timeout=60)
    found = result.stdout.split('data-markdown-card="', 1)
    return found[1].split('"', 1)[0] if len(found) > 1 else "no verdict"


if __name__ == "__main__":
    serve = functools.partial(Site, directory=ROOT / "docs/website")
    with http.server.ThreadingHTTPServer(("127.0.0.1", 0), serve) as server:
        threading.Thread(target=server.serve_forever, daemon=True).start()
        verdict = run(sys.argv[1], server.server_port)
        server.shutdown()
    if verdict != "ok":
        sys.exit("The markdown card failed: " + verdict)
    print("A markdown::T document shows its front-matter title and description apart from its body, the body "
          "through the machine's markdown converter, and its code fences through the portal's highlighters.")
