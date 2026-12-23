---
name: distributed-computing-motifs
description: |
  The motifs of distributed computing in mtron.
---

# distributed computing motifs

A **node** is a metatron virtual machine identified by a location, such as `//host`. A **cluster** comprises the
resources available at the vertices of four graphs taken together. These graphs form the cluster's **topology**.

| Layer            | How to read an edge `a => b`                                                                    |
|------------------|-------------------------------------------------------------------------------------------------|
| **Spawn graph**  | Node `a` spawned node `b` and owns its lifetime.                                                |
| **Roster graph** | Node `a` knows where `b` advertises a service, including its protocol, transport, and endpoint. |
| **Dial graph**   | Node `a` dialed `b` and holds the client for that connection.                                   |
| **Prefix graph** | At node `a`, a local name such as `//1` resolves to a listener on `b`.                          |

```mtron
$ bin/metatron "[boot=><boot/boot.mtron>,log=>info]"
                            PhaseShift Studio Presents
 ___      ___   _______  ___________   __  ___________  _______     ______    _____  ___
|"  \    /"  | /"     "|("     _   ") /""\("     _   ")/"      \   /    " \  (\"   \|"  \
 \   \  //   |(: ______) )__/  \\__/ /    \)__/  \\__/|:        | // ____  \ |.\\   \    |
 /\\  \/.    | \/    |      \\_ /   /' /\  \  \\_ /   |_____/   )/  /    ) :)|: \.   \\  |
|: \.        | // ___)_     |.  |  //  __'  \ |.  |    //      /(: (____/ // |.  \    \. |
|.  \    /:  |(:      "|    \:  | /   /  \\  \\:  |   |:  __   \ \        /  |    \    \ |
|___|\__/|___| \_______)     \__|(___/    \___)\__|   |__|  \___) \"_____/    \___|\____\)
                                                                          version 0.1-alpha
   :help for console features

[boot=><boot/boot.mtron>,log=>info,web=>[http/origin=><http://0.0.0.0:8777>,ws/origin=><ws://0.0.0.0:8555>],typer/check=>[inst_dom=>false,inst_rng=>false,type_pred=>true,obj_write=>true,code_re
solve=>false],local=>booger]

mounting boot/usr/# to /usr/# (count:noobj)
[INFO ] [boot] processed boot input: boot/boot.mtron [out: 12]
[INFO ] [boot] 	 END: evaluating provided boot loader: boot/boot.mtron

[INFO ] [boot] meTaTRoN successfully booted
mtron> 
```

## Spawn Graph

The console is loaded through a boot file. The boot file spawns a metatron node. The console's expressions are
evaluating at that node. For ease of reference, this node will be called the 'coordinator'. Import the `clstr:` module.
This module provides a collection algebraic types and instructions
that make managing a cluster easier than what is provided through the more barebones `/m/mach` `instset` (the machine
instruction set of the metatron).

```mtron
mtron> import(*<fs:lib/phaseshift/clstr/clstr.instset.mtron>,clstr)
```
Each stage uses the same pair of instructions. `generate_spread(code)` places the code on every edge.
The resulting rec is the input to `execute_spread()`, which runs each edge at its source with its target as input.

| stage          | source and input                         | Code passed to `generate_spread()`                                                                                     | result                                                                                         |
|----------------|------------------------------------------|------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------|
| spawn peers    | coordinator, given a child location      | `/m/mach/inst/spawn(<//localhost/${host()}>,_)`                                                                        | a listener URI for each child.                                                                 |
| reach peers    | coordinator, given the spawn results     | connect directly to the three returned listeners (bootstrap step below).                                               | the coordinator can send work to each child.                                                   |
| share prefixes | each peer receives name, then prefix row | `inst(){ rshift(name).to(::net/ghost) }` for the name and `inst(){ join(*::net/prefix).to(::net/prefix) }` for the row | each peer knows its own name and resolves its siblings to their listeners.                     |
| dial a clique  | each peer, given sibling prefixes        | `inst(){ split().rng().-<[host=>_].as(ws_client::T).barrier().rshift(host).count() }`                                  | each peer dials the listeners in its row. each of the three children reaches its two siblings. |

