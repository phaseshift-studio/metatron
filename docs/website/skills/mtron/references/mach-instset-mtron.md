---
name: mach-instset
description: |
  The machine instruction set at `/m/mach`. A machine is a `rec::T` of five components — instruction set, compiler,
  memory, network, processor — three of which are prefixed (a name table resolved by nearest declaration). Machines nest
  as frames (`push`, `move`, `pop`, and `push_pop` for a frame that lasts one call); work reaches another process by
  shipping code to a peer.
---

# mach instruction set (`/m/mach`)

A **machine** is the unit of process: every evaluation runs in one, and `::` is the root machine. `machine::T`
(`/m/mach/machine`, a `rec::T`) has five optional component slots, each a part of the machine's location (`::a::proc`
is the processor of the machine at `::a::`):

| slot       | type           | holds                                                                 |
|------------|----------------|-----------------------------------------------------------------------|
| `instset`  | `instset::T`   | the visible vocabulary: types, instructions, rewrites, sugars         |
| `compiler` | `compiler::T`  | the map from source to `code::T`                                      |
| `mem`      | `memory::T`    | the address space: relative bindings and the index of absolute spaces |
| `net`      | `network::T`   | reach (peers), presence (listeners) and names (prefixes)              |
| `proc`     | `processor::T` | the runtime that executes `code::T`                                   |

A spawned peer's root machine also holds `{?}parent => int::T`. Read `*::parent` for the process ID of the JVM
that spawned the peer. An independently started root and a pushed frame have no PID of their own in this slot.
Use `<~..>` to reach the enclosing machine in the tree. The data address `::/parent` remains independently writable.

## components

Each component slot holds a `component::T` (`/m/mach/component`), a `rec::T`. A component is reached by its accessor, by the
machine rec's slot, by `~::<slot>` and by `<location><slot>` (`::a::proc`); the four views answer one object.

A machine's parts are its **mounts**, each naming a resource as an authority names a host. The machine mounts its
components and its pattern itself, and push and pop write its route table (`~::route`). The machine reserves the read-only
label `parent` even when the PID is absent. A write at any other label mounts its obj in the machine's space.
`noobj` unmounts it, and a write below the label goes into what is mounted there:
a rec takes a path (a rec written at a branch below the label, `~::notes/meta/`, merges into it), a lst its cells, a
space its own write. Below a label where nothing is mounted a write fails
(`machine ::a:: has nothing mounted at ::a::notes`), while data, past the `/`, is pure address and a write creates it. A
component takes only what it models: `~::net/x` is the network's, and the instset is written at its table doors,
`~::instset/<table>/<name>`.

```mtron
mtron> push(~::mounts::)
mtron> ~::notes -> [topic=>'rings',meta=>[year=>1859]]
==>[topic=>'rings',meta=>[year=>1859]]
mtron> ~::notes/topic -> 'spans'
==>'spans'
mtron> ~::notes/meta/ -> [month=>11]
==>[month=>11]
mtron> *~::notes
==>[topic=>'spans',
    meta=>[year=>1859,month=>11]]
mtron> pop()
```
`push` gives each component its own semantics, and a child starts with none of its parent's other mounts:

| slot             | in a pushed child                                                                           |
|------------------|---------------------------------------------------------------------------------------------|
| `mem`, `instset` | a level over the parent's: the parent's later writes read through, the child's stay its own |
| `net`            | a level of its own: peers and listeners are not inherited; names inherit by shadowing       |
| `proc`           | a fresh processor of the parent's architecture, with its own computers and fail stacks      |
| `compiler`       | a deep clone of the parent's at the push: a later write on either side stays on that side   |

Each component answers `version()`, a number that moves whenever the component changes what it is to its machine and
never while it is only used: the instruction set when a type, instruction or rewrite is declared, a set is imported or a
name is bound or unbound, the memory when a space is mounted or a `?typeq` declared, the network when a prefix is
written or a
listener or a named peer joins or leaves, and the compiler when a stage or a check point is written. A pushed machine's
instruction set and memory answer the larger of their own version and their parent's, and its network the larger of its
own and its parent's prefix table's (its peers and listeners are its own), so a change above moves them and a change
below moves nothing above. A version is compared for equality: the compile cache keeps a code while the versions it was
compiled under hold ([compiler](compiler-mtron.md)).

```mtron
mtron> *~::instset.version().gt(0)
==>true
```
Three tables of names, two of them the instset's, resolve by one rule: the nearest declaration wins.

| table              | a name denotes                               | example                                   |
|--------------------|----------------------------------------------|-------------------------------------------|
| `instset/prefix`   | a scheme alias for an instruction set's root | `math:cos` → `/m/math/inst/cos`           |
| `instset/redirect` | a big uri                                    | `cos` → `/m/inst/cos`                     |
| `net/prefix`       | an authority                                 | `//ginger/a` → `ws://ginger.local:8555/a` |

A table is an address (`~::net/prefix`, `~::instset/redirect`); declaring and withdrawing a name are writes to it, a
small uri's at its row (`~::instset/redirect/<small>`), never the whole table. A declaration shadows an enclosing one
until `pop`. An address carrying a host is aligned against the network's names, a scheme-less address against the
instset's prefixes, and the instset's small uris are consulted by its resolver; the three slots are disjoint, so the
order is unobservable.

A small uri's row is the big uris it may denote, `uri{*}`, led by the one it resolves to: two imported schemas that
name their types alike (modern's and crew's `person/prop`) give the small uri two big uris. The row reads at
`~::instset/redirect/<small>` and as `*~::instset/redirect>><small>`. A write there replaces the small uri's big uris
with a uri or a lst of uris, and `-> noobj` unbinds the small uri. A pushed machine's row lists its own big uris, then
its parent's.

Which big uri a small uri resolves to is a precedence of instruction sets, not of small uris. `~::instset/precedence`
is a lst of instruction-set URIs, and a small uri resolves to its big uri under the first one listed, a big uri of the
core instruction set (`/m`) before any. After `<::instset/precedence> -> [/tp3/modern,/tp3/crew]`, `V` is modern's, and
`@::instset/precedence.rot(1)` makes it crew's. Where the precedence lists none of a small uri's big uris, or no level
writes one, the small uri resolves as it always has: the `/m` big uri first, then the shortest path, then the text. A
pushed machine reads its parent's precedence until it writes its own, and `-> noobj` withdraws its own.
`~::instset/redirect_version` is the version counter of the small uris and the precedence: every write to either moves
it, so a reader holding a copy of the table compares it to know the copy is stale. No machine takes a write there.

## instset (instruction memory)

```mtron
mtron> */m/instset?docq
==>docs::[obj=>/m/instset::T,
          dom=>'an extension of space with structural requirements regardin...',
          rng=>'creates the instset and registers it with the global router',
          args=>[
           {?}pattern=>"the address region the instset answers for (a union's: the ...",
           {?}const=>'constants used across the instset',
           {?}type=>'types used to structure objs of the instset',
           {?}inst=>'instructions associated with the types of the instset',
           {?}rewrite=>'code<=code instructions that capture the algebraic equaliti...',
           {?}sugar=>'custom instruction syntax sugars given to the parser',
           {?}reference=>'the referred instsets by vid, in import order (earlier take...',
           {?}prefix=>'short scheme => the vid it denotes, as import(/m/math, math...',
           {?}redirect=>'small uri => the big uris it may denote, uri{*}, the one it...',
           {?}redirect_version=>'the version counter of the small uris and the precedence: e...',
           ...(1 more)],
          desc=>'an aggregate of consts, types, insts, rewrites, and sugars ...']
```
`instset` is a frame's visible vocabulary, the union of

1. the frame's own `type`, `inst`, `rewrite` and `sugar` entries;
2. `reference`, an ordered list of the vids of the sets it imported, held by reference, never copied;
3. `previous`, the enclosing machine's instset, read lazily, so an import the parent makes later is visible.

Resolution is own-first; among the references, import order is precedence. An instruction set is a `space::T` by type
but belongs to a machine by membership only: memory refers an instruction set handed to it into the instset and never
enters it in the address index (Marko, 2026-10-25), and an address under an instruction set is routed to it by the
lookup that weighs the machine's libraries against its data spaces.

### the table doors

Each table is read and written at `~::instset/<table>/<name>`, $\mathit{table} \in \{$`rewrite`, `inst`, `type`,
`const`$\}$. A read answers the frame's live, effective table. A write declares a **difference** in the frame's own
level: an entry replaces this level's entry of the same identity, an inherited entry written back adds nothing, and
`noobj` clears this level's entries of that name. The entry's own name must match the door's. Identity is the
schema's: an instruction or a rewrite by its tid, a type or a const by its vid.

