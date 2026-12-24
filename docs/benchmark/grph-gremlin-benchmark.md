# grph benchmark: mtron and Gremlin on TinkerGraph and JanusGraph

Measured December 24, 2026, on `ginger.local` (an AMD Ryzen 9 9900X, 12 cores and 24 threads, a shared builder) in the
`metatron-build:25` container (Temurin 25.0.4.1), from main 5f66e7d56 with this commit's benchmark changes. Each of 43
traversals over TinkerPop's modern graph (6 vertices, 6 edges) and its Grateful Dead graph (808 vertices, 8,049 edges)
ran as an mtron expression and as the Gremlin it stands for, on a TinkerGraph in the JVM and on a JanusGraph over the
network.

**On the embedded TinkerGraph, Gremlin runs a modern-graph traversal in 2 to 62 µs and mtron in 0.5 to 12.5 ms, a median
of 118 times longer. On JanusGraph, where each Gremlin traversal is a network round trip of 110 to 1,301 µs, mtron
takes a median of 15 times longer on the modern graph and 3.1 times longer on the Grateful Dead graph.
Compiling the expression is a median 80% of mtron's time on TinkerGraph, and the rewriter is 85% of a compile.
A compile also reads the graph: it types each read by reading it. On JanusGraph that was 6 to 8 network waits and 1.7 ms
per compile, and it grows with the number of elements a label has.**

## The four configurations

| | TinkerGraph, embedded | JanusGraph, over the network |
| --- | --- | --- |
| **Gremlin** | The traversal is built once on the graph's `graph.traversal()` source, and a clone of it is iterated each run, as Java code that calls `g.V(1).out()` runs it. No script is parsed and nothing leaves the JVM. | The same traversal on a remote traversal source (`DriverRemoteConnection`, GraphBinary). Each run sends its bytecode to JanusGraph's Gremlin Server and reads the results back. |
| **mtron** | `Machine.evaluate("*g:V/1.out()")`: the expression is parsed, compiled and run each time. The gremlin pushdown sends each run of graph steps to the graph as one `gremlin(...)` call. | The same, against a `grphSpace` whose traversal source is the remote one. |

In the tables, "Gremlin" is the benchmark's traversal side and "mtron" its fused side.

## How it was measured

- **Rows.** `AbstractGrphBenchmarkToolTest` holds the rows. Each is an mtron expression, the Gremlin it stands for, its
  expected result and the pushdown its compile must hold. `GrphBenchmarkToolTest` runs them on TinkerGraphs and
  `JanusGrphBenchmarkToolTest` on two JanusGraph 1.1.0 servers, one a dataset (`JanusGraphContainer`, in-memory
  storage). JanusGraph gives its elements its own ids, so a row's TinkerGraph ids are translated through the dataset id
  the loader keeps on every element (`mid_`).
- **Sides.** `GrphBenchmarkTool.measure` runs each row six ways:
  - compile: the expression compiled alone;
  - fused ("mtron"): the expression parsed, compiled and run, with the gremlin pushdown on;
  - unfused: the same with the pushdown off, so every step runs in mtron;
  - through the space: the Gremlin run by the `gremlin` instruction's code (`grphInstSet.runGremlin`), its results
    converted to mtron objs;
  - script: the Gremlin script parsed and iterated, its results not converted;
  - traversal ("Gremlin"): described above.

  Every side but compile returns the row's expected result, which the test asserts. Script minus traversal is the cost
  of parsing the Gremlin script, through the space minus script the cost of converting its results, and mtron minus
  through the space the cost of mtron.
- **Runs.** Each side was warmed 10 times and timed 30 times, and the tables give the median run in microseconds. The
  unfused side of a Grateful Dead row ran once, and the two-step's unfused side did not run. Every run was pinned to
  `ginger.local`, at a load of 9 to 11 for the TinkerGraph run, 9 to 18 for the JanusGraph run and 17 to 20 for the
  type-check run.
- **Type checks** were off on the mtron sides, as Gremlin checks nothing (Marko, 2026-12-23). The type-check run
  measured each row twice in a row, with the checks off and then with the test VM's checks on: `inst_rng`, `inst_dom`,
  `type_pred` and `obj_write`, with `code_resolve` off.
- **Rewrites.** The VM held 40 rewrites: 26 from `/m`, 12 from grph and 2 from mach. One more run imported tble and
  dcmnt as well, for 68.