Next create a spawn graph. For the examples to follow, we will spawn 3 child nodes from the coordinator.
Store that single-row rec at `motifs/spawn` on the coordinator.

```mtron
mtron> [//local=>{//1,//2,//3}].to(motifs/spawn)
==>[//local=>{//1,//2,//3}]
```
Next, the `generate_spread()` forms a product of the lhs rec and code enabling the creation of a graph that specifies
code to be evaluated at each node as an edge (`rel::T`) between source and target. There is only one node thus far,
so the usefulness of this `clstr:inst` has not been made salient yet.

```mtron
mtron> *motifs/spawn.generate_spread(/m/mach/inst/spawn(<//localhost/${host()}>,_)).to(motifs/program)
==>[//local=>{[spawn(<//localhost/${host()}>,id())=>//1],[spawn(<//localhost/${host()}>,id())=>//2],[spawn(<//localhost/${host()}>,id())=>//3]}]
```
`execute_spread()` visits each reachable source node and applies the edge instruction to its target.
Here all three edges start at the coordinator. For target `//1`, the arguments to `spawn()` are
`//localhost/1` and `//1`. The coordinator boots a metatron node, records its listener in the
roster, and names the prefix. The result is a rec of the listener associated with each child.

```mtron
mtron> *motifs/program.execute_spread().to(motifs/listeners)
==>[//local=>{3}[=>]]
mtron> *::net/prefix
==>[//peer=>ws://localhost:39831/mtron]
```
<aside class="deep-dive" id="nested-spawn">

**Recursive Spawns**

In the main example the coordinator spawns three siblings. In this separate example the coordinator
spawns `//left`, then `//left` spawns its own child under the name `//right`. We run the example in
`::spawn_example::` so its peers can be released together. The returned listener is dialed by its
parent before the next expression crosses that hop.

```mtron
mtron> push(::spawn_example::)
[== ... ==]
mtron> move(::spawn_example::).spawn(<//localhost/left>,//left).to(motifs/left_listener)
==>ws://localhost:42079/mtron
[== ... ==]
mtron> move(::spawn_example::).timeout(millis::120000.0).move(//left).spawn(<//localhost/right>,//right).to(motifs/right_listener)
==>ws://localhost:33267/mtron
[== ... ==]
```
The coordinator resolves the first hop of `move(//left//right)`. The left child resolves the second.
Read a value stored at the grandchild through that route:

```mtron
[== ... ==]
mtron> move(::spawn_example::).move(//left//right).*::net/ghost
==>right
mtron> move(::spawn_example::).pop()
```
In the URI ring, `<//{left,right}>` is parallel: addition (`+`) gives one branch for each name.
`<//left//right>` is serial: multiplication (`*`) follows `//left` and then resolves `//right`
at the node reached. Multiply the parallel branches by that serial route and split the result
with `-<` to see the same two-hop suffix on each branch.

```mtron
mtron> <//{left,right}>
==><//{left,right}>
mtron> <//{left,right}> * //left//right
==><//{left,right}//left//right>
mtron> <//{left,right}> * //left//right -<
==>//left//left//right
==>//right//left//right
```
</aside>

### Naming Peers

With three existing servers, start here with their listener URIs bound to `//1`, `//2`, and `//3` in the
coordinator's prefix table. Store their three bindings as
`[//local=>{[//1=>endpoint1],[//2=>endpoint2],[//3=>endpoint3]}]` at `motifs/listeners` and the adjacency
record at `motifs/spawn`.
Dial their listeners from the coordinator. Now each child can be the source of a spread edge.
Give it a one-field record containing its name to store at `::net/ghost`. Each named read in the last expression should
return its own key.

