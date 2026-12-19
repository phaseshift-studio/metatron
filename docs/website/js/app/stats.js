/* the stats strip: the active machine's sys_stat() */
import { parse as parseValue } from '../sdk/obj_mtron_serializer.js';
import { $ } from './dom.js';
import { evalMtronOn } from './readers.js';
import { active } from './state.js';

/* ── physical machine stats ─────────────────────────────────────────────
   evaluate sys_stat() on the x-mtron socket, so the byte values keep their
   unit — the json codec drops it. */
export const BYTE_UNITS = {bB: 1, kB: 1024, mB: 1048576, gB: 1073741824, tB: 1099511627776, pB: 1125899906842624};

export function statVal(v) {
    return v && typeof v === "object" && "js" in v ? v.js : v;
}

export function statBytes(v) {
    if (!v || typeof v !== "object" || !("js" in v) || !v.tid) return NaN;
    const unit = v.tid.name();
    return (v.js || 0) * (BYTE_UNITS[unit] || 1);
}

/* the units humanBytes prints, largest first; the sizes are the machine's byte units */
const HUMAN_UNITS = [
    ["tB", BYTE_UNITS.tB],
    ["gB", BYTE_UNITS.gB],
    ["mB", BYTE_UNITS.mB],
    ["kB", BYTE_UNITS.kB]
];

export function humanBytes(n) {
    if (!Number.isFinite(n)) return "—";
    for (const [unit, size] of HUMAN_UNITS) {
        if (n >= size) return (n / size).toFixed(1) + unit;
    }
    return n + "B";
}

export function statChip(k, v, title) {
    const chip = document.createElement("span");
    chip.className = "stat";
    const key = document.createElement("span");
    key.className = "k";
    key.textContent = k;
    const val = document.createElement("span");
    val.className = "v";
    val.textContent = v;
    chip.appendChild(key);
    chip.appendChild(val);
    if (title) chip.title = title;
    return chip;
}

/* the stats strip is the ACTIVE machine's, not the page's own host: the `at` pill
   names that machine (the authority its tab shows) and sys_stat() is read on it.
   the numbers are cached per instance, so a switch repaints at once and the fresh
   read lands a beat later. a machine that cannot answer says so rather than leaving
   a blank (some builds abort the connection on sys_stat — see loadStats). */
export function renderStats(s, instance) {
    const el = $("#topbar-stats");
    if (!el || !instance) return;
    const chips = [statChip("at", instance.name, instance.wsBase)];
    const rec = s && typeof s.isRec === "function" && s.isRec() ? s : null;
    if (rec) {
        const g = (key) => rec.at(key).orElse(undefined);
        const memFree = statBytes(g("free_mem_phys"));
        const memTotal = statBytes(g("total_mem_phys"));
        const diskFree = statBytes(g("disk_free"));
        const diskTotal = statBytes(g("disk_total"));
        const cpu = statVal(g("cpu_load"));
        const model = statVal(g("cpu_model"));
        const cores = statVal(g("processor"));
        if (Number.isFinite(memFree) && Number.isFinite(memTotal))
            chips.push(statChip("mem", humanBytes(memFree) + " / " + humanBytes(memTotal)));
        if (Number.isFinite(diskFree) && Number.isFinite(diskTotal))
            chips.push(statChip("disk", humanBytes(diskFree) + " / " + humanBytes(diskTotal)));
        if (cpu != null && cpu !== "")
            chips.push(statChip("load", (typeof cpu === "number" ? Math.round(cpu) : cpu) + "%"));
        if (model)
            chips.push(statChip("cpu", (cores ? cores + " cores · " : "") + String(model).split(" w/ ")[0]));
    } else if (instance.statsError) {
        chips.push(statChip("stats", "—", "sys_stat() on " + instance.name + ": " + instance.statsError));
    }
    el.replaceChildren(...chips);
}

/* repaint the strip from the active machine's cached numbers */
export function renderActiveStats() {
    if (active) renderStats(active.stats, active);
}

/* sys_stat() on the ACTIVE machine: its numbers, read over its own socket. a machine
   that cannot answer is REMEMBERED — some builds abort the websocket on sys_stat()
   (the reply never comes, the connection closes), and the strip must say so instead
   of staying blank while the poll keeps killing a socket every tick. */
export async function loadStats() {
    /* NEVER TWO IN FLIGHT: a slow sys_stat() would otherwise be queued behind its own
       predecessor every poll tick, on the same reader every panel reads through */
    if (loadStats.busy) return;
    loadStats.busy = true;
    try {
        await loadStatsNow();
    } finally {
        loadStats.busy = false;
    }
}

export async function loadStatsNow() {
    if (!active) return;
    const instance = active;
    let text = "";
    let problem = null;
    try {
        text = String((await evalMtronOn(instance, "sys_stat()")) || "").trim();
    } catch (error) {
        problem = error && error.message ? error.message : String(error);
    }
    if (text && !/^fail::/.test(text)) {
        try {
            instance.stats = parseValue(text);
        } catch (error) {
            problem = error && error.message ? error.message : String(error);
        }
    } else if (!problem) {
        problem = text ? text.replace(/^fail::/, "") : "no answer";
    }
    if (problem) {
        instance.stats = null;
        instance.statsError = problem;
        instance.statsFailedAt = Date.now();
    } else {
        instance.statsError = null;
    }
    if (instance === active) renderStats(instance.stats, instance);
}
