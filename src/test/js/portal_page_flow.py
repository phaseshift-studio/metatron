"""Run with bin/test/portal-browser, or python3 src/test/js/portal_page_flow.py <chrome-headless-shell>."""
import functools
import http.server
import pathlib
import subprocess
import sys
import tempfile
import threading

ROOT = pathlib.Path(__file__).resolve().parents[3]
# THE PAGE LIVES IN THE SESSION: a fake machine opens a session whose page came from /pages/home, the url asks for
# /pages/other, and the page must put that page in the session's place (written to the session's page), name it in
# the bar, offer it to save as…, and write the saved page to the address the person chose. The machine records the
# frames the page sends; the verdict is the body's data-page-flow.
FIXTURE = """<script>
Object.defineProperty(window, "indexedDB", {value: undefined});
const card = (tid, vid) => "[tid=>" + tid + ",vid=>" + vid + ",view=>panel]";
const home = "[title=>'home',layout=>[" + card("/m/sys/ui/console", "/sys/console") + "]]";
const other = "[title=>'other',layout=>[" + card("/m/sys/ui/console", "/sys/console") + "," + card("/m/mach/machine", "::") + "]]";
const sent = [];
const verdict = (text) => { if (!document.body.dataset.pageFlow) document.body.dataset.pageFlow = text; };
class FixtureSocket extends EventTarget {
    static OPEN = 1;
    constructor(url) {
        super();
        this.url = new URL(url);
        this.readyState = 0;
        setTimeout(() => {
            this.readyState = 1;
            this.dispatchEvent(new Event("open"));
            if (this.url.pathname === "/portal") this.reply("</portal/session/123ab>");
        });
    }
    reply(data) {
        setTimeout(() => this.dispatchEvent(new MessageEvent("message", {data})));
    }
    send(text) {
        text = String(text);
        sent.push(text);
        if (this.url.pathname === "/portal") {
            if (!text.startsWith("true@"))
                this.reply("[page=>" + home + ",renderer=>[=>],card=>[=>],default_page=></pages/home>]");
            return;
        }
        this.reply(text.endsWith("*</pages/other>") ? other : "noobj");
    }
    close() { this.readyState = 3; }
}
window.WebSocket = FixtureSocket;
/* the person's part: once the opened page is on the grid, save it as /pages/saved */
const check = () => {
    const grid = [...document.querySelectorAll("#page-loaded > .obj-card")].map((el) => el.dataset.tid);
    if (grid.length !== 2) return setTimeout(check, 20);
    if (!sent.some((text) => text.includes(".to(</portal/session/123ab/page>)") && text.includes("title=>'other'")))
        return verdict("the opened page was not written to the session");
    const bar = document.querySelector(".page-vid").textContent;
    if (!bar.startsWith("/pages/other")) return verdict("the bar names " + bar);
    document.querySelector("#page-save").click();
    const offered = document.querySelector("#save-as-vid").value;
    if (offered !== "/pages/other") return verdict("save as… offered " + offered);
    document.querySelector("#save-as-vid").value = "/pages/saved";
    document.querySelector("#save-as-form").requestSubmit();
    const saved = () => {
        if (!sent.some((text) => text.includes("</pages/saved> -> portal_page::[title=>'other'"))) return setTimeout(saved, 20);
        verdict("ok");
    };
    saved();
};
addEventListener("load", () => setTimeout(check, 0));
</script>"""


class Site(http.server.SimpleHTTPRequestHandler):
    def do_GET(self):
        if not self.path.startswith("/portal"):
            return super().do_GET()
        html = (ROOT / "boot/space/web/index.html").read_text()
        body = html.replace("<head>", "<head>" + FIXTURE, 1).encode()
        self.send_response(200)
        self.send_header("Content-Type", "text/html")
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    serve = functools.partial(Site, directory=ROOT / "docs/website")
    with http.server.ThreadingHTTPServer(("127.0.0.1", 0), serve) as server, \
            tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as profile:
        threading.Thread(target=server.serve_forever, daemon=True).start()
        result = subprocess.run([sys.argv[1], "--no-sandbox", "--headless", "--disable-gpu",
                                 "--user-data-dir=" + profile, "--virtual-time-budget=12000", "--dump-dom",
                                 f"http://127.0.0.1:{server.server_port}/portal?page=/pages/other"],
                                capture_output=True, text=True, check=True, timeout=45)
        server.shutdown()
        if 'data-page-flow="ok"' not in result.stdout:
            found = result.stdout.split('data-page-flow="', 1)
            sys.exit("The page flow failed: " + (found[1].split('"', 1)[0] if len(found) > 1 else "no verdict"))
        print("The opened page lives in the session, is named in the bar and saves where it is told.")
