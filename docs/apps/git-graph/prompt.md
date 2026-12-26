# git-graph

Build an mtron application that reads a git repository's history, metatron's own, into a graph held by a `tblespace`
spread over two metatron nodes, and asks that graph questions. The application has two artifacts: an instruction set
for the git domain, general enough for any repository, and the application that uses it.

## The prompt as given

> Please see docs/apps.
> Create a new folder called git-graph.
> You are going to create an pure mtron application that will ingest the metatron git history graph into a tblespace
> distributed over 2 nodes (either sqlite, mysql, or postgres -- choose which ever, but through tblespace so the
> backend can be swapped). You can have your nodes be on the same localhost. Your application will need to provide two
> primary artifacts.
>
> 1. git_graph.instset.mtron
> 2. git_graph.app.mtron
>
> define an mtron instruction set that is oriented towards the git domain of discourse -- general purpose, agnostic to
> which git repo its being used against. and your application should demonstrate some interesting statistics,
> patterns, expressions that can be then run on the ingested data and in particular, over metatron's git history.
>
> You have full access to the metatron codebase, but do not do change any files except for your docs/apps/git-graph
> work folder. The docs that will be most helpful will be in
>
> docs/website/skills/mtron/references/*.md
> docs/website/articles/*.md (though more theory but could be useful initially)
> lib/phaseshift/clstr/**.* (an instruction set you will most likely want to import).

Marko added during the session: the mtron console tools on the live server may be used; `as()` casting is slow (a
`hashCode` issue another agent is fixing, since fixed on main); distributed `order()` with `kmerge()`, and the
ring-theoretic distributed computing article's examples of it; `throw()` and `catch()`; "a boot shouldn't take more
than 10 seconds", so the boot builds the cluster and its stores, and the graph is loaded and reported at the console
(load on demand); and, when the live server's jar was wiped, a server of one's own runs in a docker container
(`bin/metatron-docker --help`).

The two files are named for their folder, `git-graph.app.mtron` and `git-graph.instset.mtron`, as the apps tooling
reads `<slug>.app.mtron`.

## Acceptance checks

The application passes when it boots to a console, and there, once `git:load` has loaded the graph:

1. two nodes are harvested on this machine and named in the prefix table;
2. every commit row lives at the node `hash()` picks for its sha;
3. both nodes hold commits, and together they hold every commit `git rev-list --count HEAD` counts;
4. the merges in the graph are the merges git counts;
5. a parent is the address of a row read wherever it lives: HEAD's first parent's subject is `HEAD~1`'s;
6. a commit's author is the address of an author row that holds the author's name;
7. the console answers the application's questions over the graph, such as the kinds of change commits name.

## Constraints

- mtron only: no Java, no changes to metatron, nothing outside `docs/apps/git-graph`.
- The backend is the `tblespace`'s: its `host` and `driver` name it.
- The machine's documentation (`docs/website`) and modules (`lib/phaseshift`) are the learning material.
