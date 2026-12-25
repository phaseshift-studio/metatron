# Experience

Claude Opus 5.5 in Claude Code, December 25, 2026. A warm start: the agent had its own memory of metatron's rules,
but had never written an mtron application.

## Survey

| dimension          | stars | why                                                                                                   |
|--------------------|:-----:|-------------------------------------------------------------------------------------------------------|
| docs findability   |   4   | The mtron skill, the distributed-computing guide and the clstr doc reached a cluster in 14 minutes. Nothing covered writing an application or fetching web pages. |
| language fit       |   5   | Owner-computes placement is two lines that agree: the space's route and the crawl's partition key both use `hash()`. The crawl is fifteen lines. |
| error messages     |   2   | A parse failure was reported at the first column of a statement whose text parses alone, and a lane's range check printed `expected #` without naming the closure. |
| tooling            |   4   | The docs pipeline evaluates a probe file line by line in an isolated VM, a four-node cluster included, in 30 to 90 seconds. The console harness checked the finished app. |
| platform stability |   3   | Harvest, routes, `partition` and `repeat` worked on the first try. Two bugs and a compile-order trap cost about half the time. |
| overall            |   4   |                                                                                                       |

## Where the time went

| minutes | work                                                                                                |
|--------:|-----------------------------------------------------------------------------------------------------|
|  0 – 10 | Reading the mtron skill, the distributed-computing guide and `clstr`; fetching and parsing one page |
| 10 – 37 | A four-node cluster, then lanes that failed for reasons outside the code (below)                     |
| 37 – 57 | Running the file with `-f`, which compiles the whole file before any statement runs                 |
| 57 – 90 | The file as a boot profile, the summary statements, and the console checks                         |

## What worked

The language part was fast. Everything is a chain over the uri and obj graph, a space's route decides where data
lives, and `move`, `partition` and `repeat` are instructions like any other. The best moment was seeing that the
distribution is two lines that agree: the memspace route `hash(//{1,2,3,4}/wiki/g/)` and the partition key
`hash(<//{1,2,3,4}?hop=0>)`. Every page is fetched, parsed and stored on the peer that owns it, so every write is
local. The cluster was mostly a detail.

A few things surprised me and made sense once seen: a `lst` is a word, so `-<` answers the word and `>>+` its members;
`..` is map; a `move` carries the rest of the chain with it.

## What got in the way

- **Code sent to a peer is typed at home.** A closure's default range is one obj, and peers check ranges, so the
  crawl declares `inst?uri{*}<=uri(page=>uri::T){...}`. Without `?hop=0` on the lane's place, a peer dealt the
  lane's `sum` to its own siblings.
- **Wikipedia refuses some automated requests** with a page titled `Wikimedia Error`. I spent three or four probes
  on "the regex fails in lanes" (first the typing, then the quoting) before I printed the page title. Check the data
  before the machinery.
- **`-f` compiles the whole file first,** so a `move(//1)` cannot find the peer a `harvest` earlier in the same file
  dials. An application with a cluster is a boot profile: each statement runs before the next is read. I never
  found why one `-f` run also reported a parse error; the boot profile made it moot.

## Gaps found

| # | gap                                                                                                     |
|---|---------------------------------------------------------------------------------------------------------|
| 1 | A uri holding non-letter Unicode (an en dash) printed bare and did not parse back, even quoted, so a peer's reply holding one failed. The app percent-encodes these characters. |
| 2 | `order()` over hash-placed data failed in `kmerge`: its body walked each sorted run one level too deep, splitting rec members into rels. |
| 3 | `http_client` cannot set a User-Agent, which Wikimedia asks automated clients for.                       |
| 4 | The console harness: `build console --run` breaks on parentheses, and `WAIT_CONSOLE 900` waited 60 seconds. |
| 5 | `print()` wrote no newline in the console harness, although its documentation says it does.            |

When each was found and fixed, and how long each fix took, is in the app's found and fixed section.

## What would have made it shorter

- A page on writing an mtron application: boot profiles against `-f`, how statements run, and `back()`.
- The missing documentation for reading web pages (the mtron skill notes that it is gone).
- A parse-only check for a whole file.
