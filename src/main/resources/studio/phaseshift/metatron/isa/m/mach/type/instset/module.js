(() => {
    const resources = document.querySelector(".module-resources");
    document.addEventListener("click", event => {
        if (!resources.contains(event.target) || event.target.closest("a")) resources.open = false;
    });
    resources.addEventListener("keydown", event => {
        if (event.key === "Escape" && resources.open) {
            resources.open = false;
            resources.querySelector("summary").focus();
        }
    });

    const reference = document.querySelector("main > details.module-reference");
    const groups = reference.querySelector(".module-groups");
    if (!groups) return;
    const controls = reference.querySelector(".module-instructions [role=group]");
    const rows = Array.from(groups.querySelectorAll(":scope > [data-name]"));
    function groupBy(key) {
        const sections = new Map();
        for (const row of rows) {
            const label = row.dataset[key];
            if (!sections.has(label)) sections.set(label, []);
            sections.get(label).push(row);
        }
        const fragment = document.createDocumentFragment();
        for (const label of Array.from(sections.keys()).sort()) {
            const heading = document.createElement("h3");
            const code = document.createElement("code");
            code.textContent = label;
            heading.append(code);
            fragment.append(heading, ...sections.get(label));
        }
        groups.replaceChildren(fragment);
    }
    controls.hidden = false;
    for (const button of controls.querySelectorAll("button")) {
        button.addEventListener("click", () => {
            if (button.getAttribute("aria-pressed") === "true") return;
            groupBy(button.dataset.by);
            controls.querySelector("[aria-pressed=true]").setAttribute("aria-pressed", "false");
            button.setAttribute("aria-pressed", "true");
        });
    }
})();
