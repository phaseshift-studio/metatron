---
name: machine-architecture-java
description: |
  Java-side Machine architecture — Machine, its five components (Memory, Network, InstSet, Compiler, Processor), the
  frame/ComponentUnion nesting model (the frame *is* the machine), push/pop/move, the compile→run pipeline,
  threads/monads, and the load-bearing invariants of the read path: data memory, instruction memory, and the hop
  between them.
---

# Machine Architecture (Java)

## What a Machine is

A **Machine** is a *space of spaces* — the container in which address resolution happens. The interface is
`Machine extends Rec, AutoCloseable` and the concrete body is `AbstractMachine extends MRec`. Its five members
(`instset`, `mem`, `net`, `compiler`, `proc`) are rec entries shaped as `machine::T`. Its own address
surface is its **space** — `MachineSpace`, a `memSpace` over its location's parts and their data (`{::a::#,::a::#/#}`,
the root's also `/#`), one per machine (2026-11-05: the machine's sphere and its data level are one space; ruling 14).
Only a parentless machine's space is in its memory's index: each space routes its children (ruling 15), so an address
under `::a::b::` reaches `::a::b::`'s space through `::`'s and `::a::`'s. `Machine.read`/`write` ask the network (host
addresses only), then
memory, then instruction memory, and memory's ordinary routing reaches the machine's space: it answers the machine
itself and its components live, and keeps `~/sys` and the machine's data in its own store. A part is a mount: the
machine mounts its components and its pattern in its rec, a write at another label mounts its obj in the space's mount
table (never the rec, which a bare name falls back to), a write below a label goes to what is mounted there (a
component takes only what it models: the instset its table doors, `~::instset/<table>/<name>`, and its members'
analyzers, `~::instset/<set path>/analyzer`), and below a label where
nothing is mounted it fails ("machine %s has nothing mounted at %s"). The space's raw reader and writer answer a part
where it is mounted, so the store holds the data alone. Of the five:

- **Memory** is the facade over the world of spaces — the single read/write surface.
- **Compiler** lowers code; **Processor** runs it; neither is an address space.
- **InstSet** and **Network** are *accumulating* components (a frame wraps them); **Compiler** and **Processor** are
  *constructive* (whole-value, inherited or replaced).

A machine replaced the old `Router` as the root of the address space. `Router.java` is gone, and `AbstractMachine` is
the one concrete body — a `Rec` whose own addresses its `MachineSpace` answers, while `Machine` the interface stays a
`Rec`.

## Package overview

```
isa/mach/type/Machine.java            ← Machine interface + Component + Machine0 (the contract)
isa/mach/type/Memory.java             ← Memory interface (relative bindings + absolute space index)
isa/mach/type/Network.java            ← Network interface (peers + roster + authority arithmetic) + Network.Link
isa/mach/type/Compiler.java           ← Compiler interface (rewrite → resolve → type) + resolve memo
isa/mach/type/Processor.java          ← Processor interface + Processor.Helper (the runtime core)
isa/mach/type/ComponentUnion.java     ← frame wrapper: previous()/current(), read-through, close-current
isa/mach/type/memory/MemoryUnion.java ← the ONE read-through union today: frame memory (pattern-aware at())
                                        (no InstSetUnion; NetworkUnion is a level of its own — see "The five components")
isa/mach/type/machine/AbstractMachine.java  ← the concrete body: routes, authority guard, read/write
isa/mach/type/machine/BasicMachine.java     ← concrete machine; cached compiler/processor; slot templates
isa/mach/type/machine/BasicMemory.java      ← one level of memory (no Java fields)
isa/mach/type/machine/MachineSpace.java     ← the machine's own space, {<loc>#,<loc>#/#}: the machine and its
                                        components live, its data in its store, its children through its route table
isa/mach/type/network/BasicNetwork.java     ← one level of network, a space over a memSpace store (the dckrSpace
                                        pattern); answers <location>net/# when the machine's space hands it an address
isa/mach/type/network/NetworkUnion.java     ← a pushed frame's own level: reach is never inherited; its roster is the
                                        root's, at ::net/roster
isa/mach/type/network/NetworkSupervisor.java   ← per-level supervision of Network.Link members: redial failures, drop hang-ups
isa/mach/type/machine/BasicInstSet.java     ← one machine's ISA LEVEL: own structure over its imports, over the
                                        enclosing machine's (via `previous`)
isa/mach/type/instset/RedirectTable.java    ← one level's small uris (small → big uris, big → small), read by
                                        BasicInstSet's big()/small() and projected at ::instset/redirect
isa/mach/type/compiler/…                     ← Compiler impls + parser/rewriter/resolver/typer stages
isa/m/type/parser/Parser.java                ← the parse-stage contract (the language seam) + Parser.Helper.toCode
isa/mach/type/processor/…                    ← Processor impls + Monad/MonadProcessor/SwarmProcessor + monads
isa/mach/type/thread/…                       ← mThread / AbstractThread / VirtualThread / CoreThread / FutureObj
isa/mach/machInstSet.java                    ← type registration (machine::T etc.) + bootstrap + sum_gather rewrite
```

## The five components

