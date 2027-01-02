"""Run with bin/test/portal-browser, or python3 src/test/js/portal_page_flow.py <chrome-headless-shell>."""
import functools
import http.server
import json
import pathlib
import subprocess
import sys
import tempfile
import threading

from machine_rows import laid_out, machine_json, names_json, rows

ROOT = pathlib.Path(__file__).resolve().parents[3]
# THE PAGE LIVES IN THE SESSION. A fake machine opens sessions whose page came from /pages/home; each flow (the url's
# ?flow=) drives the page one way, and its verdict is the body's data-page-flow. The machine records the frames the
# page sends.
#   open       ?page=/pages/other puts that page in the session's place (written to the session's page), names it in
#              the bar, offers it to save as…, and the save writes the page to the address the person chose
#   missing    ?page= names an address that holds no page: the session's own page stays, the console says why, and an
#              edit made afterwards reaches the session
#   reconnect  the machine drops the portal socket under an opened page: the page and the console's lines stay, and
#              the new session takes the page
#   restart    the machine drops it under its own untouched page and comes back with another: the new session's page
#              shows, nothing of the old one is pushed into it, and the console keeps its lines
#   mtron      the page's mtron tab shows the session's page laid out as the machine lays it out (pretty.csv)
FLOWS = {
    "open": "?page=/pages/other&flow=open",
    "missing": "?page=/pages/missing&flow=missing",
    "reconnect": "?page=/pages/other&flow=reconnect",
    "restart": "?flow=restart",
    "mtron": "?flow=mtron",
    "tabs": "?flow=tabs",
}
PAGE = ("portal_page::[title=>'home',layout=>[obj_card::[tid=>/m/sys/ui/console,vid=>/sys/console,view=>panel,"
        "span=>[col=>4,row=>2]]]]")
VERSION = dict((answer, expression) for expression, answer in rows("portal/names.csv"))["version"]
VERSION_JSON = machine_json("5")
MACHINE = ("<script>const PAGE_JSON = %s; const PAGE_TEXT = %s; const NAMES_JSON = %s; "
           "const NAMES_VERSION = %s; const VERSION_JSON = %s;</script>") % (
    json.dumps(machine_json(PAGE)), json.dumps(laid_out(machine_json(PAGE))), json.dumps(names_json()),
    json.dumps(VERSION), json.dumps(VERSION_JSON))