```mtron
mtron> *~::instset/type/int.vid()
==>/m/int
```
A literal instruction is written blocked, `addr -> |inst`; one an expression computes is written with `to()`, which
writes the obj flowing in. A rewrite is thereby switched off in one frame:

```mtron
push(~::rules::)
*~::instset/rewrite/law_absorbing.inactive().to(~::instset/rewrite/law_absorbing)
pop()
```

### a read

A read of the vocabulary walks the whole union — own entries, the references in import order, the enclosing frame —
and collects candidates per identity: an identity a nearer level answered is shadowed, and a new identity is added
alongside, so `plus` is a family rather than a slot.

A read is a query, and its dom/rng are type constraints. A candidate $c$ is admitted by a query domain $d$ iff
$d \preceq \mathrm{dom}(c)$, where $\preceq$ is refinement: `*plus?nat<=nat` answers the `int` contract, since
$\mathit{nat} \preceq \mathit{int} \preceq \#$, while `*plus` answers the family. A query that names one instruction
and a domain ranks its candidates over the whole union (an exact range first, then distance along the refinement path,
on the domain and then the range) and answers the winners alone: `*as?datetime<=uri` answers datetime's cast, and uri's
own `as?uri<=uri`, which datetime's path admits, is outranked and not answered. A patterned name (`*/m/inst/+?dom=int`)
reads every family, and a ranking is one family's, so it is answered whole. A short name is resolved by the machine's
instset (`plus` → `/m/inst/plus`, its short names at `::instset/redirect`), after which instruction memory responds at the
address.

<!-- figure source: assets/tikz/mach-instset.tex — white ink on transparent (the site theme is dark); edit there, re-render with the tikz MCP server, drop the PNG in assets/ -->
<img src="../assets/mach-instset.png" alt="one machine, two memories, one read, drawn as two boxes headed by their types, memory::T and instset::T. An instruction set joins the machine twice: the machine::T vertex sends membership (solid) into instset::T and registration (dashed) into memory::T. memory::T does two things, one row each — a value at an address (/usr/marko/age, value, 29) and a route (the name plus, route, the address /m/inst/plus) — and a dotted line carries that same address across the gap into instset::T. There the query ?nat<=nat admits the int contract (drawn solid) while the address's other candidates, real and str, sit dotted inside a group bracket labeled off nat's path, because the query's domain only reaches down nat's path. Beneath both boxes one read runs — mtron's *id, then network, then memory, then instset (on a miss) — with dotted lines tying each hop to the box it asks." width="100%" style="margin:0.3em 0 0 0"/>

## compiler

```mtron
mtron> */m/mach/component/compiler?docq
==>docs::[obj=>compiler::T,
          args=>[
           {?}analyzer=>'lifetime process and structure statistics at ~::compiler/an...',
           {?}process=>'compiles source to code',
           {?}structure=>'arranges reads and lowers writes',
           {?}decider=>'compares candidate arrangements and process code'],
          desc=>"the machine's process and structure compilers",
          example=>[
           'compiler::[=>]',
           'compiler::[process=>process::[rewriter=>identity_rewriter::...']]
```
`compiler::T` holds a `process::T` and a `structure::T`. The process compiler composes four optional stages, each a rec
entry with a default, each handed the whole output of the last:

$$\mathrm{compile} = \mathrm{type} \circ \mathrm{resolve} \circ \mathrm{rewrite} \circ \mathrm{parse}$$

<!-- figure source: assets/tikz/mach-stages.tex — white ink on transparent (the site theme is dark); edit there, re-render with the tikz MCP server, drop the PNG in assets/ -->
<img src="../assets/mach-stages.png" alt="the compiler's four stages, and the processor that runs what they produce" width="100%" style="margin:0.3em 0 0 0"/>

| stage   | key        | default                | settles                                         |
|---------|------------|------------------------|-------------------------------------------------|
| parse   | `parser`   | `mtron_parser::T`      | the obj the source denotes, hence the language  |
| rewrite | `rewriter` | `fixpoint_rewriter::T` | the instruction chain, before any type is known |
| resolve | `resolver` | `scoring_resolver::T`  | the concrete instruction each call becomes      |
| type    | `typer`    | `typer::T`             | the type-check points in force                  |

`compiler::[=>]` is the default compiler; naming an entry replaces that stage. Only the parser accepts input other than
code; every later stage maps `code::T` to `code::T`.

```mtron
mtron> compiler::[process=>process::[parser=>mtron_parser::[=>]]]
==>noobj
mtron> compiler::[process=>process::[rewriter=>fixpoint_rewriter::[max=>3]]]
==>noobj
```
The typer also answers two questions about a type's algebra, as calls to its entries.
`~::compiler/process/typer/verify(T,[laws])` judges the laws `T` claims over its elements, and
`~::compiler/process/typer/audit(T)`
reports where `T`'s algebra comes from: `obj`, the type that declared the algebra `T` reads (`T` itself, an ancestor, or
`noobj` when nothing on its path declares one; a one-off type, bound by a relative name, reads its parent's);
`theory`, the names of that declaration's instances; `structural`, whether a predicate stands between `T` and that
declaration, so that `T`'s operations can leave it while a rewrite still uses the laws; and `order`, whether `T` can be
compared. Audited over an instruction set's types, it is the report of what each of them is missing.

```mtron
mtron> ~::compiler/process/typer/audit(int::T)>>structural
==>false
mtron> ~::compiler/process/typer/audit(int::T)>>order
==>true
```
### a machine's compiler

Every machine owns its compiler, and both compile-time and run-time resolution use the current machine's resolver. A
stage is replaced through its address. A stage is callable, so it is written blocked, `addr -> |stage`; unblocked, it
is applied to the address and the write is refused. A compiler write is type-checked by the compiler in force, never
by the stage being installed:

```mtron
push(~::literal::)
~::compiler/process/rewriter -> |identity_rewriter::[=>]   [-- this frame compiles without rewrites --]
pop()
```

**Not yet**: a stage of the wrong kind is refused when written, with one exception. An instruction is admitted into a
structural stage slot (`~::compiler/process/resolver -> |plus(1)`), because a call is tested against a structural type
by its
coefficient only; the nominal `rewriter::T` refuses it by name.

### compiler statistics

Each machine's compiler owns one analyzer at `~::compiler/analyzer`. Its `analysis` record holds the
`process` and `structure` measurements below. Counters accumulate across compilations. A pushed machine
inherits the analyzer settings and starts its own counts. Write `~::compiler/analyzer/state -> inactive`
to pause both branches. The readings remain available. Write `~::compiler/analyzer/state -> active`
to resume from those values with the same subscriptions. Write `noobj` at the analyzer to detach it.
Writing a settings record there installs it again.

Read `*~::compiler/analyzer/format` for a Graphitty table of process and structure meters. Timer rows give count and
total, minimum and maximum nanoseconds.
Read `*~::compiler/analyzer/analysis/process/code/count` for a snapshot. Subscribe at
`~::compiler/analyzer/analysis?subq` to receive the complete analysis after a change. The analyzer
coalesces changes over its `step` interval (250 ms by default).

| Branch    | Probe                                                     | Measurement                                                                                                                                   |
|-----------|-----------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------|
| process   | `code/count`                                              | Number of programs that completed the rewrite stage                                                                                           |
| process   | `inst/count`                                              | Total top-level instructions entering those rewrites                                                                                          |
| process   | `inst_per_code`                                           | Mean number of input instructions per program                                                                                                 |
| process   | `rewriter/<name>/count`                                   | Programs whose instruction sequence the named rewriter changed                                                                                |
| process   | `rewrite/rules/<rule>/count`                              | Individual fixpoint rule applications that changed the instruction sequence, including nested branches                                        |
| process   | `rewrite/rules/<rule>/in`, `out`                          | Total instructions entering and leaving the rule across all applications                                                                      |
| process   | `rewrite/rules/<rule>/time`                               | Timer for all completed applications of the rule                                                                                              |
| process   | `rewrite/passes`                                          | Fixpoint passes entered, including nested code                                                                                                |
| process   | `parse/fail`, `rewrite/fail`, `resolve/fail`, `type/fail` | Exceptions or uncaught failures reported by each scheduled stage                                                                              |
| structure | `placement/owners`                                        | Distinct owners in the latest validated arrangement, with local aliases counted together                                                      |
| structure | `decide/candidates`                                       | Layout candidates evaluated                                                                                                                   |
| structure | `decide/requests`                                         | Distinct subtree reads summed across candidates. Each decision retains the count per candidate                                                |
| structure | `validation/mismatches`                                   | Sampled walk mismatches summed across candidates                                                                                              |
| structure | `partition/keys`                                          | Cumulative number of logical parts in validated read arrangements                                                                             |
| structure | `partition/parts`                                         | Number of parts in the most recently validated arrangement                                                                                    |
| structure | `lower/keys`                                              | Number of projected keys for which the compiler produced write code                                                                           |
| structure | `lower/payload_bytes`                                     | Cumulative UTF-8 size of literal mtron payloads in emitted `start(value).to(target)` pairs. Dynamic payload sizes are unknown at compile time |