```mtron
mtron> *motifs/listeners.rng().rng().-<[host=>_].as(ws_client::T).barrier().rshift(host)
mtron> *motifs/spawn.rng().-<[_=>-<[name=>_]].sum?rec<=rec{*}().
         generate_spread(inst(){ rshift(name).to(::net/ghost) }).execute_spread()
==>[fail::[inst apply failure: //1 is not reachable from ::: no peer is dialed at //1 (at /m/mach/inst/cut@1)]=>fail::[inst apply failure: //1 is not reachable from ::: no peer is dialed at //1 (at /m/mach/inst/cut@1)],
    fail::[inst apply failure: //2 is not reachable from ::: no peer is dialed at //2 (at /m/mach/inst/cut@1)]=>fail::[inst apply failure: //2 is not reachable from ::: no peer is dialed at //2 (at /m/mach/inst/cut@1)],
    fail::[inst apply failure: //3 is not reachable from ::: no peer is dialed at //3 (at /m/mach/inst/cut@1)]=>fail::[inst apply failure: //3 is not reachable from ::: no peer is dialed at //3 (at /m/mach/inst/cut@1)]]
mtron> 1.-<[//1=>*<//1::net/ghost>,//2=>*<//2::net/ghost>,//3=>*<//3::net/ghost>]
==>fail::[inst apply failure: /m/inst/from is not reachable from ::: no peer is dialed at //1::net (at /m/inst/split@1)]
```
## Dial Graph

Two children are siblings when they occur in the same parent's row. In a nested spawn plan,
`{*}>>` visits the child tables at every depth. Here `motifs/spawn` is already an adjacency
record. Read one whole relation per parent: for `//local=>{//1,//2,//3}`, the range holds all
three siblings. Give each child the other names from that range. A sole child contributes no edge.

```mtron
mtron> inst(tree=>rec::T){
         *tree.as(lst::T).merge().rng().inst?rec{*}<=rel(row=>rel::T){
           *row.rng().(src=>uri::T){ -<[*src=>*row.rng().is(neq(*src))] }
         }.sum?rec<=rec{*}()
       }@motifs/sibling_rule
```
```mtron
mtron> *motifs/sibling_rule.apply(*motifs/spawn).to(motifs/siblings)
==>[//1=>{//2,//3},
    //2=>{//1,//3},
    //3=>{//1,//2}]
```
Follow one coordinator edge through the spread below. The sibling rule uses the whole family;
its row for `//1` contains `//2` and `//3`. The symbols `u1`, `u2`, and `u3` stand for the
listener URIs returned by spawning. Both peer-side spreads use the same prefix rows.

<img src="images/distributed-computing-motifs-mtron/fig-02.svg" alt="Spawn adjacency becomes code and then listener results. The sibling rule and listeners determine each peer&#39;s prefix row, used first to install bindings and then to dial." width="52%">

The spawn result `R` retains both the family and its listeners. Recover the spawn edges from its
parent and child keys and apply the sibling rule. For each distinct source in the resulting dial graph,
collect the listener binding for each of its targets into a single prefix row.

```mtron
mtron> inst(tree=>rec::T){
         *tree.split().-<[dom()=>rng().dom()].sum?rec<=rec{*}().
           (spawn_graph=>rec::T){ *motifs/sibling_rule.apply(*spawn_graph) }.
           (dial=>rec::T){
             *dial.dom().dedup?uri{*}<=uri{*}().(src=>uri::T){
               *dial.split().is(dom().eq(*src)).rng().(dst=>uri::T){
                 *tree.rng().is(dom().eq(*dst))
               }.sum?rec<=rec{*}().-<[*src=>_]
             }.sum?rec<=rec{*}()
           }
       }@motifs/sibling_rows
```
```mtron
mtron> *motifs/sibling_rows.apply(*motifs/listeners).to(motifs/prefix_rows)
==>[=>]
```
The prefix graph already has the right shape for a spread: the source is the peer, and the target
is the row to install there. For example, the code at `//1` joins the bindings for `//2` and `//3`
into its own `::net/prefix`.

```mtron
mtron> *motifs/prefix_rows.generate_spread(inst(){ join(*::net/prefix).to(::net/prefix) }).execute_spread()
==>[=>]
```
Use the same rows again. This time each source opens a WebSocket client for every listener in its row
and counts the connected hosts. Read back the dial graph to check which peers those endpoints connect. Equality with the
planned sibling graph checks all six directed edges.

```mtron
mtron> *motifs/prefix_rows.generate_spread(inst(){
         split().rng().-<[host=>_].as(ws_client::T).barrier().rshift(host).count() }).execute_spread()
==>[=>]
mtron> 1.topology({//1,//2,//3},<::>).eq(*motifs/siblings)
==>fail::[inst apply failure: network prefix has no listener: //1 (at /m/mach/inst/topology@1)]
```
<img src="images/distributed-computing-motifs-mtron/fig-01.svg" alt="the roster, peer and prefix links from //local to //1, //2 and //3, and both ways among the three nodes" width="52%">

