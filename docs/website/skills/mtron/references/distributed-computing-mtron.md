---
name: distributed-computing
description: |
  A practical guide to distributed computing in mtron, worked on the 108,818-edge graph in
  src/test/resources/output.mtron: spawning nodes and connecting to running ones, choosing where data lives, loading it
  from one source or from many, storing a graph as an adjacency list or an edge list, checking every node with move(),
  fanning work out with branch() and partition(), graph statistics and traversals, and what to watch for on a real
  cluster. Every example runs on four local nodes and a coordinator each time the site is built, so it can be copied
  as written.
  TRIGGER: When writing distributed mtron: spawning or connecting peers, placing or loading data over a cluster,
  fanning work out with move, branch or partition, reading a distributed plan with explain(), or profiling a cluster.
---

# distributed computing

This page demonstrates how to build a cluster of four nodes and a coordinator on one physical machine, then load a graph dataset into it, and finally, compute over it. The graph is distributed with metatron and is accessible at
`src/test/resources/output.mtron`. It has 108,818 edges (as `rel::T`) of the form `0=>1` which states that vertex `0` has an outgoing edge to vertex `1`. 

NOTE: A smaller 100 vertex `output_100.mtron` is provided and is useful for quick probes while learning. 

## 1. spawn nodes and connect to them

In metatron, the `::` component of a `uri::T` refers to a node's machine stack. It is possible to have multiple isolated machines with different connection topologies to other machines on other nodes all within the same set of nodes. In the context of this article, this is useful for generating scratch data and, when everything is confirmed "good", to `pop()` the machine and have its resources deallocated. The page builds its cluster in `push(::cluster::)`. 

NOTE: The term _cluster_ in metatron refers to a group of peers that are directly or indirectly connected to one another through peer relations. The machines on a node all share the same roster, but may have a different set of peers. In this way, there can be many metatron clusters over the same set of metatron nodes -- each with different connection topologies. These different topologies are referred to via the machine level of a `uri::T` -- `::`.

An address written `~::` names the current node's current machine: `::cluster::`.

The `clstr` module is metatron's first instruction set written completely in mtron. It provides a collection of useful utilities for managing a cluster. It spawns local JVMs and connects them. `{1,2,3,4}.harvest(boot)` starts one JVM per integer, `//1`
to `//4` listening on ports 1112 to 1115 (1111 plus the integer), runs `boot` in each as it starts, and dials them all.
The boot here is the `clstr` module itself, so each node can harvest too: `{1,2,3,4}.move(//{1,2,3,4}).harvest()` runs
the same harvest at every node, which connects every node to every other and names every node, itself included. That
is a full mesh. A route that names every node, as the placement in section 2 does, resolves at each of them, since a
node writes its own share through its own name. `//0` is left for the coordinator, which joins the cluster as a data
node in section 9. The plan below checks the mesh: a sum over a hundred unrolls is dealt to all four nodes.

```mtron
mtron> push(::cluster::)
mtron> import(*<lib:phaseshift/clstr/clstr.instset.mtron>,clstr)
mtron> {1,2,3,4}.harvest(*<lib:phaseshift/clstr/clstr.instset.mtron>)
==>[//1=>ws://localhost:1112/mtron,
    //2=>ws://localhost:1113/mtron,
    //3=>ws://localhost:1114/mtron,
    //4=>ws://localhost:1115/mtron]
mtron> {1,2,3,4}.move(//{1,2,3,4}).harvest()
==>{2}[//1=>ws://localhost:1112/mtron,
       //3=>ws://localhost:1114/mtron,
       //4=>ws://localhost:1115/mtron,
       //2=>ws://localhost:1113/mtron]
==>fail{2}::[inst apply failure: future get timed out after 5000 ms [FutureObj<250>] (at /m/inst/eval) [FutureObj<250>]]
mtron> 0.{0,100}plus(1).sum().explain()>>ext/topology/format
==>"""
        ┌─►//1─{1}─{54}─{1}─┐
        ├─►//2─{1}─{27}─{1}─┤
   {1}──┤                   ├─►//local─{4}─{1}
        ├─►//3─{1}─{13}─{1}─┤
        └─►//4─{1}─{7}──{1}─┘
   """
```
**NOTE**: a module is read from wherever its address points, not only from the file system:
`import(*<https://metatron.phaseshift.studio/lib/phaseshift/clstr/clstr.instset.mtron>,clstr)` loads the same module
from the website, and a harvest boots its nodes from that address as well as from this one.

