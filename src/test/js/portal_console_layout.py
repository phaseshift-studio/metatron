"""Run with bin/test/portal-browser, or python3 src/test/js/portal_console_layout.py <chrome-headless-shell>."""
import functools
import http.server
import pathlib
import subprocess
import sys
import tempfile
import threading

ROOT = pathlib.Path(__file__).resolve().parents[3]
# Serve the real portal and exercise both mounts: the session's page mounts a card that takes the terminal, then
# the machine changes the page (a session notification) and the replacement card must take the same terminal. The
# console's banner is the header of the console the page's card names, and the remount is the page arriving, never an
# edit made here: the page keeps its browser copy, so an edit would mark the bar. The verdict is the body's
# data-console-layout.
FIXTURE = """<script>
/* the browser's database as a memory store, answering on timers: the real IndexedDB answers on a thread that virtual
   time never waits for, so a write the bar's edit mark follows would never finish here */
const stored = new Map();
const answer = (target, result) => { setTimeout(() => target.onsuccess && target.onsuccess()); return Object.assign(target, {result}); };
Object.defineProperty(window, "indexedDB", {value: {open: () => answer({}, {
    objectStoreNames: {contains: () => true},
    createObjectStore: () => null,
    transaction() {
        const transaction = {objectStore: () => ({
            get: (key) => ({result: stored.get(key)}),
            put: (value, key) => { stored.set(key, structuredClone(value)); return {result: key}; },
            delete: (key) => { stored.delete(key); return {result: undefined}; }
        })};
        setTimeout(() => transaction.oncomplete && transaction.oncomplete());
        return transaction;
    }
})}});
const page = (title) => "[title=>'" + title + "',layout=>[[tid=></m/sys/ui/console>,vid=></sys/console>,view=>panel]]]";
const selector = "#page-loaded .obj-card #console-card";
let terminal, firstCard;
const sdk = Promise.all([import("/js/sdk/obj_mtron_serializer.js"), import("/js/sdk/mtron-obj.js")]);
const asJson = (text) => sdk.then(([{parse}, {toJSON}]) => JSON.stringify(toJSON(parse(text))));
class FixtureSocket extends EventTarget {
    static OPEN = 1;
    constructor(url) {
        super();
        this.url = new URL(url);
        this.readyState = 0;
        setTimeout(() => {
            this.readyState = 1;
            this.dispatchEvent(new Event("open"));
            if (this.url.pathname === "/portal") this.replyJson("</portal/session/123ab>");
        });
    }
    reply(data) {
        setTimeout(() => this.dispatchEvent(new MessageEvent("message", {data})));
    }
    /* a data session answers application/x-mtron+json, the one format the portal reads: the answer is spelled in
       mtron here and sent as the machine would send it */
    replyJson(text) {
        asJson(text).then((data) => this.reply(data));
    }
    send(text) {
        text = String(text);
        if (this.url.pathname === "/portal") {
            if (text.startsWith("true@")) return;
            this.replyJson("[page=>" + page("first") + ",renderer=>[=>],card=>[=>]]");
            /* once the session's page has a card that owns the terminal, the machine changes the page */
            const announce = () => {
                terminal = document.querySelector(selector);
                if (!terminal) return setTimeout(announce, 10);
                firstCard = terminal.closest(".obj-card");
                /* after the first mount's arrival has passed, so the remount alone decides whether it reads as an edit */
                setTimeout(() => this.replyJson("reply(start(true).to(</session>),<0xab>)"), 1500);
            };
            announce();
            return;
        }
        if (text.endsWith("*</sys/console/header>")) return this.replyJson("'the console banner'");
        this.replyJson(text.includes("-<[page=>") ? "[page=>" + page("second") + ",card=>[=>]]" : "noobj");
    }
    close() { this.readyState = 3; }
}
window.WebSocket = FixtureSocket;
const verdict = (text) => { if (!document.body.dataset.consoleLayout) document.body.dataset.consoleLayout = text; };
const recovered = new MutationObserver(() => {
    if (!firstCard || firstCard.isConnected || document.querySelector(selector) !== terminal) return;
    recovered.disconnect();
    /* once the remount has settled (its arrival window, the copy's debounce and its write) */
    setTimeout(() => {
        const bar = document.querySelector(".page-vid").textContent;
        if (bar.includes("edited here")) return verdict("the remount was taken for an edit: " + bar);
        if (!document.querySelector("#out").textContent.includes("the console banner"))
            return verdict("the banner of the page's console never printed");
        verdict("ok");
    }, 2500);
});
recovered.observe(document.documentElement, {childList: true, subtree: true});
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
    with http.server.ThreadingHTTPServer(("127.0.0.1", 0), serve) as server, tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as profile:
        threading.Thread(target=server.serve_forever, daemon=True).start()
        result = subprocess.run([sys.argv[1], "--no-sandbox", "--headless", "--disable-gpu",
                                 "--user-data-dir=" + profile, "--virtual-time-budget=12000", "--dump-dom",
                                 f"http://127.0.0.1:{server.server_port}/portal"],
                                capture_output=True, text=True, check=True, timeout=45)
        server.shutdown()
        if 'data-console-layout="ok"' not in result.stdout:
            found = result.stdout.split('data-console-layout="', 1)
            sys.exit("The console layout failed: " + (found[1].split('"', 1)[0] if len(found) > 1
                                                      else "the replacement console card did not recover the terminal"))
        print("The replacement console card hosts the original terminal, under the banner of the page's console, and "
              "the remount is no edit.")
