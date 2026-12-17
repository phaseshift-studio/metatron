/* mtron syntax color: the docs' highlight.js grammar, loaded once for the whole page */
import { typesetMath } from '../ui/mathjax.js';
import { metaContent, params } from './config.js';
import { $$ } from './dom.js';
import { INSTANCES } from './instances.js';
import { modalHost, modalObjCard } from './modal.js';
import { renderObjCard } from './obj-card.js';

/* ── mtron syntax ────────────────────────────────────────────────────────
   The docs' highlighter is a standard highlight.js core plus a grammar
   GENERATED from conf/nanorc/mtron.nanorc (NanorcToHljs) — the nanorc is
   the standard of truth. It is loaded from a mount the boot provides
   (`metatron:highlight`, default /highlight/); if it is not there the
   console stays plain text, never broken. */
export const hlBase = params.get("hl") || metaContent("metatron:highlight") || "/highlight/";
export let HL = null;

export const CONTROLS = /\u001b\[[0-9;?]*[ -/]*[@-~]/g;   // CSI: SGR color, cursor moves, erase

export function paint(el, text, kind) {
    text = String(text == null ? "" : text).replace(CONTROLS, "");
    el._text = text;
    el._kind = kind;
    if (HL && kind !== "sys" && text.length < 500000) {
        const language = kind === "json" ? "json" : "mtron";
        if (language !== "json" || (HL.getLanguage && HL.getLanguage("json"))) {
            try {
                el.innerHTML = HL.highlight(text, {language: language, ignoreIllegals: true}).value;
                typesetMath(el, text);
                return;
            } catch (ignored) {
                // a grammar that cannot read a fragment is not a reason to lose the fragment
            }
        }
    }
    el.textContent = text;
    typesetMath(el, text);
}

export function retint(el) {
    if (undefined !== el._text)
        paint(el, el._text, el._kind);
}

export function highlighterReady() {
    HL = window.hljs && window.hljs.getLanguage && window.hljs.getLanguage("mtron") ? window.hljs : null;
    /* the grammar arrived after some consoles had already printed: re-tint every
       instance's output, not just the one on screen */
    INSTANCES.forEach((instance) => {
        if (instance.hlNote) instance.hlNote.textContent = HL ? "syntax: mtron" : "syntax: plain";
        if (HL) $$(".line", instance.out).forEach(retint);
    });
    if (HL && modalObjCard.views.mtron) renderObjCard(modalObjCard, modalHost);
    /* panels that highlight code blocks (the markdown card) hear when the grammars arrive */
    document.dispatchEvent(new CustomEvent("metatron:highlighter", {detail: HL}));
}

export function loadScript(src) {
    return new Promise((resolve) => {
        const script = document.createElement("script");
        script.src = src;
        script.onload = () => resolve(true);
        script.onerror = () => resolve(false);
        document.head.appendChild(script);
    });
}

export async function loadHighlighter() {
    if (!hlBase) return;
    try {
        if (!(await loadScript(hlBase + "highlight.min.js"))) return;
        if (!(await loadScript(hlBase + "languages/mtron.min.js"))) return;
        /* the grammars the docs' code fences use, beside the portal's JSON and JavaScript views */
        for (const language of ["json", "javascript", "java", "bash", "sql"])
            await loadScript(hlBase + "languages/" + language + ".min.js");
    } finally {
        highlighterReady();
    }
}