Each node then gets what the rest of the page uses, from one statement each: the time units, and the directory that
holds the graph mounted under `res:` as this machine mounts it.

```mtron
mtron> move(//{local,1,2,3,4})..import(/m/math,math)
...
mtron> move(//{local,1,2,3,4})..fsspace::[pattern=>res:#,q=>[partq::[=>],mimeq::[=>]],route=>[res:=><src/test/resources/>]]@~::mem/space/res
```
The prefix table is how a name becomes a place: `//1` is the address the table binds to `1`. A machine that is already
running is reached the same way, by binding a name to its address and dialing it. Here `//one` names the JVM that
`//1` already names, and work sent to it runs there:

```mtron
mtron> <~::net/prefix/one> -> <ws://localhost:1112>
==>ws://localhost:1112
mtron> ws_client::[pattern=><ws://localhost:1112/mtron>]
...
mtron> move(//one)..5.plus(1)
==>6
```
Three listings link the machines of a cluster, each a different relation: the roster is what the system knows, a
peer is what a machine dialed, and the prefix table is what each machine calls the others. Figure 1 draws them over the
cluster this page builds, and the deep dive below describes each.

![the cluster: the coordinator and four nodes, linked by the roster, by peers and by names](images/distributed-computing-mtron/fig-01.svg)

<aside class="deep-dive" id="places">

**Deep dive: places, peers and names**

What the system knows, what a machine can reach, and what it calls each place are three separate listings, read in
that order when a place is resolved.

- **roster** (`*::net/roster`): what the system knows, one listing at the root, shared by every frame. A row says
  which dialect a machine answers in and which transport carries it there:
  `[machine=>[lab=>[mtron=>[ws=><ws://192.168.1.42:8555/mtron>]]]]`. Rows are filed with `+` and taken back with `-`,
  so an address two filers vouch for stays until both take it back. A row dials nothing: a roster machine is
  knowledge, not reach, and the planner never ships to it until it is named.
- **peer** (`*~::net/peer`): what this level dialed. Reach is never inherited: a pushed frame starts with no peers of
  its own, and a `pop` retracts what it dialed.
- **prefix** (`*~::net/prefix`): what a peer is called. `//name` resolves through the table, inherited by shadowing,
  so a frame can rebind a name its parent uses. Binding a name and dialing a peer are separate acts.
- **`//local`** is the current authority, read where it is used, as `~` is. No table holds it, and a sum may hold it
  beside peers: `move(//{local,1,2,3,4})` runs a lane here and one at each node.
- **discovery** files roster rows for the machines a protocol hears about. mDNS files each announcing instance and
  takes its rows back by name (`roster/discover` lists the protocols; `discover/+.?[status=>false]` is what is down).
- **the network supervisor** keeps a dialed link true: when the far side goes away the peer stays listed, offline, and
  is redialed with backoff ($0.5\,\mathrm{s} \cdot 2^k \le 10\,\mathrm{s}$); a request that needs it redials on
  demand. Reaching the configured `retry` limit (five consecutive failed redials by default) withdraws the endpoint from the peers, local prefixes, and roster. An owner's hang-up (`drop`, the client deleted, a `pop`) retracts the peer immediately. While a peer is
  offline, `law_shard` plans over the peers that answer.