### parse

`parser::T` hosts a language: a parser that emits `code::T` reuses rewriting, resolution, the type system, the
processor and distribution.

```mtron
compiler::[parser=>a_lang::[=>]]   [-- a_lang::T, a registered parser::T subtype --]
```

The stage is total over objs: an obj that is not a `str` is lifted as it stands, not re-read. mtron's grammar yields
three shapes:

| source      | yields       | lifted to                          |
|-------------|--------------|------------------------------------|
| `6.plus(1)` | `code::T`    | itself                             |
| `plus(1)`   | an `inst::T` | a one-instruction code, no `start` |
| `5`         | `int::5`     | a code that starts with it         |

A lone instruction receives no `start`: it is a fragment relative to its lhs (`plus(1)` maps `6` to `7`, and `noobj` to
`noobj`).

### rewrite

The rewrite stage precedes resolution, so a rule sees generic dom/rng.

| rewriter               | rule                                                                                                                                                                |
|------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `fixpoint_rewriter::T` | apply every rewrite of every instset over the code until `max` passes (default `1`) leave its instructions as they were, $c_{k+1} = c_k$; a rule must be idempotent |
| `identity_rewriter::T` | return the code unchanged                                                                                                                                           |

A rewrite is switched off per frame through its door (*the table doors*).

```mtron
mtron> fixpoint_rewriter::[=>]
==>noobj
mtron> fixpoint_rewriter::[max=>3]
==>noobj
```
### resolve

Resolution threads each instruction's range into the next instruction's domain and, per instruction, consults two
collaborators:

| collaborator | question                                 | default                   |
|--------------|------------------------------------------|---------------------------|
| `selector`   | which candidates, and in what order      | `specificity_selector::T` |
| `binder`     | whether a candidate can be made concrete | `generic_binder::T`       |

Binding gates selection (it runs inside the selector's candidate walk), so the pair are two entries of one stage, and
any selector composes with any binder:

```mtron
mtron> firstfind_resolver::[=>]
==>noobj
mtron> scoring_resolver::[selector=>firstfind_selector::[=>]]
==>noobj
mtron> identity_resolver::[=>]
==>noobj
```
| strategy                  | rule                                                                      |
|---------------------------|---------------------------------------------------------------------------|
| `specificity_selector::T` | rank candidates by signature specificity; take the first the binder binds |
| `firstfind_selector::T`   | the first viable candidate in read order; selection is order-dependent    |
| `generic_binder::T`       | bind generics to the lhs, gate on the lhs domain, resolve the arguments   |
| `identity_resolver::T`    | no walk; return the code unchanged                                        |

The walk also classifies each instruction for the processor — a filter (whose $\{0,1\}$ coefficient is dropped for
compile-time typing only), a gather or barrier, an initial instruction seeding the element type — and rebinds a cast's
range to the named type. An instruction that cannot be resolved stays for run-time resolution: the code is
semi-resolved, not failed.

### type

`~::compiler/process/typer/refuse_redefinition` defaults to `true`. When a new declaration changes an existing type,
the typer warns and keeps the original. Clear the name with `human -> noobj` before defining it again.
A boot header can set `typer => [refuse_redefinition => false]` to allow silent replacement. A pushed frame inherits
the setting and can change it independently.

```mtron
mtron> push(~::type_policy::)
mtron> ~::compiler/process/typer/refuse_redefinition -> false
==>false
mtron> *~::compiler/process/typer/refuse_redefinition
==>false
mtron> pop()
```
`typer::T` holds the frame's check points at `~::compiler/process/typer/check`, one `bool::T` each: `code_resolve`,
`inst_rng`,
`inst_dom`, `type_pred`, `obj_write`. The boot default enables every point except `code_resolve`; a boot profile
overrides points with `typer/check => [code_resolve => true]`. The state is changed by a nested write and, since each
machine owns its compiler, the change is the frame's own:

```mtron
mtron> push(~::lenient::)
mtron> @~::compiler/process/typer/check >>= [inst_dom => false]
==>[inst_dom=>false,
    code_resolve=>false,
    inst_rng=>false,
    type_pred=>true,
    obj_write=>true]
mtron> *~::compiler/process/typer/check
==>[inst_dom=>false,
    code_resolve=>false,
    inst_rng=>false,
    type_pred=>true,
    obj_write=>true]
mtron> pop()
```
The stages query the state through `Typer.Helper`: the processor before invoking (`instDom`, `instRng`), a space before
a
write (`objWrite`), a predicate test (`typePred`), and the selector before a dynamic resolution (`codeResolve`).

The typer also answers the type at an address, as the address's `?typeq` declares it, with no data read. The selector
types a read (`*x`) by it where one type holds at the address itself, or, at a graph label's address, by its elements'
type, and reads the data where nothing is declared.
`~::compiler/process/typer/analyzer/analysis` counts whether a declaration answered each ask (`type/known`) or none did
(`type/unknown`).

Beside `check`, `~::compiler/process/typer/unfold` bounds how many copies a span may unfold into, one `int::T` each, 100
by
default: `uri` for a uri's path (`<a>{n}`, `pow(n)`, a span a uri takes from its lhs) and a range's powers, their
farthest, their copies together and the words their sum expands into (`<{a,b}>{1,6}`; an open range is refused, but on
the hole `<noobj>`, whose every power but the unit is the hole), `lst` for the copies laid
along a lst axis (`[5{n}]`, an argument list), a lst's power (`[1,2]{n}`, `pow(n)`, `{n}[a].prod()`) and the
copies of a lst's own letters it holds that the words a sum or `as(uri::T)` expands it into come to, a range's powers
together (`[{a,b}]{1,6}`), and `rec` for the powers a rec's span joins and the copies of its walks
a power, or a range's sum, holds (`[a=>b]{n}`, each power of a range, the closure `{+}`, which stops at the first power
that holds no
traversal), and `str` for the copies of a str the str sum lays end to end (`{n}'a'.sum()`). A span past its bound fails, so a cycle's closure does, and a boot profile overrides a bound with
`typer/unfold => [uri => 1000]`:

```mtron
mtron> *~::compiler/process/typer/unfold
==>[uri=>100,lst=>100,rec=>100,str=>100]
mtron> <a/b>{2}
==>a/b/a/b
mtron> [5{3}]
==>[5,5,5]
mtron> [a=>b,b=>c]{+}
==>[a=>{b,[b=>c]},b=>c]
```
## processor

```mtron
mtron> */m/mach/component/processor?docq
==>docs::[obj=>processor::T,
          args=>[
           {?}analyzer=>"the processor's statistics (analyzer::T), the machine's eva...",
           {?}tracer=>"the processor's diagnostics (tracer::T), as the compiler's ...",
           {?}comp=>'the computers this processor minted, one per evaluation, by...',
           {?}fail=>"the machine's fail stack: an uncaught fail raised outside a..."],
          desc=>"the processor contract of machine::T — a machine's executio..."]
```
The processor executes what the compiler produces; the two are siblings, since what a program means and how it runs are
separate axes of a machine.

