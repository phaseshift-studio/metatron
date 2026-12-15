/* the shell's DOM helpers */

export const $ =(sel, root) => (root || document).querySelector(sel);
export const $$ = (sel, root) => Array.from((root || document).querySelectorAll(sel));

export function setDot(el, state) {
    if (!el) return;
    el.classList.remove("down", "busy", "up", "warn", "bad");
    if (state) el.classList.add(state);
}