<aside class="deep-dive" id="topology-generators">

** Kernel and Generators **

Keep the spawn graph `S` at `motifs/spawn` as the **kernel**. It records who spawned whom. We can
change who should dial whom by applying a different instruction to that same value. Call that
instruction the **topology generator**. For example, the ring gives `//1` one outgoing edge;
the sibling clique gives it two. Neither computation needs to start another JVM.

<img src="images/distributed-computing-motifs-mtron/fig-03.svg" alt="One spawn graph supplies four possible dial graphs: tree, line, ring and clique. A selected graph supplies the prefix rows. Passing two different instructions to generate_spread on those rows builds the install program and the dial program." width="52%">

Here are four generators for this cluster. For the line and ring, take the numeric order of the
three child names, `//1`, `//2`, `//3`. The order is a choice we make when generating the dial graph.

```mtron
[== Tree: follow the spawn edges from parent to child. ==]
mtron> *motifs/spawn.id()
==>[//local=>{//1,//2,//3}]
[== Line: each child except the last dials its successor. ==]
mtron> *motifs/spawn.rng().is(neq(//3)).-<[_=><//${host().as(int::T).plus(1)}>].sum?rec<=rec{*}()
==>[//1=>//2,//2=>//3]
[== Ring: the last child dials the first. ==]
mtron> *motifs/spawn.rng().-<[_=><//${host().as(int::T).mod(3).plus(1)}>].sum?rec<=rec{*}()
==>[//1=>//2,//2=>//3,//3=>//1]
[== Clique: each child dials its siblings. ==]
mtron> *motifs/sibling_rule.apply(*motifs/spawn)
==>[//1=>{//2,//3},
    //2=>{//1,//3},
    //3=>{//1,//2}]
```
Once we have chosen the edges and looked up their listeners, the rows $P$ are fixed.
This is where `generate_spread(c)` is **higher order**: its argument `c` is an instruction,
and the returned record is a program carrying that instruction on every edge. In the walkthrough
above, the same row at `//1` first carries the code that installs its prefix bindings, then the code
that dials its listeners. Execute the first program, then the second. Changing the topology generator
changes the neighbors; changing `c` changes the work done with those neighbors.

</aside>

### Algebraic Composition of Cluster

The following article-local instruction takes the spawn result and a rule as one job. It dials the
listeners from the coordinator, carries each child's name to that child, and applies the supplied
rule to the spawn result. The last two steps install the prefix rows and dial their targets.
Each `side()` passes its input along, so the result is the prefix graph used to wire the nodes.

```mtron
mtron> inst(job=>rec::T){
         *job/tree.side(rng().rng().-<[host=>_].as(ws_client::T).barrier()).
           side(rng().dom().(child=>uri::T){ *child.cut(*child,to(::net/ghost)) }).
           (tree=>rec::T){ *job/rule.apply(*tree) }.
           side(split().(row=>rec::T){ *row.dom().prefix(*row.rng()) }).
           side(dom().dedup?uri{*}<=uri{*}().connect())
       }@motifs/wire
```
A hash can select any of the three owners, including the node doing the lookup. For loading, each
source therefore needs the full listener table. From the sibling cluster above, publish the table
to each child and dial the newly added self-edge.

```mtron
mtron> *motifs/listeners.rng().dom().prefix(*motifs/listeners.rng().sum?rec<=rec{*}())
mtron> *motifs/listeners.rng().dom().connect()
```
We can request that topology from the outset by changing the rule. Collect the three listener
bindings in one table and give each owner a row containing that table.

```mtron
mtron> inst(tree=>rec::T){
         *tree.rng().sum?rec<=rec{*}().(owners=>rec::T){
           *owners.dom().-<[_=>*owners].sum?rec<=rec{*}()
         }
       }@motifs/owner_rows
```
On a fresh coordinator with the definitions above, this single expression spawns, names and wires
the three owners for data loading. Substituting `*motifs/sibling_rows` as the rule gives the six-edge
sibling graph instead. The stepwise session is already ready to load.