- **Profiles.** One run of each class recorded a JFR profile, a CPU sample every millisecond and every thread park,
  with the same runs and the checks off; the TinkerGraph run had tble and dcmnt imported. Each sample was given to the
  side whose timed run held it, and within a side to the first compiler stage (parser, rewriter, resolver, typer) or
  run part (mtron's processor, the Gremlin script's parse, its traversal, the conversion of its results) on its stack.
  The profiles and the imports run are from main 74f677531, an hour earlier, and had 41 rows: the two label rows came
  after them.
- **Network.** The JanusGraph containers ran on the test JVM's Docker host, so a round trip crossed the host's Docker
  bridge, not a LAN, and the storage was in memory. A deployment adds its network's round-trip time to every network
  call below, and its storage's latency to the server's work. The client is TinkerPop 3.8.3 with janusgraph-driver
  1.2.0; the server runs TinkerPop 3.7.
- **Noise.** The builder was shared. Two runs of one configuration an hour apart differed on a row by a median of 16%
  for mtron on TinkerGraph and 23% on JanusGraph, and by up to 67%; the Gremlin times of a few microseconds varied the
  most. So comparisons across runs, TinkerGraph against JanusGraph, carry that noise. The ratios of mtron to Gremlin and
  of checks on to checks off are measured within one run, a row's sides seconds apart.

## Results

### Modern graph