The network's tables and the supervisor are documented in full in
[the mach instruction set](mach-instset-mtron.md#network).

</aside>

## 2. choose a data placement

A space's route decides where a write lands and where a read is served. The same address can be placed four ways:

| placement            | route                                   | a write lands                        | a read                                      |
|----------------------|-----------------------------------------|--------------------------------------|---------------------------------------------|
| one home             | `/data/g => <//1/data/g>`               | at `//1`                             | one place                                   |
| by key               | `/data/g => hash(<//{1,2,3,4}/data/g>)`     | at the place `hash` picks for its key | every place; a fold over it is dealt to them |
| a copy everywhere    | `/data/g => <//{1,2,3,4}/data/g>`           | at every place                       | one copy                                    |
| where it was loaded  | none: each node writes its own `/data/e` | where the lane that wrote it ran     | `*<//{1,2,3,4}/data/e>` reads every part        |

By key is the usual choice for a graph: a vertex's edges stay together, and every node shares the work of a fold.
One home is for data small enough that shipping it costs more than reading it. A copy everywhere suits data that is
read far more often than it is written, such as a lookup table every lane joins against. Where it was loaded is for
data that arrives already split, a file per node, and needs no shuffle.

Every node needs the same route, so the space is mounted at this machine and at each node in one statement (see
section 5 for `move()`). The graph is placed by key: each vertex's entry under `/data/g/` lands at the node `hash`
picks for it, and section 5 shows how the edges split once they are loaded.

```mtron
mtron> move(//{local,1,2,3,4})..memspace::[pattern=>/data/#,route=>[/data/g/=>hash(//{1,2,3,4}/data/g/)]]@~::mem/space/data
```
## 3. load data

**From one source, split into parts.** `?partq=4` splits the file into four byte ranges that end on whole entries, and
`-<` keys each part by its number, `1` to `4`. `partition()` sends each part to the node its key names, where the
lane reads it (`rng().*_`), folds its edges into an adjacency list (`sum()`) and writes it through the route
(`to(/data/g/)`). Each lane answers how many vertices it wrote, so four numbers travel home instead of the lists. The
`timeout()` rides in the lane: a node waits on its own clock, so a timeout written at home would leave each node's
writes to its sibling waiting the node's own 5 seconds (section 8). The file holds its edges as written, and the space
holds them per vertex, read back with `+`, one per stored edge. `dedup()` keeps one of each, and it reads the whole
store before `take(5)` sees the first five:

```mtron
mtron> *<res:output.mtron>.take(5)
==>0=>1
==>0=>2
==>0=>3
==>0=>4
==>0=>5
mtron> *<res:output.mtron?partq=4>.-<.partition(<//${dom()}> => _ => timeout(second::120.0).rng().*_.sum().to(/data/g/).count())
==>615
==>731
==>860
==>1772
mtron> */data/g/+.dedup().take(5)
==>243
==>246
==>2846
==>257
==>258
mtron> *<res:output.mtron>.count()
==>108818
mtron> */data/g/+.count()
==>100638
```
The two counts differ by the edges of the vertices whose edges straddle two parts. Both lanes write such a
vertex, and the second write replaces the first. Split the file where one vertex's edges end and the next one's
begin, or deal the edges by their source vertex, when every edge must arrive.

**From files already on every node.** When each node holds its own file, each reads it where it lies, and nothing is
shipped. Here every node reads its copy of the small file into a local edge list at `/data/e`, and the read below
gathers every part:

```mtron
mtron> move(//{1,2,3,4})..*<res:output_100.mtron>.to?rel{*}<=rel{*}(/data/e).count()
==>{4}100
mtron> *<//{1,2,3,4}/data/e>.count()
==>400
```
**From a remote source.** A node pulls from another machine by naming it. Here `//2` reads the edge list `//1` holds:

```mtron
mtron> move(//2)..*<//1/data/e>.count()
==>100
```
## 4. an adjacency list or an edge list

An edge list keeps each edge as written. An adjacency list folds the edges that leave a vertex into one entry,
`0=>{1,2,…}`, so `sum()` is the whole conversion. The first 100 edges leave two vertices, `0` and `47`:

```mtron
mtron> *<res:output_100.mtron>.count()
==>100
mtron> *<res:output_100.mtron>.group([dom()=>count()])
==>[0=>46,47=>54]
mtron> *<res:output_100.mtron>.sum()>>0
==>1
==>2
==>3
==>4
   ...
```
The adjacency list answers "what does `v` link to" in one read of `/data/g/v`. Placed by key, a vertex's neighbors
live at one node, so a traversal step is a local read. The edge list answers per-edge questions, such as counts and
filters, without building anything, and a node can append to it without reading what it holds.

```mtron
mtron> *</data/g/0>.count()
==>0
mtron> *<//{1,2,3,4}/data/e>.is(dom().eq(0)).count()
==>184
```
## 5. pull, push and move

A computation and its data meet in one of a few ways, and each sends something different across the network. Figure 2
draws them over the cluster, a color each, with one line of each color labeled by the step it runs:

- **pull**: a read brings data to the computation. `*<//{1,2,3,4}/data/g/+>` reads every node's part of `/data/g`
  here, and `*//1/data/g/+` reads `//1`'s alone.
- **push**: a write sends a value out. `<//3/data/g/x> -> y` writes the edge `x=>y` at `//3`.
- **walk**: one process moves from node to node, carrying what it computed:
  `0.move(//1).plus(*//local/data/g/+.count()).move(//2)…` adds each node's part to the total it carries.
- **fork**: a goto and get. `move(//{1,2,3,4})` sends a copy of the process to every node at once, and home gets back
  what each one answers.

The frame of reference is the machine a chain stands in: a pull or a push leaves it here, and a move takes it to the
data. At a node, `//local` names that node, so `*//local/data/g/+` reads its own part.

![pull, push, walk and fork over the cluster, a color each](images/distributed-computing-mtron/fig-02.svg)

On the cluster: a pull of `//1`'s part, a push of an edge to `//3`, read back and taken back so `/data/g` holds the
graph alone, and a move that counts `//1`'s part where it lies, so one number comes home:

```mtron
mtron> *//1/data/g/+.count()
==>36498
mtron> <//3/data/g/x> -> y
==>y
mtron> *//3/data/g/x
==>y
mtron> <//3/data/g/x> -> noobj
mtron> move(//1)..*//local/data/g/+.count()
==>36498
```
With a sum of places, `move(//{1,2,3,4})..code` runs `code` at each node and brings the answers home, which makes it a
parallel shell: the same check at every node, one answer each. Use it to confirm a cluster is configured alike:

```mtron
mtron> move(//{1,2,3,4})..*<res:output_100.mtron>.count()
==>{4}100
mtron> move(//{1,2,3,4})..*~::proc/tracer/timeout/future
==>millis{4}::5000.0
mtron> move(//{1,2,3,4})..*//local/data/g/+.count()
==>36498
==>39875
==>13175
==>11090
```
The first line checks that each node reads the file through its own `res:`. The second is how long each node waits
for a reply, 5 seconds by default, which is why the load in section 3 carries its own `timeout()`. In the last,
`//local` names the node the line runs at, so it counts that node's own part of `/data/g`: how `hash` split the
edges.

## 6. branch() and partition()

`branch()` copies its input to every lane, and `partition()` deals each member to the lane its key picks. Both are
**layouts**: you choose where each lane runs. With no layout at all, the planner chooses (the count below).

```mtron
mtron> 5.branch(//1 => plus(1), //2 => plus(2))
==>6
==>7
mtron> {1,2,3,4,5,6}.partition(<//${mod(2) + 1}> => _ => plus(10))
==>13
==>15
==>11
==>12
==>14
==>16
mtron> {1,2,3,4,5,6}.partition(<//${mod(2) + 1}> => _ => plus(10)).explain()>>format
==>"""
    op         dom          rng        args                                   f    desc     c_dom  c_rng  c_out 
    start      noobj{0}::T  int{6}::T  [{1,2,3,4,5,6}]                        <j>  initial  {0}    {6}    {6}   
    partition  int{*}::T    #{*}::T    [<//${mod(2) + 1}>=>(id()=>plus(10))]  <j>  gather   {*}    {*}    {*}   
   
   {6}────►//${mod(2) + 1}─{0,6}─{0,6}───►//local─{0,6}
   
    {1,2,3,4,5,6}_{${mod(2) + 1}}+10
   """
```
A layout's dom coefficient says how many monads it takes from the running pool before it distributes them:

- **lazy barrier**: `partition?{1,100}(…)` works in batches of 100 monads (the simple case, with no bulking). When 100
  monads reach the partition, it distributes them across its indexed branches, then waits for another 100. When fewer
  are left, say 34, 34 is within `{1,100}` and they go as the last batch. `partition?{100}(…)` would be a type error
  unless the number of monads on its lhs were a multiple of 100.
- **barrier**: `partition?{*}(…)` waits until no more monads arrive on its lhs, then distributes them across its
  branches in one bulk distribution.

When `x` is the total number of monads on the lhs, `partition?{x}` = `partition?{1,x}` = `partition?{*}`. Nested in a
lane, a partition takes from that lane's pool, the monads the lane received. Below, each lane counts what one
distribution hands it: the barrier hands each lane its whole share once, and the lazy barrier a share of each batch
of four:

```mtron
mtron> {1,2,3,4,5,6,7,8,9,10}.partition?{*}(<//${mod(2) + 1}> => _ => count())
==>{2}5
mtron> {1,2,3,4,5,6,7,8,9,10}.partition?{1,4}(<//${mod(2) + 1}> => _ => count())
==>{4}2
==>{2}1
mtron> {1,2,3,4,5,6}.partition?{6}(<//${mod(2) + 1}> => _ => count())
==>{2}3
mtron> {1,2,3,4,5,6}.partition?{1,6}(<//${mod(2) + 1}> => _ => count())
==>{2}3
```
A layout you write is kept as written, and the planner plans the stretches around it. Here the count before the
branch is still dealt to the nodes that hold the data, and the branch then sends its total to both:

```mtron
mtron> */data/g/+.count().branch(//1 => _, //2 => _).sum().explain()>>format
==>"""
    op      dom        rng        args                                                                 f    desc      c_dom  c_rng  c_out 
    branch  A{?}::T    int{*}::T  [cut(<ws://localhost:1112?hop=0>,*</data/g/+?hop=0>.count?int<=()),  <j>  standard  {?}    {*}    {*}   
                                   cut(<ws://localhost:1113?hop=0>,*</data/g/+?hop=0>.count?int<=()),                                     
                                   cut(<ws://localhost:1114?hop=0>,*</data/g/+?hop=0>.count?int<=()),                                     
                                   cut(<ws://localhost:1115?hop=0>,*</data/g/+?hop=0>.count?int<=())]                                     
    sum     int{*}::T  int::T                                                                          <j>  reducer   {*}    {1}    {1}   
    branch  int{?}::T  #{*}::T    [cut(ws://localhost:1112,id()),                                      <j>  standard  {?}    {*}    {*}   
                                   cut(ws://localhost:1113,id())]                                                                         
    sum     #{*}::T    #::T                                                                            <?>  reducer   {*}    {1}    {1}   
   
        ┌─►//one─{*}─{*}─{1}─┐
        ├─►//2───{*}─{*}─{1}─┤                   ┌─►//one─{1}─{1}─┐
   {*}──┤                    ├─►//local─{4}─{1}──┤                ├─►//local─{2}─{*}
        ├─►//3───{*}─{*}─{1}─┤                   └─►//2───{1}─{1}─┘
        └─►//4───{*}─{*}─{1}─┘
   
    Σₚ ((+).count()).id() = Σₖ (Σₚ (Δₚ+).count()).id()
   """
```
<aside class="deep-dive" id="lanes">

**Deep dive: move, branch, partition and cut, and the two compilers**

- **`move(p)`** changes the machine the rest of the chain runs at. It is never compiled past: the nomadic extractor
  cuts the chain at the first `move`, `push`, `pop` or `cut`, and a move becomes **`cut(p, tail)`**, which ships the
  input and the tail to `p`, where that machine compiles the tail over its own peers. A sum of places,
  `move(//{1,2,3,4})`, is a cut at each term, started and merged as a branch's lanes are. `back()` closes the nearest
  open move, and `explain()` and `profile()` end a moved tail, so a plan is always explained at home.
- **`branch(p => code, …)`** is a lane per key, each handed the whole input; its merge is the sum of what the lanes
  answer. **`partition(k => code, …)`** routes each member down the first key its walk matches, so each lane gets a
  share. A key template, `<//${mod(2) + 1}>`, computes a member's place as it is routed.
- **The process compiler** turns source into code: the parser reads an obj, and the rewriter applies the instruction
  sets' sugar, rewrite, instruction and type passes. `law_shard`, the rule that deals a fold over the places holding
  its data, is one of those rewrites.
- **The structure compiler** turns a logical read into placed parts: the partitioner splits the address, the assigner
  places each part, and the referencer names how each is read. The decider then chooses among the candidate plans,
  by cost unless `~::compiler/decider/policy` says otherwise (`distributed` takes the first admissible owner plan).

The compilers are documented stage by stage in [the compiler](compiler-mtron.md), and the frames `move` changes in
[the mach instruction set](mach-instset-mtron.md#frames--push-move-pop).

</aside>

## 7. graph statistics and traversals

Counting `/data/g` runs three of figure 2's motifs side by side: the walk carries its total from node to node, the fork
gets a count back from each node, and the pull reads every part here. All three count the same edges. The walk is a
chain of waits, home on `//1`, `//1` on `//2` and so on, each on its own clock, so each machine it stands at opens its
own `timeout()`.
`*/data/g/+.count()` is the pull with the places left to the route, and its plan shows what the planner makes of it:
`law_shard`, the rule that deals a fold to the places holding its data, sends the count to each part, so only the
counts travel:

```mtron
mtron> 0.timeout(second::60.0).move(//1).timeout(second::60.0).plus(*//local/data/g/+.count())
         .move(//2).timeout(second::60.0).plus(*//local/data/g/+.count())
         .move(//3).timeout(second::60.0).plus(*//local/data/g/+.count())
         .move(//4).plus(*//local/data/g/+.count())
==>100638
mtron> {move(//{1,2,3,4}).*//local/data/g/+.count()}.sum()
==>100638
mtron> *<//{1,2,3,4}/data/g/+>.count()
==>100638
mtron> */data/g/+.count()
==>100638
mtron> */data/g/+.count().explain()>>format
==>"""
    op      dom        rng        args                                                                 f    desc      c_dom  c_rng  c_out 
    branch  A{?}::T    int{*}::T  [cut(<ws://localhost:1112?hop=0>,*</data/g/+?hop=0>.count?int<=()),  <j>  standard  {?}    {*}    {*}   
                                   cut(<ws://localhost:1113?hop=0>,*</data/g/+?hop=0>.count?int<=()),                                     
                                   cut(<ws://localhost:1114?hop=0>,*</data/g/+?hop=0>.count?int<=()),                                     
                                   cut(<ws://localhost:1115?hop=0>,*</data/g/+?hop=0>.count?int<=())]                                     
    sum     int{*}::T  int::T                                                                          <j>  reducer   {*}    {1}    {1}   
   
        ┌─►//one─{*}─{*}─{1}─┐
        ├─►//2───{*}─{*}─{1}─┤
   {*}──┤                    ├─►//local─{4}─{1}
        ├─►//3───{*}─{*}─{1}─┤
        └─►//4───{*}─{*}─{1}─┘
   
    (+).count() = Σₚ (Δₚ+).count()
   """
```
A keyed reduce counts each vertex's out-degree, a second one turns degrees into a distribution, and `order()` with a
select keeps the top three:

```mtron
mtron> *<res:output_100.mtron>.group([dom()=>count()])
==>[0=>46,47=>54]
mtron> *<res:output_100.mtron>.group([dom()=>count()]).-<.group([rng()=>count()])
==>[46=>1,54=>1]
mtron> *<res:output_100.mtron>.group([dom()=>count()]).-<.order(rng().neg())==[_]{3}
==>[[47=>54],[0=>46]]
```
`random(n)` draws an int below `n`, so `skip(random(n)).take(1)` picks a stored entry at random, a different one every
time the page is built, as a place to start a walk:

```mtron
mtron> */data/g/+.skip(random(3345)).take(1)
==>824
```
A traversal step can also name the vertex it reads with the address template `${_}`, and `repeat` runs a step until
its condition holds, each pass over a whole frontier dealt to the nodes:

```mtron
mtron> *</data/g/0>.count()
==>0
mtron> *</data/g/0>.*</data/g/${_}>.dedup().count()
==>fail::[no route of the partition admits fail::['inst apply failure: //0/data/g/2?hop=0 is not reachable from ::cluster::: no peer is dialed at ws://localhost:1111 (dialed at ::, but reach belongs to the machine that dialed it) (at /m/inst/from@1)']: [/m/inst/hash([ws://localhost:1112,ws://localhost:1113,ws://localhost:1114,ws://localhost:1115])=>{(<ws://localhost:1112?hop=0>=>/m/inst/count?/m/int<=()),(<ws://localhost:1113?hop=0>=>/m/inst/count?/m/int<=()),(<ws://localhost:1114?hop=0>=>/m/inst/count?/m/int<=()),(<ws://localhost:1115?hop=0>=>/m/inst/count?/m/int<=())}]]
mtron> {0}.repeat?<=int{*}(code=>*</data/g/${_}>,until=>loop()?>1).dedup().count()
==>fail::[no route of the partition admits fail::['inst apply failure: //0/data/g/2?hop=0 is not reachable from ::cluster::: no peer is dialed at ws://localhost:1111 (dialed at ::, but reach belongs to the machine that dialed it) (at /m/inst/from@1)']: [/m/inst/hash([ws://localhost:1112,ws://localhost:1113,ws://localhost:1114,ws://localhost:1115])=>{(<ws://localhost:1112?hop=0>=>/m/inst/count?/m/int<=()),(<ws://localhost:1113?hop=0>=>/m/inst/count?/m/int<=()),(<ws://localhost:1114?hop=0>=>/m/inst/count?/m/int<=()),(<ws://localhost:1115?hop=0>=>/m/inst/count?/m/int<=())}]]
```
**Memory.** A distributed computation holds what its lanes send home. Fold in the lane and send the result, as the
load in section 3 sends counts. A paged fold bounds what one step holds: `sum?<=rel{1,10}()` folds ten edges at a
time, answering one partial per page. And a `;` ends a statement without sending its lanes' answers home:

```mtron
mtron> *<res:output_100.mtron>.sum?<=rel{1,10}().count()
==>11
```
## 8. in the wild

- **Time.** A wait on the network gives up after the machine's future timeout, 5 seconds unless set. A rebuilt server
  is back to 5 seconds, so time long work with `timeout()`: `timeout(time).a.b` times the rest of the pipeline, and
  every wait inside it waits as long as the timeout has left. A timeout governs the machine it runs on: a lane at
  another node waits on that node's clock, so the lane carries its own `timeout()`, as the load in section 3 does. A
  time is a real with a unit, `second::60.0`; `second::60` is not a time.
- **Policy.** The decider picks a plan by cost. To prefer distributing whenever an owner plan is admissible, set
  `~::compiler/decider/policy -> distributed`, and `noobj` to go back to cost.
- **Peers check types.** A harvested node runs with every type check on, which a server's console may have off, so a
  chain that runs at home can fail at a node. Read the failure where it ran: `move(//1)..` the same chain.
- **Many nodes.** `?hop=n` deals a fold as a tree n levels deep instead of a star from one machine, so no one machine
  merges every part.
- **Profiles.** `profile()` times a chain where it runs, and a profiled lane answers its node's report.

```mtron
mtron> *~::proc/tracer/timeout/future
==>millis::5000.0
mtron> */data/g/+.count().profile()>>format
==>"""
     master //local   apply 1135.574 ms, 4 places
       places      4, gathered in 1135.574 ms (the master's apply, its gather wait included)
       place      objs  apply (ms)   share
       //one     36498     100.608   36.2%  straggler
       //2       39875      95.772   34.4%
       //3       13175      41.859   15.1%
       //4       11090      39.855   14.3%
       apply       min 39.855   max 100.608   mean 69.523 (ms)
       imbalance   1.45 (max ÷ mean apply)
       efficiency  0.061 (Σ lane apply ÷ (k × gather wait))
       tree        depth 1   leaves 4   objs 100638   lane time 278.093 ms
   ...
```
<aside class="deep-dive" id="analysis">

**Deep dive: analyzers, analysis and collation across peers**

Every measuring component keeps an `analyzer::T`: its meters (`counter::T`, `gauge::T` and `timer::T`), read live as
an `analysis::T` at `~::<component>/analyzer/analysis`. The processor counts each evaluation, its time and its
uncaught fails at `*~::proc/analyzer/analysis`, and `Analysis.Helper.merge` folds one analysis into another.

To profile a cluster, give every machine an analyzer kept at the same address. Each one profiles the evaluations it
runs from then on, and the analyses are collated at home under the names home gives the peers:

```mtron
<//{local,1,2,3,4}::proc/analyzer/profile> -> /data/results/run_1
[-- run the workload --]
<//{local,1,2,3,4}::proc/analyzer/profile> -> noobj
*::net/prefix.<<.-<[_ => mult(</data/results/run_1/analysis>).*_].sum?rec<=rec{*}().to(/data/results/run_1/peer)
*/data/results/run_1/format
```

The table has a row per probe and a column for the home machine (`//local`), one for each peer, and one for the total.
The analyzer, its settings and a data space's `?analq` are documented in
[the mach instruction set](mach-instset-mtron.md#analyzer).

</aside>

## 9. the coordinator as a data node

So far the coordinator holds no part of `/data/g`: the route names the four nodes. To hold a part, it needs a name
every machine can reach, and a place in the route. It listens on port 1110, every machine binds `//0` to that
listener, and each node dials it:

```mtron
mtron> ws_server::[origin=>ws://localhost:1110,route=>[/mtron=>mtron_ws]]
...
mtron> move(//{local,1,2,3,4})..<ws://localhost:1110/mtron>.to(~::net/prefix/0)
==>{5}ws://localhost:1110/mtron
mtron> move(//{1,2,3,4})..ws_client::[pattern=><ws://localhost:1110/mtron>]
...
```
The route table is part of the space's description. Mounting the space again, at the nodes and here, with a route that
places `/data/g` over five, replaces each store with an empty one, and the graph is loaded again in five parts, the
first sent to `//0`. Each node then counts its part through `//local`, the coordinator reads its own by its name,
`//0`, and the five parts sum to the graph:

```mtron
mtron> move(//{1,2,3,4})..memspace::[pattern=>/data/#,route=>[/data/g/=>hash(//{0,1,2,3,4}/data/g/)]]@~::mem/space/data
mtron> memspace::[pattern=>/data/#,route=>[/data/g/=>hash(//{0,1,2,3,4}/data/g/)]]@~::mem/space/data
mtron> *<res:output.mtron?partq=5>.-<.partition(<//${dom()-1}> => _ => timeout(second::120.0).rng().*_.sum().to(/data/g/).count())
==>474
==>566
==>617
==>760
==>1562
mtron> move(//{1,2,3,4})..*//local/data/g/+.count()
==>36466
==>39832
==>12804
==>11941
mtron> *//0/data/g/+.count()
==>28671
mtron> */data/g/+.count()
==>129714
```
## 10. clean up

`pop()` takes down what the pushed machine built: it reaps the nodes the machine harvested and drops the names it
bound. A space the machine mounted outlives it, so the spaces are unmounted first, and the coordinator's listener is
closed.

```mtron
mtron> ~::mem/space/data -> noobj
mtron> ~::mem/space/res -> noobj
mtron> ~::net/listener/ws/localhost/1110 -> noobj
mtron> pop()
```
## see also

* [the mach instruction set](mach-instset-mtron.md) — the network's tables, frames, and the analyzer.
* [the compiler](compiler-mtron.md) — the process and structure compilers, the decider and its policy.
* [Ring-Theoretic Distributed Computing](../../../articles/ring-theoretic-distributed-computing.html) — why a fold may
  run in parts and recombine, and the menu of distributed patterns the planner realizes.
* `lib/phaseshift/clstr/doc/clstr.doc.md` — spawning trees of JVMs, sibling names, ports and peer lifetime.