```mtron
*motifs/wire.apply([//local=>{//1,//2,//3}].generate_spread(/m/mach/inst/spawn(<//localhost/${host()}>,_)).execute_spread().-<[tree=>_,rule=>*motifs/owner_rows])
```

## Data Graph

Every node gets a `/data/#` space whose route sends each vertex of `/data/g` to the node identified by `hash()`, and
an
`fs:` space that reads a file in parts.

```mtron
[== demonstrating the role of hash ==]
mtron> 0.{0,100}plus(1).hash(<//{1,2,3}>)
==>{30}//3
==>{38}//1
==>{33}//2
```
```mtron
[== a distributed memspace share the same uri pattern ==]
mtron> move(<//{local,1,2,3}>).
         .memspace::[pattern=>/data/#,
                     route=>[/data/g => hash(<//{1,2,3}/data/g>)]]@::mem/space/data
==>fail::[inst apply failure: //1 is not reachable from ::: no peer is dialed at //1 (at /m/mach/inst/cut@0)]
==>fail::[inst apply failure: //2 is not reachable from ::: no peer is dialed at //2 (at /m/mach/inst/cut@0)]
==>fail::[inst apply failure: //3 is not reachable from ::: no peer is dialed at //3 (at /m/mach/inst/cut@0)]
[== each node needs a fsspace to reach its partition off disk ==]
mtron> move(<//{local,1,2,3}>).
         .fsspace::[pattern=>fs:#,
                    q=>[partq::[=>],mimeq::[=>]],
                   route=>[fs:=><.>]]@::mem/space/fs;
==>fail::[inst apply failure: //1 is not reachable from ::: no peer is dialed at //1 (at /m/mach/inst/cut@0)]
==>fail::[inst apply failure: //2 is not reachable from ::: no peer is dialed at //2 (at /m/mach/inst/cut@0)]
==>fail::[inst apply failure: //3 is not reachable from ::: no peer is dialed at //3 (at /m/mach/inst/cut@0)]
```
The qproc `?partq` splits the file into a specified number of disjoint byte ranges that are shifted to account for obj
boundaries. Each part is an address, so the node that dereferences it reads only its own bytes.

```mtron
mtron> *<fs:src/test/resources/output.mtron?partq=3>
==>[1=><fs:src/test/resources/output.mtron?partq=1-430475>,
    2=><fs:src/test/resources/output.mtron?partq=430475-860932>,
    3=><fs:src/test/resources/output.mtron?partq=860932-1291398>]
```
Allow up to 120 seconds for a remote batch write on each participating node. Each part goes to a node that sums the
edges into an adjacency list and writes the list to `/data/g/`. The
memspace route redirects (or not) each vertex parsed at a node to the node `hash()` returns. Finally, `;` is sugar for
`end?{0}<=A{*}` (the terminal instruction -- the dual of `start?A{*}<={0}`). It ends the branch's computation by sinking
the output to `noobj` after the routed write. Only the stored graph is needed by the next computation.

```mtron
mtron> move(<//{local,1,2,3}>)..@::proc/tracer/timeout >>= [future=>millis::120000.0]
==>fail::[inst apply failure: //1 is not reachable from ::: no peer is dialed at //1 (at /m/mach/inst/cut@0)]
==>fail::[inst apply failure: //2 is not reachable from ::: no peer is dialed at //2 (at /m/mach/inst/cut@0)]
==>fail::[inst apply failure: //3 is not reachable from ::: no peer is dialed at //3 (at /m/mach/inst/cut@0)]
==>[future=>millis::120000.0]
mtron> *<fs:src/test/resources/output.mtron?partq=2>.-<.
         timeout(second::120.0).
         partition(<//${dom()}> => _ =>
           rng().*_.sum().to?<=#{*}(/data/g/);)
==>fail::[inst apply failure: //1 is not reachable from ::: no peer is dialed at //1 (at /m/mach/inst/cut@1)]
==>fail::[inst apply failure: //2 is not reachable from ::: no peer is dialed at //2 (at /m/mach/inst/cut@1)]
```
<aside class="deep-dive" id="barrier_writes">

**Barrier Writes: `to()` vs. `to?<=#{*}`**