| mtron | Gremlin | pushdown | Gremlin, TinkerGraph | mtron, TinkerGraph | mtron ÷ Gremlin | Gremlin, JanusGraph | mtron, JanusGraph | mtron ÷ Gremlin |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `*g:V/1>>name` | `g.V(1).values('name')` | - | 10.5 | 1,287 | 123× | 1,301 | 6,677 | 5.1× |
| `*g:V/1/age` | `g.V(1).values('age')` | - | 9.4 | 566 | 60× | 535 | 4,109 | 7.7× |
| `*g:V/+.count()` | `g.V().count()` | gremlin_count | 2.2 | 1,031 | 469× | 489 | 3,911 | 8.0× |
| `*g:E/+.count()` | `g.E().count()` | gremlin_count | 2.0 | 807 | 403× | 536 | 4,119 | 7.7× |
| `*g:person/+>>name` | `g.V().hasLabel('person').values('name')` | - | 11.7 | 2,317 | 198× | 646 | 12.7 ms | 20× |
| `*g:>>V.count()` | `g.V().count()` | - | 2.1 | 2,399 | 1,143× | 320 | 8,383 | 26× |
| `*g:knows.-<(outV().vid() => inV().vid()).rng()` | `g.E().hasLabel('knows').inV()` | gremlin | 12.5 | 4,020 | 322× | 173 | 15.3 ms | 88× |
| `*g:knows.mult(*g:created).rng()` | `g.V().out('knows').out('created')` | gremlin | 33.4 | 9,290 | 278× | 480 | 22.8 ms | 47× |
| `*g:E.mult(*g:E).rng()` | `g.V().out().out()` | gremlin | 15.6 | 12.5 ms | 804× | 276 | 24.7 ms | 90× |
| `*g:person.count()` | `g.V().hasLabel('person').count()` | - | 11.4 | 1,605 | 141× | 164 | 5,164 | 32× |
| `*g:knows.count()` | `g.E().hasLabel('knows').count()` | - | 15.2 | 1,546 | 102× | 158 | 5,523 | 35× |
| `*g:V/1/OUT/knows/IN/name` | `g.V(1).outE('knows').inV().values('name')` | - | 27.4 | 729 | 27× | 193 | 2,285 | 12× |
| `*g:V/1/OUT/knows/IN/+.count()` | `g.V(1).outE('knows').inV().count()` | - | 14.7 | 1,700 | 116× | 142 | 3,895 | 27× |
| `*g:E/7/IN/name` | `g.E(7).inV().values('name')` | - | 12.0 | 529 | 44× | 192 | 1,994 | 10× |
| `*g:V/1.out(knows)>>name` | `g.V(1).out('knows').values('name')` | gremlin | 14.7 | 1,298 | 88× | 220 | 3,056 | 14× |
| `*g:V/4.in(knows)>>name` | `g.V(4).in('knows').values('name')` | gremlin | 11.6 | 1,304 | 112× | 168 | 3,475 | 21× |
| `*g:V/4.both(knows)>>name` | `g.V(4).both('knows').values('name')` | gremlin | 11.8 | 1,330 | 113× | 221 | 2,897 | 13× |
| `*g:V/1.out()` | `g.V(1).out()` | gremlin | 6.8 | 908 | 133× | 180 | 3,448 | 19× |
| `*g:V/1.outE(knows)` | `g.V(1).outE('knows')` | gremlin | 10.1 | 915 | 91× | 213 | 2,451 | 12× |
| `*g:V/4.inE(knows)` | `g.V(4).inE('knows')` | gremlin | 8.9 | 873 | 98× | 134 | 1,799 | 13× |
| `*g:V/1.outE(knows)>>weight` | `g.V(1).outE('knows').values('weight')` | gremlin | 13.6 | 1,272 | 93× | 138 | 2,012 | 15× |
| `*g:E/9.inV()>>name` | `g.E(9).inV().values('name')` | gremlin | 10.7 | 1,280 | 120× | 110 | 1,898 | 17× |
| `*g:V/1.out(knows).out(created)>>name` | `g.V(1).out('knows').out('created').values('name')` | gremlin | 25.2 | 1,913 | 76× | 154 | 2,756 | 18× |
| `*g:V/+.out(created)>>name` | `g.V().out('created').values('name')` | gremlin | 14.3 | 1,197 | 84× | 191 | 1,749 | 9.1× |
| `*g:V/+.out(created).count()` | `g.V().out('created').count()` | gremlin | 13.1 | 1,001 | 76× | 150 | 1,483 | 9.9× |
| `*g:V/+.out().out()>>name` | `g.V().out().out().values('name')` | gremlin | 20.3 | 1,694 | 83× | 219 | 1,970 | 9.0× |
| `*g:V/1.{2}out()>>name` | `g.V(1).out().out().values('name')` | gremlin | 9.1 | 1,814 | 199× | 254 | 2,055 | 8.1× |
| `*g:V/1.{0,2}out()>>name` | `g.V(1).emit().repeat(out()).times(2).values('name')` | gremlin | 62.3 | 1,850 | 30× | 375 | 3,734 | 10.0× |
| `*g:person/+.isa([name=>'marko']).count()` | `g.V().hasLabel('person').has('name','marko').count()` | gremlin_where_count | 18.3 | 2,298 | 126× | 166 | 4,257 | 26× |
| `*g:person/+.isa([age=>?>30])>>name` | `g.V().hasLabel('person').has('age',P.gt(30)).values('name')` | gremlin_where | 13.7 | 3,732 | 272× | 187 | 5,152 | 28× |
| `*g:V/+.take(2).count()` | `g.V().limit(2).count()` | gremlin_limit | 9.6 | 1,891 | 197× | 166 | 2,977 | 18× |
| `*g:person/+.skip(1).count()` | `g.V().hasLabel('person').skip(1).count()` | gremlin_skip | 14.0 | 2,052 | 147× | 173 | 2,573 | 15× |

On TinkerGraph, mtron takes a median of 118 times Gremlin's time (geometric mean 135), from 27 to
1,143 times. On JanusGraph the median is 15 times (geometric mean 17), from 5.1 to 90 times.

### Grateful Dead graph

