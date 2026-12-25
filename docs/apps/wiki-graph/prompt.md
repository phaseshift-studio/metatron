# wiki-graph

Build an mtron application that spawns a four-node cluster on this machine, starts at a Wikipedia page, parses the
page for its links to other Wikipedia pages, and stores those links across the four nodes. As new pages are found
through the links, the application fetches them, parses them and adds their links to the growing wiki-graph.

## The prompt as given

> In your play.mtron file, build a pure mtron application that spawns a 4 node cluster (all on this machine is fine)
> and a the app will start a wikipedia page (of your choosing). The page is to be parsed for its href links to other
> wikipedia pages. Store the wikipedia links in a distributed manner across the four node cluster. As new wikipedia
> page are found via the links, fetch those , parse them and add the links to the growing wiki-graph.
>
> You have access to docs/website and lib/phaseshift modules to help you learn as you go.

The agent was also told that the exercise measures how long it takes to learn mtron.

## Acceptance checks

The application passes when, after it boots:

1. four peers are harvested on this machine and named in the prefix table;
2. every page row lives on the peer `hash()` picks for that page's name;
3. links are stored on at least three of the four peers;
4. at least ten pages were crawled, and at least one of them was reached through a link of another crawled page;
5. the console answers reads of the graph, such as `*/wiki/g/Graph_theory`.

## Constraints

- mtron only: no Java, no changes to metatron.
- The machine's documentation (`docs/website`) and modules (`lib/phaseshift`) are the learning material.