FIXTURE = """<script>
Object.defineProperty(window, "indexedDB", {value: undefined});
const flow = new URLSearchParams(location.search).get("flow");
const card = (tid, vid) => "[tid=>" + tid + ",vid=>" + vid + ",view=>panel]";
const terminal = card("/m/sys/ui/console", "/sys/console");
const home = "[title=>'home',layout=>[" + terminal + "]]";
const other = "[title=>'other',layout=>[" + terminal + "," + card("/m/mach/machine", "::") + "]]";
const restarted = "[title=>'restarted',layout=>[" + terminal + "," + card("/m/mach/machine", "::") + "]]";
const sessions = ["123ab", "456cd"];
const sent = [];
let portal = null;
const verdict = (text) => { if (!document.body.dataset.pageFlow) document.body.dataset.pageFlow = text; };
const sdk = Promise.all([import("/js/sdk/obj_mtron_serializer.js"), import("/js/sdk/mtron-obj.js")]);
const asJson = (text) => sdk.then(([{parse}, {toJSON}]) => JSON.stringify(toJSON(parse(text))));
class FixtureSocket extends EventTarget {
    static OPEN = 1;
    constructor(url) {
        super();
        this.url = new URL(url);
        this.readyState = 0;
        if (this.url.pathname === "/portal") {
            /* the second session is the machine after a drop: the same page, or another one after a restart */
            const dial = portal ? 1 : 0;
            this.session = "/portal/session/" + sessions[dial];
            this.page = dial === 1 && flow === "restart" ? restarted : home;
            portal = this;
        }
        setTimeout(() => {
            this.readyState = 1;
            this.dispatchEvent(new Event("open"));
            if (this.session) this.replyJson("<" + this.session + ">");
        });
    }
    reply(data) {
        setTimeout(() => this.dispatchEvent(new MessageEvent("message", {data})));
    }
    /* a data session answers application/x-mtron+json, the one format the portal reads: an answer spelled in mtron
       here is sent as json the page reads back as the obj it spells (toJSON) */
    replyJson(text) {
        asJson(text).then((data) => this.reply(data));
    }
    send(text) {
        text = String(text);
        sent.push(text);
        if (this.session) {
            if (!text.startsWith("true@"))
                this.replyJson("[page=>" + this.page + ",renderer=>[=>],card=>[=>],default_page=></pages/home>]");
            return;
        }
        /* the machine's names, its version, and, for the mtron tab, its own json of the session's page */
        if (text === "*<::instset/redirect>") return this.reply(NAMES_JSON);
        if (text === NAMES_VERSION) return this.reply(VERSION_JSON);
        if (flow === "mtron" && text.endsWith("*</portal/session/123ab/page>")) return this.reply(PAGE_JSON);
        this.replyJson(text.endsWith("*</pages/other>") ? other : "noobj");
    }
    /* the machine hangs up: no close frame, as when it stops */
    drop() {
        this.readyState = 3;
        this.dispatchEvent(new CloseEvent("close", {code: 1006}));
    }
    close() { this.readyState = 3; }
}
window.WebSocket = FixtureSocket;
const grid = () => [...document.querySelectorAll("#page-loaded > .obj-card")];
const bar = () => document.querySelector(".page-vid").textContent;
const out = () => document.querySelector("#out").textContent;
const wrote = (session, title) => sent.some((text) => text.includes(".to(</portal/session/" + session + "/page>)")
    && text.includes("title=>'" + title + "'"));
const until = (ready, then) => { const step = () => ready() ? then() : setTimeout(step, 20); step(); };
const FLOWS = {
    open() {
        until(() => grid().length === 2, () => {
            if (!wrote("123ab", "other")) return verdict("the opened page was not written to the session");
            if (!bar().startsWith("/pages/other")) return verdict("the bar names " + bar());
            document.querySelector("#page-save").click();
            const offered = document.querySelector("#save-as-vid").value;
            if (offered !== "/pages/other") return verdict("save as… offered " + offered);
            document.querySelector("#save-as-vid").value = "/pages/saved";
            document.querySelector("#save-as-form").requestSubmit();
            until(() => sent.some((text) => text.includes("</pages/saved> -> portal_page::[title=>'other'")), () => verdict("ok"));
        });
    },
    missing() {
        until(() => grid().length === 1 && out().includes("no page at /pages/missing"), () => {
            if (!bar().startsWith("/pages/home")) return verdict("the bar names " + bar());
            /* the person's edit, once the page has settled: the console card spans two columns */
            setTimeout(() => {
                grid()[0].dataset.col = "2";
                until(() => sent.some((text) => text.includes(".to(</portal/session/123ab/page>)") && text.includes("span=>[col=>2]")),
                    () => verdict("ok"));
            }, 1500);
        });
    },
    reconnect() {
        until(() => grid().length === 2 && wrote("123ab", "other") && out().includes("portal session </portal/session/123ab>"), () => {
            portal.drop();
            until(() => wrote("456cd", "other"), () => {
                if (grid().length !== 2) return verdict("the grid holds " + grid().length + " cards after the reconnect");
                if (!out().includes("portal session </portal/session/123ab>")) return verdict("the console lost its lines");
                if (!out().includes("portal session </portal/session/456cd>")) return verdict("the console did not name the new session");
                verdict("ok");
            });
        });
    },
    mtron() {
        until(() => grid().length === 1 && out().includes("portal session </portal/session/123ab>"), () => {
            document.querySelector(".page-tabs [data-page-view='mtron']").click();
            const shown = () => document.querySelector("#page-encoding-out").textContent;
            let looks = 0;
            const look = () => {
                if (shown() === PAGE_TEXT) return verdict("ok");
                if (++looks > 150) return verdict("the mtron tab shows " + shown());
                setTimeout(look, 20);
            };
            look();
        });
    },
    restart() {
        until(() => grid().length === 1 && out().includes("portal session </portal/session/123ab>"), () => {
            portal.drop();
            until(() => grid().length === 2, () => {
                if (wrote("456cd", "home")) return verdict("the page on screen was pushed into the new session");
                if (!out().includes("portal session </portal/session/123ab>")) return verdict("the console lost its lines");
                verdict("ok");
            });
        });
    },
    tabs() {
        const check = (condition, message) => { if (!condition) throw new Error(message); };
        const wait = (ready, limit = 300) => new Promise((resolve, reject) => {
            let tries = 0;
            const step = () => {
                if (ready()) return resolve();
                if (++tries > limit) return reject(new Error("timeout waiting for the modal"));
                setTimeout(step, 20);
            };
            step();
        });
        const run = async () => {
            try {
                await wait(() => grid().length >= 1);
                const [modal, panels, cards, state] = await Promise.all([
                    import("/js/app/modal.js"),
                    import("/js/ui/mtron-obj-panels.js"),
                    import("/js/app/obj-card.js"),
                    import("/js/app/state.js")
                ]);
                const registry = (state.active && state.active.panelLibrary
                    && typeof state.active.panelLibrary.register === "function")
                    ? state.active.panelLibrary : panels;
                const statePanel = (env) => {
                    const box = document.createElement("div");
                    box.className = "tabs-state-panel";
                    const input = document.createElement("input");
                    input.type = "text";
                    input.value = "initial";
                    box.appendChild(input);
                    if (env && env.raw === "three") {
                        const tall = document.createElement("div");
                        tall.style.height = "1600px";
                        box.appendChild(tall);
                    }
                    return box;
                };
                ["one", "two", "three"].forEach((name) => {
                    try { registry.register("/test/tabs/" + name, statePanel); } catch (ignored) {}
                });
                const popup = () => document.querySelector("#popup");
                const strip = () => document.querySelector("#popup-card-tabs");
                const items = () => [...document.querySelectorAll("#popup-card-tabs .popup-card-item")];
                const activeInput = () => document.querySelector("#popup-out .tabs-state-panel input");
                const env = (name) => ({tid: "/test/tabs/" + name, vid: null, raw: name, shortTid: name});
                const launcher = () => document.querySelector("#modal-launcher");
                check(!!launcher(), "the obj modal launcher is missing from the page");
                check(getComputedStyle(launcher()).position === "fixed", "the obj modal launcher is not fixed");
                check(launcher().getBoundingClientRect().right > window.innerWidth * 0.75,
                    "the obj modal launcher is not on the right margin");
                const launcherBox = launcher().getBoundingClientRect();
                const hit = document.elementFromPoint(launcherBox.left + launcherBox.width / 2,
                    launcherBox.top + launcherBox.height / 2);
                check(hit && (hit === launcher() || launcher().contains(hit)),
                    "the obj modal launcher is covered: " + (hit && hit.className));
                /* the + opens the modal with no object yet */
                launcher().click();
                await wait(() => popup().open);
                check(document.querySelector("#popup-out").textContent.includes("no object open"),
                    "the empty modal did not say how to start: " + document.querySelector("#popup-out").textContent);
                document.querySelector("#popup-close").click();
                await wait(() => !popup().open);

                modal.inspectReference(env("one"));
                await wait(() => popup().open && activeInput());
                check(items().length === 0, "a one-card modal drew tabs: " + items().length);
                check(strip().hidden, "the tab strip is visible with one card");
                activeInput().value = "kept";

                /* a real shift-click on an object link reaches the modal as a new-tab open */
                const root = document.createElement("div");
                cards.annotateObjects(root, "see <::> now", (obj, options) => {
                    modal.openNested(env("two"), options);
                });
                document.body.appendChild(root);
                const link = root.querySelector(".obj-link");
                check(!!link, "the sample object link was not rendered");
                link.dispatchEvent(new MouseEvent("click", {bubbles: true, shiftKey: true}));
                root.remove();
                await wait(() => items().length === 2 && activeInput());
                check(!strip().hidden, "the tab strip stays hidden with two cards");
                let tabs = items();
                check(tabs.length === 2, "expected two tabs, saw " + tabs.length);
                check(tabs[0].querySelector(".popup-card-tab").textContent === "one",
                    "first tab is named " + tabs[0].querySelector(".popup-card-tab").textContent);
                check(tabs[1].querySelector(".popup-card-tab").textContent === "two",
                    "second tab is named " + tabs[1].querySelector(".popup-card-tab").textContent);
                tabs[0].querySelector(".popup-card-tab").click();
                await wait(() => activeInput() && activeInput().value === "kept");
                tabs[1].querySelector(".popup-card-tab").click();
                await wait(() => activeInput() && activeInput().value === "initial");
                activeInput().value = "kept-two";

                /* click the backdrop: the dialog closes and the tabs stay in memory */
                const rect = popup().getBoundingClientRect();
                popup().dispatchEvent(new MouseEvent("click", {
                    bubbles: true,
                    clientX: Math.max(1, rect.left - 30),
                    clientY: Math.max(1, rect.top - 30)
                }));
                await wait(() => !popup().open);
                check(items().length === 2, "closing the dialog lost its tabs");
                /* opening the same card again brings the same panel state back */
                modal.inspectReference(env("two"));
                await wait(() => popup().open && activeInput());
                check(items().length === 2, "reopening the same card added or lost a tab");
                check(activeInput().value === "kept-two",
                    "reopening the same card lost the panel input: " + activeInput().value);
                /* a standard open replaces the current tab; the other tab keeps its state.
                   the dialog is resized and this card is tall: the tab strip must stay its
                   own height instead of being squeezed by the dialog's flex column. */
                popup().classList.add("sized");
                modal.inspectReference(env("three"));
                await wait(() => activeInput() && activeInput().value === "initial");
                check(items().length === 2, "a standard open left " + items().length + " tabs");
                const stripBox = strip().getBoundingClientRect();
                const tabBox = items()[0].querySelector(".popup-card-tab").getBoundingClientRect();
                check(getComputedStyle(strip()).flexShrink === "0", "the tab strip can shrink");
                check(stripBox.height >= 24, "the tab strip was squeezed to " + stripBox.height + "px");
                check(tabBox.top >= stripBox.top, "a tab is clipped above the strip: " + (tabBox.top - stripBox.top));
                items()[0].querySelector(".popup-card-tab").click();
                await wait(() => activeInput() && activeInput().value === "kept");
                items()[1].querySelector(".popup-card-tab").click();
                await wait(() => activeInput() && activeInput().value === "initial");
                /* closing an inactive tab leaves one card and hides the strip */
                const before = items();
                before[0].querySelector(".popup-card-close").click();
                await wait(() => strip().hidden);
                check(popup().open, "closing an inactive tab closed the dialog");
                check(items().length === 0, "the strip kept " + items().length + " tabs");
                check(document.querySelector("#popup-title").textContent === "three",
                    "the remaining card is " + document.querySelector("#popup-title").textContent);
                /* the + brings the modal back with the active tab and its panel state */
                document.querySelector("#popup-close").click();
                await wait(() => !popup().open);
                launcher().click();
                await wait(() => popup().open);
                check(document.querySelector("#popup-title").textContent === "three",
                    "the launcher lost the active card: " + document.querySelector("#popup-title").textContent);
                check(activeInput() && activeInput().value === "initial",
                    "the launcher lost the panel state");
                verdict("ok");
            } catch (error) {
                verdict(String(error && error.message ? error.message : error));
            }
        };
        run();
    }
};
addEventListener("load", () => setTimeout(FLOWS[flow], 0));
</script>"""


