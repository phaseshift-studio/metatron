"""Run with bin/test/portal-browser, or python3 src/test/js/portal_network_supervisor.py <chrome-headless-shell>."""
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
</head>
<body>
<div id="host" style="width: 640px"></div>
<script>
window.addEventListener("error", (event) => {
    if (!document.body.dataset.supervisorRows)
        document.body.dataset.supervisorRows = "error: " + (event.message || event.error
            || (event.target && (event.target.src || event.target.href)) || "unknown");
}, true);
window.addEventListener("unhandledrejection", (event) => {
    if (!document.body.dataset.supervisorRows)
        document.body.dataset.supervisorRows = "rejection: " + (event.reason && event.reason.message ? event.reason.message : event.reason);
});
setTimeout(() => {
    if (!document.body.dataset.supervisorRows) document.body.dataset.supervisorRows = "timeout";
}, 15000);
</script>
<script type="module">
import { resolve } from "/js/ui/mtron-obj-panels.js";
import { parse } from "/js/sdk/obj_mtron_serializer.js";
import { toJSON } from "/js/sdk/mtron-obj.js";
const verdict = (text) => { if (!document.body.dataset.supervisorRows) document.body.dataset.supervisorRows = text; };
const jsonOf = (text) => JSON.stringify(toJSON(parse(text)));
const run = async () => {
try {
    const supervisor = "network_supervisor::[retry=>5,status=>run,"
        + "last=>[check=>datetime::<//2026.12:21/14/55/10/887?tz=-0700>],retrying=>[ws/localhost/8556/mtron=>"
        + "[status=>waiting,failures=>2,next_retry=>datetime::<//2026.12:21/21/55/40/000?tz=+0000>]]]";
    const life = new AbortController();
    const panel = await resolve("/m/mach/component/network")({tid: "/m/mach/component/network", vid: "::net"}, {
        data: (expr) => {
            if (expr === "*<::net/roster>")
                return Promise.resolve(jsonOf("[discover=>{mdns_discovery::[status=>!λ?bool<=(){<j>}]},"
                    + "machine=>[<chibi.local>=>[mtron=>[ws=><ws://192.168.1.37:8555/mtron>]]]]"));
            if (expr === "*<::net/roster/discover>.status()") return Promise.resolve(jsonOf("{true}"));
            if (expr === "*<::net/supervisor>") return Promise.resolve(jsonOf(supervisor));
            return Promise.resolve("");
        },
        currentFrame: () => null,
        signal: life.signal,
        open: () => { }
    });
    document.querySelector("#host").appendChild(panel);
    await new Promise((resolve) => setTimeout(resolve, 300));
    const rowOf = (key) => [...panel.querySelectorAll(".mpanel-row")]
        .find((row) => row.querySelector(":scope > .mpanel-k")?.textContent === key);
    const keys = ["discover", "supervisor", "retry", "last", "check", "retrying", "ws/localhost/8556/mtron"];
    const rows = Object.fromEntries(keys.map((key) => [key, rowOf(key)]));
    const missing = keys.filter((key) => !rows[key]);
    if (missing.length) return verdict("no row for " + missing.join(", "));
    const box = (row, part) => row.querySelector(":scope > " + part).getBoundingClientRect();
    /* THE ROSTER'S GRID HOLDS THEM: every row's key and value on one line, and every value in the column the
       discover row's value starts at (a block in one grid cell stacked each key above its value) */
    const column = box(rows.discover, ".mpanel-v").left;
    for (const key of keys) {
        const k = box(rows[key], ".mpanel-k");
        const v = box(rows[key], ".mpanel-v");
        if (Math.abs(k.top - v.top) > 2) return verdict(key + ": its key and value are not on one line (" + k.top + " vs " + v.top + ")");
        if (Math.abs(v.left - column) > 1) return verdict(key + ": its value starts at " + v.left + ", not the roster's column " + column);
    }
    /* indented by depth in the key column */
    const indent = (key) => parseFloat(getComputedStyle(rows[key].querySelector(":scope > .mpanel-k")).paddingLeft);
    if (!(indent("supervisor") < indent("retry") && indent("retry") < indent("check")
        && indent("retry") === indent("retrying") && indent("check") === indent("ws/localhost/8556/mtron")))
        return verdict("the keys are not indented by depth: " + keys.map((key) => key + " " + indent(key)).join(", "));
    const led = rows.supervisor.querySelector(".network-led");
    if (!led || getComputedStyle(led).backgroundColor !== "rgb(47, 125, 71)")
        return verdict("the run LED is not green: " + (led && getComputedStyle(led).backgroundColor));
    life.abort();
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
        if self.path.split("?", 1)[0] != "/network-supervisor-check":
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
                                 f"http://127.0.0.1:{port}/network-supervisor-check"],
                                capture_output=True, text=True, check=True, timeout=60)
    found = result.stdout.split('data-supervisor-rows="', 1)
    return found[1].split('"', 1)[0] if len(found) > 1 else "no verdict"


if __name__ == "__main__":
    serve = functools.partial(Site, directory=ROOT / "docs/website")
    with http.server.ThreadingHTTPServer(("127.0.0.1", 0), serve) as server:
        threading.Thread(target=server.serve_forever, daemon=True).start()
        verdict = run(sys.argv[1], server.server_port)
        server.shutdown()
    if verdict != "ok":
        sys.exit("The network card's supervisor failed: " + verdict)
    print("The network card's supervisor follows discover as rows of the roster's own grid: each key beside its value, "
          "every value in the roster's value column, the keys indented by depth, and the LED its status.")
