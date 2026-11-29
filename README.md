# metatron

<a href="https://metatron.phaseshift.studio"><img src="https://metatron.phaseshift.studio/images/metatron-character.png" width="225px" align="right"></a>

**Interconnect Heterogeneous Data Sources and Processes**

*pre-release* — documentation, APIs, and distributions are in flux; track the project on [github](https://github.com/phaseshift-studio/metatron).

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

two graph walks, both founded on ring operations — the distinction is depth-first pointer-chasing vs. breadth-first adjacency-matrix:

```mtron
[== traversal graph walk ==]
mtron> *g:V/+.out().out()>>name
==>'ripple'
==>'lop'

[== adjacency matrix graph walk ==]
mtron> *g * *g.>>.>>
==>'ripple'
==>'lop'
```

**mtron** is rooted in an algebra called **stream ring theory**. the algebra supports negative objs,
constructive/destructive interference of monads, types specifying a magnitude and a spatial extent, barrier semantics
encoded in inst dom coefficients, and data compression built on ring `+` and `*`. the compiler rewrites code at the
level of the theorems of the algebra under analysis — distributed data structures and processes are a theorem, not a
feature.

the language is fully self-reflective without changing how it is understood: code that writes code is natural to
write, and the compiler, rewriter, generic binder, and inst resolver are themselves objs, manipulable and re-composable
within the universal address space. the type system is both structural and nominal in a meaningful way, supporting
open-world semantics and object-oriented patterns such as fiber bundles, tensors, and typed paths; type checking can be
made more or less strict at runtime. its utilitarian motifs are epiphenomena — and surprising features are still being
stumbled upon.

## Core Concepts

| Concept       | Role                                                                                                                        |
|---------------|-----------------------------------------------------------------------------------------------------------------------------|
| **furi**      | *functional* uri — any datum can reference any other regardless of storage; query params encode instruction domain/range and space modulators called q-procs |
| **obj**       | base types: mono (`bool`, `bytes`, `int`, `real`, `str`, `uri`), poly (`rec`, `lst`, `rel`), call (`inst`, `code`). `noobj` is the `0`-object, `#` the 1-object |
| **vid / tid** | for a type, the name / its refinement (`int::T[?>0]@nat`); for a value, its location / constraining type (`nat::29@/usr/marko/age`) |
| **machine**   | a computing context containing memory, network, compiler, processor — nested in frames of reference w/ push/pop multi-threading and resource isolation |
| **space**     | a system exposing a subset of the uri address space; registered with machine memory and resolved by uri patterns (`+` and `#` are furi segment wildcards) |
| **instset**   | an instruction set, discovered at boot via `META-INF/services/` spi, imported when needed, isolated to importing machine |

## The Spaces

Every backend is a `space`; the same language, types, and uri algebra apply to each.

| Package                             | Backend / domain                                                                                                                                          |
|-------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------|
| `isa/m` (+ `space/`, `type/`)       | core language: insts, types, parser; memory spaces (`mem`, `noobj`, variable stacks); q-procs                                                             |
| `isa/m/mach`                        | machine: compiler, processor, machine io (fs, serial), serializers                                                                                         |
| `isa/m/sys` (+ `ui/`), `isa/m/web`  | system insts, console ui; http, websockets, mcp, mime, rdf                                                                                                |
| `isa/m/db`                          | `tble` sql (sqlite, mysql, maria, postgresql, rewrite pushdown); `dcmnt` mql/mongodb; `grph` gremlin (tinkerpop/janusgraph); `vec` chromadb embeddings  |
| `isa/m/dev`                         | `dckr` docker; `ide`                                                                                                                                      |
| `isa/m/ai`                          | llms and decision agents w/ feature-based harness                                                                                                         |
| `isa/m/iot`                         | mqtt, homeassistant (`haos`), zigbee2mqtt (`z2m`); micropython iot processors                                                                             |
| `isa/m/math`                        | stream-ring algebra: category (`cat`), geometry (`geo`)                                                                                                    |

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