class Site(http.server.SimpleHTTPRequestHandler):
    def do_GET(self):
        if not self.path.startswith("/portal"):
            return super().do_GET()
        html = (ROOT / "boot/space/web/index.html").read_text()
        body = html.replace("<head>", "<head>" + MACHINE + FIXTURE, 1).encode()
        self.send_response(200)
        self.send_header("Content-Type", "text/html")
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        pass


def run(engine, port, query):
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as profile:
        result = subprocess.run([engine, "--no-sandbox", "--headless", "--disable-gpu",
                                 "--user-data-dir=" + profile, "--virtual-time-budget=20000", "--dump-dom",
                                 f"http://127.0.0.1:{port}/portal{query}"],
                                capture_output=True, text=True, check=True, timeout=60)
    found = result.stdout.split('data-page-flow="', 1)
    return found[1].split('"', 1)[0] if len(found) > 1 else "no verdict"


if __name__ == "__main__":
    serve = functools.partial(Site, directory=ROOT / "docs/website")
    with http.server.ThreadingHTTPServer(("127.0.0.1", 0), serve) as server:
        threading.Thread(target=server.serve_forever, daemon=True).start()
        verdicts = {name: run(sys.argv[1], server.server_port, query) for name, query in FLOWS.items()}
        server.shutdown()
    failed = {name: verdict for name, verdict in verdicts.items() if verdict != "ok"}
    if failed:
        sys.exit("The page flow failed: " + "; ".join(f"{name}: {verdict}" for name, verdict in failed.items()))
    print("The opened page lives in the session, is named in the bar and saves where it is told; a page that is not "
          "there leaves the session's own; a reconnect keeps the person's page and the console's lines; the mtron tab "
          "lays the page out as the machine does; the obj modal tabs keep their panels, switch, close off and reopen "
          "with the tab set and state intact.")