| type                 | description                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            |
|----------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `processor::T`       | the runtime contract: executes a `code::T`, each evaluation in a computer it mints                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     |
| `swarm_processor::T` | the default: independent monads scheduled across the instruction chain, synchronized at barriers; the objs of the halted monads are the result                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         |
| `computer::T`        | a `thread::T` for one evaluation, with its code, run state (`cache`) and result (`rhs`)                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                |
| `raw_computer::T`    | applies a stateless scalar chain directly to its objs                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| `single_computer::T` | advances one monad at a time and keeps local scatter continuations in encounter order                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| `swarm_computer::T`  | schedules monads together when evaluation needs gather, reduction or shared state                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                      |
| `tracer::T`          | the processor's diagnostics, in the typer's form: trace points at `~::proc/tracer/stack` (`mtron_stack`, `java_stack`), all off by default, overridden by a boot profile's `tracer/stack => […]`, and timeouts at `~::proc/tracer/timeout` (`future`, how many milliseconds a future waits for its result, 5000 by default; inside a `timeout(code, time)`, the time it has left), and at `~::proc/tracer/fail/halt` how many fails a run counts before the processor halts it (10 by default), the run then answering the fails it counted closed by `fail count forcing machine halt: <count> > <halt>`; a pushed machine's processor carries a copy of its parent's |
| `analyzer::T`        | any component's statistics at `~::<component>/analyzer`: a live `analysis::T` of `counter::T` (a `nat`, non-negative), `gauge::T` and `timer::T` meters, plus the settings `step`, `profile` and `peer`; `noobj` written at it switches it off, at `analysis/<probe>` mutes that probe; producers record in Java (`incr`/`record`/`set`); a derived `!` field (a custom aggregate) may be attached beside the analysis (see *analyzer*)                                                                                                                                                                                                                                |

The process compiler selects the computer from the resolved instruction forms, domain and range coefficients,
and monad access. A profiled evaluation keeps the computer its plan names: every computer records the monad flow and
per-instruction probes, and a raw run, which moves to its next step by index, records no `apply/next`.
Prepared nested arguments can execute inside their caller's computer.

Each evaluation runs in a computer the processor mints at `~::proc/comp/<n>`; the processor keeps every running
computer and the newest 100 of the rest (one minted and not yet started among them), so an older computer, its fails and
profile with it, reads `noobj`. The processor holds the fail stacks: an evaluation's uncaught fail is filed at
`~::proc/comp/<n>/fail/<k>`, a fail raised outside any
evaluation at `~::proc/fail/<k>`. A fail read from a stack is still uncaught, so it is used as a value through
`catch(_)`. A read with `@` keeps each fail's address, so catching it removes it; `*` returns a detached copy.

### analyzer

The `analyzer::T` is a measuring component's statistics, in the typer's and the tracer's form: a producer records in
Java (`incr`/`record`/`set`) where the thing it counts happens, and anyone reads the live `analysis::T` — derived from
the meters as it is read — at `~::<component>/analyzer/analysis`. The meters are `counter::T` (a `nat`, non-negative and
monotonic in practice), `gauge::T` (a point-in-time `real`) and `timer::T` (`count`/`total`/`min`/`max` of nanos); the
settings `step`, `profile` and `peer` sit beside them. `Analysis.Helper.merge` folds one analysis into another (a
machine's components, a cluster's machines).

A subscriber's own work is counted but never published: a code subscriber (`~::proc/analyzer/analysis?subq ->
sub::[code=>…]`) is evaluated on each delivery, and that evaluation, with the reply to any round trip it makes, counts
in the analysis without scheduling another publication, so each outside change is heard once. A request another
machine sends is not this one's observer work: two machines whose subscribers push to each other still trade at most
one publication per step, and a reply that misses its round trip's deadline announces.

**Off is `noobj`.** `~::proc/analyzer -> noobj` removes the analyzer, so nothing records into it (its address then
reads `noobj`), and a rec written there later — `~::proc/analyzer -> [step=>500]` — installs a new one whose
meters start at zero. `~::proc/analyzer/analysis/time -> noobj` mutes the one probe and everything below it, and any
other value written at that probe lifts the mute; `*~::proc/analyzer/mute` lists what is muted, and a pushed machine
starts with its parent's mutes, as with its settings.

**The processor counts the machine's evaluations**, always on: `eval` (each computer's run, nested evaluations
included), `time` (a timer over each run) and `fail` (each uncaught fail a run halts with) at
`*~::proc/analyzer/analysis`. New computers increment `computer/<name>/count` there, using the name from
the computer's type ID, such as `computer/raw_computer/count`. With
`~::proc/analyzer/profile -> /data/results/run_1`, each evaluation the processor mints from then on is also profiled
into the one analyzer kept at that uri (the monad flow, per-instruction counts and stage timings), written there when
the uri holds nothing, so naming the uri again resumes it, and `-> noobj` stops profiling. An evaluation already
running, the one that writes the setting among them, is not profiled, and one running under a `profile()` records into
that profile. The uri names a space that keeps the analyzer itself, as a memspace does; a uri that holds other data,
or a store that keeps a copy, profiles nothing and logs a warning. Each machine keeps its own:
`<//{local,0,1}::proc/analyzer/profile> -> /data/results/run_1` profiles a cluster into an analyzer per machine, and
`move(<//{local,0,1}>)..*::proc/analyzer/profile.*_.>>analysis` reads each one's analysis where it is kept, before the
profile is turned off. Collated, the peers' analyses are written at the home analyzer's `peer`, each under the name the
home machine gives that peer:
`*::net/prefix.<<.-<[_ => mult(</data/results/run_1/analysis>).*_].sum?rec<=rec{*}().to(/data/results/run_1/peer)`, and
`*/data/results/run_1/format` prints one table: a row a probe, a column for the home machine (`//local`), one for each
peer and one for the total. A `profile()`'s analyzer is held by the first computer its timed runs mint, at
`*~::proc/comp/<n>/analyzer/analysis`, written as a component's analyzer is
(`…/comp/<n>/analyzer/analysis/flow -> noobj`).

A **data space** is not a component, and its metrics are its `?analq` q-proc rather than an `analyzer` field:
the q-proc holds the `analyzer::T`, so it travels with the space, and its analysis holds one meter for each event,
`read`, `write`, `delete` (a write of `noobj`, counted as a write too) and `miss` (a read that found nothing, counted as
a read too). It is read where the analyzer is held, `*::mem/space/<s>/analyzer/analysis` (e.g. `read => timer::[count,
total, min, max]`). A space records when it declares the q-proc; nothing is recorded for a space that does not.

An **address asks to be measured**: `/t/abc?analq -> analysis::[read=>counter::T]`, after which `*/t/abc?analq`
answers `analysis::[read=>counter::12]`. The request is the type of its answer: the keys are events (`read`, `write`,
`delete`, `miss`), and the values are meters.

- **The declaration.** The space's `analq::[…]` states what it measures, of itself and at most of an address, e.g.
  `q => [analq::[read=>timer::T, max=>100]]` times the space's reads and measures nothing else. A request must fit
  inside it (counter <= timer); one that does not, or an address past `max`, gets a `fail::T`.
- **Defaults.** A declaration that names no event (`analq::[=>]`) measures every event as a timer, and
  `analysis::[=>]` asks for all of it.
- **Withdrawing.** `noobj` withdraws a request and answers `noobj`; readings no standing request still covers are reset.
- **Overlaps.** The most specific pattern governs an address (`+` before `#`, and one that constrains a signature
  before one that does not), and a concrete request holds its `max` slot from the start. The declaration, the requests
  and each address's readings are read in the analyzer (`cap`,
  `request`, `reading`).
- **Reads.** `*/t/abc?analq` answers the address's own readings, `analysis::[=>]` where it measured nothing.
  `*/t/+?analq` collates the children's readings by address (`[/t/abc => analysis::[…]]`), `*/t/#?analq` those of every
  address below, and `.>>.sum()` merges them.
- **Queries.** An access is measured at its path and the signature it asks with (`rng`, `dom`, `args`), an
  instruction's identity, so `/m/math/inst/sqrt` and `/m/math/inst/sqrt?rng=/m/real` are measured apart, and a
  wildcard value is a pattern (`*/m/math/inst/sqrt?rng=+&analq` collates the forms that state a range). An access that
  asks a q-proc (`?docq`, `?subq`) is not measured, and any other query (`?k=v`) is the access at its path.

**Memory is a space of spaces.** With `::mem/q -> [analq::[=>]]`, a space asks at its mount
(`::mem/space/logs?analq -> analysis::[read=>counter::T]`) without declaring anything itself, and memory's readings of
it are its measurements of accessing that space. `*::mem/space/+?analq` collates every space's readings, and
`*::mem/analyzer/analysis` (or `*::mem/space/logs/analyzer/analysis`, for a space with its own analq) reads the
analysis where its analyzer is held.

An **instruction set** is a member of the machine's instset rather than a space in memory, so an analq attached to one
(to see which of its instructions and types a run looks up) is held below the instset component, at the set's path:
`*::instset/m/math/analyzer/analysis`. Its readings are read as any space's are, `*/m/math/#?analq`.