| Component | Interface (extends)                               | One-line job                                                                                                                      | Frame behaviour                                                                                                                                                  |
|-----------|---------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Memory    | `Space, Component, Closeable`                     | relative bindings (names) + absolute index of DATA spaces (no ISAs; its lookup weighs the instset's libraries)                    | accumulates (`MemoryUnion`)                                                                                                                                      |
| Network   | `Addressable, Component.Prefix, Closeable`        | this frame's peers `service → peer::T` + the root-shared roster and names (`~::net/prefix`), `own`/`isPeer`, supervision of links | a level of its own (`NetworkUnion`): knowledge (the roster at `::net/roster`) is shared, reach (`peer`) is never inherited, and a pop hangs up the frame's dials |
| InstSet   | `Space, Component.Prefix` (via `AbstractInstSet`) | types, insts, rewrites, sugars and their short names (`::instset/redirect`); `import` is received here                            | accumulates — `BasicInstSet` is own structure over its imports over the enclosing machine's ISA; membership in the rec under `reference`                         |
| Compiler  | `Component, Rec`                                  | `code::T → code::T` in three stages                                                                                               | constructive (inherited/replaced)                                                                                                                                |
| Processor | `mThread, Component`                              | `code::T → obj`; the monadic execution engine                                                                                     | constructive                                                                                                                                                     |

`Component` is a `Rec` with a direct owner. `machine()` returns the owning `Machine` or `mach0()` before
installation. Component configuration is readable from mtron, for example through `>>space` or `>>previous`.

**The component version.** Every component answers `version()`, a number that moves when something big happens to the
component and never while it is only used: an instset table written, a member referred or a name bound or unbound, a
space mounted or a write under `~::mem`, a prefix written or a listener or named peer joining or leaving, a write under
`~::compiler`, and a write of the processor's tracer or analyzer (its computers and fails are what it ran). A change calls `changed()`, which
takes the next number of one JVM-wide counter (`Component.Helper.next()`) and keeps it only when it is larger than the
number the component holds (`Component.Helper.advance`), so a component's version only grows. A component that holds its enclosing
machine's answers the larger of its own and that one: a frame's instset (the largest of its members' levels), its
`MemoryUnion`, and its network's prefix table, which a child inherits while its peers stay the parent's. So a change
above moves a frame's version, and a change in a frame moves nothing above. A frame's compiler and processor are its
own from the push. Compare versions for equality. mtron reads one through the `version()` instruction on
`component::T`, as in `*~::compiler.version()`.

**The parental prefix contract.** `Component.Prefix` is the one algorithm by which a component manages its names:
`prefixes()` (this level's rows), `previousLevel()` / `on(Machine)` (the level chain), `registerPrefix` /
`unregisterPrefix` (declare and withdraw *here*), and `alignPrefix` (resolve a spelling, nearest declaration winning).
`Component.Prefix.Helper` builds the effective view over any implementation — `effectivePrefix`, `effectivePrefixes`,
`inheritedPrefix` — so a network's authorities (`//ginger` → an origin) and an ISA's scheme aliases (`math:cos`) are
managed by the same traversal. `AbstractMetatronTest.testParentalChildPrefix` runs that contract against every
implementation, so a new prefixed component adds one line to `PrefixParentalTest`. `alignPrefix` is the resolution arm
each component already owned (network: a name → origin; ISA: a scheme → vid) — the contract only gives it one written form.
A short name (`cos` → `/m/inst/cos`) is no prefix: each `BasicInstSet` level keeps its own `RedirectTable` over its
enclosing machine's, exposed at `::instset/redirect`, and `::instset/precedence` chooses among a small uri's big uris.

## Reaching a component

One accessor per component, and it returns the component — this machine's own level:

- `memory()`, `instset()`, `network()` — the accumulating components. The union with the enclosing machine lives
  *inside* the component (`previous`), not in a wrapper this call builds.
- `compiler()`, `processor()` — the machine's own; `processor()` clones in its non-call arm, so a caller gets a fresh
  runtime.
- Each setter binds the slot, and for memory and instset that is **field only**, never `at()`: a rec write on a machine
  rec fails its own type check (`objCheckAndSave` → `Lst.test`). `push()` writes the child's memory and instset into
  the child's own rec directly (`jvm().put`), so an ADDRESS read of a slot answers with the same object the accessor
  returns.

`AbstractMachine` memoizes the three accumulating components in `resolvedMemory` / `resolvedNetwork` /
`resolvedInstSet`, so the read path sees a field read — and that field is also what breaks the
`atDirect(uri(INSTSET))` → `MObj.<init>` → `fURI.big()` → `instset()` cycle (the short names are the instset's;
until 2027-01-01 `fURI.big()` asked `memory()`, and the cycle ran through it).

**Why it is shaped this way: the read path must never allocate.** Materializing a component constructs an `Obj`, whose
type check reads through the machine, which lands back in `read()`. That one constraint is what the memo fields and
the instance-seeded slots are for.

## Frames and the component union (nesting)

**The frame is the machine.** `push()` clones this machine into a **child** one label below it (`::a::` pushes
`::a::b::`; a label the parent's rec holds, a component's or `route`, is refused), makes it current (`CURRENT`,
a thread-local), gives it its own rec, and the parent's space routes it (ruling 15); `push(extension)` takes the child's
location from the extension. `pop()` restores the parent, drops its route and releases what the frame opened;
`move(extension)` unifies the two through the coefficient's sign (positive = descend, negative = ascend one step). A
`..` past the root is the anti-machine, the location's span -n after n steps (`::..` is `{-1}::`): fURI and
`Machine.Helper.locate` answer it, and `Helper.machineAddress` (push, move, pop) and `MachineSpace`'s read and write
refuse it, "%s refers to the anti-machine which exists in theory, but in practice does not." (ruling 18). A push
carrying a **host** names a **peer** — a network member with its own identity and lifetime, reached by dialing rather
than
descending — so `Extension.hasHost()` refuses it: a machine is a frame, a peer is not.

Nesting is **read-through via `previous`**, built at push time, one level per component:

| component | the child's level                                                                                                                                                                                                                           |
|-----------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| memory    | `MemoryUnion(this.memory())` — the child's own spaces over the enclosing memory's                                                                                                                                                           |
| instset   | `BasicInstSet(this.instset())` — the child's own declarations over the enclosing vocabulary                                                                                                                                                 |
| network   | `NetworkUnion()` — a fresh level, NOT a read-through: reach starts empty, knowledge is the one root roster (a child's `~::net/roster[/…]` is read, written and walked at the root's `::net/roster`), and the level's supervision is its own |

Reads go **through** (own first, then `previous`), writes reach only the own level, and a popped frame takes its own
spaces and imports with it: it can never close what it inherited. Release is structural, not bookkeeping.

**`BasicInstSet` is a union in two directions, not a binary chain.** Own structure over an *ordered list of imports*,
and that whole stack over the enclosing machine's ISA. Two things about how the imports are held:

* the rec records the **vids** (`reference`, in import order — so the membership is legible from mtron, and printing it
  never inlines a library), while the frame holds the sets **by object**; resolution reads the objects, so belonging
  to a machine does not depend on the address index;
* precedence is **per identity**, not per name: an inst or rewrite by its `tid`, a type or const by its `vid`. A nearer
  level wins that identity; a *different* identity under the same name is added alongside — which is why `plus` is a
  family rather than a slot. Import order breaks ties.

Writes reach only the own structure, which is what makes a shared library safe to import from many machines. And a
read of the vocabulary is a **schema query** — dom/rng admission down the refinement lattice, ranked
closest-to-the-token — reached through `Machine.read`: a caller reaching for `instset()` directly is an optimization of
that read, never the door. The door answers less: a read that names one family and a dom answers only the contracts
tied with the best, where `instset()` answers every contract the dom admits.

## Peer supervision — the network's index kept true

A failed link stays indexed while the supervisor redials it in place. Reaching the configured `retry` limit (five consecutive failed redials by default) withdraws the
endpoint from the peer map, its local prefix bindings, and the shared roster. The owner's hang-up retracts it immediately.
The close code cannot carry that distinction anyway: a metatron server shutting down closes its session cache before
it stops, so its clients see `1000` whether it is restarting or gone.

| piece                                   | what it does                                                                                                                                                                                                                                                                                                                                   |
|-----------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `Network.Link`                          | the protocol-neutral contract a client holding a live connection implements: `connected()` (local, no trip), `hungUp()` (its owner closed it — final), `redial()` (in place, bounded)                                                                                                                                                          |
| `NetworkSupervisor`                        | one per network level, in a static identity registry. `watch` comes from `Network.index` of a link; `release` from `Network.close()`, BEFORE the members are retracted. Every 500 ms, AS the level's machine: hung up → drop; connected → clear the schedule; down → redial on a virtual thread, 0.5 s doubling to 10 s, one attempt in flight |
| `Network.Helper.retract`                | the dual of `Helper.index`: the owner's `close()` drops the member whose client IS that object (identity, under the level's lock) from every supervised level and from the closing thread's current level, at once — the second for a client that is no link (`mcp_client`), which no supervisor watches                                       |
| `WebSocketRecClient`                    | the first `Link`: `reconnect()` + a bounded wait (`CONNECT_TIMEOUT_MS`, which also bounds the TCP connect). `reset()`'s own `closeBlocking()` lands in `close()` — recognized by the redialer thread, so it is not a hang-up. A redial that never opens does not replay `on_close`/`on_error`                                                  |
| `WebSocketRec.onClose` / `WebSocketObj` | a failed link `abandon`s its in-flight round trips (each answered with a fail at once) and keeps `ROUTED`, so the redialed connection does not wrap a second router; `awaitOpen` redials on demand                                                                                                                                             |

**Members are addresses (2026-10-21).** A member's key is the dial's own address as a path, one per surface
(`fURI.pathEncoding`: `ws://peer.local:8555/mtron?name=me` → `ws/peer/local/8555/mtron` — a legal path, every host
label its own segment and no dot in any, no `?q`, loopback aliases spelled `localhost`; it is `fURI.toPath()` of the
dial, the loopback alias spelled first), and the service it reaches is the `origin` field — wire dispatch
(`Network.Helper.isPeer`, `peerOf`) and `law_shard`'s routes match on that, never on the key. The network is its own
space, in the `dckrSpace` pattern: `BasicNetwork` extends `AbstractSpace<memSpace>` and keeps everything the level
knows in its store, an unregistered `memSpace` (its `sjvm`), at addresses RELATIVE to the level (`peer`, `listener`,
`roster`, `prefix`, `host`, `status`, `topology`, `supervisor`), so a network holds its state before it has a machine.
Each member
map is ONE entry keyed by its members' path encodings (`peer => [<ws/localhost/8555/mtron> => peer::T]`, the shape
`network::T` declares). `Machine.Helper.bootstrap()` sets the network's pattern to the branch `<location>net/#`,
and the machine's `MachineSpace`
hands it every address below the component, its raw reader included, so the uri tree (`<::net>.>>.>>`) walks the
level (the component itself, `<location>net`, is read live like any component); `BasicNetwork` takes the branch off,
and its own methods use the relative form. Its raw reader is the store's, and every read is derived from it once, by
`Space.Helper` (an interior node reads as its subtree, a member through its map's path key, literal keys first, and
inside a stored poly every key an address meets adds, as in `Rec.at`):
`*<::net/+>` hands out the maps with the other entries, `*<::net/peer>` is a read like any other, and
`*<::net/peer/ws/localhost/8555/mtron/origin>` walks a member through its map's path key.
Writes are intercepted on the way: a member is put into its map at its key LITERALLY (a key is an encoded origin, and
the web gateway's is the wildcard `http/#`) and only as a typed `peer::T`/`listener::T` — any other value at a member is
refused (a peer is constructed, not written); a noobj write retracts the member at exactly that key, else every member
a pattern matches (the bare map, or a pattern over the level: all of them), releasing what each held
(`Network.Helper.release`: a client hung up, a socket's routes withdrawn and the socket closed only by the level that
opened it), and a map left with no member is an absent field; `prefix` is the name table's door (the effective table in
its `//name` spelling on read; stripped, refused unmarked and inherited rows dropped on write). Exact and pattern writes
preserve the built-in `topology` method. Reading it collects directed adjacency rows for the owning frame and the live
named peers it can observe on the same stack. Everything else is the store's write. `Network.drop`, `index` and
`registerPrefix` all go through that door, so Java and
mtron retract and declare alike. An address naming a host is the authority dispatch (`Network.read`/`write`). `index`
keeps **no
two equivalent connections**: a fresh client at a held key closes the member there and takes its place, while indexing
the same client again is idempotent; `connect` still skips the dial when the surface is held. `drop(address)`
reads what the address names — a key that member, a wire uri with a route that surface, a bare authority every surface
of the service.

Three consumers read the link: `PlanInterpreter.shardTargets` plans only over `Network.Helper.online` peers (an outage
shrinks the fan-out), `Network.status` reports each dialed peer by its client's own `status` (a roster address is
`known`, never `down`), and `index`/`connect` treat a hung-up member as absent so a fresh dial is never handed a dead
peer. **Every client and server answers `status`** (2026-10-24): a bool, true while live, derived on read and never
stored — `Network.Helper.statusOf(live)` installs it, `Network.Helper.status(obj)` reads it (a `Link` without the
field answers `connected()`). ws: the socket is open; http: a bounded HEAD answers; loop: always; mcp_client: its
health check; mcp_server: its own dispatch answers a ping; `Listener` (every server): not closed. A `peer::T`
carries no transport: it is talked to with its client's `inst`, and a read never dials — construction connects.

