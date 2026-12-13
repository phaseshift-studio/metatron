"""Run with python3 src/test/js/portal_console_layout.py <headless Chromium executable>."""
import functools
import http.server
import pathlib
import subprocess
import sys
import tempfile
import threading

ROOT = pathlib.Path(__file__).resolve().parents[3]
# Serve the real portal and exercise both mounts. Delay the session announcement
# until the initial card owns the terminal, just as on a slower connection.
FIXTURE = """<script>
Object.defineProperty(window, "indexedDB", {value: undefined});
const page = "[title=>'console',layout=>[[tid=></m/sys/ui/console>,vid=></usr/marko/console>,view=>panel]]]";
const selector = "#page-loaded .obj-card #console-card";
let terminal, firstCard;
class FixtureSocket extends EventTarget {
    static OPEN = 1;
    constructor(url) {
        super();
        this.url = new URL(url);
        this.readyState = 0;
        setTimeout(() => {
            this.readyState = 1;
            this.dispatchEvent(new Event("open"));
            if (this.url.pathname === "/portal") {
                const announce = () => {
                    terminal = document.querySelector(selector);
                    if (!terminal) return setTimeout(announce, 10);
                    firstCard = terminal.closest(".obj-card");
                    this.reply("</portal/session/123ab>");
                };
                announce();
            }
        });
    }
    reply(data) {
        setTimeout(() => this.dispatchEvent(new MessageEvent("message", {data})));
    }
    send(text) {
        if (this.url.pathname === "/portal") this.reply("[page=>" + page + ",renderer=>[=>],card=>[=>]]");
        else this.reply(String(text).includes("default.mtron") ? page : "noobj");
    }
    close() { this.readyState = 3; }
}
window.WebSocket = FixtureSocket;
new MutationObserver(() => {
    if (firstCard && !firstCard.isConnected && document.querySelector(selector) === terminal)
        document.body.dataset.consoleRecovered = "true";
}).observe(document.documentElement, {childList: true, subtree: true});
</script>"""


class Site(http.server.SimpleHTTPRequestHandler):
    def do_GET(self):
        if self.path != "/portal":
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
    with http.server.ThreadingHTTPServer(("127.0.0.1", 0), serve) as server, tempfile.TemporaryDirectory() as profile:
        threading.Thread(target=server.serve_forever, daemon=True).start()
        result = subprocess.run([sys.argv[1], "--no-sandbox", "--headless", "--disable-gpu",
                                 "--user-data-dir=" + profile, "--virtual-time-budget=12000", "--dump-dom",
                                 f"http://127.0.0.1:{server.server_port}/portal"],
                                capture_output=True, text=True, check=True, timeout=45)
        server.shutdown()
        if 'data-console-recovered="true"' not in result.stdout:
            sys.exit("The replacement console card did not recover the original terminal.")
        print("The replacement console card hosts the original terminal.")