A **server is an addressable source too**, and its metrics are its own `?analq` (one its config declares,
`ws_server::[…, q=>[analq::[read=>counter::T]]]`, takes the built-in one's place on a socket the config binds). A
listener is instrumented at
construction, so its analyzer holds that socket's analysis, read by its registry key (below): a request or a received
message is a `read` at its wire address, a sent message a `write` there, a hang-up a write of `noobj` (a `delete`),
and `connections` a gauge beside them. `<scheme>://host:port/#?analq` collates the readings of the socket's addresses
that asked to be measured. Each socket's q-proc holds its own analyzer, so two servers on one machine never
share meters — and the network's `~::net/analyzer` still counts the WIRE (`wire/message/sent`, `wire/message/recv`, every frame
either way), which is a different question from the work one server did, and gauges the peers it holds (`peer`,
sampled when the analysis is read, so a connect shows before any frame is sent). An `?analq` read of a local socket is
answered locally even while a peer is declared at that origin: the meters of a socket this machine holds are not a
peer's to answer.

At `*::net/analyzer/analysis/wire`, each of three counters has a `sent` and a `recv` direction.
`message` counts WebSocket messages. `byte` counts their payload bytes, including any printed mtron header,
excluding WebSocket framing. `monad` counts the input carried by a leading `start()` before evaluation.
A bag of three values reduced by `count()` sends three inputs and returns one. A list or a file reference
travels as one value regardless of its contents. A finite nonnegative point supplies its multiplicity.
A negative or open coefficient counts as one item. Subtract readings taken before and after the operation
to obtain its traffic on an otherwise idle machine.

Read a listener's analysis by its registry key, for example `*::net/listener/http/localhost/8777?analq`.
`*::net/listener/http/#?analq` streams the analyses of matching HTTP sockets. Append `.sum()` to add their
counters and combine their timers.

A metric no producer records can be attached to the analyzer as a **derived `!` field** — a live computation over the
analysis, pulled on demand (the mtron form of a recording rule):

```mtron
mtron> ~::net/analyzer/total -> !*~::net/analyzer/analysis/wire/message/sent.plus(*~::net/analyzer/analysis/wire/message/recv)
...
```
`*~::net/analyzer/total` then answers the sum, re-derived each read, and stays a sibling of the mergeable
`analysis` — never inside it.

### threads

```mtron
mtron> */m/mach/thread?docq
==>docs::[obj=>/m/mach/thread::T,
          args=>[
           {?}time=>'the datetime::T when the thread was started',
           code=>"the thread's executing code",
           {?}rhs=>'the right-hand side: the last result the thread produced, p...',
           {?}source=>'what spawned the thread, pointed to by its vid: the thread ...',
           {?}loop=>'delay to repeat code evaluation (default is evaluate once)'],
          desc=>'the thread base type']
```
| key    | value                                                            |
|--------|------------------------------------------------------------------|
| `code` | the code executed                                                |
| `time` | the start time                                                   |
| `loop` | the repeat delay; absent, the code runs once                     |
| `rhs`  | the right-hand side: the last result, projected as `thread>>rhs` |

A thread holds data only. `stop()`, `pause()`, `resume()` and `yield(thread::T)` ask, and the thread changes its
`state()` (`run`, `pause` or `stop`) when it does what was asked; `runtime()` answers how long it has run, and `await()`
waits for it to end and answers its `rhs`.

`thread::T` is the base, and `core::T` (a platform thread) and `virtual::T` (a virtual thread) are its strategies, e.g.
`core::[code=>…,loop=>second::1.0]@~/sys/thread/…`. Evaluation runs on virtual threads by default. The executor lists
the running threads under `/sys/thread/executor/run` and the ended ones under `/sys/thread/executor/stop`, which keeps
the
newest 100 whose vid was minted (`~/sys/thread/<id>`) and every thread made at an address of its own; a minted thread
dropped from it is deleted at its vid, its doc with it.

## memory (data memory)

```mtron
mtron> */m/mach/component/memory?docq
==>docs::[obj=>memory::T,
          args=>[space=>'the absolute spaces mounted at this level, by vid; an instr...'],
          desc=>"the memory contract of machine::T — a machine's data memory..."]
```
`memory::T` is the address space of instances. Its relative bindings are the rec itself, and the index of absolute
spaces is its `space` entry. A child reads through to its parent's memory. Memory renames no address: the short names
are the instset's, at `::instset/redirect`, per level, and a relative big uri is not a row.

A machine's own addresses are its **machine space**'s: the machine at its location, its parts (`::a::proc`) and its
data (`::a::/x`). Only a machine with no parent has its space in the index, the root's at `::`. Every other machine's
space is routed by its parent's: the parent's route table, the part `<location>route`, keys each child's location to an
opaque pointer to that child's space. An address below a child is handed down the tables one label at a time, so
`::a::b::/x` reaches `::a::b::`'s space through `::`'s and `::a::`'s. Where no machine stands, a read answers `noobj`
and a write fails.

A read of an address $a$ answers the first non-empty of $\mathrm{network}(a)$, $\mathrm{memory}(a)$ and
$\mathrm{instset}(a)$: the network answers an address carrying an authority a peer declared. The instset's short names
resolve a name to its address, and instruction memory responds at addresses. A read made while answering an instset read (resolving a pattern's
dom/rng types) is a data read, so instruction memory is not re-entered.

## network

```mtron
mtron> */m/mach/component/network?docq
==>docs::[obj=>network::T,
          args=>[
           {?}pattern=>'the branch this network answers as a space: <location>net/#...',
           {?}host=>'the host this machine runs on, its canonical hostname by de...',
           {?}analyzer=>"the network's statistics (analyzer::T): wire/{message,byte,...",
           {?}roster=>'what the system knows, connectionless, one listing at the r...',
           {?}peer=>"machine's own connections, one per API: <connect as a path>...",
           {?}listener=>'the sockets this machine serves through, one per authority:...',
           {?}supervisor=>"the network_supervisor::T that keeps this level's index tru...",
           {?}prefix=>'what this machine calls a peer: <label> => <full origin>, a...',
           {?}session=>"the sessions this machine's routes serve, one per live conn...",
           {?}status=>'the health method — an auto inst closing over this network,...',
           ...(1 more)],
          desc=>"a machine's network: the endpoints the system knows about, ...",
          example=>[
           'network::[roster=>[machine=>[lab=>[mtron=>[ws=><ws://192.16...',
           'network::[peer=>[<ws/localhost/39111/worker>=>[origin=><ws:...']]
```
| index      | holds                                                                                    | scope                                          |
|------------|------------------------------------------------------------------------------------------|------------------------------------------------|
| `peer`     | the members this level reaches, keyed by the dial's path encoding                        | reach: never inherited                         |
| `listener` | the sockets this level serves on: the listener, with its route rows                      | presence: a socket is shared with descendants  |
| `session`  | the connections this level's routes serve: `<id>` => where its frames stand (`location`) | lives with its connection, which references it |
| `prefix`   | the names a peer is called by                                                            | denotation: inherited by shadowing             |

The **roster** — what the system knows — is one listing at the root, shared by every frame. A `pop` retracts its level's
reach and presence and restores a shadowed name.

### knowledge

| `roster` field | value                                                                                                                                                                          |
|----------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `discover`     | where the discovery protocols are mounted (`mdns_discovery::T`, a `discovery::T`); `discover/+.?[status=>false]` is what is down, and deleting one at its own address stops it |
| `machine`      | `<host> => [<protocol> => [<transport> => uri{+}]]`: the dialect a machine answers in, the client that carries it there                                                        |

A protocol is the wire dialect (`mtron`) and a transport the client that carries it (`ws`, `http`, `mcp`), so one box's
mtron over websockets and over its mcp server are two lists of one row. A row is added with `+` and taken back with
`-`: rec minus is rec plus with the coefficients inverted, so the roster keeps a count, an address two filers vouch for
stays until both take it back, and a read nets the terms.

```mtron
@::net/roster >>= +[machine=>[lab=>[mtron=>[ws=><ws://192.168.1.42:8555/mtron>]]]]   [-- file one address --]
@::net/roster >>= +[machine=>[lab=>[mtron=>[mcp=><ws://192.168.1.42:8555/mcp>]]]]    [-- the same box, carried by mcp --]
@::net/roster >>= -[machine=>[lab=>[mtron=>[ws=><ws://192.168.1.42:8555/mtron>]]]]   [-- take it back --]
```

mDNS files each announcing instance's rows this way and takes them back by the instance's name, which is all a removal
carries. A filer takes back only what it filed, and only while it is still listed, so a row taken back by hand stays
gone
until it is filed again. A row dials nothing. Reaching a machine is dialing one of its addresses with the client its
transport names, and
`*~::net/status` reports a ws or http address never dialed `known` (an mcp-carried one is read at its own address).