Two Java-side facts the design depends on. `index`, `accept` and `drop` serialize the peer map's
read-modify-write on the level, and `drop` clears under the lock but closes outside it — closing a link is a
hang-up, and a hang-up comes back through `retract`. And `AbstractMachine.close()` now closes the network level the
machine OWNS (`network.machine() == this`): before, a pop discarded the child's listing and left its sockets open,
because `AbstractMachine.close()` overrides the `Machine.close()` that closed it. And `BootLoader.close()` runs
`NetworkSupervisor.closeAll()` after the root's close, so a frame that dialed and was never popped cannot keep a supervisor
ticking into whatever boots next in the JVM.

## How one evaluation flows

```
machine.apply(code, start)
  → Machine.current(this)                 // move this thread's perspective
  → push()                                 // a fresh frame
  → processor().code(compiler().apply(code).asCode()).apply(start)
  → pop()                                  // release the frame
```

`BasicMachine.of(...)` binds each of the five slots **as the component itself** — an instance needs nothing resolved,
which is what stopped the slots being deferred seeds; the accessors still tolerate a seed (`isInst()`/`isCall()` →
`apply()`).

Two different reads, and the distinction matters:

```
Machine.read(vid)         → align → relative uri (::a:::c read with ::a:: current) → network dispatch → data memory → instruction memory (only on a miss)
BasicMemory.read(vid)     → ~ resolution → alignPrefix → stack check → readAbsolute → small→big fallback
```

