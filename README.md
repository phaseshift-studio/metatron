---
math: 'jax'
---

# metatron

<a href="https://metatron.phaseshift.studio"><img src="https://metatron.phaseshift.studio/images/metatron-character.png" width="225px" align="right"></a>

**Interconnect Heterogeneous Data Sources and Processes**

*pre-release* — documentation, APIs, and distributions are in flux; track the project
on [github](https://github.com/phaseshift-studio/metatron).

metatron is a distributed, data-oriented computing language and virtual machine: heterogeneous data sources and
processes unified under one universal uri address space, processed by a distributed virtual machine.

**metatron** is the runtime (VM, machines, spaces, instruction sets) and **mtron** is the language that drives it.
An **obj** is the core abstraction for all types and values. **inst** objs are composed with the ring operators `*`
(serial concatenation) and `+` (parallel branching) into **code** objs. Every obj carries a **uri** address; a uri may
reference a processor stack, local memory, the file system, a database, or — with the same granularity — a remote obj
over http, or on another metatron machine in a cluster.

| Language                                        | Runtime       | Version        |
|-------------------------------------------------|---------------|----------------|
| mtron (`isa/m`), functional + fluent, type-safe | jvm, java 25+ | `0.1-SNAPSHOT` |

two graph walks, both founded on ring operations — the distinction is depth-first pointer-chasing vs. breadth-first
adjacency-matrix:

```toml
[== traversal graph walk ==]
mtron> *g:V/+.out().out()>>name
==>'ripple'
==>'lop'

[== adjacency matrix graph walk ==]
mtron> *g * *g.>>.>>
==>'ripple'
==>'lop'
```

**mtron** is rooted in an algebra called [**stream ring
theory**](https://metatron.phaseshift.studio/articles/stream-ring-theory). the algebra supports negative objs,
constructive/destructive interference of monads, types specifying a magnitude and a
spatial extent, barrier semantics encoded in inst dom coefficients, and data compression based on ring `+` and `*`. the
compiler rewrites code at the level of the theorems of the algebra under analysis, where distributed data structures and
processes
are a theorem, not a feature. the
primary formalisms are presented in the associated articles:

- Stream Ring Theory: <https://metatron.phaseshift.studio/articles/stream-ring-theory>
- A Span and Point Coefficient Algebra for Stream
  Rings: <https://metatron.phaseshift.studio/articles/span-and-point-coefficient-algebra>
- Ring Theoretic Distributed
  Computing: <https://metatron.phaseshift.studio/articles/ring-theoretic-distributed-computing>

the language enables deep self-reflection w/o altering the way in which it is conceptually understood, where writing
code
that
writes code is natural to express. the compiler, rewriter, generic binder, and inst resolver are themselves objs,
manipulable and re-composable
within the universal address space. the type system is both structural and nominal in a meaningful way, supporting
open-world semantics and object-oriented patterns such as fiber bundles, tensors, and typed paths; type checking can be
made more or less strict at runtime. many of the utilitarian programming motifs are epiphenomena of its foundation —
with surprising features continuing to be stumbled upon.

## Core Concepts

| Concept       | Role                                                                                                                                                            |
|---------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **furi**      | *functional* uri — any datum can reference any other regardless of storage; query params encode instruction domain/range and space modulators called q-procs    |
| **obj**       | base types: mono (`bool`, `bytes`, `int`, `real`, `str`, `uri`), poly (`rel`, `lst`, `rec`), call (`inst`, `code`). `noobj` is the `0`-object, `#` the 1-object |
| **vid / tid** | for a type, the name / its refinement (`int::T[?>0]@nat`); for a value, its location / constraining type (`nat::29@/usr/marko/age`)                             |
| **machine**   | a computing context containing memory, network, compiler, processor — nested in frames of reference w/ push/pop multi-threading and resource isolation          |
| **space**     | a system exposing a subset of the uri address space; registered with machine memory and resolved by uri patterns (`+` and `#` are furi segment wildcards)       |
| **instset**   | an instruction set, aggregate set discovered at boot via `META-INF/services/` spi, imported when needed, isolated to importing machine                          |

## Distributed Computing

every distribution pattern metatron names is an instance of the law of its barrier theorem, where variations
exist in the interpolation between the named forms and are viable
motifs in and of themselves. stated another way, distribution exist in a continuous space which can be navigated
with mtron. `✓` — implemented today;
blank — the law holds, the lowering is not yet written:

| id   | pattern                   | law                                                                                                                              | note                                                                                                       |
|------|---------------------------|----------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------|
| A ✓ | homomorphism shard        | $h(a \uplus b) = h(a) \oplus h(b)$                                                                                               | each place folds its part, the master recombines the partials through the computed combiner                |
| B ✓ | data-local shard          | $\mathrm{from}(p) = \sum_a \mathrm{from}_a(p)$                                                                                   | the code moves to the data: each authority folds what it holds                                             |
| C ✓ | authority push-down       | $\mathrm{from} \cdot \mathrm{count} \mapsto \mathrm{native\_count}$                                                              | B with one owner: the fold runs where the data lives, natively                                             |
| D ✓ | parallel fan-out          | $\langle x\rangle(a+b) = \langle x\rangle a + \langle x\rangle b$                                                                | every lane submitted before any is awaited; the master pays the longest round trip                         |
| E ✓ | tree reduction            | $(a+b+c+d)\cdot r =$ $((a\cdot r + b\cdot r)\cdot C + (c\cdot r + d\cdot r)\cdot C)\cdot C$                                      | each level re-plans its part and recombines a level, a tree under a superstep                              |
| F    | ordered fold              | $a \cdot (b \cdot c) = (a \cdot b) \cdot c$                                                                                      | associativity alone: the running total is carried (streams never shard)                                    |
| G ✓ | keyed reduce              | $\mathrm{combiner}(\mathrm{group}(k \Rightarrow h)) =$  $\mathrm{sum} \cdot \mathrm{select}(k \Rightarrow \mathrm{combiner}(h))$ | partials merge by key; the combiner is pointwise, computed from the inner fold                             |
| H ✓ | redundant / hedged shards | $x \oplus x = x$                                                                                                                 | an idempotent fold ships to several peers and folds every reply; first reply wins                          |
| I    | span/route interpreter    | $\mathrm{plan} \mapsto \mathrm{layout}$                                                                                          | the infrastructure: a plan's axes lowered to a layout                                                      |
| J ✓ | algebraic aggregates      | $\mathrm{mean} = \ell\,\mathrm{mean},\qquad a\,\ell =$ $\{\lvert a\rvert\}\,\mathrm{mean}(a)$                                    | each place ships its mean weighted by count, `{n}m`; home takes the weighted mean                          |
| K ✓ | limit / top-k push-down   | $\mathrm{take}(k) \cdot \oplus = \mathrm{take}(k) \cdot \oplus \cdot \mathrm{take}(k)$                                           | each lane keeps its own top $k$, the master merges and keeps $k$                                           |
| L    | mergeable sketches        | $\hat h(a \uplus b) = \hat h(a) \oplus \hat h(b)$                                                                                | a sketch fold that declares its monoid plugs into A, E and H                                               |
| M    | matrix multiplication     | $A \cdot (B + C) = A \cdot B + A \cdot C$                                                                                        | O plus an addressed union (rows), A over the inner $k$, G over block keys                                  |
| N ✓ | iterative / BSP           | $x^{*} = x \mathrel{\vee} f(x) \mathrel{\vee} f^{2}(x) \mathrel{\vee} \cdots$                                                    | `law_bsp` deals each pass of a whole-frontier `repeat`, down a tree under `?hop`; the merge is the barrier |
| O ✓ | broadcast constants       | $ca \cdot 1b = 1a \cdot 1b \cdot c1$                                                                                             | a constant rides as an argument of the floatable run                                                       |
| P    | computed seeds            | $[0, n) = \uplus_i \mathrm{index}_i$                                                                                             | the index space is split, not the data: one constant-size message per peer                                 |
| Q    | monad migration           | $\mathrm{authority}(m)$                                                                                                          | ship the monad, not the value: the continuation travels, one shard per step                                |
| R    | durable results           | $\mathrm{id} : \mathrm{partial} \mapsto \mathrm{address}$                                                                        | each partial is written to an address                                                                      |
| S ✓ | master-participates       | $\bigoplus_{i=0}^{k} a_i \cdot r$                                                                                                | the master folds its own slice, a lane at distance zero, and ships the rest                                |
| T ✓ | reference frame migration | $\mathrm{move}(a) \ldots \mathrm{move}(b) \ldots$                                                                                | the frame moves, not the data: the tail ships as a program and the value snakes back                       |
| U ✓ | profile collation         | $\hat{p}(a \uplus b) = \hat{p}(a) \oplus \hat{p}(b)$                                                                             | each shard's profile ships home, and the master collates one report                                        |
| V ✓ | generative run            | $a^{[m,n]} = \sum_{k=m}^{n} a^k$                                                                                                 | a span range or a point is an index set: the lanes split the unrolls by work                               |
| W ✓ | embarrassingly parallel   | $(a + b) \cdot f = a \cdot f + b \cdot f$                                                                                        | no cut: each place runs the floatable run, and the branch's merge brings it all home                       |
| X ✓ | partition by key          | $\mathrm{partition}(p \Rightarrow \{k_i \Rightarrow c_i\}) =$ $\sum_i \mathrm{filter}(p = k_i)\,c_i$                             | each obj to the lane its key names; a hosted key is a place                                                |

the full menu with its
proofs: [ring-theoretic distributed computing](https://metatron.phaseshift.studio/articles/ring-theoretic-distributed-computing) [[markdown](https://metatron.phaseshift.studio/articles/ring-theoretic-distributed-computing.md)].

## The Spaces

Every backend is a `space`; the same language, types, and uri algebra apply to each.

| Package                            | Backend / domain                                                                                                                                       |
|------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------|
| `isa/m` (+ `space/`, `type/`)      | core language: insts, types, parser; memory spaces (`mem`, `noobj`, variable stacks); q-procs                                                          |
| `isa/m/mach`                       | machine: compiler, processor, machine io (fs, serial), serializers                                                                                     |
| `isa/m/sys` (+ `ui/`), `isa/m/web` | system insts, console ui; http, websockets, mcp, mime, rdf                                                                                             |
| `isa/m/db`                         | `tble` sql (sqlite, mysql, maria, postgresql, rewrite pushdown); `dcmnt` mql/mongodb; `grph` gremlin (tinkerpop/janusgraph); `vec` chromadb embeddings |
| `isa/m/dev`                        | `dckr` docker; `ide`                                                                                                                                   |
| `isa/m/ai`                         | llms and decision agents w/ feature-based harness                                                                                                      |
| `isa/m/iot`                        | mqtt, homeassistant (`haos`), zigbee2mqtt (`z2m`); micropython iot processors                                                                          |
| `isa/m/math`                       | stream-ring algebra: category (`cat`), geometry (`geo`)                                                                                                |

## Quick Start

```bash
curl -fsSL https://metatron.phaseshift.studio/install.sh | bash   # clone, build, bundle lib/
cd metatron
bin/metatron "[boot=><boot/boot.mtron>,log=>info]"                # boots mach/math/web/llm/tble + console::[=>]
```

Full guided start on the [quick start page](https://metatron.phaseshift.studio/start.html). There's also a container
image (docker socket mounted for the `dckr` space):

```bash
docker run -d --name metatron -p 8555:8555 -p 8777:8777 \
  -v /var/run/docker.sock:/var/run/docker.sock \
  --group-add $(stat -c '%g' /var/run/docker.sock) \
  ghcr.io/phaseshift-studio/metatron:latest
```

## Build and Test

JDK 25+ (CI uses Oracle JDK 26), Maven3 via the wrapper.

```bash
./mvnw install                    # build + test (~370 JUnit 5 test classes)
./mvnw install -DskipTests        # fast dev loop
./mvnw test -Dtest=memSpaceTest   # one class
./mvnw clean package              # uber-jar: target/metatron-0.1-SNAPSHOT-jar-with-dependencies.jar
```

Agents build in Docker — isolated, no published ports, artifacts land host-owned:

```bash
bin/metatron-docker build [test -Dtest=X | docs [file] | console --steps f]   # agent-safe verbs
bin/metatron-docker image                                                     # runtime image
```

## Running & Connecting

`bin/metatron` runs `lib/metatron.jar` when installed, else compiles and runs `target/classes`. Boot profiles live in
`boot/`. A running VM serves `ws://<host>:8555/mtron` (mtron REPL), `ws://<host>:8555/mcp` and
`http://<host>:8777/mcp` (MCP), and `http://<host>:8777/` (HTTP space root). `bin/wsplus <ws-url>` is a minimal REPL;
`bin/metatron-console` drives a console in a pty to test raw-mode behaviour (arrows, `alt+b`, ctrl-c, history).

![](docs/website/images/portal-screenshot.png)

the portal — metatron's browser-side console.

boot lifecycle: `BootLoader.main` → `load()` creates the `/sys` space and loads the base instruction sets (`/m`,
`/m/mach`); ServiceLoader registers every InstSet with the Machine, and the boot profile mounts spaces and instruction
sets in-language.

## Documentation & Contributing

- **website** — <https://metatron.phaseshift.studio>. most of `docs/website/` is hand-edited (`adoc/`, `css/`, `js/`,
  `lib/`, `images/`, `articles/`); what's generated on every build is not to be edited — `skills/`, `instset/`, the
  rendered pages, `asciinema/`, `install.sh`, `compose.yaml`; see the build-output table in [AGENTS.md](./AGENTS.md).
- **skills** — `docs/skills/metatron/` (vm, type system, ui, rewrite system, machine architecture, distributed
  primitives), `docs/skills/mtron/` (language reference, instset guides), `docs/skills/drstynx/`.
- **contributing** — [CONTRIBUTING.md](./CONTRIBUTING.md), [AGENTS.md](./AGENTS.md): new code must ship
  `@ParameterizedTest` + `@CsvSource` tests extending `AbstractMetatronTest`, reuse existing helpers, and use
  conventional commits. CI builds and tests `main`; `docker.yml` publishes the GHCR image (`main`, `latest`, `v*`).
- **license** — AGPL-3.0, see [LICENSE](./LICENSE).
