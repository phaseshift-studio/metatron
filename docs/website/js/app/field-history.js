/* every text field's own up/down history */

/* ── input history: up/down on any text field ─────────────────────────────
   every text field on the page keeps its own little shell history — up for the
   older entry, down for the newer, and down past the end restores what was being
   typed. delegated, so a field a panel mints later has it too. a field names its
   own key with data-history="<key>" (data-history="off" opts out, as the console's
   REPL does: it keeps its own per-server history). otherwise the key is the panel
   the field stands in and its place among that panel's fields. entries persist,
   like the console's. */
export const FIELD_HISTORY_PREFIX = "metatron.field.history.";
export const FIELD_HISTORY_MAX = 50;

export function fieldHistoryKey(field) {
    const declared = field.dataset ? field.dataset.history : null;
    if (declared) return declared === "off" ? null : declared;
    const host = field.closest(".mpanel, .obj-card, dialog, section, form") || document.body;
    const owner = (host.dataset && (host.dataset.tid || host.id))
        || String(host.className || "").trim() || host.id || "page";
    const peers = Array.from(host.querySelectorAll("input, textarea"))
        .filter((el) => !(el.dataset && el.dataset.history === "off"))
        .filter((el) => el.tagName === "TEXTAREA" || !el.type || el.type === "text" || el.type === "search");
    return owner + "#" + peers.indexOf(field);
}

export function fieldHistory(key) {
    try {
        const entries = JSON.parse(localStorage.getItem(FIELD_HISTORY_PREFIX + key) || "[]");
        return Array.isArray(entries) ? entries : [];
    } catch (ignored) {
        return [];
    }
}

export function rememberFieldHistory(key, value) {
    const text = String(value == null ? "" : value).trim();
    if (!text) return;
    const entries = fieldHistory(key);
    if (entries[entries.length - 1] === text) return;
    entries.push(text);
    while (entries.length > FIELD_HISTORY_MAX) entries.shift();
    try {
        localStorage.setItem(FIELD_HISTORY_PREFIX + key, JSON.stringify(entries));
    } catch (ignored) {
        /* a full or disabled store keeps the session's history only */
    }
}

export function installFieldHistory() {
    document.addEventListener("keydown", (ev) => {
        const field = ev.target;
        if (!field || !field.tagName) return;
        const textual = field.tagName === "TEXTAREA"
            || (field.tagName === "INPUT" && (!field.type || field.type === "text" || field.type === "search"));
        if (!textual) return;
        if (ev.key === "Enter" && !ev.shiftKey && !ev.altKey && !ev.ctrlKey && !ev.metaKey) {
            const key = fieldHistoryKey(field);
            if (key) {
                rememberFieldHistory(key, field.value);
                field.__history = null;   /* the next up starts from the newest entry */
            }
            return;
        }
        if (ev.key !== "ArrowUp" && ev.key !== "ArrowDown") return;
        if (ev.altKey || ev.ctrlKey || ev.metaKey) return;
        /* in a textarea the arrows are the caret's until they reach the edge */
        if (field.tagName === "TEXTAREA") {
            if (field.selectionStart !== field.selectionEnd) return;
            if (ev.key === "ArrowUp" && field.selectionStart !== 0) return;
            if (ev.key === "ArrowDown" && field.selectionStart !== field.value.length) return;
        }
        const key = fieldHistoryKey(field);
        if (!key) return;
        const entries = fieldHistory(key);
        if (!entries.length) return;
        /* the cursor and the draft live on the ELEMENT (a cloned card is a new field
           with a new cursor), while the entries come from the key */
        const state = field.__history || (field.__history = {cursor: entries.length, draft: field.value});
        if (ev.key === "ArrowUp") {
            if (state.cursor >= entries.length) state.draft = field.value;
            if (state.cursor === 0) {
                ev.preventDefault();
                return;
            }
            state.cursor -= 1;
            field.value = entries[state.cursor];
        } else {
            if (state.cursor >= entries.length) return;
            state.cursor += 1;
            field.value = state.cursor === entries.length ? state.draft : entries[state.cursor];
        }
        field.setSelectionRange(field.value.length, field.value.length);
        ev.preventDefault();
    });

    /* a value committed on blur (a press of compile, a table pick) is history too */
    document.addEventListener("change", (ev) => {
        const field = ev.target;
        if (!field || !field.tagName) return;
        const textual = field.tagName === "TEXTAREA"
            || (field.tagName === "INPUT" && (!field.type || field.type === "text" || field.type === "search"));
        if (!textual) return;
        const key = fieldHistoryKey(field);
        if (key) rememberFieldHistory(key, field.value);
    });
}