`Machine.read` is the language's one way in, and it asks **instruction memory** as its last source — guarded against
re-entry by `Machine.Helper.READING_INSTRUCTION_MEMORY`, because answering a schema query resolves the pattern's
dom/rng types and resolving a type is itself a read. It asks with the **declared** form (`readDeclared`): the tables,
and nothing more, because a fallback must not cause work. A member's `read` may do more than answer — a table space's
schema instset populated a table's schema on demand (a table's type is at its `?typeq` since 2026-12-06), which is right
for a *deliberate* read of that schema — and asking that from an
unrelated lookup walked into a catalog during a `tbleSpace`'s own construction and hit a database connection that was
not open yet. `AbstractInstSet` therefore keeps one private table read that both forms reach, so overriding either
cannot make the other re-enter it. `BasicMemory.read` is the address-space read, and it is where a
name becomes an address: `~` first, then the prefix alignment, the stack, and the space index — and a miss escalates
small→big.

`BasicMemory.readAbsolute` asks `findSpace(vid)`: the most specific space across the chain. When no space covers the
address the machine answers with **its own rec keys** (`at`, never `read` — a read would come straight back here and
re-enter), which is what makes `/` the root with no space mounted inside itself.

## The process and structure compilers

`Compiler.apply` delegates to its process compiler, whose default schedule is `parse → rewrite → resolve → type` over four overridable stage components:

- **parse** — `Parser` (default `mtronParser`, `mtron_parser::T`; the language seam — see below).
- **rewrite** — `Rewriter` (default `FixPointRewriter`, fixpoint over the rewrite rules). The rules' applied order —
  analysis rules (`*_analysis`) last, registration order otherwise — is derived once per vocabulary and cached against
  the rules themselves (`RULE_ORDERS`, keyed by rule identity *in order*), so a pass looks the order up instead of
  re-sorting what only a changed ISA could change.
- **resolve** — `Resolver` (default `ScoringResolver`; threads the type one inst at a time; generic binding runs inside
  per-candidate selection, so there is no separate binder).
- **type** — `Typer` (default `BasicTyper`, runtime type assertions).

`BasicCompiler` mounts a `BasicProcessCompiler` at `process` and a `BasicStructureCompiler` at `structure`.
A bare `compiler::[=>]` constructs both. `compiler::[process=>process::[rewriter=>fixpoint_rewriter::[max=>3]]]`
overrides the process rewriter.

`Cache`, the process compiler's `cache` slot, keeps the code each program text compiled to, so
`Machine.compile(String)` of a text it compiled before answers that code without parsing or rewriting it again, and
`Machine.evaluate(String)`, which runs what `Machine.compile(String)` compiles, runs it. A door
that receives a program's text hands the compiler that text, never a parse of its own: the console's executor, an mtron
ws frame, an mqtt `$eval` request, `eval_mtron` and `console_submit`. A compile is kept only when it touched no state
outside its text (`Cache.touch`: a space's read, a frame's variable, a peer's answer, a write, a type's constructor, and
a rewrite guard that asks its store, as a graph's labels, a table space's tables and a document store's collections
are). The codes hold while one `Cache.Version` holds: the same machine and stages by identity, the typer's check points,
the type graph's generation (its level's graph and every graph above it, `TypeGraph.previous`), and the versions of the machine's instset, memory, network and compiler
(`Component.version()`). A `?typeq` declaration moves the version of the memory level that holds its space. A frame's
change to its instruction set, memory, network or compiler leaves its parent's codes kept, but a write where a type is
resolved takes back the codes of every level that resolved it, as the levels' type graphs are one cache. A report
bound to the compile (`Report.current()`) and a reply read (`Obj.Helper.SELF_VID` bound) bypass it, and a sum is never
kept, so a decider policy set later decides it. A run is handed the kept code itself, so only a code whose arguments and
seeds are bools, ints, reals, strs, uris, types, noobj or codes it runs is kept (`Cache.keepable`): a write stores the
literal it is given, and an edit below it changes it in place. The cache also keeps each instruction name's declarations
(`Cache.instructions`, which the selector reads in place of `Machine.read`) while the machine, its type graph's
generation and the versions of its instruction set and memory are the ones they were read under. A pushed machine starts
with its parent's codes and declarations where they still hold for the parent (`Cache.warm`), and from then on each
machine keeps its own.

`BasicStructureCompiler` supplies the partitioner, assigner, referencer, and validator for read placement. The stages
pass ordered parts inside records. The partitioner produces logical read addresses, the assigner places them,
and the referencer derives owner-local addresses. The Java stages call the same instruction slots they expose
in mtron. The `/m/mach/struct` types describe the ordered parts and the lanes built from them.

The structure compiler's `decide(reference, reads, layouts)` compares one full scan of each named layout.
Each layout maps logical keys to stored subtree addresses. The scan fetches each distinct address once,
then projects the subtrees back onto their logical keys. The validator compares the requested relative
walks against the reference record. A per-candidate analyzer counts subtree reads. Among layouts that
preserve every sampled answer, the decision selects the fewest reads, keeping the first on a tie.
A failed subtree read is recorded under the candidate's `validation/errors` by address. A candidate with
a read error or a mismatch is ineligible. If all candidates are ineligible, the decision has no selection.

Write a stage directly to its slot, for example `route_assigner::[router=>hash(<//0>)].to(~::compiler/structure/assigner)`.
The installed compiler keeps its analyzer across that replacement. For private stages construct a separate
`structure::[assigner=>route_assigner::[router=>hash(<//0>)]]`. Configure `projection` on the partitioner,
`router` on the assigner, and `rewrite` on the referencer. The default projection reads the last segment of the value's vid.
The router receives the key anchored at the logical write address so it can use the space's matching route.
The rewrite receives the placed part and returns write code. `lower` applies these hooks to one value and
returns the program in a `code` field so callers can inspect it before execution. Supply a projection and a
destination root for a value with no vid. The processor executes the program through ordinary space writes.