The domain coefficient says how many monads an instruction takes from the running pool at each evaluation. `to()` takes
one
at a time, so each entry is its own routed write: a node that holds 1,345 vertices makes 1,345 writes, most of them to
another node. Instructions with dom `{*}`-coefficients are called **barriers** and the write form `to?<=#{*}()`, writes
the entire monad pool at once. The resultant graph is the same; only the number of individual writes changes. On three
local nodes, the time went from ~42 seconds to ~10 seconds.

</aside>

Each node holds a share of the graph, and the route reads them together.

```mtron
mtron> 1.-<[*<//1::net/ghost>=>*<//1/data/g/+>.count(),
            *<//2::net/ghost>=>*<//2/data/g/+>.count(),
            *<//3::net/ghost>=>*<//3/data/g/+>.count()]
==>fail::[inst apply failure: /m/inst/from is not reachable from ::: no peer is dialed at //1::net (at /m/inst/split@1)]
mtron> */data/g/+.count()
==>fail::[inst apply failure: //1/data/g/+?hop=0 is not reachable from ::: no peer is dialed at //1 (at /m/inst/from@0)]
```
## Profile the computation

Read the accumulated analyzer statistics at the coordinator.

```mtron
mtron> *::proc/analyzer/analysis
==>analysis::[computer=>[
               raw_computer=>[count=>counter::29],
               single_computer=>[count=>counter::206],
               swarm_computer=>[count=>counter::129]],
              eval=>counter::364,
              fail=>counter::31,
              time=>timer::[
               count=>364,
               total=>15965056967,
               min=>37961,
               max=>4989341835]]
```
Another process analyzer can be created to record statistics for as long as it is alive. Thus, to analyze a particular
expression or series of expressions, create the analyzer, evaluate the expressions of interest, and then turn the
analyzer off.

```mtron
mtron> <//{local,1,2,3}::proc/analyzer/profile> -> /data/results/run_1
==>/data/results/run_1
mtron> */data/g/+.count()
==>fail::[inst apply failure: //1/data/g/+?hop=0 is not reachable from ::: no peer is dialed at //1 (at /m/inst/from@0)]
mtron> *::net/prefix.<<.-<[_ => mult(</data/results/run_1/analysis>).*_].sum?rec<=rec{*}().to(/data/results/run_1/peer);
mtron> */data/results/run_1
==>analyzer::[state=>!λ(#{*}::T){<j>},
              format=>!λ(#{*}::T){<j>},
              analysis=>!λ(#{*}::T){<j>},
              mute=>!λ(#{*}::T){<j>},
              peer=>[=>]]
mtron> */data/results/run_1>>format
==>"""                                                                                       
    probe                                 meter   value count total ns min ns   max ns    
    apply/apply                           timer         17    63179199 8065     38707783  
    apply/next                            timer         17    21791    521      2044      
    apply/split                           timer         6     112273   15039    20890     
    cache/hits                            counter 19165                                   
    cache/misses                          counter 5                                       
    flow/c_sum                            counter 14                                      
    flow/monads                           counter 22                                      
    flow/processors                       counter 12                                      
    per_inst/0/c_out                      counter 8                                       
    per_inst/0/monad_out                  counter 8                                       
    per_inst/0/time                       timer         8     1023141  8065     750375    
    per_inst/1/c_in                       counter 8                                       
    per_inst/1/c_out                      counter 3                                       
    per_inst/1/monad_in                   counter 8                                       
    per_inst/1/monad_out                  counter 7                                       
    per_inst/1/time                       timer         6     1249136  30587    306318    
    per_inst/2/c_in                       counter 2                                       
    per_inst/2/c_out                      counter 1                                       
    per_inst/2/monad_in                   counter 2                                       
    per_inst/2/monad_out                  counter 2                                       
    per_inst/2/time                       timer         2     59240067 20532284 38707783  
    per_inst/3/c_in                       counter 1                                       
    per_inst/3/c_out                      counter 1                                       
   ...
mtron> <//{local,1,2,3}::proc/analyzer/profile> -> noobj
```
For a single expression, `profile()` reports the work each node did on its part, which node finished last, and how
evenly the work was spread.

