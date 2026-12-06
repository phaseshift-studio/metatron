# metatron — AGENTS.md

A distributed data-oriented computing language and virtual machine built in Java. Two key terms:

- **metatron** (lowercase): the runtime system / VM environment
- **mtron** (lowercase): the functional programming language (like Java to JVM)

This file holds the rules every session needs. The long references live in `docs/agents/` and are linked where they
apply.

---

## Absolute Rules

* Git is yours inside your own worktree: commit, rebase and reset your branch as the work needs (push only when Marko
  asks). Never run git on main: no git command in the main checkout, and nothing that moves the `main` branch (no push
  to main, no `update-ref`, no `--ignore-other-worktrees`). The stash, `.git/config` and the worktree list are shared
  with main, so leave them alone too, and park unfinished work in a WIP commit on your branch. Marko lands branches on
  main ("Landing on main", under Before Submitting). In Claude Code, the main checkout's `.claude/hooks/metatron-guard.py`
  enforces this (`.claude/` is gitignored, so worktrees and fresh clones don't have it).
* bin/metatron-docker is the build infrastructure for agents. Do not use mvn, mvnw, etc. We don't want to fight over
  target/. Use `bin/metatron-remote status` to see how many builds are running concurrently across different machines.
  If machine CPUs are pegged, don't throw another build on the pile. Wait.

## Strict Rules

* Do not create methods for the sake of creating methods. One-liners should be inlined at their call site. No
  "switchboard"/"spaghetti" wiring trivial methods together.
* Don't create multiple data access pathways in the codebase. `Machine.read()` and `Machine.write()` should be your
  primary access points for data. They handle all levels of metarton variable scoping (stacks, spaces, remote machine
  data access, everything).
* Don't create extraneous (semi-)global data structures. If you need it, we got it. markdown::T, json::T, http_client::
  T, progress_bar::T,...kitchen_sink::T.
* Don't create Java classes with long-lived instances that can't be introspected by mtron. Everything must be a metatron
  `Obj` (typically, a `Rec` in practice).
* Code is **not** our friend. Minimalistic, targeted edits/additions. If you need help thinking how best to simplify an
  implementation, ask for advice. Refer back to no "spaghetti"-method chains.
* Know thy API. metatron rich API containing various builders, fluent data manipulators, public static helper classes.
  Unless you are doing very novel code, there exists a metatron API to do what you want to do -- don't roll your own
  implementation. (e.g. never, ever do `"http://" + host + port`. fURI is the most used and useful class in metatron:
  `f().scheme(HTTP).host(host).port(port)`.
* Do not invent vocabulary. If there is no obvious set nomenclature for motif, ask. For instance, an "instruction set"
  is not called a "vocabulary" nor a "schema".
* Don't write limp test cases. Write a few and then think. How can you break your code? Then write that test case. Then
  think again. Try and break it again. Only then consider your test case legit.

## Memory — Hindsight is the shared, harness-agnostic store

This project is worked on from several agent harnesses (Claude Code, the DeepSeek harness, metatron, …). **Hindsight is
the one project memory they all share** (MCP server `hindsight`, bank `coding-agent::metatron`). A harness's own
memory — Claude Code's `~/.claude/projects/*/memory/`, `.remember/`, Codex notes — is visible to that harness alone.
Treat Hindsight as the source of truth, and write to it.

* **Read before acting.** Call `hindsight_search_knowledge_pages(query)` first: before fixing a reported bug, writing a
  test, building something new, explaining why something is the way it is, or committing. Use
  `hindsight_read_knowledge_page(id)` for a page worth reading in full, and `hindsight_reflect(query)` for the
  reasoning behind a past decision. What it returns is a past record: check a claim that something works against
  the code before relying on it.
* **Write what you learn.** Ingest design rulings, findings, conventions and environment facts with
  `hindsight_ingest_document(title, content)`: one document per topic, a specific title, dated, exact values kept.
  Search first so you extend rather than duplicate. When you verify that a Hindsight fact is stale, ingest a
  `Correction: <topic>` document stating what it claimed, what is true now, and the evidence.
* **Track features.** Call `hindsight_capture_initiative(title, summary)` right before implementing a new feature or
  capability. Call it again with `relates_to_page_id` whenever the feature's goal or scope changes. Skip bug fixes
  and chores.
* **Keep your harness's own memory too** if it has one — just never only there. Session transcripts may be captured
  automatically, but a distilled ruling or finding needs an explicit write.
* **Credit it.** When Hindsight content shapes a reply, say so (a `🧠 From Hindsight memory (<page>)` note), so the
  user can tell recalled facts from fresh reading.
* Some harnesses load the `hindsight_*` tools on demand (in Claude Code, via `ToolSearch`). If they are missing, the
  server is not connected: say so rather than silently skipping memory.

## Build & Test

**Agents build and test in docker** with `bin/metatron-docker build …` (no published ports, throwaway containers):
a live server owns the host's 8555/8777 and is rebuilt constantly, so host-side VM boots collide with it. Thus, don't
use mvn/mvnw.

Docker builds are **load balanced** across a cluster of local workstations. With
`METATRON_BUILD_REMOTE=1` the isolated `build …` verbs are routed through `bin/metatron-remote`,
which picks the least-loaded machine and caps concurrent remote builds. `run`,
`dev` and `image` always stay local — they publish ports or need the jar in this tree. So do
`build docs` and `build console`: docs writes into this tree (the balancer syncs back only
`.docker-target` and `target/`, so a delegated docs build would render on the remote checkout
and hand back nothing), and console drives an interactive pty. Force a local build with
`METATRON_BUILD_REMOTE=0`.

Hosts, the cap and the delegation flag live in **`bin/test/metatron-remote.env`** (copy it from
`bin/test/metatron-remote.env.example`; gitignored). Both scripts read it, so editing that one file changes
behaviour for every session on this checkout — no exports, no recreate.

Pin one machine when you want a specific box (it skips the load comparison):
`bin/metatron-remote --host ginger.local mvn clean install`. Any command instead of a verb runs
in the build container, so it gets JDK 25 and the dependency cache.

`bin/metatron-remote status` shows what is running on both machines (with each build's phase),
the recent history and the load on each. History lands in `~/.metatron-builds.log`.

```bash
bin/metatron-docker build                             # package (skip tests)
bin/metatron-docker build test -Dtest=memSpaceTest    # tests in the container
bin/metatron-docker build docs [dir|file.md]          # docs pipeline (MarkdownRunner --html); local
bin/metatron-docker build console --steps f.steps     # drive a real console in a pty; local
bin/metatron-docker help                              # the full reference
```

Rules that bite:

* **Read `Tests run:`, not the exit code.** `Tests run: 0` is not a pass, and `-Dtest=Class#` with an empty method
  silently runs the whole suite.
* **Never hand-compile with `javac` and drive JUnit as a substitute for a build.** That bypasses the pom (surefire's
  `argLine`, resource filtering, the test lifecycle). If `./mvnw` fails, fix the invocation and say so.
* **Never kill the live server's java process or the `metatron` dev container.** `bin/metatron-docker dev` recreates
  the container named `$METATRON_CONTAINER`, so never run it while that container is the server under test.
* `DRY_RUN=1 bin/metatron-docker <anything>` prints the docker/mvn commands it would run; check its `-v` paths before
  trusting a result from inside the dev container.

The toolchain in detail (container vs host, the dev container, the docker loop's mounts and caches, JVM flags) is in
[docs/agents/build-environment.md](docs/agents/build-environment.md). The pty console harness and file-trace debugging
of a live console are in [docs/agents/console-harness.md](docs/agents/console-harness.md).

## Code Style

- In general, adopt existing patterns in the codebase.
- Use American English spelling in variables and documentation (e.g. color not colour).
- `final` all variables and method arguments. Rarely should non-final variables be used.
- `this.` should be used when referencing fields.
- Short text lines in log messages, terminal output, etc. should NOT capitalize the first letter of the sentence. In
  general, lowercase text.
- Leverage existing `XXXUtil`, `XXX.Helper`, etc. style static method providers for common algorithms.
- Don't use "Hello World" or "foo bar" in examples and test cases. Come up with something more clever and unique.
- Don't create new terms for rec keys unless you absolutely have to. Instead, review `Tokens.java` as that is our
  running list of terms used across the code base. Best to reuse existing terms instead of creating an ever-growing set
  of synonyms.
- **Never return `Optional<Rec>` (or `Optional<Obj> in general`).** The empty rec is `rec0()` (an empty lst is `lst()`),
  and the empty value COMPOSES: `at(key)` answers `noobj`,
  `stream()` answers nothing, `isEmpty()`/`isNoObj()` answer truthfully. An `Optional` forces every caller to
  unwrap before asking its next question, and it makes the empty case a different shape than the present one.
  A query that found nothing returns the empty collection, never `null` and never an `Optional`.
- **Never shape-inspect a read result.** `Objs` — a *Java* notion; in metatron a multiplicity is a tid coefficient, e.g.
  `int{4}::T` — is a stream, and `stream()` is defined on `Obj` itself, so `obj.stream().forEach(...)` covers one match
  and many identically with no `isLst()`/`isRec()`/`isRel()`/`instanceof Poly` branching. Sort a read yourself when
  position matters. See the `stream()` note under Key Concepts.
- **Read through a value that may be absent with `orElse(rec0())`:** `x.at(K).orElse(rec0()).at(K2)`. `at()` is
  declared on `Poly`, so a `noobj` answer cannot take the next `at()`; the empty rec can, and answers `noobj` in turn.
  No `isRec()`/`isNoObj()` branch and no path-key workaround (`SchemaSpace`, `grphInstSet` and `vecSpace` read this way).
- **A helper called on every event stays allocation-free.** A gate, a meter or a log check runs inside the type
  system's own hot paths (`TypeGraph.memo`, the resolver, the monad loop), so it never builds an obj or resolves a
  type: read a constant key with a direct map read, never through `at()` or a freshly built key. An `enabled()` that
  built a `uri` per call recursed through `TypeGraph.memo` until every profiled run overflowed the stack.

## API Design — the rules this codebase keeps re-learning

These came out of a long refactor of `Machine`, `Network` and the ISA prefixes. Every one of them was a real
correction, not a preference. Read this before adding a method, a nested type, or a second name for an existing act.

### 1. An interface is a contract, not a place to put implementation

Expose only what a USER of the component asks for. Everything else — lifecycle, I/O front doors, algorithms — is a
`public static` in the component's `X.Helper`.

| smell                                                                                                       | the move                                                                                                                                         |
|-------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------|
| `Machine.bootstrap()` — a `default` interface method run once at construction                               | `Machine.Helper.bootstrap(Machine)`                                                                                                              |
| `Machine.evaluate(File)` and `evaluate(File, Consumer<FileParseError>)` — file I/O on the interface         | `Machine.Helper.evaluate(File, …)`, and the `FileParseError` record moved with them                                                              |
| `Network.connect(...)`, declared "sugar" in its own javadoc                                                 | `Network.Helper.connect(Network, …)`                                                                                                             |
| an algorithm on the interface: `effectivePrefix` / `effectivePrefixes` / `inheritedPrefix` / the level walk | `Component.Prefix.Helper` (the contract keeps only `prefixes()`, `previousLevel()`, `on()`, `registerPrefix`, `unregisterPrefix`, `alignPrefix`) |

A Helper nested in an interface is implicitly `public static`, so `Machine.Helper.bootstrap(machine)` needs no extra
keyword. A private static used from ONE place is not a method at all: inline it (the `run` fail-guard now lives inline
in both `evaluate` overloads).

### 2. No methods for methods' sake

- **A second argument derivable from the first is a bug.** `Network.index(Obj client, fURI dialURI)` was deleted —
  the claim is read from the client (`pattern` retracted, then `host`), so `index(Obj)` is the whole API and
  `connect` calls `this.index(dialed)`.
- **One act, one name.** `Network.drop()` was a one-line alias of `disconnect()` with zero callers; `disconnect` is
  now `drop` (the `Addressable` verb) and the alias is gone. `Machine.applyCode(lhs, code)` and
  `evaluate(Code)` were the same hand-off at two quality levels: the monad-aware body won and is now
  `Machine.evaluate(lhs, code)`; `evaluate(Code)`/`evaluate(String)` delegate to it.
- **Before keeping a method, grep its callers.** Dead surface (`drop` had none) is not a contract; it is a shim that
  future maintainers must reverse-engineer.
- **A one-liner belongs inline** — unless it is the minimum hook a contract needs (e.g. `previousLevel()` returning
  `this.previous`). Contract overrides are not "methods for methods' sake".

### 3. Addresses are `fURI`; `Obj` is only the value written at an address

Never `String` for an argument or return that names an address (`effectivePrefix(String label)` became
`effectivePrefix(fURI label)`). `String` overloads exist only where the language surface itself is text (e.g.
`Machine.evaluate(String)`). `Rec` is still the right return for an address→value TABLE, because it is keyed by
addresses; its keys and values are `fURI`.

### 4. One algorithm, one place — and a contract test to prove it

The parental-prefix walk lives once, in `Component.Prefix.Helper`. `Memory`, `Network` and `InstSet` implement the
same hooks — short names for paths, authorities, scheme aliases — so none copies the walk. The contract is verified by
`AbstractMetatronTest.testParentalChildPrefix(Machine.Component)`, so a new prefixed component joins by implementing
`Component.Prefix` and adding one line to `PrefixParentalTest`:

```java

@Test
void theNetworkHonoursTheParentalPrefixContract() {
    AbstractMetatronTest.testParentalChildPrefix(Machine.current().network());
}
```

If two components differ only in the SLOT a name occupies (network name = authority, ISA name = scheme alias), they
share the algorithm and the test, not the code.

### 5. Nested or top-level? The test is "who uses it"

- A type that several components share is its OWN file: `Component` (memory, network, instset, compiler, processor
  all extend it) lives in `Component.java`; `Machine.Component` made every declaration read through the enclosing
  interface.
- A refinement that only makes sense THROUGH its host is nested: `Component.Prefix` refines a `Component`,
  `Machine.Helper` serves `Machine`.
- Sub-packages do NOT inherit the parent package: a type added next to `Component` needs an explicit
  `import …mach.type.Component;` in `…mach.type.network` and `…mach.type.instset`.

### 6. A DOOR reads MEANING; a WRITE declares DIFFERENCES

`~/network/prefix` answers the EFFECTIVE table (every row the frame sees, nearest declaration winning), while a write
stores only the caller's own rows. The round trip must be a no-op, so a row that merely restates an inherited meaning
is DROPPED on write (keeping it would copy an ancestor's row in and shadow it forever). Details that bit:

- the Java accessor (`prefixes()`) still answers THIS LEVEL's rows — registration merges from it, never from the door;
- an EMPTY table is written as `noobj`, not `rec()`: the empty rec's noobj entry is rejected by the component's type
  predicate ("measured" in the code comments);
- the view is a SNAPSHOT, not atomic across levels — don't promise cross-level consistency;
- the hot lookup must stay allocation-free (`effectivePrefix` stops at the first row); the merged view is for humans
  and doors, not per-read work.

### 7. Vocabulary discipline

A `push` creates a MACHINE — a frame with its own vid and its own space (memory structure, ISA level, network level).
A PEER is a NETWORK concept: an authority/host with its own identity and lifetime, reached by dialing, not by
descending. push refuses a HOST (not `hasAuthority()`, which also demands an explicit port). Do not call a machine a
peer, do not call a peer a frame, and do not coin a new word for an axis that already has one (`hop` is the sharded
fold's height; a move's frame transition is a `move seam`).

### 8. Before a refactor: read the callers, update the docs, run the suites

- `grep` the call sites first; the "called once in BootLoader" premise was wrong for `bootstrap` (its real callers are
  `AbstractMachine`'s constructor and `push`).
- Retiring, renaming or defaulting a producer of KEYED data (a probe path, a rec key, a q-proc a config declares)
  starts with a sweep by the key itself, its token and its literal, across `src/main`, the `.mtron` boot and config
  files, `docs/skills/`, the `?docq` strings and the test fixtures that stand in for the producer. A reader of a
  retired key still compiles and reads zero, and a sentence that says what the key measured survives a key sweep, so
  search for its meaning too.
- Renames are not done until javadoc `{@link}`, mtron doc strings (the strings served by `?docq`), and the
  hand-authored `docs/skills/` references are updated. Never edit the build output in `docs/website/` (the table
  under Skills and Docs): the next build overwrites it.
- Tests are the proof: run the suites that exercise the changed surface, and read `Tests run:` (a green exit code with
  0 tests is not a pass).
- A destructive IDE refactoring can half-apply (IntelliJ's headless "Move Inner to Upper Level" refuses nested
  INTERFACES yet deletes the member and rewrites references). Check the tree after any tool-driven move before
  building on it.

## Tests

JUnit 5. Every test class extends `AbstractMetatronTest`, which boots and shuts down the VM.

* **Prefer `@ParameterizedTest` + `@CsvSource` with `delimiter = '%'`.** Each row is a self-contained mtron
  scenario, so a corner case is one CSV line. Don't name the parameterized test. Use a plain `@Test` only for
  multi-step orchestration (concurrency, complex setup/teardown).
* `@TestData` preloads data or configures metatron state before the test method runs.
* Assert with the `AbstractMetatronTest` helpers — `checkCodeParseApply`, `checkCodeEvaluate`, `checkEquality`, and
  `<ERROR>` as an expected value for the fail path — rather than `assertTrue/False`, which tell the reader nothing.
* The canonical example of the style is `studio.phaseshift.metatron.isa.m.mInstSetTest`.

The full style guide, the `@Training` annotation (tests as LLM fine-tuning data), the test bootstrap and the test
containers are in [docs/agents/testing.md](docs/agents/testing.md).

## Running

```bash
bin/metatron "[boot=><boot/boot.mtron>,log=>info]"
```

`bin/metatron` supplies the required JVM flags and picks the launch mode: a dev checkout runs `BootLoader` from
`target/classes` plus the cached dependency classpath, and an installed deployment (`lib/metatron.jar`) runs the
uber-jar. Both loop on `EXIT_RESET`, so `:reset` reboots the VM in place. Do not run the jar directly without the
flags (they are listed in [docs/agents/build-environment.md](docs/agents/build-environment.md)).

## Architecture

### Directory Structure

```
src/main/java/studio/phaseshift/metatron/
├── isa/                    # Instruction Set Architecture (most code)
│   ├── m/                  # Core language (memSpace, mInstSet, types)
│   ├── mach/               # Machine/IO (fs, serial)
│   ├── web/                # HTTP/WebSocket + MCP
│   ├── grph/               # Graph DB (TinkerPop)
│   ├── dckr/               # Docker              
│   ├── tble/               # Table/SQL (SQLite, MariaDB, PostgreSQL, MySQL)
│   ├── dcmnt/              # Document stores
│   ├── vec/                # Vector types
│   ├── iot/                # IoT (MQTT, HomeAssistant, Zigbee2MQTT)
│   └── llm/                # AI/LLM (LangChain4j)
├── furi/                   # URI handling
├── algebra/                # Algebraic abstractions
└── util/                    # Shared utilities
```

### Key Concepts

**Spaces** — fundamental data containers, registered in `Router` upon construction. Registration is automatic when
extending `AbstractSpace`. Spaces are indirectly read/written from/to via the JVM global `Router`. `*<uri>` dereference
and `<uri> -> <obj>` reference).

**InstSet** (Instruction Sets) — discovered via `META-INF/services/` SPI. New sets go under
`isa/<domain>/<domain>InstSet.java`.

**Obj** — universal type system.

- mono types: `bool`, `bytes`, `int`, `real`, `str`, `uri`.`
- poly types: `rec` (record/map), `lst` (list),
- call types: `inst`, `code`

**IMPORTANT** `tid` vs `vid`:

- for a type: `vid` is the type's name and `tid` is the type's refinement.
    - `int::T[?>0]@nat`. `vid = nat`,
      `tid = int`.
- for a value: `vid` is the value's location in space and `tid` is the type constraining the value.
    - `nat::29@/usr/marko/age`. The `int` is a `nat::T` (tid) and it's located at `/usr/marko/age` (vid).
    - `*/usr/marko/age` returns `nat::29`.

**`stream()` — one or many, the same code, on the Java side**

A wildcard space read that matched several things hands you an `Objs` in Java. It is not a collection to be unwrapped:
`stream()` is defined on `Obj` itself, and for `Objs` it yields the members while for **every other type it yields the
obj alone**. So one code path covers "one match" and "many matches" with no shape inspection:

```java
objs(jnt(1),jnt(2),

jnt(3)).

stream().

forEach(...);   // many

jnt(1).

stream().

forEach(...);                         // one — the same code
```

That uniformity is not luck: `MObjs.objs(...)` collapses an empty collection to `noobj()` and **a single element to that
element itself**, so a one-member `Objs` is never constructed.

**`objs` is a Java notion, not an mtron one.** There is no `objs` in the mtron vocabulary: a multiplicity there is a
**coefficient in the tid** — `int{4}::T` is four ints — and *that* is what an `Objs` is in Java (its tid is the sum of
its members' tids, `tid.big()`). So when reading mtron, look for the coefficient, not a collection type.

Reach for `stream()` whenever you are unsure of the source, rather than branching on `isLst()` / `isRec()` / `isRel()` /
`instanceof Poly`. Three things that follow, each of which has bitten:

- An `Objs` from a read can **inherit a member's `tid` and `vid`**, so dispatching on `tid` after a read is unsafe —
  dispatch on the fields the rec actually carries, or let `stream()` do the walking.
- A `+` read's leaves are **rels** (`key => obj`), so the ledger read idiom unwraps both layers:
  `Machine.read(path.extend("+/")).stream().map(Obj::asRel).map(Rel::second)`
  (see `SpaceChatSessionStore.sessionRels`, `AbstractMessageFeature.readMessages`). The key is the obj's path below
  the read's head (Marko, 2026-12-05), not its address: rebuild that as `Space.Helper.head(pattern).extend(key)`.
- A read does **not** promise order. When position matters — e.g. a tool result must sit immediately after the request
  it answers — sort by ledger id yourself.

**URI components**:

- wildcards: `+` = single segment, `#` = multi-segment (MQTT-style)
- q procs: `?incrq` (increment q-proc — auto-increment), `?subq` (pubsub), `?docq` (documentation associated with
  uri), etc.
- dom/rng: `inst?a<=b()` is an instruction that maps objs of type `b` to objs of type `a` (note reverse arrow `<=`).
  ultimately compiles to the URI `inst?rng=a&dom=b`: query components render in the canonical order `rng`, `dom`,
  `args`, then the remaining keys in reverse alphabetical order, so one fURI has exactly one spelling.
- slicing: use `fURI`'s own vocabulary, never index loops over `segments()` or string prefixes. `head(n)`/`tail(n)`
  keep the first/last n segments and `retract(n)`/`pretract(n)` drop the last/first n; all four keep the scheme, the
  host and the leading `/`, so a key sliced with `pretract` still carries its `test:`. `asNode()`/`asBranch()` strip
  or add the trailing `/`, `asRelative()`/`asAbsolute()` the leading one. `hasPrefix(f)` is a segment prefix (a pattern
  prefix bimatches). `removePrefix(f)` matches a plain prefix by string, so `/a` strips `/ab/c` to `b/c`, and on a miss
  it answers the fURI unchanged: call it only behind a `hasPrefix` check.
- the empty path is a trap: `head(0)` and a full `retract` leave an empty path, which counts as absolute, stays empty
  under `asBranch()` and `asAbsolute()`, and reads as the relative `+` once extended. Root a slice with
  `Space.Helper.root(...)` instead.

**mtron language**

- Don't get overwhelmed by the barrage of syntax sugar shortcuts used in examples, docs, and test cases. Realize that
  every mtron expression (when desugar'd) is a fluent chain of nested functions (called instructions). e.g.
  `f(a(b(1),2).g().h(3)`.
- Append `.explain()` to any expression to see it's unsugar'd form.

### Boot Loader Lifecycle

1. `BootLoader.main()` → parses args, optionally loads boot file
2. `BootLoader.load()` → creates `/sys` space, loads base instruction sets (`/m`, `/m/mach`)
3. `BootLoader.close()` → teardown hook

---

## Conventions

1. **Packages**: `studio.phaseshift.metatron.isa.<domain>`
2. **New instruction sets**: `isa/<domain>/<domain>InstSet.java`
3. **New spaces**: Extend `AbstractSpace` or `Space`, register with router
4. **Tests**: Mirror main packages; prefer `@ParameterizedTest` + `@CsvSource` with `%` delimiter; use mtron string
   expressions in CSV rows; leverage `checkCodeParseApply`/`checkCodeEvaluate`/`checkEquality` from
   `AbstractMetatronTest`; use `@SkipInheritedTests` for selective skipping
5. **Docker**: Image built & published to GHCR via `.github/workflows/docker.yml` (not part of the Maven build).
6. **mtron files**: name a new `.mtron` file `<name>.<usage>.mtron` (`drstynx.boot.mtron`, `default.portal.mtron`,
   `mach.instset.mtron`). Existing files keep their names until Marko migrates them, so a neighboring file's name is
   not an example.

---

## Skills and Docs

Skills are written in `docs/skills/` and rendered into `docs/website/skills/`. `.metatron/skills` links to the rendered
copy, so never edit through it. These parts of `docs/website/` are build output, overwritten on every build; edit their
source instead:

| build output under `docs/website/`                     | source                                               |
|--------------------------------------------------------|------------------------------------------------------|
| `skills/`                                              | `docs/skills/`, plus the bundled `bin/wsplus`        |
| `articles/<name>.md` and `.html`                       | `docs/articles/<name>.md`                            |
| `asciinema/`                                           | `docs/asciinema/`                                    |
| `instset/`                                             | the instruction sets in `src/` (InstSetDocGenerator) |
| `index.html`, `start.html`, `tractatus.html`           | `docs/website/adoc/` (AsciiDocRunner)                |
| `highlight/languages/mtron.min.js`                     | `conf/nanorc/mtron.nanorc` (NanorcToHljs)            |
| `install.sh`, `compose.yaml`                           | `dist/curl/install.sh`, `dist/docker/compose.yaml`   |
| the `*-MENU:START/END` regions of `includes/header.html` | HeaderGenerator                                    |

The rest of `docs/website/` is not build output and is edited in place: `adoc/`, `css/`, `js/`, `lib/`, `images/`,
`includes/` outside those two regions, and everything in `articles/` but the rendered pages (a figure's `fig-NN.tex`
sidecar is its source; `bin/render-tikz.py` renders the svg). In Claude Code, the git guard named under Absolute Rules
also blocks edits to the build output.

* `adoc/` (the Tractatus among it) is Marko's perspective on metatron's concepts, in his voice. Edits and fixes are
  welcome: an error, a type or address that was renamed, a convention that changed, an example a new feature now
  writes better. Keep the docs' approach and tone; don't restructure or rewrite them.

* When you create, rename or significantly change a Java class documented in a skill reference, update that
  reference. Every example in a skill doc must pass the docs pipeline (`bin/metatron-docker build docs <file.md>`);
  `fail::` lines in the processed output are broken examples.
* A change that alters what an existing example PRINTS is due the same check as a change to its text: before you
  call a feature done, run the docs' examples of it through the pipeline. A special case kept from the code you
  replaced that leaves one of them printing the old output is unfinished work to raise with Marko, not a note.
* Create or rewrite `.md` docs only when asked, or when the change is mechanical (a new class in a package map).

Which reference to update for which class, and how: [docs/agents/skill-docs.md](docs/agents/skill-docs.md).

## MCP, CI and tooling

* `bin/wsplus` is the WebSocket REPL and one-shot client (`bin/wsplus -e '<expr>' ws://<host>:8555/mtron`). It is the
  only wsplus anyone edits; the copies under `docs/website/skills/*/scripts/` are build products.
* CI: `.github/workflows/maven.yml` builds and tests pushes and PRs to `main`; `.github/workflows/docker.yml` builds
  the image and publishes it to GHCR.

The MCP handler, wsplus bundling, Python packages in the dev container, CI and tool quirks are detailed in
[docs/agents/build-environment.md](docs/agents/build-environment.md).

## Before Submitting

**Read `CONTRIBUTING.md`** — it's the single source of truth for PR expectations, coding standards, and contribution
guidelines. Key points:

- New code **must** have test cases (`@ParameterizedTest` + `@CsvSource` preferred)
- Reuse existing helpers (`XXX.Helper`, `fURI` methods, `CommonUtils`) — no algorithm duplication
- Use `MTronException.of()` for all exceptions — never raw `RuntimeException`
- Follow naming conventions (`tble`, `dcmnt`, `grph`, `vec` — not full words)
- Conventional commit format: `type(scope): description`
- Reference a GitHub issue (`Closes #N` or `Refs #N`)

See [CONTRIBUTING.md](./CONTRIBUTING.md) for full details.

### Landing on main

A branch reaches main in this order:

1. Commit on your branch, in your worktree.
2. `git rebase main` in the worktree, so the branch is exactly what main will become.
3. Start the review in the background: in Claude Code, the `metatron-reviewer` subagent, which checks the branch
   against this file and CONTRIBUTING.md. Give it the branch's base (`git merge-base main HEAD`) in its brief, because
   once Marko fast-forwards, `main...HEAD` is empty. The merge command never waits for the review. Report only a
   finding you have verified in the code, and fix it on the branch, or as a follow-up commit if main already has it.
4. Run the test classes the change touches on the final tree, and read `Tests run:`.
5. Hand Marko the merge, `git -C <main checkout> merge --ff-only <branch>`. Agents never run it. Run
   `git log --oneline HEAD..main` in the worktree right before you write that command, in the same batch as the
   message that carries it: main moves while you work, and a check from the start of the turn is stale. If it lists
   anything, rebase, run step 4 again, and check again.

A command you hand Marko runs from his own directory, whenever he runs it. Write every file it reads before you show
it, name every path absolutely, and give every git step `-C <dir>`. When it needs a file that only one checkout has
(`.claude/` is gitignored, so worktrees lack it), say so beside the command.