`Parser` is where a **language is hosted**. Its contract is `Code apply(Obj source)`: read source text, emit
`code::T`. Because the three stages after it, the processor and the distributed runtime all take code, a parser that
emits mtron code *is* another language on metatron — no new instruction set, no new evaluator, no new type system;
wire it as `compiler::[process=>process::[parser=>my_parser::T]]`. mtron is a deliberate substrate for this (Turing complete, rich type
system, object-oriented and functional), so a new surface syntax lowers into a language worth lowering into rather
than into an IR. A language whose syntax is elaborate but whose semantics are mtron's is a parser and nothing else:
the default rewriter already runs on the code it produced. The stage is total over objs — an obj that is not a `str`
is not re-read, only lifted as it stands — so one compiler takes a program's text or its parsed obj; re-reading the
latter would parse a *rendering* and lose the vid and non-default tid. A grammar's own result is not always a code
(mtron reads `6.plus(1)` as code, `plus(1)` as a lone inst, and `5` as the int itself), so `Parser.Helper.toCode`
lifts all three: a code passes through, an inst becomes a one-inst code, anything else becomes a code that starts
with it. `Compiler.parse` is that delegation; the `code::T` assertion the schedule used to open with is now the
parser's contract.

`Resolver.apply` memoizes nested-code resolution keyed by the instructions a code holds (by identity, in order) with
its tid and vid, the runtime lhs type id, and the selector and binder (`RESOLVE_CACHE`), delegating to
`Resolver.Helper.resolveCode`. A rewrite that changes a chain in place changes its instructions, so the memo resolves it
again, and a code of the same instructions is answered the same resolution. A branch member rewritten in place still
compiles to the walk it was (open).

## The processor (monadic execution)

`Processor` is both an `mThread` and an `Obj`. `Processor.Helper` holds the runtime core that used to live on `Inst`:
`apply` (ask the selector for the instruction → `invoke`), `invoke` (noobj/domain guards, coefficient compression, range
check), `applyArgs` (computeArgs, binding an aligned instruction's operands into the lhs's type: `Inst.Alignment`). The
*resolution* is the selector's (`Selector.Helper.resolve`, which holds the `code_resolve`-gated dynamic escape), and the
processor knows nothing of fibered recs: on a bundle, the selector hands it the instruction the call refers to, which is
the bundle's own or the call's LIFT.

**Fibered recs** (`FiberedRec`, `MFiberedRec`). A BUNDLE is a `rec` of a declaration whose bracket names the slots
that may be fibers (`rec[role,mount]::T[?[…,role=>ninja::T]]@person`); the value's bracket names the ones that are
(`person[role]`, `[,]` none, no bracket all), `Type#fibers`, and the declaration's shape types them, `Type#recFibers`
through `Type.Helper.fiberType`, a slot it leaves untyped being typed by its value at run time. A bracket names slots,
never types: `Type.Helper.validatePoly` refuses an entry that is no declared slot nor a path below one.
`FiberedRec.Helper.resolve` decides what a call on a bundle refers to: an instruction about the
bundle ITSELF — a typer (`as`, `type`, `vid`, `tid`), a generic domain, the rec form, or the bundle's own name
(`FiberedRec.Helper.applicable` with `bundle=true`) — is the bundle's and runs on it alone, as on any rec; any other
is LIFTED, an instruction from the bundle whose function, `FiberedRec#lift`, runs the call on every fiber it is about
and writes each result back at its fiber, so `person[age]::[name=>'marko',age=>29].plus(1)` answers
`person[age]::[name=>'marko',age=>30]`. The lift carries the CALL, unbound, and each fiber resolves it against the
object it holds, so fibers of different types each run their own overload (one level deep: a bundle at a fiber is
applied to as itself). The compiler asks the same question of the type it resolves against:
`Resolver.Helper.resolveCode` passes every binding through `FiberedRec.Helper.resolve(Type, …)`, so a call a
bundle's type binds through one fiber compiles to the lift, never to that fiber's overload. `applicable` with
`bundle=false` says whether the call is about that
fiber: a base-typed domain reaches a fiber of that form, a named one the fiber whose own type IDENTITY is that name
(`fight?dom=ninja`), a structural one a fiber whose own value is shaped like it. The wrapper is acceptable where a
fiber's type is expected (the fiber check at the top of `Type.test` and `Obj.Helper.testObjs`), which is type
acceptance and not identity, so that rule is not consulted for dispatch. A fiber the call is not about is left as it
is; a `fail::` from a fiber it DID apply to propagates. A call that CHANGES a fiber's type is a PROJECTION: `lift`
answers the instruction's results, summed, rather than the bundle (`fight: ninja => str` answers the str). The type
is the one the replaced value had, compared one copy at a time (a count is no type), and it is asked of the fiber,
never of the rebuilt bundle, since a bundle also passes as any of its fibers' types; one changed fiber projects the
whole call. A call that changes only counts lifts, one bundle for each combination of its fibers' answers, so a lifted
filter is a conjunction; only one bundle at one copy keeps the address the bundle was read with, so several bundles
write nothing back. A range written on a call that reaches the bundle unbound decides: the bundle's type lifts, any
other projects, its answers held to that range; a call bound before it reached the bundle carries its overload's
range, which decides nothing. `FiberedRec.Helper.lift` puts the call's point on the lift, which copies the whole
bundle, and the fibers take the call without it; a spanned call stays unbound when it compiles, so `Inst#apply` walks
its runs and each run resolves to a lift of its own. A lift's instruction takes any obj (`#` to `#{*}`), so a stream
of several types still lifts member by member. What it answers on a bundle's type is
`FiberedRec.Helper.range`, asked of each fiber's type as the lift asks each fiber's value: the bundle's type counted by
the product of the counts the fibers' overloads answer, or, for a projection, the written range, else the answers'
common type, counted by their sum. `Resolver.Helper.resolveCode` types the call after a lift by it. It is null, and
the next call meets the lift's `#{*}`, where only the run time knows: an overload that declares no range, one whose
range is wider than its fiber's type of the same form, a fiber that may be absent (`Type.Helper.optional`).
`MFiberedRec.fiberedRec(rec)` wraps a bundle's fields without a copy, a check or a write.

