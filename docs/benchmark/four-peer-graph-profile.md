# Graph workflow profile on one and four nodes

Measured December 16, 2026, on the first 1,000, 5,000, and 10,000 edges of the committed `bio-HS-CX.mtron` fixture. Each workflow placed the edges and answered outgoing and incoming neighbor lookups on the storage peers. **At 10,000 edges, querying took 97.1% and 97.5% of Java workflow time on the source and destination layouts. Placement took 76.3% and 76.8% of mtron time on the same layouts.**

The [single-node baseline](#single-node-memspace-baseline) measures the same graph and lookups in one local memspace.

## Four-peer wall time by phase

Seconds per workflow on four peer JVMs. Each row includes one graph layout and both lookup directions. Each size used a fresh coordinator and peer cluster. Within a size, the source layout ran first, followed by the destination layout. Java ran before mtron for each layout. Values are one observation per row, rounded independently to milliseconds.

| Edges | Layout key | Workflow | Read (s) | Place (s) | Query (s) | Other (s) | Total (s) |
| ---: | --- | --- | ---: | ---: | ---: | ---: | ---: |
| 1,000 | `dom().mod(4)` | Java | 0.847 | 0.376 | 16.773 | 0.000 | 17.997 |
| 1,000 | `dom().mod(4)` | mtron | 0.317 | 15.642 | 4.627 | 0.083 | 20.670 |
| 1,000 | `rng().mod(4)` | Java | 0.101 | 0.238 | 14.287 | 0.000 | 14.627 |
| 1,000 | `rng().mod(4)` | mtron | 0.255 | 15.257 | 4.272 | 0.037 | 19.821 |
| 5,000 | `dom().mod(4)` | Java | 1.185 | 1.348 | 70.649 | 0.000 | 73.183 |
| 5,000 | `dom().mod(4)` | mtron | 1.316 | 72.200 | 20.628 | 0.245 | 94.389 |
| 5,000 | `rng().mod(4)` | Java | 0.532 | 1.175 | 66.989 | 0.000 | 68.696 |
| 5,000 | `rng().mod(4)` | mtron | 1.152 | 70.085 | 19.335 | 0.167 | 90.738 |
| 10,000 | `dom().mod(4)` | Java | 1.584 | 2.590 | 139.135 | 0.000 | 143.310 |
| 10,000 | `dom().mod(4)` | mtron | 2.500 | 149.608 | 43.509 | 0.412 | 196.029 |
| 10,000 | `rng().mod(4)` | Java | 1.101 | 2.412 | 138.638 | 0.000 | 142.151 |
| 10,000 | `rng().mod(4)` | mtron | 2.481 | 150.748 | 42.720 | 0.359 | 196.308 |

For the source layout, mtron spent 147.0 s more in placement and saved 95.6 s in querying, for a net 52.7 s longer end to end. For the destination layout, mtron spent 148.3 s more in placement and saved 95.9 s in querying, for a net 54.2 s longer end to end.

## Single-node memspace baseline

One graph-processing JVM loaded the same 1k, 5k and 10k prefixes into one local `memspace::T`. Each address, `/local_graph/p0`, `/local_graph/p1`, and so on, held one page of `[source,target]` pairs. All edges had the same owner. Each implementation scanned the whole local branch twice, once for outgoing neighbors of vertex `0` and once for incoming neighbors of vertex `515`.

| Edges | Pages | Workflow | Load (s) | Query (s) | Total (s) |
| ---: | ---: | --- | ---: | ---: | ---: |
| 1,000 | 1 | Java | 0.129 | 15.358 | 15.487 |
| 1,000 | 1 | mtron | 1.150 | 12.433 | 13.583 |
| 5,000 | 5 | Java | 0.402 | 70.709 | 71.111 |
| 5,000 | 5 | mtron | 6.327 | 70.764 | 77.091 |
| 10,000 | 10 | Java | 0.763 | 155.409 | 156.172 |
| 10,000 | 10 | mtron | 11.884 | 140.734 | 152.618 |

**Load** includes the local file reads, conversion from relations to endpoint pairs, and writes into the mounted memspace. Java uses the machine’s read/write API. mtron evaluates the following load expression for each page. Both implementations query through the local processor, using its Java fluent API or mtron source respectively. The query timer covers both scans and collection of their answers.

```mtron
from(<graphinput:p0.mtron>).-<[dom(),rng()].merge?hop=0([,]).to(</local_graph/p0>).count()
from(</local_graph/+>)>-.is(rshift(0).eq(0)).rshift(1).merge?hop=0([,])
from(</local_graph/+>)>-.is(rshift(1).eq(515)).rshift(0).merge?hop=0([,])
```

Each size ran on `ginger.local` in a fresh test JVM, with a page size of 1,024 and Java running first. Both implementations started with their own empty local store. Timings exclude preparing the native input pages, mounting the spaces, checking the complete stored edge multiset and both neighbor lists, and teardown. Each row is one wall-clock observation.

- **Java at 10k.** One local scan per direction took 155.41 s for both directions combined. The four-peer query took 138.64–139.14 s across the two layouts.
- **mtron at 10k.** One local scan per direction took 140.73 s for both directions combined. The four-peer query took 42.72–43.51 s across the two layouts.

**How Java expresses the query.** The outgoing lookup uses the fluent metatron API. Its filter keeps pairs whose first endpoint is zero, then projects their second endpoint. The incoming lookup uses the same code with the endpoint indices reversed and vertex 515.

```java
Machine.evaluate(from_(f("/local_graph/+")).merge_()
        .is_(rshift_(jnt(0)).eq_(jnt(0)))
        .rshift_(jnt(1)).merge_(lst()));
```

Both interfaces feed metatron's compiler and processor. The Java baseline uses the default final gather. The mtron baseline sets `?hop=0` on that gather, as in the four-peer test. A separate 1k control used the default gather for both and ran the cases in mtron, Java, Java, mtron order within a fresh JVM. Each case loaded a fresh store and issued the same two scans.

| Run order | Query form | Both lookups (s) |
| ---: | --- | ---: |
| 1 | mtron | 15.552 |
| 2 | Java | 15.320 |
| 3 | Java | 14.068 |
| 4 | mtron | 13.971 |

In this four-case control, the two Java observations averaged 14.69 s and the two mtron observations averaged 14.76 s. The first pair was slower than the second pair. Run order and warm-up are plausible contributors to the original 1k gap. These observations do not separate their effects or establish a language-level query-speed difference.

To reproduce that control, change the CSV values in `LocalRelationLoadTest` to `{"mtron", "java", "java", "mtron"}` and remove `?hop=0` from the final mtron query gather only. The control is separate from the size series above.

The four-peer Java harness queries each peer’s page sequentially. The four-peer mtron query fans out across the storage peers. The single-node baseline removes both owner selection and transport and scans one store, so the difference includes query scheduling and parallelism as well as network overhead.

Run the baseline from the checkout root. Each build prints two `LOCAL_GRAPH` lines in its Surefire output file. [LocalRelationLoadTest](../../src/test/java/studio/phaseshift/metatron/isa/m/space/LocalRelationLoadTest.java)

```bash
set -e
for edges in 1000 5000 10000; do
    bin/metatron-remote status
    bin/metatron-docker --harness codex --desc "Measure local memspace at $edges edges" \
        build test -Dtest=LocalRelationLoadTest \
        "-Dmetatron.graph.edges=$edges" -Dmetatron.graph.pageSize=1024
    grep '^LOCAL_GRAPH ' .docker-target/surefire-reports/*LocalRelationLoadTest-output.txt
done
```

## Single-node load: runtime selection reuse

Measured December 16, 2026 on `ginger.local` against baseline `6e428aff3`. The candidate reuses runtime selections in [Processor](../../src/main/java/studio/phaseshift/metatron/isa/m/mach/type/Processor.java). Each run loaded the first 10,000 edges in ten 1,024-edge pages and checked the stored edge multiset after every workflow.

**Why the original expression lost time.** The compiler types `from(<graphinput:p0.mtron>)` as `rel{*}`, but it leaves `-<[dom(),rng()]` unresolved because a stream that may be empty resolves at run time (`Inst.Helper.appliesPerObject`). Every rel therefore selected `split` again. The staged conversion starts from the materialized `rel{1024}`, so the compiler binds `split` before execution.

| Where `split` runs | dom | rng | f |
| --- | --- | --- | --- |
| `from(<…>).-<[dom(),rng()].merge?hop=0([,])…` | `#` | `#` | `<?>` |
| `-<[dom(),rng()].merge?hop=0([,])` on the staged `rel{1024}` | `rel` | `lst` | `<j>` |

One page of the original expression compiled 4 codes and ran 1 evaluation in 1 swarm computer, so the repeated work stayed inside one run. A JFR recording at baseline took 5,275 execution samples in the original-expression windows, with a 4 ms period and 2,048-frame stacks. Each sample counts once, under the first row its stack matches.

| Work in the original expression | Share of samples |
| --- | ---: |
| Run: selecting `split` again for each rel | 48.7% |
| Run: instruction bodies (`split`, `merge`, `to`, `count`) | 11.0% |
| Run: reading and decoding the page file | 9.9% |
| Compile: reading and decoding the page while a rewrite rule probes types | 9.7% |
| Compile: reading and decoding the page in the selector's `from` fast path | 9.7% |
| Run: swarm scheduling | 8.4% |
| Compile: everything else | 1.8% |
| Other | 0.8% |

**The change.** Within one evaluation, an unresolved call keeps the instruction its first selection made for an input's type ID and hands it to later inputs of that ID. It does so only when the type ID alone decides the selection. The receiver must be a mono or a rel of two monos, which cannot supply their own instructions. Every candidate domain must be a base type or a generic without a predicate, constructor or structural ID. Reads and writes, which bind against stored data or the network, select for each input as before. Selections are keyed by call, input type ID, instruction set version and type graph generation, and they live beside the prepared arguments, so replacing the selector, binder, rewriter or typer, or changing `code_resolve`, discards them.

**Before and after.** Each side ran in a fresh test JVM, alternating sides, after the builder had no other build and a load below 14. Each run timed three rounds of Java, staged mtron and the original expression in rotated order. The Java and staged workflows are controls: neither reaches the reused path.

| 10k load | Baseline median (range) | With reuse, median (range) |
| --- | ---: | ---: |
| Original expression | **6.39 s** (5.99–7.68) | **3.53 s** (3.02–4.38) |
| Staged mtron (control) | 3.07 s (2.30–4.04) | 2.89 s (2.49–3.87) |
| Java (control) | 0.76 s (0.57–1.29) | 0.69 s (0.59–1.06) |

Two earlier pairs ran without the load gate while other builds shared the builder and showed the same direction. One run of the `LocalRelationLoadTest` command at 10k with the change measured a 5.03 s mtron load against 6.22 s for the baseline run earlier the same day, but another build shared the builder: the same run's Java load took 1.22 s against 0.73 s. Both runs validated the stored multiset and both neighbor lists.

To reproduce, apply the [load replay patch](local-graph-load-replay.patch) in a disposable worktree, run each size, and reverse the patch. Each run prints nine `LOCAL_LOAD` rows, then `LOAD_PLAN` and `LOAD_DELTA` rows for one page. Add `-Dmetatron.graph.recordLoad=true` for a JFR recording at `.docker-target/local-graph-load.jfr`. For 2,048-frame stacks, run with a pom copy whose surefire `argLine` adds `-XX:FlightRecorderOptions=stackdepth=2048`.

```bash
set -e
git -C "$PWD" apply docs/benchmark/local-graph-load-replay.patch
bin/metatron-remote status
bin/metatron-docker --harness claude --desc "Replay the 10k local graph load" \
    build test '-Dtest=LocalRelationLoadTest#profileLocalLoads' \
    -Dmetatron.graph.edges=10000 -Dmetatron.graph.pageSize=1024
grep -E '^(LOCAL_LOAD|LOAD_DELTA) ' .docker-target/surefire-reports/*LocalRelationLoadTest-output.txt
git -C "$PWD" apply --reverse docs/benchmark/local-graph-load-replay.patch
```

## What the compiler Analyzer recorded

A separate 1,000-edge run sampled the coordinator’s `*::compiler/analyzer/analysis` immediately before and after the loop that assigns members to partition buckets, before any bucket was submitted to a writer. The diagnostic read snapshots through the Java accessor and subtracted the cumulative counters. It also timed the selector call itself within that loop. Each layout occupied a single page and passed the same end-to-end validation.

| Layout key | Selector calls | Compiled code objects | Input instructions counted | Rewrite passes | Selector (s) | Bucket loop (s) | Whole placement (s) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `dom().mod(4)` | 1,000 | 1,000 | 3,000 | 2,000 | 16.096 | 17.156 | 17.696 |
| `rng().mod(4)` | 1,000 | 1,000 | 3,000 | 2,000 | 16.164 | 17.259 | 17.595 |

The selector, bucket loop and placement times are nested measurements of the same diagnostic run. For the source layout, the selector alone took 16.1 s of the 17.7 s spent placing. The first phase table uses the lighter timing probes.

| Rewrite rule | Calls per layout | Recorded changes per layout | Source layout (s) | Destination layout (s) |
| --- | ---: | ---: | ---: | ---: |
| `law_shard` | 2,000 | 0 | 7.114 | 7.075 |
| `branch_factor` | 2,000 | 0 | 3.192 | 3.191 |

Use `process/code/count`, `process/inst/count` and `process/rewrite/passes` for the counts above. Under `process/rewrite/rules/<rule>/`, `time/count` counts invocations, `time/total` accumulates nanoseconds, and `count` counts changes to the instruction list. A change-counter delta of zero can accompany substantial execution time.

## Where to investigate

- **Java query.** The harness sends two sequential peer evaluations after writing each peer’s page. That makes 8, 40, and 80 query requests at 1k, 5k, and 10k. mtron submits two queries per layout, each fanning out to all four peers. A Java comparison that keeps placement fixed and batches lookups over a peer’s whole branch would test how much the current schedule costs.
- **mtron placement.** Test reusing a resolved owner selector for a page in `PartitionInst.walks`, where `relation.first().apply(member)` currently applies the same selector to successive edges. `BranchInst.route` offers a precedent for executing resolved, numbered code. Compare the 1k compiler-counter deltas and placement time first, preserving per-input types, coefficients and machine context. Then run the lighter phase probes at all three sizes and require the original placement and neighbor assertions to pass. [PartitionInst](../../src/main/java/studio/phaseshift/metatron/isa/m/type/impl/PartitionInst.java) · [BranchInst](../../src/main/java/studio/phaseshift/metatron/isa/m/type/impl/BranchInst.java)

## Measurement boundaries

| Phase | Java | mtron |
| --- | --- | --- |
| Read | For each page, start before constructing the input addresses and stop once both asynchronous reads have joined. Includes allocating the empty buckets while the reads are outstanding. | Start at dispatch of the reader branch on the coordinator. Stop at entry to the coordinator’s partition instruction, once the branch has returned its input. |
| Place | Convert relations to endpoint pairs, compute owner modulo four, group pairs, and synchronously write each peer’s page. Accumulate the placement intervals on either side of the interleaved lookups. | From partition entry through the end of the page expression. Includes the selector, pair conversion, gathers, writes, and the final `count()`. The original read-and-partition expression runs intact. |
| Query | For each stored page on each peer, evaluate the two directional lookups and collect the neighbors. | After all pages have been placed, evaluate each four-peer lookup over the layout’s entire branch and collect the neighbors. |
| Other | Workflow elapsed time outside the three intervals. | Includes construction and initial compilation of each page expression before reader dispatch. Any compilation inside a measured phase is charged to that phase. |

All measurements use the coordinator’s monotonic clock (`System.nanoTime()`). A parallel read or lookup contributes elapsed wall time once. Fixture splitting, peer startup/shutdown, post-workflow assertions and cleanup run outside the workflow timer.

## Workload and checks

The page size was 1,024 edges, giving 1, 5, and 10 pages. Each page was split between two reader peers. All four peers were available for placement. The source layout uses `dom().mod(4)` and the destination layout uses `rng().mod(4)`. The saved relations already have integer endpoints. mtron builds the stored pair with `-<[dom(),rng()]`. The original text-to-integer conversion with `as(int::T)` occurred during dataset preparation. Each workflow queried outgoing neighbors of vertex `0` and incoming neighbors of vertex `515`.

| Input prefix | Pages | Outgoing neighbors of 0 | Incoming neighbors of 515 |
| ---: | ---: | ---: | ---: |
| 1,000 | 1 | 46 | 3 |
| 5,000 | 5 | 46 | 4 |
| 10,000 | 10 | 46 | 4 |

Both CSV cases passed at each size. The shared validator checked the exact multiset of stored edges, each edge’s physical owner, the owners holding matches, and the two neighbor lists against the original fixture. The instrumentation emits a row after that validation succeeds.

### Inspect the compiled neighbor queries

Each lookup now runs `explain()>>format` on the machine that will execute it. After validation, the Surefire output for `LocalRelationLoadTest` and `DistributedRelationLayoutTest` prints a `GRAPH_QUERY` block with the compiler’s table, any topology it emits, and the returned neighbor list. In the four-peer Java workflow each block identifies the peer and page. The four-peer mtron workflow explains the complete branch and gather on the coordinator. The `GRAPH_RESULT` lines give the combined neighbors for each distributed lookup.

The timings above predate plan capture. Current timers exclude time spent explaining the query and print the reports after timing ends. Explaining first can warm the compiler, so repeat both sides of a timing comparison with the same diagnostics enabled.

## Reproduce

The baseline used commit `a09e65680f1522c0a55730e4bb06dee6c50d0ca3`, Linux amd64 and OpenJDK `25.0.4.1+1-LTS` on `ginger.local` (AMD Ryzen 9 9900X, 12 cores, 24 logical CPUs). The fixture’s SHA-256 was `547412d952a36673e9d929238a10fde9eccec3403cc5f52477cdc23828043316`. Sizes ran sequentially through the isolated Docker test build. JVM warm-up and host load can affect these single-run timings.

Apply the accompanying timing patch in a disposable worktree containing the benchmark. It adds timer boundaries to the existing workflows and asserts that each mtron page reaches the reader and partition boundaries in order. [Timing patch](four-peer-graph-profile.patch) · [Workflow and validator](../../src/test/java/studio/phaseshift/metatron/isa/m/mach/network/DistributedRelationLayoutTest.java)

```bash
set -e
git -C "$PWD" apply --check docs/benchmark/four-peer-graph-profile.patch
git -C "$PWD" apply docs/benchmark/four-peer-graph-profile.patch
for edges in 1000 5000 10000; do
    bin/metatron-remote status
    bin/metatron-docker --harness codex --desc "Profile four-peer graph workflows at $edges edges" \
        build test -Dtest=DistributedRelationLayoutTest \
        "-Dmetatron.graph.edges=$edges" -Dmetatron.graph.pageSize=1024
    grep '^GRAPH_PHASE ' .docker-target/surefire-reports/*DistributedRelationLayoutTest-output.txt
done
git -C "$PWD" apply --reverse docs/benchmark/four-peer-graph-profile.patch
```

Each size emits four `GRAPH_PHASE` lines with integer nanoseconds. Save those lines before the next build replaces the Surefire report. For an optimization comparison, repeat the baseline and candidate with the same fixture, page size, phase boundaries and run order.

For the separate Analyzer diagnostic, apply the timing patch and then the [selector diagnostic patch](four-peer-graph-selector.patch) in that order. Run the 1,000-edge command and capture the `GRAPH_SELECTION`, `GRAPH_RULE` and `GRAPH_PHASE` lines. Reverse the selector patch first when finished. Keep these more heavily instrumented results separate when comparing end-to-end times.