| mtron | Gremlin | pushdown | Gremlin, TinkerGraph | mtron, TinkerGraph | mtron ÷ Gremlin | Gremlin, JanusGraph | mtron, JanusGraph | mtron ÷ Gremlin |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `*gd:V/+.count()` | `g.V().count()` | gremlin_count | 5.6 | 1,055 | 188× | 845 | 2,589 | 3.1× |
| `*gd:E/+.count()` | `g.E().count()` | gremlin_count | 6.7 | 1,297 | 194× | 6,318 | 9,514 | 1.5× |
| `*gd:song/+.count()` | `g.V().hasLabel('song').count()` | gremlin_count | 51.7 | 1,566 | 30× | 2,684 | 18.3 ms | 6.8× |
| `*gd:artist/+.count()` | `g.V().hasLabel('artist').count()` | gremlin_count | 44.3 | 1,032 | 23× | 2,375 | 15.3 ms | 6.4× |
| `*gd:V/+.out(followedBy).count()` | `g.V().out('followedBy').count()` | gremlin | 319 | 1,605 | 5.0× | 3,545 | 6,716 | 1.9× |
| `*gd:V/+.out(sungBy).count()` | `g.V().out('sungBy').count()` | gremlin | 98.4 | 1,274 | 13× | 2,156 | 4,334 | 2.0× |
| `*gd:V/+.out(writtenBy).count()` | `g.V().out('writtenBy').count()` | gremlin | 95.2 | 1,307 | 14× | 2,119 | 3,731 | 1.8× |
| `*gd:song/+.isa([name=>'DARK STAR'])>>performances` | `g.V().hasLabel('song').has('name','DARK STAR').values('performances')` | gremlin_where | 52.0 | 4,796 | 92× | 3,307 | 18.2 ms | 5.5× |
| `*gd:artist.count()` | `g.V().hasLabel('artist').count()` | - | 33.1 | 9,676 | 292× | 1,933 | 52.7 ms | 27× |
| `*gd:writtenBy.count()` | `g.E().hasLabel('writtenBy').count()` | - | 129 | 12.0 ms | 92× | 9,064 | 204 ms | 22× |
| `*gd:V/+.out(followedBy).out(followedBy).count()` | `g.V().out('followedBy').out('followedBy').count()` | gremlin | 912 | 3,929 | 4.3× | 4,861 | 11.0 ms | 2.3× |

On TinkerGraph, mtron takes a median of 30 times Gremlin's time (geometric mean 38). On JanusGraph it takes
3.1 times (geometric mean 4.3), and 1.5 to 3.1 times for the vertex and edge counts and the one-step
traversals, whose work is mostly the server's. The two label rows, `*gd:artist.count()` and `*gd:writtenBy.count()`,
count what `*gd:artist/+.count()` and `*gd:V/+.out(writtenBy).count()` count. They take 9 times as long on TinkerGraph,
and 3.4 and 55 times as long on JanusGraph. They are not pushed down, and their compile reads every element their label
has (see below).

## Where mtron's time goes

### Compile, run and Gremlin, side by side

TinkerGraph, median run in microseconds:

| mtron | pushdown | compile | mtron | unfused | through the space | script | Gremlin |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `*g:V/1/age` | - | 611 | 566 | 820 | 25.7 | 20.2 | 9.4 |
| `*g:V/+.count()` | gremlin_count | 742 | 1,031 | 922 | 6.1 | 4.8 | 2.2 |
| `*g:V/1.out()` | gremlin | 729 | 908 | 1,902 | 88.7 | 10.7 | 6.8 |
| `*g:person/+>>name` | - | 850 | 2,317 | 1,956 | 26.6 | 17.7 | 11.7 |
| `*g:knows.count()` | - | 800 | 1,546 | 1,802 | 22.7 | 20.1 | 15.2 |
| `*g:>>V.count()` | - | 1,101 | 2,399 | 2,460 | 5.6 | 4.4 | 2.1 |
| `*g:knows.mult(*g:created).rng()` | gremlin | 6,890 | 9,290 | 72.1 ms | 84.7 | 22.1 | 33.4 |
| `*gd:artist/+.count()` | gremlin_count | 943 | 1,032 | 1,298 | 79.4 | 64.6 | 44.3 |
| `*gd:artist.count()` | - | 3,401 | 9,676 | 9,300 | 44.7 | 39.4 | 33.1 |
| `*gd:writtenBy.count()` | - | 3,975 | 12.0 ms | 12.2 ms | 139 | 137 | 129 |
| `*gd:V/+.out(followedBy).count()` | gremlin | 1,091 | 1,605 | 750 ms | 405 | 312 | 319 |

JanusGraph:

| mtron | pushdown | compile | mtron | unfused | through the space | script | Gremlin |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `*g:V/1/age` | - | 2,811 | 4,109 | 3,453 | 736 | 781 | 535 |
| `*g:V/+.count()` | gremlin_count | 1,117 | 3,911 | 3,711 | 1,201 | 996 | 489 |
| `*g:V/1.out()` | gremlin | 1,447 | 3,448 | 5,510 | 431 | 215 | 180 |
| `*g:person/+>>name` | - | 1,218 | 12.7 ms | 13.7 ms | 1,855 | 718 | 646 |
| `*g:knows.count()` | - | 2,666 | 5,523 | 5,562 | 174 | 157 | 158 |
| `*g:>>V.count()` | - | 1,134 | 8,383 | 7,410 | 387 | 257 | 320 |
| `*g:knows.mult(*g:created).rng()` | gremlin | 15.5 ms | 22.8 ms | 101 ms | 958 | 593 | 480 |
| `*gd:artist/+.count()` | gremlin_count | 5,659 | 15.3 ms | 19.6 ms | 2,663 | 3,101 | 2,375 |
| `*gd:artist.count()` | - | 21.2 ms | 52.7 ms | 56.9 ms | 2,095 | 1,654 | 1,933 |
| `*gd:writtenBy.count()` | - | 59.7 ms | 204 ms | 189 ms | 9,815 | 9,796 | 9,064 |
| `*gd:V/+.out(followedBy).count()` | gremlin | 1,462 | 6,716 | 3,024 ms | 3,833 | 4,146 | 3,545 |

- **Compile is most of a pushed-down traversal.** On TinkerGraph a compile takes a median of 1.2 ms (0.5 to 6.9 ms),
  and a traversal's run after it a median of 0.29 ms. On JanusGraph the compile is a median 59% of mtron's time.
- **Parsing a Gremlin script is small**: a median 5 µs on TinkerGraph (script minus Gremlin), though on the modern graph
  the script takes a median 1.5 times as long as the traversal itself.
- **Converting results costs about 25 µs a vertex.** `*g:V/1.out()` takes 89 µs through the space against 11 µs as a
  script, for three vertices. A count converts one number and costs a microsecond.
- **Without the pushdown, a Grateful Dead one-step traversal takes most of a second or more.**
  `*gd:V/+.out(followedBy).count()` runs unfused in 0.75 s on TinkerGraph and 3.0 s on JanusGraph, against 1.6 ms and
  6.7 ms pushed down.

### Inside an mtron traversal (TinkerGraph profile)

The fused side (4,932 CPU samples):

| part | share |
| --- | ---: |
| compile: the rewriter | 64.3% |
| compile: the parser | 10.0% |
| compile: the resolver, the typer and the rest | 2.4% |
| run: mtron's processor | 16.2% |
| run: the Gremlin traversal | 3.6% |
| run: parsing the Gremlin script | 2.6% |
| run: converting the results to objs | 0.9% |