A fiber's keys are the bundle's (Marko, 2026-12-15), and the rule lives at the `at()` boundary, never in an
instruction: `MRec` overrides `at`, `atDirect` and the write `at(key, value, operation)`, and on a rec whose type is a
bundle they go to `FiberedRec.Helper.read` and `write`. The type decides, since a space read reassembles a bundle as a
plain `MRec`: each instance keeps its last answer of `FiberedRec.Helper.isBundle` for its tid and the type graph's
generation, so a redeclared type is asked again, and a type that cannot be determined is no bundle's. It is one
level, and every key is asked: a read asks the key at the bundle's own level and of each poly a fiber holds at that
poly's own level (`Rec.Helper.atToggle`, as the lift reads a fiber), so a fiber that is a bundle answers its own fields,
and sums the answers; past the key's first step a value answers as itself. A write lands in each rec a fiber holds that
holds the key, written anew at its own level, and at the bundle's own key when the bundle holds it or no fiber takes
it; a fiber the lift never writes back (`FiberedRec.Helper.writtenBack`: a pattern or a namespace) takes no write.
`Poly.Helper.updatePolyRecursion` sends a bundle to `updateBundleRecursion`, which gives each rec a fiber holds the
rules for the keys it holds and the bundle's own fields the rest, running the plain update at each level, and
`updateRecRecursion` reads a path rule as the nested rule it spells (`nestedRules`). A type, and a rec pattern in
`Rec.test`, judge the bundle's own fields: `FiberedRec.Helper.own` is a plain `REC` view with no vid, since an obj
built at an address is written there.

A slot is a bracket entry, `{point}slot{span}`, so its point is the fURI's `s()` and its span its `p()`. `Type#fibers`
drops a slot named at `{0}`, and a bracket that names no slot at a nonzero point keeps every declared one;
`Type.Helper.testFibration` holds a slot's point as the mass it carries (`Obj.Helper.copies`), and takes a spanned or
branched slot as a walk. `FiberedRec.Helper.places` names a slot's places: its one path, or for a span or a branch the
walk of `fURI#branches`' words from power 0 (the bundle) one step past each place it reached, each step at a rec's own
level, halting where no rec holds a further step. A negative power is the converse: `holder` retracts the value's
address (the vid an anchored read keeps, `@`, where `*` answers an anonymous copy) by a word of the slot and reads it
with `Machine.read`, so it halts where the address ends in no word or there is none; a holder is read and never
written. `read` reads the key at every place; `reach` lists what a slot
reaches for routing, and `moved` gathers the places of all the slots a write or an update takes into one tree of paths
(`Paths`) and rebuilds the fields along it once, a rec at its own level and a lst at its index. The lift and its
compile-time type (`FiberedRec.Helper.range`) leave a spanned or branched slot out for now.

The default processor is **`SwarmProcessor`** (extends `VirtualThread`, implements `MonadProcessor`), a monadic step
loop over three queues stored in its rec:

- `run` — the active monad queue (`ListMonad`).
- `barrier` — monads parked at a gather/barrier.
- `halted` — collected results, the live view of a run; the run's answer, the halted objects, becomes the
  computer's `rhs` when the run ends.

A **`StatefulMonad`** is a four-tuple `[obj, inst, state, code]` carried as an `Lst`; `apply()` feeds the inst's
`monad_in` lens to `Processor.Helper.apply`, then `next()` walks to the successor inst. `Monad` itself is the minimal
`obj`/`inst` interface with `halted`/`dead`/`zombie` states. `RunningMonads` is an inst-indexed running set (a
coefficient-summing view), and `ListMonad` the list-backed queue.

## Threads

`mThread` is the unified lifecycle contract (`stop`/`pause`/`resume`/`yield`/`state`/`runtime`/`apply`/`applyAsync`/
`await`/`future`). `stop`, `pause`, `resume` and `yield` only ask (Marko, 2026-12-09): `AbstractThread` keeps the asks
and the acknowledged state in Java fields, never in its rec, and the thread changes its state when it does what was
asked, at a cycle boundary or in the rest between cycles. `await(millis)` waits for the acknowledged stop and answers
the `rhs`, the rec's one result field (projected as `thread>>rhs`; no Java accessor). `AbstractThread` runs the one
task loop (`createTask`, final) over an overridable `cycle()` and hands async work to `ThreadExecutor`;
`VirtualThread` and `CoreThread` are the two concrete platform strategies. A worker publishes where it ended via
`receivedPerspective()`.

`ComputerPlan` reads resolved instruction forms, domain and range coefficients, and monad access.
`RawComputer` passes objs directly through a stateless scalar chain. `SingleComputer` advances one monad at a time
and keeps local scatter continuations in encounter order. `BasicSwarmComputer` schedules monads together for gathers
and reductions. A profiled evaluation keeps the computer its plan names: every computer records its steps' monad flow
and per-instruction probes through `Processor.Helper`, and a raw run, which moves to its next step by index, records no
`apply/next`. While `BasicSwarmProcessor`'s analyzer's `profile` names a uri, it mints each evaluation under the one
analyzer kept there: the first mint after the setting is written reads the uri, writes a new analyzer there when it
holds nothing, and lets the address claim it, so no computer holds it. Prepared nested arguments can run inside the calling computer. Within one
evaluation, a call the compiler left unresolved reuses its runtime selection for later inputs of the same type ID
when only that ID decides it: a mono or a rel of two monos, and candidates whose domains are base types or generics
without a predicate, constructor or structural ID.
`ThreadExecutor`'s `stop` list is a bounded history (`FIFOLst`, Marko 2026-11-25): the newest 100 ended threads whose
vid was minted, and every named one (`AbstractThread.named()`: made with its vid). A minted thread dropped from it is
deleted at its vid, and so is its doc, which holds the thread (`QCollection.docDrop`).

## Bootstrap and the type hierarchy

`machInstSet.setup()` registers the whole `machine::T` family under `/m/mach/component/…` — `processor::T`,
`monad_processor::T`, `swarm_processor::T`, `compiler::T` (with its `BasicCompiler` constructor, so
`compiler::[process=>process::[=>],structure=>structure::[=>]]` mints one), the parser family (`parser::T`,
`mtron_parser::T`), the rewriter/resolver/typer families,
`memory::T`, `network::T`, and `machine::T` (its five components and the optional integer `parent`, the
spawning process ID on a peer root). The
default machine lives at `/sys/mach/default` (a `const` built by `BasicMachine.of`). `sum_gather` — the rewrite that
turns a monoidic reducer into a distributed gather over `/usr/compute` peers — lives here too.

