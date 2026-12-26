---
name: mtron
description: understanding the language used to control metatron
---

# mtron: traversing the metatron graph

mtron is a functional, fluent, monadic language that manipulates the metatron environment.

To understand mtron, it's necessary to first understand how language, structure, and process are organized in metatron.

metatron's **structure** is abstractly defined as a [split graph](https://en.wikipedia.org/wiki/Split_graph) composed of
two vertex sets:
$V = U \cup O$. The set $U$ is the set of [uris](https://en.wikipedia.org/wiki/Uniform_Resource_Identifier) (**uniform
resource identifiers**) and they maintain an _intra-edge_ set defined by uri **path adjacency**. The set $O$ is the set
of objs (objects) whose _intra-edge_ set denote **shared/coupled state**. Finally, there exists a bi-directional
**inter-edge** set linking the uris in $U$ to
the objs in $O$ in a **reference/referent** relationship.

**NOTE**: the metatron uri/obj split graph will more conveniently be referred to as **the metatron graph**.

metatron's **process** is realized as a swarm of monadic traversers traversing the graph until they are either
filtered out of the computation or they reach a halt-state (the end of code they are processing).
A monad is defined as $M \subseteq (O \times I \times \Sigma)$, where $O$ is the set of objs of previous denoting the
current location of the monad, $I \subset O$ is the set of instructions/functions that update the monad's obj location
in $O$, and $\Sigma$ is any auxiliary state used by monads computing
beyond the stateless requirements of [regular path](https://en.wikipedia.org/wiki/Regular_language) traversals.
Instructions are assembled into code with two algebraic operations: $*$ for **serial
composition** and $+$ for **parallel branching**. In this way, the structure of code obeys the laws set forth by ring
theory. Code is written in
the functional **mtron**
language and compiled and executed using any of the various types of _machines_ within metatron.

## space: storage

A system that exposes a subset of the metatron graph is called a `space`. In the example below, a simple in-memory space
implementation is responsible for the declared `/a/#` subset of the uri address space (`#` is recursive wildcard).

```mtron
mtron> memspace::[pattern=>/a/#]@~::mem/space/a
```
<!-- figure source: assets/tikz/mtron-graph.tex (render recipe in that file) -->
<div style="display:flex; gap:1.5em; align-items:center; flex-wrap:wrap; margin:0.4em 0">
<div style="flex:1 1 20em; min-width:17em"><pre style="margin:0"><code class="language-mtron">     1  2  3
  0   ⋮  ⋮  ⋮ 
  ⋮ ┌─x──y──z
 ─a─┤      
    └─b─┬─c ⋯ |plus(2) 
     ⋰  └─d──e
[q=>r]   ⋮    ⋱
        'm'   [1.0,0xa5,true]
</code></pre></div>
<div style="flex:0 1 22%"><img src="assets/mtron-graph.png" alt="the /a graph: uri vertices a, x, y, z on the upper chain and b, c, d, e on the lower, drawn as circles and joined by solid edges; each uri is hung with its bare referent by a dotted line — 0 at a, 1 at x, 2 at y, 3 at z, [q=>r] at b, |plus(2) at c, 'm' at d, [1.0,0xa5,true] at e" style="width:100%; margin:0"/></div>
</div>

The same graph twice: the ASCII art on a character-cell grid, and the drawing. In the drawing the **circled** letters
are the uris (the vertices of $U$), **solid** edges are uri **path adjacency** (their intra-edges), and **dotted**
edges are **references to referents** (the inter-edges into $O$) onto the bare obj labels.

To construct the graph, a path syntax is used to denote a unique uri address. The primitive `->` (sugar'd
`ref`) instruction writes the **rhs** (right-hand side) obj to the **lhs** (left-hand side) uri.

```mtron
mtron> /a       -> 0
==>0
mtron> /a/x     -> 1
==>1
mtron> /a/x/y   -> 2
==>2
mtron> /a/x/y/z -> 3
==>3
mtron> /a/b     -> [q=>r]
==>[q=>r]
mtron> /a/b/c   -> |plus(2)
==>plus(2)
mtron> /a/b/d   -> 'm'
==>'m'
mtron> /a/b/d/e -> [1.0,0xa5,true]
==>[1.0,0xa5,true]
```
To retrieve stored objs, dereference their uris. The uri is the **reference**, the obj is the **referent** and the
process of moving from one to the other is called **dereferencing** (also known as **resolving**).

```mtron
mtron> */a
==>0
mtron> */a/x
==>1
mtron> */a/b
==>[q=>r,
    c=>plus(2),
    d=>[e=>[1.0,0xa5,true]]]
mtron> */a/b/c
==>plus(2)
mtron> */a/b/d
==>[e=>[1.0,0xa5,true]]
```
Of particular significance is the result of `*/a/b`: polys (`lst`, `rec`, `rel`)
maintain an internal uri scheme that interacts with the outer space's uri scheme. That interplay recurs throughout
mtron.

### uri categories

. **absolute**: a uri with a `/` prefix -- `/a/b`. . **relative**: with no `/` prefix -- `a/b`.
. **branch** : a uri with a `/` suffix -- `a/b/`. . **node** : with no `/` suffix -- `a/b`.

A uri's form is also its scope, so the form decides where a write lands:

| form                       | scope                                                                      |
|----------------------------|----------------------------------------------------------------------------|
| `ws://host:8555/a/b`       | across physical machines, through a dialed peer                            |
| `/a/b`                     | the machines of one JVM, where a mounted space indexes the path            |
| `a/b`                      | the machine's variable stack, shared by its threads                        |
| `inst(a/b=>int::T){...}`   | an instruction's argument uri: local to the thread that applies it         |

The writes above land because the first example mounted a `memspace` at `/a/#`. An absolute write needs a space that
indexes its path, and so does a write to a uri with a scheme or a host (`mydb:people/1`). A plain relative write
(`a -> 5`) lands on the variable stack, while `~/a` first resolves to an absolute uri under the machine's own vid.

### path bindings

A **path binding** names an arm of a uri read. The key matched by the shared wildcard heads a relation.
Its range is a rec of the labelled walks below that key, each step a rec of one key. Both arms here end in `name`.
The Taos resident contributes `sandy=>[A=>[town=>[name=>'Taos']],B=>[name=>'Sandy']]`.

```mtron
mtron> people -> [marko=>[name=>'Marko',town=>[name=>'Santa Fe']],sandy=>[name=>'Sandy',town=>[name=>'Taos']]]
==>[marko=>[name=>'Marko',town=>[name=>'Santa Fe']],
    sandy=>[name=>'Sandy',town=>[name=>'Taos']]]
mtron> *<people/{+/town:A,+:B}/name>
==>marko=>[A=>[town=>[name=>'Santa Fe']],
    B=>[name=>'Marko']]
==>sandy=>[A=>[town=>[name=>'Taos']],
    B=>[name=>'Sandy']]
```
Tags on the same arm nest in walk order. In the next read, Mesa contributes
`mesa=>[S=>[T=>[temp=>18]]]`. Ending the uri in `/` binds the listed entry at that endpoint, a rec of one key,
so the key `mesa/temp` comes along with its value: `[T=>[mesa/temp=>18]]`.

```mtron
mtron> stations -> [mesa=>[temp=>18],taos=>[temp=>23]]
==>[mesa=>[temp=>18],taos=>[temp=>23]]
mtron> *<stations/+:S/temp:T>
==>mesa=>[S=>[<T>=>[temp=>18]]]
==>taos=>[S=>[<T>=>[temp=>23]]]
mtron> *<stations/+:S/temp:T/>
==>mesa=>[S=>[<T>=>[mesa/temp=>18]]]
==>taos=>[S=>[<T>=>[taos/temp=>23]]]
```
Reusing a tag asks for the same value at both sites. Here only `2` occurs at both `start` and `end`.
Both walks appear under `A`. A missing required arm contributes no match. Equal walks add their
coefficients, and a shared prefix is returned once.

```mtron
mtron> ranges -> [start=>{1,2},end=>{2,3}]
==>[start=>{1,2},end=>{2,3}]
mtron> *<ranges/{start:A,end:A}>
==>ranges=>[A=>[start=>2,end=>2]]
```
## mtron crud cheat-sheet

|      do       | mtron sugar      | mtron inst                | what it does                                |
|:-------------:|------------------|---------------------------|---------------------------------------------|
|     write     | `a -> 5`         | `ref?A{?}<=uri(A{?}::T)`  | store `int::5` at address `a`               |
|  read clone   | `*a`             | `from?A{?}<=#{?}(uri::T)` | copy (dereference) the obj stored at `a`    |
|  read anchor  | `@a`             | `at?A{?}<=#{?}(uri::T)`   | couple (reference) to the obj stored at `a` |
| update anchor | `*/a >>= [d=>5]` | `update?A{?}<=#(A{?}::T)` | update a copy of the obj from `a`           |
| update anchor | `@/a >>= [d=>5]` | `update?A{?}<=#(A{?}::T)` | update the obj at `a`                       |

`->` takes the next obj alone. `b -> 4.plus(8)` stores `4`, and the `.plus(8)` applies to what the write returns, not
to what it stores. To store a computed value, compute it first and write it last with `to()`:

```mtron
mtron> b -> 4.plus(8)
==>12
mtron> *b
==>4
mtron> 4.plus(8).to(c)
==>12
mtron> *c
==>12
```
. `*` is a **clone reference**. `*a` copies the referent, where subsequent mutations do not affect the source obj.

```mtron
mtron> /a -> 5
==>5
mtron> */a + 6
==>11
mtron> */a
==>5
```
`@` is an **anchor reference**. `@a` couples the referent, where mutations propagate back to the source obj.

```mtron
mtron> /a -> 5
==>5
mtron> @/a + 6
==>11@/a
mtron> */a
==>11
```
**NOTE**: `update` (sugar'd `>>=`) is primarily used for a bulk mutation to a poly structure (a `rec` or `lst`). In
principle, any alteration to a reference is an "updating" operation.

### obj types

#### mono types

|    type    | examples                             |
|:----------:|--------------------------------------|
| `bool::T`  | `true` or `false`                    |
| `bytes::T` | `0xa5`, `0x[0-9a-f]`                 |
|  `int::T`  | `...,-2,-1,0,1,2,...`                |
| `real::T`  | `...,-1.012,0.0,1.134,2.377,...`     |
|  `str::T`  | `"a b"`, `'a b'`, `"""multi line"""` |
|  `uri::T`  | `mtron://host:8555/a/b/c?x=1&y=2`    |

#### poly types

| type  | examples              |
|:-----:|-----------------------|
| `rel` | `(k=>v)`              |
| `lst` | `[1,2,3,...]`         |
| `rec` | `[k1=>v1,k2=>v2,...]` |

#### call types

|  type  | examples                                           |
|:------:|----------------------------------------------------|
| `inst` | `inst?rng<=dom(arg0=>A::T,arg1=>B::T){ inst* }@op` |
| `code` | `[inst1,inst2,...,]`                               |

Finally, within the base types, there is `noobj` which is a mono/poly/call.

#### space types

A `space::T` refines `rec::T`. There are numerous spaces which tailored to storing and processing objs in uri space
according to their intended use and have different time and space considerations in doing so. Common spaces include:

|     type     | description                                                    |
|:------------:|----------------------------------------------------------------|
|  `memspace`  | in-memory trie data structure                                  |
|  `fsspace`   | file system with nested directories and symlinks as a space    |
| `mqttspace`  | mqtt broker with nested topics and topic references as a space |
| `tblespace`  | relational database with foreign key edges as a space          |
| `grphspace`  | graph database with native edges as a space                    |
| `dcmntspace` | document `$DBRef`/JSON nested edges as a space                 |
| `dckrspace`  | docker images, containers, volumes, networks, etc. as a space  |

The web is no space: an `http_server` (or `ws_server`) is a machine's presence at `~::net/listener/<key>`, and the
web is read through a constructed client, `http_client::[host => <http://#>]` — the gateway peer. A site's own client
answers for it before the gateway and sends the headers it declares, `header => ['Authorization' => 'Bearer <token>']`.

## processing: the fluent chain

mtron is built on **chained/nested function composition** with attention to each function's _domain_, _range_, and
_argument_ types. A function is encapsulated in an instruction (and `inst::T`). There are two types of instruction whose
difference is a function of whether their arguments are a `lst::T` or a `rec::T` where `rec::T` defined instructions
have a `lst::T` realization (the keys are stripped and value order determines argument order in the `lst::T` form).

```mtron
inst?dom<=rng(arg1,arg2,...)     { body }
inst?dom<=rng(k1=>v1,k2=>v2,...) { body }
```

An argument slot with a `{*}` coefficient takes every argument the call gives: a slot declared `uri{*}::T` binds both
labels of `out(knows,created)`, and the instruction's Java body reads it as `inst.args().orElse(lst()).values()`,
never `inst.arg(0)`. Names are uris: edge labels, rec keys, places and types are all uris, and a `str` is data, never
a name.

**IMPORTANT**: mtron sugar can make the language appear complex. Realize that every expression is a fluent chain of
nested
instruction calls. Append `.explain()` to any expression to get its structured explanation — the expression-level head
(dom/rng/inst count) is `>>desc`, the per-instruction stages (the ops, their dom/rng, args, and form) are `>>per_inst`,
and the unsugar'd text table is the lazy `>>format` inst (materialized in the interactive console):

```mtron
mtron> start(/a).rshift().rshift().rshift().explain()>>format
==>"""
    op      dom          rng      args     f    desc     c_dom  c_rng  c_out 
    start   noobj{0}::T  uri::T   [/a]     <j>  initial  {0}    {1}    {1}   
    rshift  uri::T       #{*}::T  [noobj]  <j>  scatter  {1}    {*}    {*}   
    rshift  A::T         B{*}::T           <j>  scatter  {1}    {*}    {*}   
    rshift  A::T         B{*}::T           <j>  scatter  {1}    {*}    {*}   
   """
mtron> /a.>>.>>.>>.explain()>>format
==>"""
    op      dom          rng      args     f    desc     c_dom  c_rng  c_out 
    start   noobj{0}::T  uri::T   [/a]     <j>  initial  {0}    {1}    {1}   
    rshift  uri::T       #{*}::T  [noobj]  <j>  scatter  {1}    {*}    {*}   
    rshift  A::T         B{*}::T           <j>  scatter  {1}    {*}    {*}   
    rshift  A::T         B{*}::T           <j>  scatter  {1}    {*}    {*}   
   """
```
Traversing the graph non-sugar'd vs sugar'd (`>>` = `rshift`):

```mtron
mtron> start(/a).rshift()
==>/a/b
==>/a/x
mtron> start(/a).rshift().rshift()
==>/a/b/q
==>/a/b/c
==>/a/b/d
==>/a/x/y
mtron> start(/a).rshift().rshift().rshift()
==>/a/b/d/e
==>/a/x/y/z
mtron> /a.>>
==>/a/b
==>/a/x
mtron> /a.>>.>>
==>/a/b/q
==>/a/b/c
==>/a/b/d
==>/a/x/y
mtron> /a.>>.>>.>>
==>/a/b/d/e
==>/a/x/y/z
```
For a language to be universal it needs state, loop, and branch. State lives in space. Loop and branch are first-class,
as in this repeated traversal:

```mtron
mtron> /a.repeat(code=>>>, emit=>true)
==>/a
==>/a/b
==>/a/x
==>/a/b/q
==>/a/b/c
==>/a/b/d
==>/a/x/y
==>/a/b/d/e
==>/a/x/y/z
==>/a/b/d/e/0
==>/a/b/d/e/1
==>/a/b/d/e/2
mtron> /a.repeat(code=>>>, until=>loop()?>2, emit=>false)
==>/a/b/d/e
==>/a/x/y/z
```
where `loop()` yields the current iteration count of the enclosing `repeat`.

## a taste: multisets, symmetry, types

**Coefficients** -- `{n}v` reads as "n copies of v"; they propagate through arithmetic.

```mtron
mtron> {1,1,1,2,2,3}.plus(2)
==>{3}3
==>{2}4
==>5
mtron> {1,1,1,2,2,3}.plus(2).sum()
==>22
```
Where a brace stands decides what it means:

| written       | reading                                                                                       |
|---------------|-----------------------------------------------------------------------------------------------|
| `{2}plus(1)`  | before the name: unrolls in a row, so this is `plus(1).plus(1)`                               |
| `sum{2}()`    | between the name and the parentheses: parallel copies, so `{1,2,3}.sum{2}()` is `{2}6`        |
| `plus(1){+7}` | after the arguments: the instruction's body, not a coefficient                                |
| `{1,2}?>5`    | glued to a prefix sugar: that sugar's leading brace, so this is `{1,2}is(gt(5))` with no lhs  |
| `{1,2}.?>5`   | after a dot: the literal `{1,2}`, filtered                                                    |
| `?hop={0}3`   | in a query value, `{x}y` reads before a bare `{0}`: the value is `{0}3`, and `{0}` alone is noobj |

The stream sugars `-<`, `>-` and `-<|` are the exception to the glued rule: they read a glued brace as their lhs.

```mtron
mtron> 1.plus(1){7}       [-- 7: the body answers 7 --]
==>7
mtron> 1.plus(1){+7}      [-- 8: the body +7 applies to the lhs; the (1) goes unused --]
==>8
mtron> {1,2}.?>1          [-- 2: dotted, the sugar filters the literal --]
==>2
```
**Symmetry reduction** -- `>-` sums the coefficients of identical objs; a negative
coefficient is the interference:

```mtron
mtron> [{2}5,{3}5,7]>-     [-- constructive --]
==>{5}5
==>7
mtron> [{2}5,{-2}5,7]>-    [-- destructive: the 5s cancel --]
==>7
```
**Map, filter, projection, and reduce** (language reference section 8):

```mtron
mtron> {1,2,3,4}.map(+2)
==>3
==>4
==>5
==>6
mtron> {1,2,3}.is(gt(1))
==>2
==>3
mtron> [a=>1,b=>2,c=>3]==[a=>+10]
==>[a=>11]
mtron> {1,2,3,4}.reduce(|plus(0))
==>10
mtron> {1,2,3,4}.sum()             [-- shorthand for the above --]
==>10
mtron> {1,2,3,4}.prod()            [-- product instead of sum --]
==>24
```
**The barrier** -- look at the dom of `*reduce`: `reduce?rng=A&dom=A{*}(#{?}::T)`.
The `*` in `dom=A{*}` is a **barrier** that greedily aggregates the dom, and the rng
being `A` (i.e. `A{1}`) means the barrier is *reducing* -- it takes many to one.
`sum`, `prod`, and `reduce` are the same instruction in different clothing. A contract that states a one-obj form
over a `{*}` dom is no barrier: rec's `plus?rec<=rec{*}` takes each rec whole, its count with it.

**Types and validation** -- create a type with `tid::T[predicate][constructor]@vid` (stock types the VM and the
loaded modules already provide, like `person`, never need creating), then build values under it — construction
runs the type's checks, and casting (`.as(type::T)`) validates an existing value:

```mtron
mtron> import(/m/math,math)                     [-- module import, namespaced math --]
mtron> int::T[?>0]@posint                       [-- a new type: positive integers --]
mtron> rec::T[?[name=>str::T, age=>int::T]]@being
mtron> person::[name=>'marko', age=>29]         [-- the stock person type, constructed --]
==>person::[name=>'marko',age=>29]
mtron> being::[name=>'stynx', age=>33]
==>being::[name=>'stynx',age=>33]
```
## docq: read the code you are about to run

Do not guess at instruction signatures. Every instruction ships with documentation attached via the `?docq` query
processor. **Read the documentation of the code you are about to execute.**

**IMPORTANT**: An `inst::T` is identified by its operation, its domain and its range. If `dom` or `rng` are not
provided,
the default values are `#{?}` and `#{*}`, respectively.

```mtron
mtron> *plus?docq
==>docs::[obj=>plus?time<=time(time::T){<j>},
          dom=>'/m/math/time',
          rng=>'/m/math/time',
          args=>[0=>'/m/real'],
          desc=>"""[mapper] add two durations of the same time unit
   one-to-one...""",
          example=>['millis::1500.0 + millis::500.0   [-- millis::2000.0 --]']]
==>docs::[obj=>plus?metric<=metric(metric::T){<j>},
          dom=>'/m/math/metric',
          rng=>'/m/math/metric',
          args=>[0=>'/m/real'],
          desc=>"""[mapper] add two distances of the same metric unit
   one-to-o...""",
          example=>['meter::1500.0 + meter::500.0   [-- meter::2000.0 --]']]
==>docs::[obj=>plus?imperial<=imperial(imperial::T){<j>},
          dom=>'/m/math/imperial',
          rng=>'/m/math/imperial',
          args=>[0=>'/m/real'],
          desc=>"""[mapper] add two distances of the same imperial unit
   one-to...""",
          example=>['foot::12.0 + foot::36.0   [-- foot::48.0 --]']]
==>docs::[obj=>plus?datetime<=datetime(time::T){<j>},
          dom=>'/m/math/datetime',
          rng=>'/m/math/datetime',
          args=>[0=>'/m/real'],
          desc=>"""[mapper] shift a datetime forward by a duration
   one-to-one ...""",
          example=>['datetime::<//2026.08:9/14/30/00/000?tz=+0000> + second::30....']]
mtron> *plus?str<=str&docq
==>docs::[desc=>'no documentation available',
          obj=>plus?str<=str(str::T){<j>}]
mtron> *select?<=str&docq
==>docs::[desc=>'no documentation available',
          obj=>select?lst<=str(str::T){<j>}]
```
## references

The entry doc above is deliberately brief. These are the deep dives, keyed by task. Point: every one of them begins with
`?docq` of the things they cover -- start there before re-reading the prose.

### language & types

* [mtron language reference](references/m-instset-mtron.md) -- the whole surface in 23 sections: mono/poly/call
  types, coefficients, arithmetic and strings, `*` dereference, `.as(type::T)` casting, map/filter/group, merge/split,
  `>>`/`<<`, the `|` barrier, `>>=` update, `!*`/`!@` auto-references, path ops, failure handling, and the expression
  evaluation model.
* [mtron type system](references/type-system-mtron.md) -- types as an agent uses them: defining, reading and
  redefining a type; construction, casting and filtering, and the readings of `isa`; predicates, rec patterns and
  coefficients; refinement and the predicate stack; structural vs nominal admission; instructions over types;
  constructors; algebras declared in `?decq` (inheritance, declaring one, ordering by a projection); the rewrites they
  license; the typer's `audit` and `verify`; poly types and their three readings (tensor/fibered/path), lifting,
  covariance.
* [fascinations](references/fascinations-mtron.md) -- the surprising things mtron does, one section each, every example
  run by the docs pipeline: shipping a socket (a built obj travels as its data, so a `ws_client` sent to another
  machine makes that machine dial); rewriting code by pattern (a program is a value that code patterns match and
  `update` rewrites).

### execution & the machine

* [mach instruction set](references/mach-instset-mtron.md) -- `/m/mach`: the machine (`machine::T` and its five slots,
  and how a machine nests as a frame of reference) and, at its centre, the compiler with its process and structure branches. The process branch has four stages --
  `parser::T` (the language seam: any language can be parsed as long as it generates `code::T`) -> `rewriter::T` ->
  `resolver::T` (the walk plus its two collaborators, selector and binder) -> `typer::T` -- each an optional rec entry
  with a default, so `compiler::[=>]` loads both branches with their default stages. Then the
  processor that runs what the compiler produced, the other slots, threads, and the recipe for hosting another
  language.
* [distributed computing](references/distributed-computing-mtron.md) -- a practical guide, worked on the 108,818-edge
  graph in `src/test/resources/output.mtron` over two local nodes: spawning and connecting nodes, choosing a data
  placement, loading data from one source or many, adjacency list or edge list, `move()` as a parallel shell, `branch()`
  and `partition()`, graph statistics and traversals, and what to watch for on a real cluster. Deep dives cover places
  (roster, peer, prefix), the compilers behind `move`/`branch`/`partition`/`cut`, and collating analyses across peers.

### spaces & data sources

* [sys instruction set + fsSpace](references/sys-instset-mtron.md) -- one file, two docs: `/m/sys` (the guarded `bash`
  and its security modulators, `sleep`/`stdout`/`stdin`, mounted state) and the full `fsspace::T` tour (configuration,
  MIME detection and the mime-to-tid map, `?mimeq` typed strings, file read/write, binary and structural reads,
  pattern-based access, `lineq` line-level editing).
* [math instruction set](references/math-instset-mtron.md) -- `/m/math`: the unit types (`time`, `datasize`,
  `currency`), the `datetime` uri and its construction/arithmetic, `normalize` and the trig/rounding instructions, and
  the `pi`/`e` constants.
* [geo instruction set](references/geo-instset-mtron.md) -- `/m/math/geo`: GeoJSON with the JSON taken out — six
  list-shaped types where a point IS a position, a line IS an ordered list of points and a polygon IS a list of lines
  (`geo:geometry`/`geo:point`/`geo:line`/`geo:polygon`, plus `geo:bbox`/`geo:bbox2d`/`geo:bbox3d`); every `Multi*` is
  a coefficient, a Feature is a rec with a `geo:`-prefixed fiber, and the geodesic/planar measures a space without
  native spatial support needs (`geo:distance`, `geo:length`, `geo:area`, `geo:coordinates`), the containment FILTER
  (`has` for the container, `geo:inside` for the contained), the shape reductions as casts (`as(point::T)` is the
  centroid, `as(bbox2d::T)` the envelope), the `as(json::T)` and `geo:wkt()` encodings, the laws the family declares
  (`?decq`), and
  the `geoRewrite.pushdown` contract that lets a spatial space replace the algorithms with its own operator.
* [as-graph](references/cat-instset-mtron.md) -- every `as` instruction read as a property-graph edge (label `as`,
  outV the dom, inV the rng) and `?asq` as its property map: the six edge kinds and what each means when you add a
  cast, how to read an edge that no row declares, the fully generic arg-type cast behind a plain tag, and the
  implicit ancestor casts.
* [web instruction set](references/web-instset-mtron.md) -- `/m/web`: the protocol surfaces and MIME document types,
  `route::T` mount tables and the literal-prefix rule, templated route values, mounting an obj, MCP server->client
  notifications over a `?subq` envelope, tool registration, and what is not available yet.
* [tble instruction set](references/tble-instset-mtron.md) -- `/m/db/tble` and `tblespace::T`: a JDBC database as a
  space
  -- tables that appear from the first rec write, typed rows, the SQL rewrite family that pushes reads down into the
  backend, the key/value fall-through, `!*` foreign keys, and native `sql()`.
* [ui instruction set](references/ui-instset-mtron.md) -- `/m/sys/ui`: a widget as a rec whose state is its own
  map, `as?str<=widget(str::T)` to render one inline anywhere a str fits, the `style::T` keys (border, width,
  anchor, `top`/`left`, the viewport), the anchor arithmetic and the pointer vocabulary (chevron to move, corner
  marker to reshape), and the three insts `display`/`nano`/`less`.
* [dckrSpace](references/dckr-instset-mtron.md) -- Docker as a space: containers, images, volumes, networks, compose,
  remote hosts, `owner`-labelled ownership with `on_close` reaping, and an end-to-end SQLite container + tbleSpace
  walkthrough.
* [Connecting Data Sources](references/connecting-datasources.md) -- the pattern + route model, discovering a space's
  prefixes from `*~::mem/space/...`, `!*` lazy references, validation, and common failures.

### protocol & services

* [llm instruction set](references/llm-instset-mtron.md) -- `/m/ai/llm`: agents, models, features, skills and tools, and
  the Model Context Protocol on both sides -- `mcp_client::T` over streamable-http + sse, websockets or stdio, and
  `mcp_server::T` carried by http, ws or the process's own stdio (`bin/metatron --mcp`).
* [DSH Memory Bus](references/dsh-mtron.md) -- the first inter-harness memory adapter: a DSH zstd JSONL transcript
  becomes typed message recs, loaded and written into a native metatron agent memory tree.

### practice

* [Unsloth Training](references/unsloth-training-mtron.md) -- fine-tuning an LLM on mtron: dataset extraction via
  `@Training`, model selection, training, GGUF export, and Ollama/HuggingFace deployment.

**Not yet split out** (deep dives this entry doc points at, but which have no reference doc of their own):

* `qprocs` -- the `?q` family as a whole: `?docq` (each instruction's own doc), `?incrq` (increment q-proc —
  auto-increment), `?hasq`,
  `?statq` (address-level read/write heat), `?subq` (pubsub), `?asq` (an `as` instruction read as a property-graph
  edge: label `as`, outV its dom, inV its rng, and `?asq` the kinds of as-graph relation that edge participates in --
  `*as?nat<=int&asq`, narrowed by `?asq=[kind,...]`), and the fact that a qproc's data space is independent of
  the obj's. Only two corners are written down today: `?subq` in the
  [web instruction set](references/web-instset-mtron.md) (the MCP server->client notification envelope), and
  `?mimeq`/`?lineq` in the fsSpace half of [sys instruction set](references/sys-instset-mtron.md).
* the rest of the `>>=` update algebra -- `+[v]` set promotion and the HTTP PATCH door. Overlay merge, `+N`, `none`
  delete, and anchor-vs-clone *are* covered (language reference section 14); the door is specified in
  `docs/design/memory-server-architecture.md`.
* `httpPage` fetching -- the client side of the web carrier: `http://` dereference, HTML parse trees, traversal. The web
  doc's *see also* still points at a sibling `web_instset_mtron.md`, but that file is gone; the only surviving copy is
  a stale build artifact under `docs/website/skills/mtron/references/http-page-fetching.md`.