### reach

A peer is keyed by its dial address written as a path — the scheme, each host label, the port and the route as
segments, no query: `ws://localhost:8555/mtron` ↦ `ws/localhost/8555/mtron`, `ws://peer.local:8555/mtron` ↦
`ws/peer/local/8555/mtron`. Two routes of one service are two members, and `127.0.0.1` keys as `localhost`.

| type               | predicate                                                          | holds                      |
|--------------------|--------------------------------------------------------------------|----------------------------|
| `origin::T`        | scheme and host; no path, no query                                 | the service a peer reaches |
| `path_encoding::T` | scheme, host labels, port and route as path segments; no authority | the peer and listener keys |
| `authority::T`     | host and optional port; no scheme, no path                         | a name for a service       |

| `peer::T` field | value                                                        |
|-----------------|--------------------------------------------------------------|
| `origin`        | the service, `scheme://host:port`; required                  |
| `host`          | the dial, route included                                     |
| `client`        | the protocol client the dial constructed, released by `drop` |

An origin alone is known but not reachable from here (a peer reference after crossing a wire); with a client it is
reachable. Status is derived on read, never stored.

### index and drop

`index(m)` enters a thing into the jurisdiction, and `drop(address)` maps an address to `noobj`. No other operation
writes the network's indexes. `index` dispatches on the handle — a listener mounts itself, anything else is a client:

| handle                                                               | effect                                                                                                 |
|----------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------|
| a protocol client (`ws_client::T`, `http_client::T`, `id_client::T`) | reads the claim from the client, mints a `peer::T` at the claim's path encoding, supervises a link     |
| a `listener::T`                                                      | mounts the socket: refuses a route another level serves, shares the socket, writes this level's branch |

| `drop` address                                   | retracted                                                           |
|--------------------------------------------------|---------------------------------------------------------------------|
| a peer key (`ws/localhost/8555/mtron`)           | the member; its client is released                                  |
| a wire uri with a route (`ws://host:8555/mtron`) | that surface                                                        |
| a bare origin (`ws://host:8555`)                 | every surface of the service; reach only                            |
| a socket key (`ws/localhost/8555`)               | this level's listener entry, and the server when this level owns it |

`unlisten(origin)` is `drop(origin.pathEncoding())`. One retraction answers the member, several a bag, none `noobj`.
Dialing a surface already held closes the old connection, and the new one takes its key.

```mtron
mtron> <::net/peer/ws/localhost/8555/mtron> -> noobj      [-- hang up one member --]
mtron> <::net/peer/#> -> noobj                            [-- hang up every member --]
```
### presence

A machine's authorities are its listening surfaces (`ws_server::T`, `http_server::T`). What mDNS announces, and a
roster files, is each mtron endpoint on them: a listener's origin extended by a route whose handler speaks mtron — an
`mtron::T`, filed under the socket's scheme (`ws://host:8555/mtron` at `mtron/ws`), or metatron's mcp server, filed
under
`mcp` (`ws://host:8555/mcp` at `mtron/mcp`). The TXT record carries the route, `protocol` and `transport`, and `host`,
the machine's `::net/host`. A hearer files each endpoint at the addresses it resolved and again at that name
(`{<ws://192.168.1.37:8555/mtron>,<ws://booger:8555/mtron>}`), so a vid the machine sends, named by `::net/host`,
reaches
the peer dialed at its address. A place counts the endpoint once, at its address. A machine that announces this
machine's own name is filed too, with a warning: two machines answer to one name, so nothing leaves this machine named
by it (a fail is shipped instead) until one of them is given a distinct `::net/host`. A
backend the machine dials (`tblespace`, `mqttspace`, `grphspace`, `vecspace`) is reach, not identity: its host and
credentials never leave the machine, and an address carrying userinfo is refused.

| `listener::T` field | value                                                                                       |
|---------------------|---------------------------------------------------------------------------------------------|
| `origin`            | the socket's service uri                                                                    |
| `route`             | the one flat table of every sharing machine's routes, `<path> => target`; absent when empty |
| `machine`           | each serving level's own table, `<level> => <path> => target`; absent while no level serves |
| `status`            | whether the socket is still served                                                          |

```mtron
listener::[origin=><ws://0.0.0.0:8555>,route=>[/mtron=>mtron_ws,/mcp=>mcp_mtron],machine=>[::net=>[/mtron=>mtron_ws,/mcp=>mcp_mtron]]]
```