The compile side (3,879 samples) is 84.7% rewriter, 11.9% parser and 3.2% the rest. No sample was in a tble or dcmnt
rule. Within the rewriter (the compile and fused sides' 6,457 samples):

| rewriter mechanism | share |
| --- | ---: |
| the carriers probe (`Rewriter.Helper.carriers`: the code resolved and typed to learn each instruction's carrier) | 41% |
| … of which reading a space to type a read | 23% |
| the law rules (`Law.Helper.rewrite`) | 22% |
| meters (`BasicAnalyzer.meter`) | 4% |
| every DB rule (`DBRewriteBuilder`): grph's native plans and the tble and dcmnt guards | 3% |
| the rest of the engine: rule order, recording, tids and many small parts | 29% |

The leaves the rewriter samples end in are uri comparisons: `AbstractfURI.testHarness`, `AbstractfURI.equals`,
`Objects.equals` and `AbstractfURI.hashCode`.

### A compile reads the graph

`SpecificitySelector.select` types a read (`*`) that names no pattern and no host by reading it with `Machine.read` and
taking its value's type. On a graph:

- `*g:V/1` reads the vertex;
- a label, `*g:knows` or `*gd:writtenBy`, reads every element the label has, with each edge's endpoints;
- the root, `*g:`, read every vertex and every edge until main's 22222fc40 made its V and E auto instructions, which
  read the graph only when accessed. Its compile now takes 1.1 ms on both backends, against 2.2 ms on TinkerGraph and
  8.2 ms on JanusGraph before.

The rewriter's carriers probe resolves the code again whenever a rewrite changes it, so one compile reads an address
more than once. On TinkerGraph that is the 23% of rewriter time above. In the JanusGraph profile the test thread waited
on the network for 7.9 s across the run's compiles: 35,509 waits, 6 to 8 and 1.7 ms a compile. Nearly all were in
`grphSpace.read`, called from the selector: `isEdgeLabel` and `isVertexLabel` (which label kind an address names),
`storedAt` and `children`, and for edges `readEdgeTraversal` and `resolveEndpoint`. A grph rewrite's guard asks
`isVertexLabel` too (1,170 waits, 1.3 s). The reads show in what the same compile takes on each backend (median, µs):

| mtron | compile, TinkerGraph | compile, JanusGraph |
| --- | ---: | ---: |
| `*g:V/+.count()` | 742 | 1,117 |
| `*g:knows.count()` | 800 | 2,666 |
| `*g:>>V.count()` | 1,101 | 1,134 |
| `*g:knows.mult(*g:created).rng()` | 6,890 | 15.5 ms |
| `*gd:artist/+.count()` | 943 | 5,659 |
| `*gd:artist.count()` | 3,401 | 21.2 ms |
| `*gd:writtenBy.count()` | 3,975 | 59.7 ms |

A compile of `*gd:writtenBy.count()` reads 501 edges: it takes 4.0 ms on TinkerGraph and 59.7 ms on JanusGraph. On a
graph of millions of edges, a compile of a label read would read millions.

### Type checks

With the test VM's checks on, mtron's time is a median 1.43 times its time with them off: 1.36 times for the 32
rows that are pushed down, and 2.26 times for the 11 that run step by step. A compile takes a median 1.28 times as
long. The most affected rows are `*g:V/1/OUT/knows/IN/+.count()` (2.9 times, 1.6 ms to 4.7 ms), `*g:person.count()`
(2.8 times), `*g:V/1>>name` (2.8 times) and `*g:knows.count()` (2.5 times). These pairs ran in one run. Two separate
runs, one with the checks off and one with them on, had given 1.25 and 2.05 times on two tries, as the host's load
differed between them.

### Imported instruction sets

With tble and dcmnt imported, a compile tries 68 rewrites instead of 40. Its time did not measurably change: the median
row's compile was 0.94 times as long, inside the noise. In the profile with them imported, no sample was in a tble or
dcmnt rule, and every DB rule together was 3% of the rewriter. Their guards reject a grph code early, so the rewrites
every compile pays for are the carriers probe and the law rules, not the imported ones.

## Recommendations

In order of what each would save, most first.

1. **Type a read without reading it.** The selector's fast path types `*addr` by reading `addr` at compile time. That
   makes a compile's time and its network round trips grow with the data under a label. Ask the space for the type
   instead: a grph label's type is the one its schema holds at the label's `?typeq` (`SchemaSpace.Helper.type`). Keep
   what a compile learned about an address for the rest of that compile. This removes the 23% of rewriter time on
   TinkerGraph, and about 1.7 ms of waiting per compile on JanusGraph (56 ms for `*gd:writtenBy.count()`). It also takes
   the data out of compiled code, which recommendation 2 needs. The selector's comment says a planner types a read that
   has places by reading it at those places; that case is apart from a local read of a space that declares its types.
   22222fc40 already did this for the graph's root.
2. **Compile each expression once.** Compile is a median 80% of mtron's time on TinkerGraph and 59% on JanusGraph. A
   cache of compiled code keyed by the expression's text and the version counter of the machine's instruction set
   (which never decreases, and changes with its instructions, rewrites, types and constants) would leave a repeated
   traversal its run alone. On the modern graph's rows that is a median of 0.36 ms instead of 1.44 ms on TinkerGraph,
   and 1.25 ms instead of 3.46 ms on JanusGraph, where Gremlin takes 0.19 ms. It is only correct for code whose compile
   read no data, so it follows recommendation 1.
3. **Run the carriers probe less.** The probe is 41% of the rewriter. The law and plan rules call
   `Rewriter.Helper.carriers` inside their match predicates. Its memo keeps the last chain it typed, and hits only on
   the same instruction objects in the same order, so every rewrite that changes the code resolves and types all of it
   again, reads included. Probe only once a rule's other tests have matched. After a rewrite at position k, keep the
   carriers before k: a carrier depends only on the instructions before it.
4. **Index the law equations by their ops.** The law rules are 22% of the rewriter. `Law.Helper.rewrite` skips an
   equation whose ops the code does not hold. But to know that, it tests every op of every equation's pattern against
   every instruction of the code on every pass (`fURI.test`, the profile's top leaf). Build, once per claims snapshot
   as `Law.Helper.contractions()` is built, a map from an op's base path to the equations whose patterns need it. Then
   scan only the equations the code's ops name, and test patterns with wildcards as now.
5. **Push down what still runs step by step.** 11 of the 43 rows compile with no pushdown:
   - property reads (`*g:V/1>>name`, `*g:V/1/age`);
   - label and root reads (`*g:person.count()`, `*g:knows.count()`, `*g:>>V.count()`, `*gd:artist.count()`,
     `*gd:writtenBy.count()`);
   - paths (`*g:V/1/OUT/knows/IN/name`, `*g:V/1/OUT/knows/IN/+.count()`, `*g:E/7/IN/name`);
   - a projection after a read (`*g:person/+>>name`).

   They take about as long as their unfused side. On JanusGraph each step is its own round trip: `*g:person/+>>name`
   takes 12.7 ms against Gremlin's 0.65 ms. They also pay the most for type checks (2.26 times against 1.36). Count a
   label or the root natively (`*g:person.count()` is `g.V().hasLabel('person').count()`). Fuse a property path into
   Gremlin's `values()`, `outE()` and `inV()` steps, and a projection into the read before it. Two label counts that
   are pushed down, `*gd:song/+.count()` and `*gd:artist/+.count()`, still take 18 and 15 ms on JanusGraph against
   Gremlin's 2.7 and 2.4 ms. Their runs make round trips besides the count's, which the profile cannot tell apart by
   row; trace them next.
6. **Convert results without a schema read per element.** `runGremlin` makes each vertex it returns a `VertexRec`,
   whose tid is its label's declared type. That is a `?typeq` read per element, because `grphSpace.read` binds its
   per-read label memo and `runGremlin` does not. It is 11% of a `gremlin` call's CPU on TinkerGraph and 18% on
   JanusGraph, about 25 µs a vertex. Bind the same memo (`grphSpace.TIDS`) around `runGremlin`'s rows.
7. **Parse a fused script once.** The `gremlin` instruction parses its script on every call: 27% of the call's CPU on
   TinkerGraph, a median of 5 µs a call. The script is a constant of the compiled code. Keep its traversal and
   iterate a clone of it per call, as the benchmark's traversal side does. This is small next to a compile, so it pays
   once recommendation 2 is in.
8. **Compile a code value once.** `Code.apply` compiles its code each time it is applied
   (`Machine.evaluate(lhs, code)`). In the unfused runs on TinkerGraph, 46% of the CPU went to such compiles, called
   from `Code.apply` (7,969 samples) and `ObjmtronSerializer.read` (2,722). Keep the compiled code on the code value,
   by the type of its lhs. This matters for the traversals that run step by step (recommendation 5).
9. **Profile the type checks.** On by default, they cost a median 1.43 times and up to 2.9 times. A profile with them
   on is the next measurement, before any change to them.

The imported tble and dcmnt rewrites need no change for these traversals: their guards already reject a grph code.

## Reproducing

```bash
bin/metatron-docker --harness <harness> --desc "<description>" build test -Dtest=GrphBenchmarkToolTest -Dmetatron.grph.benchmark.warmups=10 -Dmetatron.grph.benchmark.runs=30
```

Each class logs its table when it ends ("the grph benchmark on …"), in
`.docker-target/surefire-reports/studio.phaseshift.metatron.isa.m.db.grph.<class>-output.txt`. Without the two
properties, the Grateful Dead rows run each side once, as the test gate does.

- `-Dtest=JanusGrphBenchmarkToolTest` runs the rows on JanusGraph. It starts two containers and loads both datasets
  first.
- `-Dmetatron.grph.benchmark.checks=on` runs the mtron sides with the machine's type checks, and `=both` runs each row
  with them off and then on, and logs a table of each.
- `-Dmetatron.grph.benchmark.imports=/m/db/tble,/m/db/dcmnt` imports those instruction sets beside grph's.
- `-Dmetatron.grph.benchmark.unfused=true` runs the Grateful Dead two-step's unfused side, half a minute and more.
- A profile: copy `pom.xml` to `.pom-jfr.xml`, add
  `-XX:StartFlightRecording=filename=/work/target/grph-bench-%p.jfr,settings=profile,dumponexit=true,maxsize=0,jdk.ExecutionSample#period=1ms,jdk.ThreadPark#threshold=0ms`
  and `-XX:FlightRecorderOptions=stackdepth=2048` to surefire's `argLine`, set `forkCount` to 1, and pass
  `-f .pom-jfr.xml`.
