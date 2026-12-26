# Experience

Claude Opus 5.5 in Claude Code, December 26, 2026. A warm start: the agent had its own memory of metatron's rules and
the wiki-graph application to look at, but had not written a tblespace application or an instruction set for one.

## Survey

| dimension          | stars | why                                                                                                   |
|--------------------|:-----:|-------------------------------------------------------------------------------------------------------|
| docs findability   |   3   | The tble reference, the distributed-computing motifs and the clstr doc reached a loaded two-node graph by the second hour. How a peer runs its boot text, and that a lambda's body starts at its bound value, came from the Java sources and from probing. |
| language fit       |   4   | Owner-computes placement is the same `hash()` twice: in home's routes and in the load's `partition`. A parent is the address of a row, so ancestry is a `repeat` over `*_>>parent`. Turning text into rows took 38 regular-expression passes. |
| error messages     |   3   | `no peer is dialed at //8` named the trouble at once, and a range failure printed the lambda and the values it got. A planner fault read `unable to locate inst-f`, which says nothing about where the work was sent. |
| tooling            |   4   | The console harness played every check against the finished app, and mtest ran the instruction set's rows. A server of my own in the harness container, dialed at its bridge address, made each probe a second instead of a boot. |
| platform stability |   3   | `as()` cost tens of milliseconds a cast until a fix landed mid-session. The live server went down, a tblespace lost branch writes, and the planner dealt a reducer after a fork back to the nodes. |
| overall            |   4   |                                                                                                       |

## Where the time went

| time (−07:00) | work                                                                                                |
|--------------:|-----------------------------------------------------------------------------------------------------|
| 04:30 – 05:00 | The tble, clstr and distributed-computing documentation; a two-node cluster with a tblespace at each node, on the live server |
| 05:00 – 06:10 | The parse. A cast cost 25 to 58 ms and a record 0.4 to 0.6 s, so git writes mtron-shaped text, regular expressions finish it, and the file is read as a `.mtron` bag |
| 06:10 – 07:18 | The owner-computes load, the report's instructions, and the first full pass: twelve checks, with the load in the boot (666 s) |
| 07:18 – 08:05 | Marko's ten-second boot: the load and the report move to the console; a month of 1,498 commits broke the bar's cap |
| 08:05 – 08:45 | The live server went down. A probe server in the harness: the boot falls from 21 to 13 s, a bar costs a third, and the report reads the whole history in two minutes there |
| 08:45 – 09:05 | The final acceptance run, fifteen checks, and these notes                                           |

## What worked

The distribution is the `hash()` of a row's address, written twice: home's memspace routes each row to
`hash(<//{1,2}/git/commit>)`, and the load deals each parsed row to `hash(<//{1,2}?hop=0>)` of its address, where that
node writes it. Nothing is written over the wire but rows a node owns, the nodes never address each other, and every
question reads a column at each node with `?hop=0` and meets the values at home.

Making a parent the address of a row, `</git/commit/<sha>>`, rather than a sha string, paid for itself: HEAD's first
parent's subject is `*/git/ref/HEAD>>commit.*_>>parent>>0.*_>>subject`, read wherever the parent lives, and
`git:ancestors` is one `repeat`.

Letting git do the formatting was the step that made the load possible. `git log` writes each commit as an mtron rec
with control characters where text must be quoted, a chain of `update` passes finishes the text, and the parser reads
3,939 commits as one bag file.

## What got in the way

- **Text is not mtron until it is a file.** A str cannot be read as mtron in place, and `update` replaces with text as
  written, so the parse is lookaround insertions, and the text goes through a `.txt` file renamed `.mtron` (gaps 7, 8).
- **Constructor literals run where they are read.** On the live server, a `tblespace::[...]` in a submission mounted at
  the live root, and two mounts stayed there until Marko restarted it. Each node's store is now cast at the node:
  `0.move(//1).map([...]).as(tblespace::T)`.
- **The boot floor is the JVMs.** Harvesting with clstr's empty topology and its instruction set as the boot value
  cost about four seconds more than `harvest(boot)`, whose boot text imports what each node needs as it starts. The
  boot is 13 seconds against the ten asked for: home's JVM boots in about four, and the two nodes' JVMs, booting
  together, take most of the rest. A busy host stretches both; C1-only JIT for the nodes did not help.
- **A rec variable is slow to read** (gap 13): a bar cost 0.2 s, two thirds of it three reads of `*row`. A lambda's
  body starts at its bound value and a template reads its incoming obj, so the row's fields are read where they stand.
- **`is()` inside a lambda empties the stream** (gap 12), so `.is(lte(60)).else(60)` capped nothing, and the bar
  answered all 61 of its rows.

## Gaps found

| # | gap                                                                                                     |
|---|---------------------------------------------------------------------------------------------------------|
| 1 | `as()` cost tens of milliseconds a cast (fixed on main, 86a2a1873 to 7efb28ccc).                          |
| 2 | A keyed rec written at a tblespace collection's branch is lost, or flattened into `kv_store`.            |
| 3 | A row count over a tblespace place fails: the place's `sql_count` takes no input.                       |
| 4 | `group()` or `count()` after a fork is dealt back to the nodes and fails there.                         |
| 5 | An instruction body that starts with `repeat()` fails.                                                  |
| 6 | A template in an `update` rule's replacement does not see the instruction's arguments.                  |
| 7 | No way to read a str as mtron in place.                                                                 |
| 8 | `update` replaces with text as written: no group references.                                           |
| 9 | `select()` takes a computed regex as code, and a `{` before `${` stops a template.                      |
| 10 | `lst>>+>>key` reads `key` of the lst.                                                                  |
| 11 | A harvest without `/m/web` spawns nodes it cannot dial, and says so only at the first move.            |
| 12 | In a lambda's body, `is()` empties the stream, so the `else()` after it never runs.                    |
| 13 | A lambda's rec or rel variable is slow to read: about 40 ms a read.                                    |

## What would have made it shorter

- An instruction that reads a str as mtron, so a bulk load needs no file.
- A note in the clstr doc that a cluster whose nodes never address each other can be harvested with a boot text alone.
- A sentence in the language reference that a lambda's body starts at its bound value.