The listener IS the member: one object sits at `~::net/listener/<key>` in every level that serves through the
socket. The level that opens it owns it, and its descendants share it by keeping their own row (keyed by the
level's address, `::net` at the root) in its `machine` table; `route` is the flat union of those rows. A route a
nearer level serves is refused to a later level, and dropping a non-owner's key withdraws only that level's row.

### the client is the connection

There is no connect instruction: constructing a protocol client is the dial, and the client indexes itself into the
network as `memspace::[pattern=>xyz/#]` indexes into memory.

```mtron
mtron> ws_client::[pattern=><ws://localhost:8555/mtron>]
==>[pattern=>ws://localhost:8555/mtron,
    host=>ws://localhost:8555/mtron,
    send=>λ(){<j>},
    send_recv=>λ(){<j>},
    inst=>[
     /m/inst/eval=>eval?A{*}<=code(uri::T){<j>},
     /m/inst/from=>*uri::T,
     /m/inst/to=>to?A{*}<=A{?}(uri::T){<j>}],
    status=>!λstatus?bool<=(){<j>},
    close=>λ(){<j>},
    on_message=>print('received ${_}')]
```
A client's `inst` is a mini-instset of overrides with the native signatures: `from(<uri>)` reads, `obj.to(<uri>)` writes
its lhs, and `eval(code)` ships a program for the far side to run. A `ws_client` declares all three, and so does an
`mcp_client` of a metatron server (`mcp_mtron`), each a program sent to its `eval_mtron` tool. An `http_client`
declares `from` (GET) and `to` (POST, which stores and evaluates nothing), and sends its `header` rec with each request
(`http_client::[host=><https://api.github.com>,header=>['Authorization'=>'Bearer <token>']]`). A shard target serves
`to` and `eval`.
`send_recv` is a `ws_client`'s raw wire instruction: `1.plus(2).send_recv(|plus(45))` evaluates `plus(45)` remotely
against the shipped monad. Instructions are total, $P(\mathrm{Obj}) \to P(\mathrm{Obj})$: a reach answers a smaller set
rather than an error, and $\emptyset$ (`noobj`) is a legal answer.

`id_client::T` (`/m/mach/id_client`, scheme `loop:`) is the identity of the client family: its `eval`, `from` and `to`
evaluate against the local machine, so a read through a loop peer equals the local read.

### status

Every client and server answers `status`, a `bool` derived on each read: a `ws_client` while its socket is open, an
`http_client` while its host answers `HEAD`, a loop client always, an `mcp_client` by its health check, an `mcp_server`
while its dispatch answers a ping, a server while its socket is bound. `*~::net/status` reports a dialed peer `up` or
`down`, and a peer without a client or a roster address never dialed `known`. A read never dials.

### supervision

```mtron
mtron> */m/mach/network_supervisor?docq
==>docs::[obj=>network_supervisor::T,
          args=>[
           retry=>'maximum consecutive failed reconnects per peer (default 5, ...',
           last=>'check: time the latest check began; failure: peer and time ...',
           {?}retrying=>'active reconnects by peer key: failures completed, status w...',
           status=>"the supervisor thread's state: run, pause, or stop"],
          desc=>"the per-level reconciler that keeps a network's index true:...",
          example=>['network_supervisor::[=>] [-- start supervising the current ...']]
```
The network supervises each peer whose client holds a live connection (a link: `ws_client`):

| event                                                    | response                                                                                                                                        |
|----------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------|
| the far side goes away                                   | the peer stays listed, offline, and is redialed in place, backoff $0.5\,\mathrm{s} \cdot 2^k \le 10\,\mathrm{s}$                                |
| consecutive failed redials reach `retry`                 | the connection closes, its peer entry leaves, and bindings to the failed endpoint are removed. A surviving dial keeps its shared roster address |
| a request needs an offline peer                          | the request redials on demand within its $5\,\mathrm{s}$ open wait                                                                              |
| the owner hangs up (`drop`, the client deleted, a `pop`) | the peer leaves the map and is not redialed                                                                                                     |

Set the limit with `network_supervisor::[retry=>3]`. Each machine defaults to five attempts per peer. Zero drops a down
peer on the next check. An explicit limit updates the running supervisor. Read the current limit at
`~::net/supervisor/retry`.

Read `~::net/supervisor/status` for the thread state (`run`, `pause`, or `stop`).
Under `last`, `check` is the datetime when the latest check began. `failure` records the peer URI and time of the most
recent
failed redial. `drop` records the peer URI, time, and number of failed attempts when the supervisor gives up. Each
appears
after its first event. Under `retrying`, the same path key as in `~::net/peer` names the active retry. Its row gives the
completed `failures`, the `status` (`waiting` or `dialing`), and `next_retry` when another attempt is scheduled.
The supervisor samples this table once per check. Recovery and removal clear the row on that check.

A dial made before the far side is up is an offline peer. Deleting the address that holds a client is the hang-up:

```mtron
/usr/peer/local -> ws_client::[pattern=><ws://localhost:8555/mtron>]   [-- dial, index, supervise --]
/usr/peer/local -> noobj                                               [-- hang up --]
```

While a peer is offline, `*~::net/status` reports it `down` without a round trip, a round trip in flight fails at
once, and `law_shard` plans over the peers that answer.

### prefix

`roster` (the roster) is what the system knows, `peer` what this level dialed, `listener` what it serves on, and
`prefix` what a peer
is called.

```mtron
::net/prefix -> [//ginger => <ws://ginger.local:8555>];  [-- bind, spelled as called --]
<::net/prefix/ginger> -> <ws://ginger.local:8555>;       [-- the same row, by its label --]
//ginger/mtron                                              [-- = ws://ginger.local:8555/mtron --]
::net/prefix -> noobj                                    [-- unbind every name at this level --]
```

A name is denoted `//name` and stored `name`: the door reads and writes the spelling, and the table keeps the label,
which is the key resolution queries. A key that is not a single dot-free label is refused. A row is addressed by its
label (`<::net/prefix/ginger>`), since `//` is not a path segment. The spelling is the slot `//name/…`, with no port
and no scheme: an explicit port is literal, a scheme is never rewritten, and a dotted host is a hostname. The tail is
kept, `//ginger/a/b/c` ↦ `ws://ginger.local:8555/a/b/c`, so `move(<//ginger::a::>)` ships to the resolved origin.
Binding a
name and dialing a peer are separate acts:

```mtron
<::net/prefix/ginger> -> <ws://ginger.local:8555>;
ws_client::[pattern=><ws://ginger.local:8555/mtron>];
```

A row can name another row in the same effective prefix table. With `[//1 => //2, //2 => ws://abc:123/mtron]`,
`//1/data/g/42` resolves to `ws://abc:123/data/g/42`. Dialing the bare name uses the endpoint including `/mtron`.
Each lookup uses the current frame. A cycle or a missing target fails when the alias is resolved.

A node can bind its own cluster name to the current authority. With `[//1 => //local]` in its prefix table,
a space route that places a vertex at `//1` on that node writes it locally. A sibling can bind the same name
to the node's listener. The `local` key itself is reserved: `//local` is the current authority, read where it is used as
`~` is. Bare, it
is this host and the machine the code stands in (`~`, so `::a::` after `push(::a::)`); `//local/x` is `~/x`, and
`//local::b::` is this host's `::b::`. A sum may hold it beside peers: `move(<//{local,0,1}>)` runs a lane here and
one at each peer. It is neither `localhost`, this physical box, nor `loop:`, the scheme of the identity client. An obj
that leaves this host names its place by the network: a data obj's vid written from `~` or `//local`, or rooted with
no host, is sent as `::net/host` over the transport it leaves by (`ws://<host>:8555/x`), so the far side's `@` keeps an
anchor to where the obj lives and its `*` strips the vid. A data obj's vid that is a loopback host takes the name
too, at its own scheme and port (`ws://localhost:1111/x` leaves as `ws://<host>:1111/x`). A type's, an instruction set's
or
a call's vid is its name and travels as written. On one box, `::net/host` at a port is the service the loopback reaches
there, so
`ws://<host>:1111` is the peer dialed at `ws://localhost:1111`, and a mutation through the anchor writes back. A name
with no port names no process, as every JVM on a box shares the name.

## frames — `push`, `move`, `pop`

Three instructions choose where code runs. They share one address dialect, a machine's LOCATION — `~` the current
machine, `~::a::` its child, `~::..` its parent, `~::..::b::` a sibling, `::a::b::` a machine from the root — and differ
in
what they do with the address. A path (`/a`) names data and a label left unclosed (`::a::proc`) a part, so neither
names a machine. A `..` past the root reaches the anti-machine, a machine that runs all its operations in reverse:
the location's span -n after n steps (`::..` is `{-1}::`, `::..::..` is `{-2}::`). It exists in theory but not
in practice, so the uri reads fine and a push, a move or a read there is refused (`move()` at the root). A branch
distributes over the `..` that meets it: each term pops, so `::a::{b,c}::..` is `::a::` twice.

```mtron
mtron> <::..>
==><{-1}::>
mtron> <::..::..>
==><{-2}::>
mtron> <::a::{b,c}::..>
==><::a::{2}>
```
And `.` is no place: it is kept for switching dimensions, so `move(<.>)` is refused and here is `~`:

| instruction   | effect                                                                                                                                                            |
|---------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `push(t)`     | mints the machine at `t` and makes it current; only the leaf is new: $\mathrm{push}(t) = \mathrm{move}(\mathrm{parent}(t)) \cdot \mathrm{push}(\mathrm{name}(t))$ |
| `move(t)`     | walks to the machine at `t` and closes nothing; `move()` is `move(~::..)`                                                                                         |
| `pop()`       | discards the current machine — its components, its address and its route — and lands on `..`; the root is not popped                                              |
| `back()`      | closes the nearest open `move`: what follows it runs where that move was made, so `move(~::a::)…back()…move(~::b::)…back()` visits a, home, b, home               |
| `push_pop(c)` | pushes a fresh child, applies `c` to the lhs in it and pops that child: it returns `c`'s results, and the thread is back where it stood                           |

A `move` relocates the rest of the whole chain, the statements after a `;` included, so a chain that should come home
says so with `back()`. A `t` that spells a sum of places (`~::{a,b}::`, `//{0,1}`) is a lane at each of its terms, run
at once and merged, `move(~::a::) + move(~::b::)`: the thread stays where it stands, each lane takes the rest of the
chain where it lands, and what follows a `back()` runs at home. The pairs nest like parentheses:
`move(~::a::).move(~::b::).back().move(~::c::).back().back()` walks a, b, a,
c, a, home, with no nested scope, and a move left open runs to the end of the chain. A `back()` with no open move is
refused where it runs.

A route moves hop by hop, as it is read (`*//0//1/data/g`): `move(<//0::a::b:://1::c::d::>)` is
`move(<//0::a::b::>).move(<//1::c::d::>)`, so each machine on the route resolves its own hop, and each hop is a move a
`back()` closes. A route's hops come before its data: past the data a `//` is data, so `//0/a//1/b` is one machine's
address, and the product chains the hops and joins the data (`<//a/b/c> * <//d>` is `//a//d/b/c`).

A frame is an address. A `>>` without `*` walks the uri graph (what is written under an address), and `*…>>` walks the
obj graph. A child is not written under its parent: the parent routes it, so its children are the keys of its route
table, and a `pop` takes the child's key away.

```mtron
mtron> push(~::xyz::)
mtron> *~.vid()
==>::xyz::
mtron> <::>.>>
==>/phaseshift
==>/deref-example
==>/sys
mtron> <::xyz::>.>>
==>::xyz::/sys
==>::xyz::/pattern
==>::xyz::/mem
==>::xyz::/net
==>::xyz::/instset
==>::xyz::/compiler
==>::xyz::/proc
mtron> *<::route>.dom()
==>::xyz::
mtron> pop()
mtron> *~.vid()
==>::
mtron> *<::route>.dom()
```
A pushed frame is its own scope (*components*): what it writes, imports and dials, and the fails its evaluations file,
are its own, and a `pop` retracts them, the frame's address included. A frame holds no peers until it dials one. A frame
lives in this process:
`push(<ws://localhost:8555/worker>)` is refused, and code reaches another process by being shipped there.

**Not yet**: the three instructions answer the whole machine, which over a wire is a large reply rather than a
reference.

`push_pop(c)` is `push()`, `c` and `pop()` in one instruction. The child gets a fresh label below the current machine,
compiles `c` with its own memory, instruction set and network levels, and applies it to the lhs. The child runs `c` to
its end before it is popped, and the results keep their types and coefficients. What `c` writes, imports and dials in
the child is retracted with it. The caller stands where it stood, also when `c` moves the thread, pops the child itself
or fails; a `c` that pops the caller's own machine leaves the thread in the machine that pop returns to, and a machine
`c` pushes and leaves standing is `c`'s to pop.

```mtron
mtron> 41.push_pop(plus(1))
==>42
mtron> 41.push_pop(-<[plus(1),plus(1),plus(2)].>-)
==>{2}42
==>43
mtron> push(~::caller::)
mtron> 41.push_pop(move(<::>).plus(1))
==>42
mtron> *~.vid()
==>::caller::
mtron> *<~::route>.dom()
mtron> pop()
```
## distribution

Distribution ships code over a client (`ws`, `http`, `mcp`) and returns values. `law_shard`
([the category graph](cat-instset-mtron.md)) emits $\mathrm{branch}(\mathrm{cut}(p_i, \mathrm{start}(\mathit{part}_i)
\cdot \mathit{program}), \ldots) \cdot \mathit{combiner}$, each lane the cut its $\mathrm{move}(p_i)$ compiles to and a
home lane the program alone; each lane runs on its own virtual thread, so the latency is
$\max_i \mathrm{RTT}_i$ rather than $\sum_i \mathrm{RTT}_i$. The layouts are catalogued in
[distributed computing](distributed-computing-mtron.md).

### workloads

A peer receives its configuration and its code in one message, since a binding made by one evaluation lives on that
thread's stack and is gone by the next. A **workload** is a rec of configuration and code, evaluated in a closure that
binds it:

```mtron
mtron> [db=>{4,5,6},code=>|(*workload/db.plus(2))](workload=>_){ !*workload/code.apply() }
==>6
==>7
==>8
```
`(workload=>_)` binds the rec on the evaluating frame's stack, and `|(…)` keeps the code inert until
`!*workload/code.apply()` runs it in that scope. A uri template reads the workload when the read runs, so one code
serves every peer:

```mtron
mtron> /usr/walk/mama/1 -> [trail=>'ridge',km=>12]
==>[trail=>'ridge',km=>12]
mtron> /usr/walk/mama/2 -> [trail=>'lake',km=>5]
==>[trail=>'lake',km=>5]
mtron> /usr/walk/puppy/1 -> [trail=>'ridge',km=>9]
==>[trail=>'ridge',km=>9]
mtron> [dog=>'mama',code=>|(*</usr/walk/${*workload/dog}/+/km>.sum().to(</usr/walk/total/${*workload/dog}>))](workload=>_){ !*workload/code.apply() }
==>17
mtron> [dog=>'puppy',code=>|(*</usr/walk/${*workload/dog}/+/km>.sum().to(</usr/walk/total/${*workload/dog}>))](workload=>_){ !*workload/code.apply() }
==>9
mtron> */usr/walk/total/+
==>9
==>17
mtron> */usr/walk/total/+.sum()
==>26
```
The configuration may carry a space. Constructing a space connects it, so a workload whose `db` is a `tblespace::T`
connects the receiving peer to the same backend:

```mtron
[db   =>tblespace::[pattern=></usr/data/#>,
                    host=><mariadb://…>,
                    driver=><org.mariadb.jdbc.Driver>,
                    route=>[</usr/data>=><>]]@~::mem/space/data,
 xyz  =>'east',
 code =>|(*</usr/data/${*workload/xyz}/+/amount>.sum().to(</usr/data/result/${*workload/xyz}/total>))](workload=>_){ !*workload/code.apply() }
```

The receiver compiles the code before the template is filled, so a database push-down (`SUM` in SQL) cannot fire on a
templated address; the peer reads the rows and sums them in mtron.

The multiserver fixture (one MariaDB, three satellites forked from one process) ships its workloads with a
hand-written `start([w_1,w_2,w_3]).select([to(s_1),to(s_2),to(s_3)]).merge()`, a legal program though not the compiled
form, which is a `branch`. The master creates every table before any satellite
exists, a satellite imports `/m/db/tble` and runs no DDL, and the master reads the results from the backend; only
acknowledgements travel home.

<!-- figure source: assets/tikz/mach-workload.tex — white ink on transparent (the site theme is dark); edit there, re-render with the tikz MCP server, drop the PNG in assets/ -->
<img src="../assets/mach-workload.png" alt="one master, three satellites, one shared MariaDB, drawn top to bottom. The master ships a workload to each satellite (solid arrows w1, w2, w3) as start([w1,w2,w3]).select([to(s1),to(s2),to(s3)]).merge(), and the acknowledgements come back up (dashed) into that merge, the latch. Each satellite is labelled with its binding — xyz=>'east', 'west', 'north' — and exchanges with the MariaDB below it (pull xyz/+, push result/xyz). A dotted arc from the master to MariaDB marks the master's own steps: 1. creates every table, 3. reads result/+. The legend: solid — a workload [db, xyz, code] ships, and evaluating it constructs the satellite's own space (construction is connection); dashed — the acknowledgements, merge() is the latch (no fail, counted through coefficients); dotted — the master's own writes and reads" width="100%" style="margin:0.3em 0 0 0"/>

### the gather

The gather completes when every lane, or every route of a `merge()`, has replied. Equal replies bulk: three replies of
`34` arrive as one obj
with coefficient 3, $34\{3\}$, so replies are counted through coefficients:

```mtron
mtron> {34,34,34}
==>{3}34
mtron> {34,34,34}.count()
==>3
```
A fail in the gather is a failed run, and `count()` counts a fail like any obj, so the gather is checked for fails
before it is counted. A peer that catches its own failure answers the recovery:

```mtron
mtron> 1.plus(a).catch(34)
==>34
```
**Not yet**: an uncaught failure does not arrive as itself; the master waits out its $2\,\mathrm{s}$ await of the lane
and
holds a timeout fail (`await timed out after 2000 ms`) in that peer's place.

`*~::net/host` answers the host the current machine runs on; peers forked on one host are told apart by their
service authority.

```mtron
mtron> *~::net/host
==>booger
```
## appendix — registered types

| under               | types (`::T`)                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                |
|---------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `/m/mach/component` | `compiler`, `parser`, `mtron_parser`, `rewriter`, `fixpoint_rewriter`, `identity_rewriter`, `resolver`, `scoring_resolver`, `firstfind_resolver`, `identity_resolver`, `selector`, `specificity_selector`, `firstfind_selector`, `binder`, `generic_binder`, `typer`, `memory`, `network`, `network/discovery`, `processor`, `processor/swarm_processor`, `processor/computer`, `processor/computer/swarm_computer`, `processor/computer/single_computer`, `processor/computer/raw_computer`, `processor/tracer`, `analyzer` |
| `/m/mach`           | `machine`, `component`, `thread`, `thread/core`, `thread/virtual`, `thread_executor`, `peer`, `listener`, `id_client`, `network_supervisor`, `monad`, `plan` (a rewrite rule as a value), `factory`, `analysis`, `analysis/counter`, `analysis/gauge`, `analysis/timer`                                                                                                                                                                                                                                                      |
| `/m/uri`            | `origin`, `path_encoding`, `authority`                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       |

`instset::T` is `/m/instset`, declared by the `m` instruction set.

## appendix — another language

A language is a parser that emits `code::T`:

1. register a `parser::T` subtype with a constructor;
2. emit mtron code — a value, an instruction or a `code::T`, each of which lifts into a program;
3. lift a non-`str` obj unchanged, so the compiler accepts what is already parsed;
4. wire it, `compiler::[parser=>my_lang::[=>]]`, or place it in a machine's `compiler` slot.

Rewriting, resolution, the type system, the processor and distribution are inherited. The smallest instance is a
two-word syntax (`add 6 to 1`) whose parser emits `6.plus(1)`.

## see also

* [mtron language reference](m-instset-mtron.md) — the surface the default parser reads.
* [mtron type system](type-system-mtron.md) — vid and tid, predicates, nominal and structural types.
* [the category graph](cat-instset-mtron.md) — the declared rewrites the rewrite stage consumes, and `?decq`.
* [distributed computing](distributed-computing-mtron.md) — the shard layouts.
* [machine architecture (Java)](../../metatron/references/machine-architecture-java.md) — classes and invariants.
* figure sources — `assets/tikz/mach-*.tex` (TikZ; the PNGs sit beside them in `assets/`).