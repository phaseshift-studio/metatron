# Skills and Docs

Skills are written in `docs/skills/` and rendered into `docs/website/skills/`. `.metatron/skills` links to the rendered
copy, so never edit through it. These parts of `docs/website/` are build output, overwritten on every build; edit their
source instead:

| build output under `docs/website/`                     | source                                               |
|--------------------------------------------------------|------------------------------------------------------|
| `skills/`                                              | `docs/skills/`, plus the bundled `bin/wsplus`        |
| `articles/<name>.md` and `.html`                       | `docs/articles/<name>.md`                            |
| `journal/<name>.md` and `.html`                         | [journal entries](journal/AGENTS.md) in `docs/journal/` |
| `asciinema/`                                           | `docs/asciinema/`                                    |
| `instset/`                                             | the instruction sets in `src/` (InstSetDocGenerator) |
| `index.html`, `start.html`, `tractatus.html`           | `docs/website/adoc/` (AsciiDocRunner)                |
| `highlight/languages/mtron.min.js`                     | `conf/nanorc/mtron.nanorc` (NanorcToHljs)            |
| `install.sh`, `compose.yaml`                           | `dist/curl/install.sh`, `dist/docker/compose.yaml`   |
| `lib/`                                                 | `lib/`, plus the module pages (ModulePageGenerator)  |
| `apps/`                                                | `docs/apps/` and `docs/published-apps.json` (AppPageGenerator) |
| the `*-MENU:START/END` regions of `includes/header.html` | HeaderGenerator                                    |

The rest of `docs/website/` is not build output and is edited in place: `adoc/`, `css/`, `js/` (vendored libraries, such
as the asciinema player, in `js/vendor/`), `images/`, `includes/` outside the menu regions, and everything in
`articles/` but the rendered pages (a figure's `fig-NN.tex` sidecar is its source; `bin/render-tikz.py` renders the
svg). In Claude Code, `.claude/hooks/metatron-guard.py` also blocks edits to the build output, except `apps/` and the
menu regions of `includes/header.html`.

* `adoc/` (the Tractatus among it) is Marko's perspective on metatron's concepts, in his voice. Edits and fixes are
  welcome: an error, a type or address that was renamed, a convention that changed, an example a new feature now
  writes better. Keep the docs' approach and tone; don't restructure or rewrite them.

* When you create, rename or significantly change a Java class documented in a skill reference, update that
  reference. Every example in a skill doc must pass the docs pipeline (`bin/metatron-docker build docs <file.md>`);
  `fail::` lines in the processed output are broken examples.
* A change that alters what an existing example PRINTS is due the same check as a change to its text: before you
  call a feature done, run the docs' examples of it through the pipeline. A special case kept from the code you
  replaced that leaves one of them printing the old output is unfinished work to raise with Marko, not a note.
* Create or rewrite `.md` docs only when asked, or when the change is mechanical (a new class in a package map).

Which reference to update for which class, and how: [docs/agents/skill-docs.md](agents/skill-docs.md).
How to write a theory article: [docs/articles/AGENTS.md](articles/AGENTS.md).

Edit the WebSocket client in `bin/wsplus`. The bundled copies under the website are generated.