## Load-bearing invariants (keep these if you simplify)

- **The read path must never allocate.** Constructing an `Obj` resolves a type through a read, which recurses into
  `read()`. That single constraint explains the instance-seeded slots, the eager seeding in constructors, and the
  `resolvedMemory` / `resolvedNetwork` / `resolvedInstSet` memo fields. Any simplification must preserve it.
- **A component slot holds the component itself** — `BasicMachine.of` binds all five as instances. The accessors still
  apply a deferred seed if one is present (`isInst()`/`isCall()` → `apply()`), and `instset()` is strict: an `InstSet`
  in the slot, else a fresh `BasicInstSet` (an mtron type check rejects a seeded `BasicInstSet`).
- **`Machine.read` is the one way in**: network → data memory → instruction memory, the last only on a miss, and never
  re-entered from inside an ISA read.
- **An ISA is a member by object, not by address.** `refer` holds the ISA itself beside the vid recorded in the rec,
  so membership and resolution need no address index. The index entry (an ISA also being a space) is the separate half
  that is slated to go: an instruction set is vocabulary, not a place.
- **`ComponentUnion.previous()` is a rec entry (`>>previous`), never a Java field, and never `Obj.orElse`.** The parent
  fallback must be lazy — `orElse` evaluates the parent unconditionally on every hit.
- **Never write a roster under `/sys/mach`.** The machine claims that address and `AbstractSpace`'s default writer is a
  no-op, so writes there are silently dropped. The roster lives at `::net/roster`.
- **`push()` must mint a child, not the parent.** Use the 3-arg `clone` — `selfVID` *pins* an already-set vid, so a
  2-arg clone would silently keep the parent's address.
- **A machine's own addresses are its space's** (`MachineSpace`, `{::a::#,::a::#/#}`, reached through its ancestors'
  route tables; Marko, 2026-11-05: "necessary and sufficient"): the machine at its location, a component at its part,
  `~/sys` and the machine's data.
  There is no lookup beside memory's: `BasicMemory.read`/`write` route an address to the most specific space that
  covers it (`readAbsolute`/`writeAbsolute`) — which is why a bulk wildcard write reaches the space it names rather
  than the argument stack — and a covering space's answer is final, empty or not. The machine-key fallback
  (`machine.at(…)`) answers only where no space covers. A more specific space still gains its own addresses.
