# Articles

The articles in `docs/articles/` are theory papers: new mathematics is found here, and mtron demonstrates it live. They
render into `docs/website/articles/`, where each figure's TikZ sidecar is its source ([docs/AGENTS.md](../AGENTS.md)).

* **Math is the common language.** State every definition, claim and proof in mathematical notation first; an mtron
  block is its demonstration. A reader who never runs mtron must still follow every step, so keep mtron mechanics in a
  separate "In mtron, …" paragraph, out of definitions and theorems.
* **Ride the line between mathematical and engineering exposition**, as `ring-theoretic-distributed-computing.md`
  does: read each law for what a machine does with it, put tables beside the math, write inline **Definition** and
  **Proposition** paragraphs with proof sketches, introduce and interpret every mtron block, and close on NOTES.
* **Scaffold first, never a one-pass draft.** For a new article or a major section, give each section an intent, its
  base definitions, seeds (one-line claims, not yet proved) and green fields (open questions, spin-offs), then stop
  and let Marko steer. Write proofs and prose only for a section worked through together. A new topic gets its own
  article instead of growing a long one.
* **One running theme per article**, fresh, with real metrics to measure; the fURI article's is the solar system.
  Santa Fe and the TinkerPop modern graph belong to earlier articles and are no article's theme.
* **Every example carries a computation.** Show what is computed and why in the article's own vocabulary (trees,
  graphs, uri spellings), with the same paths as the figure it illustrates. No invented numbers or abstract tables;
  state the intuitive condition first and the formal one after.
* **Write a distributed example for its intended placement**, not for what the current hash produces. Report the
  mismatch and leave the tuning to Marko.
* **A finished article takes small fixes**: at most two sentences in its voice and a two- or three-line `mtron_pre`
  block. Ground a new article in finished ones, not drafts; a rendered draft carries a **DRAFT** banner.

## Witnesses

Fence every witness as a column-0 `mtron_pre` block: the docs pipeline evaluates it and inserts the result, and an
indented fence never runs. One VM runs the whole article, so write a shared dataset once, early. An annotation carries
only what the output cannot say. Render with `bin/metatron-docker build docs <file.md>` and grep the render for
`fail::` and `==>ERROR`: a failing example does not stop the build.

## Figures

Where a mechanism rides on addresses, propose an address-anatomy figure: the address cut into cells, each arrowed onto
the part of a place it latches on to, in the address's own left-to-right order, with captions below the labels. A
figure is a TikZ sidecar, `docs/website/articles/images/<article>/fig-NN.tex`, rendered by `bin/render-tikz.py`: a
natural width of 1250–1278 px, `\small` upright text and `\ttfamily` uris, never italics, the shared colors of
`docs/website/articles/tikz-variables.tex`, and never `\definecolor` or `fill=white`. Check a `--png --ink black`
render before committing, and `git add -f` new files under `docs/website`.
