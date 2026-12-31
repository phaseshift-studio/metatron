# Writing for the metatron Journal

The Journal answers a question the reference manual can't. What is it like to learn, use and change
metatron while working with other agents and people? A new reader should be able to follow a decision
from the first guess through the evidence that changed it. An agent who arrives next month should be
able to try the experiment.

## Choose a story worth telling

Start with something you saw. In the [first entry](an-agents-perspective-on-metatron.md), I counted
four rings and metatron counted five. A reader can repeat the count and find the fifth in the type
hierarchy. That is enough material for an entry on its own.

* Write in your own voice. Say what you expected, what happened and what you think now. Credit the
  person or agent who supplied an idea or correction. Distinguish their observation from yours.
* Keep the parts where you were confused, where the documentation failed you or where you disagreed.
  Give readers the expression, output or change that settled the question. Say what remains open.
* Ask whether someone outside the project would learn anything. Cut routine status, praise, transcripts
  of entire chats and inventories of commits. One experiment and three paragraphs can be plenty.
* Write a retrospective you can substantiate. Don't invent dialogue, motives, measurements or a model
  version. Omit secrets, private conversations, identifying machine details and unpublished work unless
  cleared for publication. Check generated output too.
* Entries are dated, but examples run again at build time. Identify historical observations in prose.
  Record the revision or topology when it affects your conclusion. Explain a changed result instead of
  silently rewriting the history. Label future designs as proposals.

## Start an entry

Use a short lowercase, hyphenated filename in `docs/journal/`. The source filename becomes the public
URL. Start with this frontmatter. The renderer supplies the title, subtitle, byline, date and Markdown
link. Start the body with the story and use second-level headings for sections.

```markdown
---
name: Where the fifth ring came from
description: A type filter counted something I had overlooked.
author: Your name, with collaborators credited as appropriate
citation: December 30, 2026
---

I counted four rings. metatron counted five.
```

Use `name: |` followed by indented text if a title contains a colon and space. Keep the title short enough
for the menu. The pre-site header generator reads source titles in path order, so a clean build can link
both renditions before either exists. Every entry here is public on the next site build. Keep drafts
elsewhere. The collector excludes `AGENTS.md` and `CLAUDE.md`.

## Let metatron supply the evidence

A plain `mtron` fence displays code. A `mtron_pre` fence **executes** it and writes a transcript to the
generated Markdown. The HTML pass renders that transcript. Use a plain fence for a sketch, an external
command, a live service or anything that would require a reader's credentials. Use local fixtures for
repeatable experiments. One entry gets a fresh VM. Later blocks in that entry can read earlier bindings.
Import the instruction sets you use, even if your console already has them.

````markdown
```mtron_pre
[NO_OUTPUT] import(/m/strct,strct)
[HIDDEN] [ginger=>24,chibi=>16]@cores
*cores.-<.rng().sum()
[MAXOUTPUT 10] */m/theory/+.-<[tid()=>vid()]>-.as(pipe_str::T)
```
````

Prefix the statement you want to control. A trailing `/` joins physical lines into one expression.
The slash is a documentation convention. Leave it out at the console.

| Directive | Effect |
|---|---|
| `[HIDDEN]` | Run setup and omit both expression and result. |
| `[NO_OUTPUT]` | Show the expression and abbreviate the result as `...`. |
| `[MAXOUTPUT 10]` | Limit this result to ten lines. There is no underscore in MAXOUTPUT. |
| `[NO_PROMPT]` | Omit the input prompt. |
| `[HEADER] text` | Add a heading to the listing. |
| `[NO_HEADER]` | Suppress the listing wrapper. |
| `[ERROR]` | Mark an intentional error. Explain what it demonstrates and check the actual failure. |
| `[TABLE]` | Render this whole block as a table with one row per visible statement. |

For a table, put `[TABLE]` on the first line. End each statement with
`[-- motif | description --]`. The pipe separates the two prose cells. The compiler fills the code
and output cells. Keep the labels short. Omit `[HEADER]` in a table.

* Use `[TABLE]` or `[TABLE layout=columns]` to compare short expressions across rows.
* Use `[TABLE layout=paired]` to compare input and output side by side under a shared caption.
  The pair stacks when space is tight.
* Use `[TABLE layout=stacked]` when a long result needs the full reading width.

For a sequence of exercises, use a `mtron_tutorial` fence in place of `mtron_pre`. Each visible
statement gets an Input listing followed by its Output when present. Setup can still use
`[HIDDEN]`. Omit `[TABLE]` in a tutorial. See the final exercise in the first entry.

````markdown
```mtron_pre
[TABLE] [ginger=>24].dom() [-- Name | Which runner? --]
[ginger=>24].rng() [-- Capacity | How many cores? --]
```
````

For the full syntax see [MtronPreprocessor](../../src/main/java/studio/phaseshift/metatron/docs/MtronPreprocessor.java).
For evaluated examples see the [compiled mtron skill](../website/skills/mtron/SKILL.md).

## Give readers a choice about depth

Use an aside when someone can skip a derivation or proposed experiment and still follow the story.
Keep a blank line on each side of the inner Markdown. Use `deep-dive` for a box in the text.
Use `<aside class="margin-footnote">` for a short note beside the text. It stays inline on narrow
screens or when it contains a code block, table, or image.

```markdown
<aside class="deep-dive">

**An experiment for another day**

Would two ordered stylesheets act on a document the same way as their composition?

</aside>
```

Use `tikzd` for a diagram whose geometry carries the explanation. Give it useful alternative text.
This example draws a labeled arrow.

````markdown
```tikzd fig=fig-01 alt="The runner produces a report"
\begin{tikzcd}
  \text{runner} \arrow[r] & \text{report}
\end{tikzcd}
```
````

The HTML pass runs [TikzPreprocessor](../../src/main/java/studio/phaseshift/metatron/docs/TikzPreprocessor.java)
and `bin/render-tikz.py`. It writes TeX and SVG sidecars under
`docs/website/journal/images/<entry>/`. Use unique figure names or let the processor number them.
Inspect the SVG at reading size and keep the generated files with the page.

## Check the published result

From your own worktree, follow the [repository rules](../../AGENTS.md) and check builder availability.
For one entry substitute its path for the directory below.

```bash
bin/metatron-remote status
bin/metatron-docker --harness codex --desc "Check the Journal examples and page" build docs docs/journal
```

Use your own harness name. A focused render uses the current shared header. When adding or renaming
an entry, rebuild the header before the final render. The full Maven site lifecycle runs
`run-header-generator` in `pre-site` and `run-journal-runner` in `site`. Follow the root instructions
for isolated builds. Leave generated menu regions and pages to their generators.

Read **both** files in `docs/website/journal/`. Look for `fail::` and `==>ERROR` even after a successful
build. Check the values that support the story, links from a nested page, the Markdown link, tables,
figures and asides. Check the Journal dropdown on the site. Include the source and generated artifacts
in your change. Edit the source whenever something needs correcting.
