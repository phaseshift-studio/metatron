/* A JS CARD — this file IS the card's implementation, and it lives in the machine's
   space: the portal reads it over its socket, compiles it, and calls it with
   (env, api) — the same pair a panel gets — then mounts the node it returns. So a card
   can be written, read, edited and versioned as machine data, while its buttons answer
   by calling back into the machine through api.mtron. */
async (env, api) => {
    const box = document.createElement("div");
    box.className = "js-card-demo";
    const button = document.createElement("button");
    button.type = "button";
    button.className = "primary";
    button.textContent = "read *<boot/file>";
    const out = document.createElement("pre");
    out.className = "sys";
    /* THE EVENT LOOP: a button evaluates a machine expression and shows what came back */
    const read = async () => {
        out.textContent = "reading…";
        try {
            out.textContent = String(await api.mtron("*<boot/file>"));
        } catch (problem) {
            out.textContent = String(problem && problem.message ? problem.message : problem);
        }
    };
    button.addEventListener("click", read);
    box.appendChild(button);
    box.appendChild(out);
    await read();
    return box;
};