- **`~/sys` is in the machine's space's own store** (Marko, 2026-10-25: "sys/# simply go into MachineSpace"), with
  the q-procs the machine's addresses speak (docq, decq, subq, incrq, mimeq, lockq). A closing root REMOVES its space
  with memory's other spaces and never closes its values: the system thread's executor lives in `~/sys`, and closing
  it from one of its own threads waits on itself forever (memory's `removeSpace` only logs "closed space"). Code that
  re-reads an obj at its own vid reads `Machine.current().memory()` directly: `Machine.read` would ask the network and
  scan instruction memory on a miss. The space hands a write below the network to it and folds writes to the memory,
  the compiler and the processor into those components; the instset takes its table doors, and reaches a member
  instruction set's analyzer at that set's path (`~::instset/m/math/analyzer`, `MachineSpace.holder`). A part is read and written
  where it is mounted, never in the store, which holds the machine's data alone. The machine itself answers live at its
  vid: a stored copy goes stale (a pushed child's kept its parent's processor). `push` routes each child in its parent's
  space: the `route`
  rec, keyed by the child's location, holds an opaque `instLambda` whose body answers the child's space (ruling 15,
  Marko 2026-12-05: "a direct Java pointer to the MachineSpace"). Memory's `findSpace` follows the routes down from
  the space in its index (`MachineSpace.spaceFor`), which is what `move` reads; `pop` drops the route while it is its
  own (`unroute`: a location pushed again routes the newer machine). A push from a frame no route reaches is refused
  before anything is minted. Where no
  machine stands, a write fails without being filed (a popped frame's own fails would come straight back) and a read
  answers `noobj`. An address with a scheme or a host is no machine's part (`ws://peer/sys/…` is the peer's), and a
  query on the machine or a component (`~::proc?docq`) goes through the space's q-procs. When a field has no
  documentation at its address, `MachineSpace` looks up the field in the enclosing type's `?docq` args.
  For example, `*::parent?docq` uses the description declared by `TypeBuilder.DocArg` in `*machine?docq`.
  `~/sys` is a holding
  area: its parts are expected to move into the components.
- **Fails are filed in the processor** (Marko, 2026-11-04), through the machine's space's `incrq`: a fail raised outside
  any
  evaluation at `~::proc/fail/_?incrq`, and an evaluation's at `~::proc/comp/<n>/fail/_?incrq`, under the
  computer that ran it. The processor indexes its computers by number (`comp => [<n> => computer::[…]]`): a
  computer is written at `~::proc/comp/<n>` when it is minted, and that write is the indexing. So the
  processor is per machine: `push()` mints the child's own, of its parent's architecture, beside its memory, ISA and
  network levels. The index is a bounded history (`FIFORec`, Marko 2026-11-25): every running computer and the newest
  100 of the rest, a computer minted and not yet started among them. Every newly minted computer increments its
  type's counter at `~::proc/analyzer/analysis/computer/<name>/count`.

## Migration state (why it reads as two systems at once)

The Router→Machine migration is **not finished**. `Router.java` is deleted, but its scaffolding remains:

- `stackSpace` (`+/#`) still exists and is still seeded into the root memory; a board task is open to remove it.
- `Memory.ARG_STACK` (`argFrames`) is marked **temporary** — the old per-instruction arg stack, moved into `Memory`
  so `Router` could be deleted; it is meant to fold into the frame chain.
- `ExecutionStack` still wraps reads/writes and instruction apply.

Any cleanup that lands these two (drop `stackSpace`, fold `argFrames` into the frame chain) removes the "two scoping
mechanisms at once" ambiguity that is the main source of the current complexity.

---

## Post-refactor note — `Frame` class gutted (2026-10-08)

The `Frame` class (and the `FRAMES` address index) was removed in favor of `ThreadLocal<Machine>` (`CURRENT`) as the
frame. Verdict: a good simplification — the frame *is* the machine (the vid encodes nesting, `push()`/`pop()` move the
cursor), and `CURRENT` is a faithful "walk up" pointer.

But `Frame` was carrying three responsibilities that must be rehomed, not deleted:

1. **Per-frame, lazily-materialized union views — rehomed, and the premise behind it has since changed.** The views
   live in per-instance Java state: `resolvedMemory` / `resolvedNetwork` / `resolvedInstSet` on `AbstractMachine` —
   **not** "old artifacts". The reason is no longer a shared rec map (`push()` now clones with `null`, so the child
   owns its own map — see the 2026-10-12 note below); it is that a slot may hold a deferred seed and the read path
   must not allocate. (Removing `resolvedMemory` re-introduced a `StackOverflowError`: `memory()` →
   `atDirect(uri(MEM))` →
   `uri(MEM)` → `MObj.<init>` → `fURI.big()` → `memory()`. The field memoizes the slot and breaks that cycle.)

2. **The enclosing frame.** `push()` binds `Machine.parent()` to the enclosing machine. A machine without an
   enclosing frame returns `null` from this accessor. Each machine's address also encodes its ancestry.

3. **The downward/address index (`FRAMES`) — rehomed into memory, and stronger than the map was.** `push()` registers
   the child rec in the **root's** space (`Machine.root().memory().write(childVID, child)`), so `read(childVID)` from
   *any* machine reaches the child — a sibling at any depth, not just the parent — while the child's data stays in its
   own infra, so isolation holds.

The invariant to keep: **the read path must never allocate, and component slots are templates.** `memory()` (and
`network()`, `instset()`) must stay a field read on the read path, never
`atDirect(uri(MEM))`, which constructs a `Uri` and re-enters `read()` through `big()`.

Net: keep the gutting of `Frame`, but rehome the three responsibilities explicitly — union views → per-instance
`resolved*` fields, parent link → wired at `push()` with address arithmetic as the other path, cross-frame lookup →
memory's space index. That makes the simplification *cleaner* than the original, not just smaller.

---

## Instruction memory and the read path (2026-10-12)

The components became **machine-scoped instances** rather than per-frame views, and instruction memory took its place
in the read path:

* **`Machine.read` reads instruction memory.** Its sources are `network` (authority dispatch) → `memory` (data memory:
  spaces, instances, and the routing tables) → **`instset`**, the last only on a miss. The hop is guarded by
  `Machine.Helper.READING_INSTRUCTION_MEMORY`, because answering a schema query resolves the pattern's dom/rng types
  and resolving a type is itself a read — without the guard the hop re-entered itself until the stack died (measured:
  seven `StackOverflowError`s in `MachPushTest`). A read made *from inside* an ISA read is a data read.
* **A short name is resolved by the machine's instset.** An ISA's tables are keyed by the full address, so the instset
  read asks `Machine.current().instset().big(pattern)` to turn `plus` into `/m/inst/plus` first. The short names are
  kept with the instruction sets whose imports register them; data memory renames no address.
* **`push()` gives the child its own rec and its own component levels.** `clone(null, …)` keeps the child's own map —
  while the map was shared, an address read of a slot (`*</xyz/instset`) reported the *enclosing* machine's component
  while the accessor reported the child's: the same slot disagreeing with itself. The child's memory is
  `MemoryUnion(this.memory())` and its ISA is `BasicInstSet(this.instset())`, both written straight into the child's
  rec (`jvm().put`), because a rec write on a machine rec fails its own type check.
* **`BasicInstSet.refer` holds the ISA by object** beside the vid recorded in the rec, so a member resolves without
  the address index — and a machine can hold a member that is **not** one of its spaces (`InstSetUnionReadTest`).

## Instruction sets live in the instset, not memory (2026-10-25)

Marko: "Instsets shouldn't be in Memory as spaces (though they are spaces). They should be in InstSet only. This will
really clean up Memory and put items where they should logically be -- Network related objs in Network, InstSets in
InstSet, and data spaces in Memory."

* **Memory's index holds data spaces only.**
    - `InstSet.mount` refers the ISA into `Machine.current().instset()`, and adds its sugars.
    - `BasicMemory.addSpace` sends an `InstSet` there and never indexes it. No database space mounts a schema
      instset any more: a collection's type is at its `?typeq`.
    - The import probe checks `instset().members()`.
    - `memory().spaces()` lists no instruction set.
* **Memory's LOOKUP still routes an ISA's addresses.** `BasicMemory.findSpace`/`hasSpaceFor`/`getSpace` weigh the
  libraries this level's machine mounted (`BasicInstSet.ownLibraries()`) against the level's data spaces, by
  `Memory.mostSpecific`.
    - "The most specific gains the write": `/m/math/cat/…` → `/m/math/cat`, `/m/math/…` → `/m/math`, the rest of
      `/m/…` → `/m`.
    - A data space more specific than an ISA keeps its addresses.
    - Everything memory does around the contest applies unchanged: prefix and coefficient alignment, the stack first for
      a short name, the `big()` retry, type-graph invalidation, the ISA's own q-procs (`?docq`).
    - An ISA is weighed at the memory level of the frame that mounted it, as it was once indexed there, so a child does
      not claim its parent's libraries ahead of the parent's own data spaces.
    - A library is an ISA with a vid and a real path (`BasicInstSet.isLibrary`). A frame's own level (a
      `ComponentUnion`) and an ISA whose pattern is everything (`#`, `/#`) are pure vocabulary, read through the union
      fallback.
* **Unmounting** (`memory().removeSpace(vid)`) un-routes an ISA (`BasicInstSet.unroute`) but keeps it a member, which
  is what removing it from the index used to do. A re-mount routes it again.
* **The vocabulary's pattern is the members' "lowest common denominator"** (Marko: "thus /m/#").
    - `BasicInstSet.refer` writes the deepest path every referred ISA's pattern lies beneath.
    - A level that refers nothing reports its enclosing machine's.
* **Inherited references resolve through the enclosing levels** (`BasicInstSet.resolve`), not memory's index.
* **Code enumerating instruction sets asks `instset().members()`**, never `memory().spaces()` (`catInstSetTest`).
* `~/sys` yields to a deeper claimant named by memory's lookup (`MachineSpace.yields`), an ISA included.
* **The registration — an ISA also being a space — is the last artifact of that era.** Removing it is blocked on three
  measured things: migration writes that find the owning ISA by address, spaces that must decline a vid they cannot
  interpret instead of throwing, and documentation ownership, which resolves the owning space through the address index
  (with the registration gone a setup goes from ~0.1s to ~4.2s; a 13-test class went from 4.0s to 200.5s). The
  mtron-side doc, `mach-instset-mtron.md`, carries the same list from the language's side.
