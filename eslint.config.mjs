/*
 * eslint.config.mjs — the static check of the portal's JavaScript, run by bin/test/js-lint (bin/lint runs it).
 *
 * Two rules, both for the mistakes a module split makes: a name that is not defined where it is used (no-undef: a
 * function that only exists inside another one, called from outside it, threw a ReferenceError at run time and no
 * test noticed) and a name defined and never used (no-unused-vars). The globals are the platform's, listed here so
 * the config imports no package and the eslint the build image pins runs it as it stands.
 */
const browser = Object.fromEntries([
    "window", "document", "location", "history", "navigator", "localStorage", "sessionStorage", "indexedDB",
    "WebSocket", "Blob", "File", "FileReader", "URL", "URLSearchParams", "TextDecoder", "TextEncoder",
    "MutationObserver", "ResizeObserver", "IntersectionObserver", "CustomEvent", "Event", "EventTarget",
    "AbortController", "AbortSignal", "HTMLElement", "Element", "Node", "Option", "DOMParser", "XMLSerializer",
    "getComputedStyle", "requestAnimationFrame", "cancelAnimationFrame", "fetch", "Headers", "Request", "Response",
    "performance", "crypto", "structuredClone", "queueMicrotask", "customElements", "matchMedia", "alert",
    "setTimeout", "clearTimeout", "setInterval", "clearInterval", "console", "globalThis", "self"
].map((name) => [name, "readonly"]));

const node = Object.fromEntries([
    "process", "Buffer", "global", "__dirname", "__filename"
].map((name) => [name, "readonly"]));

export default [
    {
        /* the portal: its sdk, ui, app and tests, the card code it runs from the machine, and the node peer the
           java suite drives */
        files: ["docs/website/js/**/*.js", "boot/space/web/cards/*.js", "src/test/js/*.mjs"],
        ignores: ["docs/website/js/vendor/**", "docs/website/js/metatron.js", "docs/website/js/asciinema.js"],
        languageOptions: {ecmaVersion: 2025, sourceType: "module", globals: {...browser, ...node}},
        rules: {
            "no-undef": "error",
            "no-unused-vars": ["error", {args: "none", caughtErrors: "none"}],
            /* a module's state is assigned by its own module: an import is a live view of it */
            "no-import-assign": "error"
        }
    }
];