```mtron
mtron> */data/g/+.count().profile()>>format
==>"""
     stage     min (ms)   max (ms)
     rewrite      8.134      9.992
     resolve      0.010      0.031
     apply        5.561      6.311
     insts     2
     resolve sub-stages (avg ms):
       inst-resolve         1.302   43.9%
       generic-binding      1.307   44.1%
       inst-composition     0.358   12.1%
     rewrite rules:
                   law_shard           branch_factor       derivation_contractiongremlin_count       gremlin_pushdown    sql_count           
         insts.in  20                  20                  20                  20                  20                  20                  
         insts.out 20                  20                  20                  20                  20                  20                  
         time(ms)  30.699              5.236               1.158               0.686               0.396               0.375               
         TOTAL     inst.in 2   inst.out 2   time(ms) 42.168
     apply sub-stages (avg ms):
       split        0.018    4.1%
       apply        0.432   95.6%
       next         0.002    0.3%
     per-instruction (per iteration):
                   from      count     
         in.monad  0         1         
         in.coeff  0         1         
         out.monad 1         1         
         out.coeff 1         1         
         time(ms)  0.432     0.000     
     flow       monads=15 coeff-sum=10 compression=0.67 processors=10
     cache     hits=33958 misses=0 hit=100.0%
   """
```
## Deep dive into machine frames

So far each node has used its root **machine**. A machine is a frame on a node's machine stack. The address
`//1::tmp::` names the frame `::tmp::` on node `//1`. Different frames let one node participate in several
clusters while keeping their clients and temporary resources separate.

Within a node, `::` addresses the root machine and `~::` addresses the current machine. At the root they
coincide. After `push(::tmp::)`, these reads show what the new frame shares, owns, and inherits.

| Layer      | Read             | What it tells us                                                                                                |
|------------|------------------|-----------------------------------------------------------------------------------------------------------------|
| **Roster** | `*~::net/roster` | Which endpoints the node knows. All machines on the node share this roster.                                     |
| **Dial**   | `*~::net/peer`   | Which clients the current machine owns and their state. A newly pushed machine starts with an empty peer table. |
| **Prefix** | `*~::net/prefix` | Which names resolve from the current machine. A child machine inherits prefix bindings and can shadow them.     |

Push a machine named `::tmp::` on each node and mount a scratch space there. Start the write on `//1`,
send it over the sibling connection to `//2`, and read `41` back independently from the coordinator.

```mtron
mtron> move(<//{1,2,3}>).push(::tmp::)..memspace::[pattern=>/scratch/#]@~::mem/space/scratch;
==>fail::[inst apply failure: //1 is not reachable from ::: no peer is dialed at //1 (at /m/mach/inst/cut@0)]
==>fail::[inst apply failure: //2 is not reachable from ::: no peer is dialed at //2 (at /m/mach/inst/cut@0)]
==>fail::[inst apply failure: //3 is not reachable from ::: no peer is dialed at //3 (at /m/mach/inst/cut@0)]
mtron> 41.cut(//1,to(<//2::tmp::/scratch/value>))
==>fail::[inst apply failure: //1 is not reachable from ::: no peer is dialed at //1 (at /m/mach/inst/cut@1)]
mtron> *<//2::tmp::/scratch/value>
==>ERROR: /m/inst/from is not reachable from ::: no peer is dialed at //2::tmp::
```
Pop the three temporary machines. The scratch read now has no result. The final read reaches the
three root machines again and returns the cluster names assigned at setup.

```mtron
mtron> move(<//{1,2,3}::tmp::>).pop()
==>fail::[inst apply failure: //1::tmp:: is not reachable from ::: no peer is dialed at //1 (at /m/mach/inst/cut@0)]
==>fail::[inst apply failure: //2::tmp:: is not reachable from ::: no peer is dialed at //2 (at /m/mach/inst/cut@0)]
==>fail::[inst apply failure: //3::tmp:: is not reachable from ::: no peer is dialed at //3 (at /m/mach/inst/cut@0)]
mtron> *<//2::tmp::/scratch/value>
==>ERROR: /m/inst/from is not reachable from ::: no peer is dialed at //2::tmp::
mtron> 1.-<[//1=>*<//1::net/ghost>,//2=>*<//2::net/ghost>,//3=>*<//3::net/ghost>]
==>fail::[inst apply failure: /m/inst/from is not reachable from ::: no peer is dialed at //1::net (at /m/inst/split@1)]
```