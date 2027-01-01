---
name: distributed-computing-motifs
description: |
  The motifs of distributed computing in mtron.
---

# Distributed Computing Motifs

Distributed computing in metatron revolves around 4 primary concepts: _node_, _machine_, _data_, and _cluster_. A
node/machine pair is called a **location**. A location and data form the addressable components of a furi:
`//node::machine/data`. A cluster is defined by a set of graphs over locations in the service manipulating the data
component.

A **node** is a metatron virtual machine identified by the host component of a furi, e.g. `//host`.
A **machine** is an isolated computation context on a node identified by the machine component of a furi, e.g. `::a::b`.
A **datum** is an obj stored in the space of a machine at a node identified by the data component of a furi, e.g.
`/x/y`.
A **cluster** is the aggregation of all resources made available through the interconnection of a set of machines across
nodes.

A cluster is further refined by multiple graphs over the set of locations. These graphical layers are presented in the
following table, where the vertices are locations (or simply a node) and the edges are relations maintaining different
types of links between locations.

| graph layer      | the meaning of an edge `a => b`                                                                                        |
|------------------|------------------------------------------------------------------------------------------------------------------------|
| **spawn graph**  | machine `a` spawned machine `b`                                                                                        |
| **roster graph** | node `a` is aware of services advertised by node `b` which includes protocol, transport, and endpoint information.     |
| **peer graph**   | machine `a` holds an outgoing client to machine `b`.                                                                   |
| **prefix graph** | machine `a` mints prefix location for machine `b` enabling their connection to be leveraged for distributed computing. |

These concepts will become explicit over the course of this document through a running example that will form a cluster
to ultimately compute with it.

## Coordinating with the Console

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

A metatron node is started with a **boot** file. The boot file above starts up an `/m/ui/console`. All console
expression will be evaluated at this node. For ease of reference, this node will be called the
'coordinator'.

Import the `clstr:` module. This module provides a collection cluster-oriented types and instructions
that make managing a cluster easier than what is provided through the more barebones `/m/mach` `instset` (the machine
instruction set of metatron).

```mtron
mtron> import(/m/strct,strct)
==>/m/instset::[pattern=>/m/strct/#,
                q=>[
                 docq::[
                  pattern=>docq,
                  pre_read=>inst(uri::T){<j>},
                  pre_write=>inst(uri::T,#::T){<j>},
                  obj=>memspace::[pattern=><#>,q=>[,]],
                  inst=>/m/instset::[q=>[,]]],
                 decq::[
                  pattern=>decq,
                  pre_read=>inst(uri::T){<j>},
                  pre_write=>inst(uri::T,#::T){<j>},
                  obj=>/m/instset::[q=>[,]]]],
                type=>[
                 str::T@/m/strct/pnt_str,
                 str::T@/m/strct/histo_str,
                 str::T@/m/strct/mtrx_str,
                 str::T@/m/strct/pipe_str,
                 rec::T[?[<#{*}>::T=>#{+}::T]][ctor?adj_rec<=(#{*}::T){<j>}]@/m/strct/adj_rec,
                 rec[{*}#]::T[?[<#{*}>::T=>tree_rec::T]][ctor?tree_rec<=(#{*}::T){<j>}]@/m/strct/tree_rec,
                 rec[{*}#]::T[/m/inst/pred?#{?}<=(<#{*}>::T)][ctor?binary_rec<=(#{*}::T){<j>}]@/m/strct/binary_rec],
                inst=>[
                 as?pipe_str<=uri(pipe_str::T){<j>},
                 as?pipe_str<=/m/instset(pipe_str::T){<j>},
                 as?pipe_str<=/m/type(pipe_str::T){<j>},
                 as?pipe_str<=/m/type{*}(pipe_str::T){<j>},
                 as?pipe_str<=#{*}(pipe_str::T){<j>},
                 as?histo_str<=int{*}(histo_str::T){<j>},
                 as?pnt_str<=lst{*}(pnt_str::T){<j>},
                 as?pipe_str<=lst{*}(pipe_str::T){<j>},
                 as?pipe_str<=adj_rec(pipe_str::T){<j>},
                 as?mtrx_str<=lst(mtrx_str::T){<j>},
                 ...(2 more)]]@/m/strct
mtron> import(*<fs:lib/phaseshift/clstr/clstr.instset.mtron>,clstr)
```
## Spawn Graph

At the coordinator, give `harvest()` an ordered list of child names. It starts the local JVMs in parallel, dials
their listeners, and returns the coordinator's bindings. The operating system chooses the ports.
A second harvest of the same names from this coordinator reuses its live children.

```mtron
mtron> [//1,//2,//3].harvest().to(motifs/listeners)
==>[//1=>ws://localhost:40611/mtron,
    //2=>ws://localhost:40203/mtron,
    //3=>ws://localhost:37591/mtron]
mtron> *motifs/listeners.dom().-<[//local=>_].sum?rec<=rec{*}().to(motifs/spawn)
==>[//local=>{//1,//2,//3}]
mtron> *::net/prefix
==>[//peer=>ws://localhost:34171/mtron,
    //1=>ws://localhost:40611/mtron,
    //2=>ws://localhost:40203/mtron,
    //3=>ws://localhost:37591/mtron]
mtron> 1.cut(<//{1,2,3}>,plus(1))
==>{3}2
```
The spawn graph is a star with one row, `[//local=>{//1,//2,//3}]`. The record at `motifs/listeners`
has a different shape. Its keys are the child names and its values are the three WebSocket listener
URIs. The last expression returns `{3}2`: each of the three children answered.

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
==>ws://localhost:43093/mtron
[== ... ==]
mtron> move(::spawn_example::).timeout(millis::120000.0).move(//left).spawn(<//localhost/right>,//right).to(motifs/right_listener)
==>ws://localhost:38213/mtron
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

## Prefix Graph

A name resolves at the machine using it. The coordinator can already resolve all three children.
Publish its bindings to the children so that an instruction running at `//1` can resolve `//2`.

```mtron
mtron> *motifs/spawn.clstr:spread(clstr:prefix()).to(motifs/prefix_program)
==>spread_program::[//local=>{[//1=>prefix()],[//2=>prefix()],[//3=>prefix()]}]
mtron> *motifs/prefix_program.clstr:spread().to(motifs/prefix_rows)
==>[//local=>{[//1=>[//peer=>ws://localhost:34171/mtron,
                     //3=>ws://localhost:37591/mtron,
                     //2=>ws://localhost:40203/mtron,
                     //1=>//local]],[//2=>[//peer=>ws://localhost:34171/mtron,
                                           //1=>ws://localhost:40611/mtron,
                                           //3=>ws://localhost:37591/mtron,
                                           //2=>//local]],[//3=>[
                                            //peer=>ws://localhost:34171/mtron,
                                            //1=>ws://localhost:40611/mtron,
                                            //2=>ws://localhost:40203/mtron,
                                            //3=>//local]]}]
mtron> *<//1::net/prefix>
==>[//peer=>ws://localhost:34171/mtron,
    //3=>ws://localhost:37591/mtron,
    //2=>ws://localhost:40203/mtron,
    //1=>//local]
```
In the row read from `//1`, the entry for `//1` is `//local`. The entries for `//2` and `//3`
are their listener URIs. Each of the other children has its own corresponding local entry.
Publishing these rows gives the peers names to dial.

Store each child's cluster name at `::net/ghost` as well. The data example uses these names to
label its counts. Here the coordinator supplies the name as both the destination and the value to write.

```mtron
mtron> {//1,//2,//3}.(child=>uri::T){ *child.cut(*child,to(::net/ghost)) }
==>//1
==>//2
==>//3
mtron> 1.-<[//1=>*<//1::net/ghost>,//2=>*<//2::net/ghost>,//3=>*<//3::net/ghost>]
==>[//1=>//1,//2=>//2,//3=>//3]
```
## Peer Graph

A ring needs an order. Give `clstr:topo/ring()` the list `[//1,//2,//3]`. `push_pop()` evaluates
the generator in a temporary machine and returns its adjacency record to the coordinator, where
we can save it and inspect it.

```mtron
mtron> [//1,//2,//3].push_pop(clstr:topo/ring()).to(motifs/ring)
==>adj_rec::[//1=>//2,//2=>//3,//3=>//1]
mtron> *motifs/ring
==>adj_rec::[//1=>//2,//2=>//3,//3=>//1]
```
The result is `[//1=>//2,//2=>//3,//3=>//1]` of type `/m/strct/adj_rec::T`.
Read each row as an instruction to its source: `//1` should dial `//2`, `//2` should dial `//3`,
and `//3` should dial `//1`. Draw the proposed ring before dialing. Follow the arrows from left to right.
The lower pipe carries the edge from `//3` back to `//1`.

```mtron
mtron> *motifs/ring.as(/m/strct/pipe_str::T)
==>pipe_str::"""
   ┌─► //1 ─► //2 ─► //3 ─┐
   └──────────────────────┘
   """
```
The matrix view shows who can dial whom in one lookup. Read across a source’s row to a
destination’s column. A dot means zero, and each other cell gives the edge coefficient.
The axes include destination-only vertices and use the same order by label in every view.

```mtron
mtron> *motifs/ring.as(/m/strct/mtrx_str::T)
==>mtrx_str::"""
        //1  //2  //3
   //1    ·    1    ·
   //2    ·    ·    1
   //3    1    ·    ·
   """
mtron> [//1,//2,//3,//4,//5,//6,//7].push_pop(clstr:topo/clique()).as(/m/strct/mtrx_str::T)
==>mtrx_str::"""
        //1  //2  //3  //4  //5  //6  //7
   //1    ·    1    1    1    1    1    1
   //2    1    ·    1    1    1    1    1
   //3    1    1    ·    1    1    1    1
   //4    1    1    1    ·    1    1    1
   //5    1    1    1    1    ·    1    1
   //6    1    1    1    1    1    ·    1
   //7    1    1    1    1    1    1    ·
   """
```
A matrix reads back into an adjacency record. Each cell that is not a dot is an edge from its row's
vertex to its column's vertex, and the record lists the sources in the matrix's label order.

```mtron
mtron> *motifs/ring.as(/m/strct/mtrx_str::T).as(/m/strct/adj_rec::T)
==>adj_rec::[//1=>//2,//2=>//3,//3=>//1]
```
```mtron
mtron> *motifs/ring.clstr:spread(inst(dst=>uri::T){
         *::net/prefix.rshift(*dst).-<[host=>_].as(ws_client::T).barrier().>>host
       }).to(motifs/dial_program)
==>spread_program::[//1=>[//2=>inst(dst=>uri::T){
     *::net/prefix.rshift(*dst).split([host=>id()]).as(ws_client::T).barrier().rshift(host) }],
                    //2=>[//3=>inst(dst=>uri::T){
                      *::net/prefix.rshift(*dst).split([host=>id()]).as(ws_client::T).barrier().
                      rshift(host) }],
                    //3=>[//1=>inst(dst=>uri::T){
                      *::net/prefix.rshift(*dst).split([host=>id()]).as(ws_client::T).barrier().
                      rshift(host) }]]
mtron> *motifs/dial_program.clstr:spread().to(motifs/ring_listeners)
==>[//1=>[//2=>ws://localhost:40203/mtron],
    //2=>[//3=>ws://localhost:37591/mtron],
    //3=>[//1=>ws://localhost:40611/mtron]]
mtron> *::net/topology >> format
==>pipe_str::"""
    ┌────┐
    ├────╪─────────┐
    ├────╪─────────╪──────┐
    ├────╪─────────╪──────╪──────┐
    │    │         │┌─────┤      │
    │    │         ││     │┌─────┤
    │    │         ├╪─────╪╪─────╪┐
    │    ▼         ▼│     ▼│     ▼│
   [::]  [//peer]  [//1]  [//2]  [//3]
   """
```
The first `spread(code)` puts the instruction on every edge as `[target=>code]`. The second
`spread()` evaluates it at the source, with the target as its input. On the edge `//1=>//2`,
the lookup therefore uses **the prefix table on `//1`**, and `//1` creates the client.
The resulting row is `//1=>[//2=>listener]`.

`*::net/topology >> format` draws the snapshot where it was collected. To bring another
machine’s view home, evaluate the projection on that machine, for example
`1.cut(//1,*~::net/topology.rshift(format))`. Fetching the topology record itself brings home
its adjacency rows.

<img src="images/distributed-computing-motifs-mtron/fig-02.svg" alt="spawn graph S supplies the prefix bindings used to realize desired peer graph D" width="75%">

Use the same adjacency record with a different instruction to check the live peer graph.
At each source, count the entries in `::net/peer` whose host matches the intended target's listener.

```mtron
mtron> *motifs/ring.clstr:spread(inst(dst=>uri::T){
         *::net/peer.>>.>>host.is(eq(*::net/prefix.rshift(*dst))).count()
       }).clstr:spread().to(motifs/ring_clients)
==>[//1=>[//2=>1],
    //2=>[//3=>1],
    //3=>[//1=>1]]
```
The shared console returned `[//1=>[//2=>1],//2=>[//3=>1],//3=>[//1=>1]]`.
Each planned edge has one matching outgoing client.

<aside class="deep-dive" id="topology-generators">

**One set of peers, four topologies**

Keep the three children and their prefix rows. Change only the generator to choose a different
peer graph. These expressions construct adjacency records in temporary machines.

```mtron
mtron> [//1,//2,//3].push_pop(clstr:topo/line())
==>adj_rec::[//1=>//2,//2=>//3]
mtron> [//1,//2,//3].push_pop(clstr:topo/ring())
==>adj_rec::[//1=>//2,//2=>//3,//3=>//1]
mtron> [//1,//2,//3].push_pop(clstr:topo/tree())
==>adj_rec::[//1=>{//2,//3}]
mtron> [//1,//2,//3].push_pop(clstr:topo/clique())
==>adj_rec::[//1=>{//2,//3},
             //2=>{//1,//3},
             //3=>{//1,//2}]
```
<img src="images/distributed-computing-motifs-mtron/fig-03.svg" alt="the same ordered list of three peers generates a binary tree, a line, a directed ring, or a clique." width="85%">

The line ends at `//3`. The ring adds the edge from `//3` back to `//1`. The binary tree reads
the list in breadth-first order, giving `//1` two children. The clique gives every source the
other two destinations. Any of these records can be the input to the same `spread(code)`.

</aside>

### Preparing the peers for data loading

In the next section any of the three peers can read a partition and hash a vertex to either
sibling. The ring gives each peer one direct sibling connection. Complete the clique before
loading so each writer can reach either remote owner directly. The prefix tables already
contain all three names. Subtract the ring from the clique to find the three missing edges
and run the same dial instruction on those edges.

```mtron
mtron> [//1,//2,//3].push_pop(clstr:topo/clique()).to(motifs/clique)
==>adj_rec::[//1=>{//2,//3},
             //2=>{//1,//3},
             //3=>{//1,//2}]
mtron> *motifs/clique.minus(*motifs/ring).to(motifs/missing)
==>adj_rec::[//1=>//3,//2=>//1,//3=>//2]
mtron> *motifs/missing.clstr:spread(inst(dst=>uri::T){
         *::net/prefix.rshift(*dst).-<[host=>_].as(ws_client::T).barrier().>>host
       }).clstr:spread().to(motifs/added_listeners)
==>[//1=>[//3=>ws://localhost:37591/mtron],
    //2=>[//1=>ws://localhost:40611/mtron],
    //3=>[//2=>ws://localhost:40203/mtron]]
mtron> *motifs/clique.clstr:spread(inst(dst=>uri::T){
         *::net/peer.>>.>>host.is(eq(*::net/prefix.rshift(*dst))).count()
       }).clstr:spread().to(motifs/clique_clients)
==>[//1=>{[//2=>1],[//3=>1]},
    //2=>{[//1=>1],[//3=>1]},
    //3=>{[//1=>1],[//2=>1]}]
```
Each source now has one client for each of its two siblings. Its own prefix still resolves to
`//local`. The coordinator can reach all three owners and is ready to mount the data spaces.

### Cluster construction records

Follow `//1` through the records below. It starts as a child of `//local`, becomes the source of
the ring edge to `//2`, and finally acquires a second outgoing edge to `//3`. The table reads the
records saved during construction, so inspecting a program here leaves its clients alone.

<table>
<thead><tr><th>motif</th><th>code</th><th>output</th><th>description</th></tr></thead>
<tbody>
<tr><td>Harvest result</td><td><pre class="nowrap"><code class="language-mtron">*motifs/listeners</code></pre></td><td><pre><code class="language-mtron">[//1=&gt;ws://localhost:40611/mtron,&#10; //2=&gt;ws://localhost:40203/mtron,&#10; //3=&gt;ws://localhost:37591/mtron]</code></pre></td><td>Each child name maps to its listener at the coordinator.</td></tr>
<tr><td>Spawn graph</td><td><pre class="nowrap"><code class="language-mtron">*motifs/spawn</code></pre></td><td><pre><code class="language-mtron">[//local=&gt;{//1,//2,//3}]</code></pre></td><td>The coordinator is the source of all three spawn edges.</td></tr>
<tr><td>Code on the spawn graph</td><td><pre class="nowrap"><code class="language-mtron">*motifs/prefix_program</code></pre></td><td><pre><code class="language-mtron">spread_program::[//local=&gt;{[//1=&gt;prefix()],[//2=&gt;prefix()],[//3=&gt;prefix()]}]</code></pre></td><td>At the coordinator, apply prefix() to each child name.</td></tr>
<tr><td>Published prefix rows</td><td><pre class="nowrap"><code class="language-mtron">*motifs/prefix_rows</code></pre></td><td><pre><code class="language-mtron">[//local=&gt;{[//1=&gt;[//peer=&gt;ws://localhost:34171/mtron,&#10;                  //3=&gt;ws://localhost:37591/mtron,&#10;                  //2=&gt;ws://localhost:40203/mtron,&#10;                  //1=&gt;//local]],[//2=&gt;[//peer=&gt;ws://localhost:34171/mtron,&#10;                                        //1=&gt;ws://localhost:40611/mtron,&#10;                                        //3=&gt;ws://localhost:37591/mtron,&#10;                                        //2=&gt;//local]],[//3=&gt;[&#10;                                         //peer=&gt;ws://localhost:34171/mtron,&#10;                                         //1=&gt;ws://localhost:40611/mtron,&#10;                                         //2=&gt;ws://localhost:40203/mtron,&#10;                                         //3=&gt;//local]]}]</code></pre></td><td>For each parent and child, the returned row records how that child resolves the names.</td></tr>
<tr><td>Ring graph</td><td><pre class="nowrap"><code class="language-mtron">*motifs/ring</code></pre></td><td><pre><code class="language-mtron">adj_rec::[//1=&gt;//2,//2=&gt;//3,//3=&gt;//1]</code></pre></td><td>Each source has one successor.</td></tr>
<tr><td>Code on the ring</td><td><pre class="nowrap"><code class="language-mtron">*motifs/dial_program</code></pre></td><td><pre><code class="language-mtron">spread_program::[//1=&gt;[//2=&gt;inst(dst=&gt;uri::T){&#10;  *::net/prefix.rshift(*dst).split([host=&gt;id()]).as(ws_client::T).barrier().rshift(host) }],&#10;                 //2=&gt;[//3=&gt;inst(dst=&gt;uri::T){&#10;                   *::net/prefix.rshift(*dst).split([host=&gt;id()]).as(ws_client::T).barrier().&#10;                   rshift(host) }],&#10;                 //3=&gt;[//1=&gt;inst(dst=&gt;uri::T){&#10;                   *::net/prefix.rshift(*dst).split([host=&gt;id()]).as(ws_client::T).barrier().&#10;                   rshift(host) }]]</code></pre></td><td>At each source, resolve the target and open a WebSocket client.</td></tr>
<tr><td>Ring dial results</td><td><pre class="nowrap"><code class="language-mtron">*motifs/ring_listeners</code></pre></td><td><pre><code class="language-mtron">[//1=&gt;[//2=&gt;ws://localhost:40203/mtron],&#10; //2=&gt;[//3=&gt;ws://localhost:37591/mtron],&#10; //3=&gt;[//1=&gt;ws://localhost:40611/mtron]]</code></pre></td><td>Each edge carries the listener its source dialed.</td></tr>
<tr><td>Observed ring clients</td><td><pre class="nowrap"><code class="language-mtron">*motifs/ring_clients</code></pre></td><td><pre><code class="language-mtron">[//1=&gt;[//2=&gt;1],&#10; //2=&gt;[//3=&gt;1],&#10; //3=&gt;[//1=&gt;1]]</code></pre></td><td>Each edge carries the count of matching clients at its source.</td></tr>
<tr><td>Clique graph</td><td><pre class="nowrap"><code class="language-mtron">*motifs/clique</code></pre></td><td><pre><code class="language-mtron">adj_rec::[//1=&gt;{//2,//3},&#10;          //2=&gt;{//1,//3},&#10;          //3=&gt;{//1,//2}]</code></pre></td><td>Each source has both siblings as targets.</td></tr>
<tr><td>Clique minus ring</td><td><pre class="nowrap"><code class="language-mtron">*motifs/missing</code></pre></td><td><pre><code class="language-mtron">adj_rec::[//1=&gt;//3,//2=&gt;//1,//3=&gt;//2]</code></pre></td><td>Only these three edges still need clients.</td></tr>
<tr><td>Additional dial results</td><td><pre class="nowrap"><code class="language-mtron">*motifs/added_listeners</code></pre></td><td><pre><code class="language-mtron">[//1=&gt;[//3=&gt;ws://localhost:37591/mtron],&#10; //2=&gt;[//1=&gt;ws://localhost:40611/mtron],&#10; //3=&gt;[//2=&gt;ws://localhost:40203/mtron]]</code></pre></td><td>Each new edge carries its listener.</td></tr>
<tr><td>Observed clique clients</td><td><pre class="nowrap"><code class="language-mtron">*motifs/clique_clients</code></pre></td><td><pre><code class="language-mtron">[//1=&gt;{[//2=&gt;1],[//3=&gt;1]},&#10; //2=&gt;{[//1=&gt;1],[//3=&gt;1]},&#10; //3=&gt;{[//1=&gt;1],[//2=&gt;1]}]</code></pre></td><td>All six directed edges have a matching client.</td></tr>
</tbody>
</table>


++

## Data Graph

Every node gets a `/data/#` space whose route sends each vertex of `/data/g` to the node identified by `hash()`, and
an `fs:` space that reads a file in parts.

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
[== each node needs a fsspace to reach its partition off disk ==]
mtron> move(<//{local,1,2,3}>).
         .fsspace::[pattern=>fs:#,
                    q=>[partq::[=>],mimeq::[=>]],
                   route=>[fs:=><.>]]@::mem/space/fs;
```
A space declaring `partq::[=>]` splits a stream into disjoint byte ranges. Each range starts at an mtron bag member
or, for newline-delimited JSON, at the start of a line. Each entry holds a `from` instruction for one byte range.

```mtron
mtron> *<fs:src/test/resources/output.mtron?partq=3>
==>[1=>*<fs:src/test/resources/output.mtron?partq=1-430475>,
    2=>*<fs:src/test/resources/output.mtron?partq=430475-860932>,
    3=>*<fs:src/test/resources/output.mtron?partq=860932-1291398>]
```
Projection returns the instruction without reading the range. All three peers share a physical machine,
so each peer's `fsspace::T` can open the same file. Applying the instruction at key `2` on peer `//2` reads the second
range there.

**NOTE**: For streaming directly from an `http:` endpoint, use `*<http://example.org/data.jsonld?partq=2>`.
The node computing the partition map reads the stream once to find the byte following each newline. Give each
peer one of the two addresses. When the peer dereferences its address, its `http_client` requests that byte range.
The same applies to `https:` and to an mtron bag, where the ranges start at member boundaries.

If the server ignores `Range`, each peer downloads the entire stream to read its part. To download it only once,
use `*<http://example.org/data.jsonld?mimeq=text/plain>.to(</downloads/data.jsonld>)` and then
`*</downloads/data.jsonld?partq=2>` on a `memspace` declaring `partq::[=>]`. This also gives both reads the same
data if the endpoint changes. The HTTP client buffers up to 64 MiB per response.

**IMPORTANT**: On separate physical machines with local disks, stage the input before the bulk load. Read each range
from the source file and write its contents through the assigned peer's `fsspace::T` to a local file. Give each peer the
uri of that file for the load.

<aside class="deep-dive" id="job-construction">

**Construct a distributed job by record multiplication**

Take the route `//local => //2` and assign a file partition to `//2`. The route's target matches the
key in the assignment record. Multiplying the records binds that partition to the selected peer.

```mtron
mtron> [//local=>//2].to(motifs/bind_route)
==>[//local=>//2]
mtron> [//2=><fs:src/test/resources/output.mtron?partq=1-430475>].to(motifs/bind_data)
==>[//2=><fs:src/test/resources/output.mtron?partq=1-430475>]
mtron> *motifs/bind_route.mult(*motifs/bind_data).rshift().spread(inst(){ from(_).count() }).to(motifs/bound_read)
==>spread_program::[//2=>[<fs:src/test/resources/output.mtron?partq=1-430475>=>inst(){*id().count()}]]
```
The shift removes the outer coordinator row. In the resulting program, the source is `//2`,
the input is the partition URI, and the instruction reads that URI and counts the relations.
Run the program to get the count keyed by peer and partition.

```mtron
mtron> *motifs/bound_read.spread()
==>[//2=>[<fs:src/test/resources/output.mtron?partq=1-430475>=>36480]]
```
</aside>

Once the cluster is set up, you can turn off type checking for a bulk load if you have already verified the input is
intact and has the expected types. Skipping the type checks on each obj the generator emits can speed up the load.
The update below reaches the coordinator and all three peers. The coefficient `{4}` means all four returned the same
check settings. To resume type checking after the load, restore each node's previous settings.

```mtron
mtron> @<//{local,1,2,3}::compiler/process/typer/check> >>= [_ => false]
==>{4}[code_resolve=>false,
       inst_rng=>false,
       inst_dom=>false,
       type_pred=>false,
       obj_write=>false]
```
Import `/m/math` on the peers before setting the timeout. A fresh peer accepts the label `second::60.0` even
without the instruction set that defines the unit. With the import in place, allow 60 seconds for a remote batch write.

`-<` splits the partition map into three entries. `timeout()` sets the timeout and passes each entry through to
`partition()`, whose argument has the form `projection => location => computation`. For entry `2`,
`<//${dom()}>` projects its key to `//2`, and `_` uses that location. On `//2`, `rng()` projects the entry's `from`
instruction.
The call to `apply()` reads the range through the local fsspace. The instruction `sum()` collects the relations into an
adjacency list.
The barrier write sends the batch to `/data/g/`. Its memspace stores each vertex locally or routes it to the peer
selected by `hash()`. Finally, `;` is sugar for
`end?{0}<=A{*}` (the terminal instruction -- the dual of `start?A{*}<={0}`). It ends the branch's computation by sinking
the output to `noobj` after the routed write. Only the stored graph is needed by the next computation.

```mtron
mtron> move(<//{1,2,3}>).import(/m/math,math);
mtron> move(<//{local,1,2,3}>)..@::proc/tracer/timeout >>= [future=>second::60.0]
==>{4}[future=>second::60.0]
mtron> *<fs:src/test/resources/output.mtron?partq=3>.-<.
         timeout(second::60.0).
         partition(<//${dom()}> => _ =>
           rng().apply().sum().to?<=#{*}(/data/g/);)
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
==>[//1=>37008,//2=>37194,//3=>34504]
mtron> */data/g/+.count()
==>108706
```
## Profile the computation

Read the accumulated analyzer statistics at the coordinator.

```mtron
mtron> *::proc/analyzer/analysis
==>analysis::[computer=>[
               raw_computer=>[count=>counter::24],
               single_computer=>[count=>counter::244],
               swarm_computer=>[count=>counter::263]],
              eval=>counter::531,
              time=>timer::[
               count=>531,
               total=>201684549871,
               min=>56856,
               max=>11206221537]]
```
Another process analyzer can be created to record statistics for as long as it is alive. Thus, to analyze a particular
expression or series of expressions, create the analyzer, evaluate the expressions of interest, and then turn the
analyzer off.

```mtron
mtron> <//{local,1,2,3}::proc/analyzer/profile> -> /data/results/run_1
==>/data/results/run_1
mtron> */data/g/+.count()
==>108706
mtron> *::net/prefix.<<.-<[_ => mult(</data/results/run_1/analysis>).*_].sum?rec<=rec{*}().to(/data/results/run_1/peer);
mtron> */data/results/run_1
==>analyzer::[state=>!λ(#{*}::T){<j>},
              format=>!λ(#{*}::T){<j>},
              analysis=>!λ(#{*}::T){<j>},
              mute=>!λ(#{*}::T){<j>},
              peer=>[
               //1=>analysis::[
                apply=>[
                 apply=>timer::[
                  count=>1,
                  total=>99581376,
                  min=>99581376,
                  max=>99581376],
                 next=>timer::[
                  count=>1,
                  total=>8376,
                  min=>8376,
                  max=>8376],
                 split=>timer::[
                  count=>1,
                  total=>20909,
   ...
mtron> */data/results/run_1>>format
==>"""                                                                                                 
    probe                                 meter   //local   //1      //2       //3       total      
    apply/apply                           timer   604843602 99581376 109181350 138161701 951768029  
    apply/next                            timer   67219     8376     11922     9508      97025      
    apply/split                           timer   307107    20909    32190     29595     389801     
    cache/hits                            counter 37966     13926    13785     13818     79495      
    flow/c_sum                            counter 31        37009    37195     34505     108740     
    flow/monads                           counter 43        3        3         3         52         
    flow/processors                       counter 24        2        2         2         30         
    per_inst/0/c_out                      counter 13        37008    37194     34504     108719     
    per_inst/0/monad_out                  counter 14        1        1         1         17         
    per_inst/0/time                       timer   202523476 99581376 109181350 138161701 549447903  
    per_inst/1/c_in                       counter 13        37008    37194     34504     108719     
    per_inst/1/c_out                      counter 12        1        1         1         15         
    per_inst/1/monad_in                   counter 14        1        1         1         17         
    per_inst/1/monad_out                  counter 13        1        1         1         16         
    per_inst/1/time                       timer   1486431                                1486431    
    per_inst/2/c_in                       counter 8                                      8          
    per_inst/2/c_out                      counter 7                                      7          
    per_inst/2/monad_in                   counter 5                                      5          
    per_inst/2/monad_out                  counter 8                                      8          
    per_inst/2/time                       timer   394062901                              394062901  
    per_inst/3/c_in                       counter 4                                      4          
    per_inst/3/c_out                      counter 1                                      1          
    per_inst/3/monad_in                   counter 4                                      4          
   ...
mtron> <//{local,1,2,3}::proc/analyzer/profile> -> noobj
```
For a single expression, `profile()` reports the work each node did on its part, which node finished last, and how
evenly the work was spread.

```mtron
mtron> */data/g/+.count().profile()>>format
==>"""
     master //local   apply 887.206 ms, 3 places
       places      3, gathered in 887.206 ms (the master's apply, its gather wait included)
       place      objs  apply (ms)   share
       //1       37008      90.747   35.2%  straggler
       //2       37194      86.725   33.6%
       //3       34504      80.388   31.2%
       apply       min 80.388   max 90.747   mean 85.953 (ms)
       imbalance   1.06 (max ÷ mean apply)
       efficiency  0.097 (Σ lane apply ÷ (k × gather wait))
       tree        depth 1   leaves 3   objs 108706   lane time 257.860 ms
       level 1     3 places, imbalance 1.06
       critical    //1 90.747 ms
       stage     min (ms)   max (ms)
       rewrite      7.149     10.131
       resolve      0.018      0.060
       apply      887.206    948.261
       insts     1
       resolve sub-stages (avg ms):
         inst-resolve         0.017    3.9%
         generic-binding      0.254   57.7%
         inst-composition     0.169   38.4%
       rewrite rules:
                     law_shard           branch_factor       gremlin_pushdown    nomadic_extract     theory_unit_removal derivation_contraction
           insts.in  20                  20                  20                  20                  20                  20                  
           insts.out 20                  20                  20                  20                  20                  20                  
           time(ms)  29.219              1.949               0.529               0.496               0.468               0.396               
           TOTAL     inst.in 1   inst.out 1   time(ms) 39.530
       apply sub-stages (avg ms):
         split        0.021    0.0%
         apply      918.583  100.0%
         next         0.001    0.0%
       per-instruction (per iteration):
                     branch    
           in.monad  0         
           in.coeff  0         
           out.monad 1         
           out.coeff 3         
           time(ms)  918.583   
       flow       monads=5 coeff-sum=0 compression=0.00 processors=10
       cache     hits=22103 misses=0 hit=100.0%
       //1   apply 90.747 ms, a leaf, objs 37008, straggler
         stage     min (ms)   max (ms)
         rewrite      3.369      5.394
         resolve      0.022      0.034
         apply       90.747     95.646
         insts     2
         resolve sub-stages (avg ms):
           inst-resolve         0.093   12.4%
           generic-binding      0.443   59.3%
           inst-composition     0.212   28.3%
         rewrite rules:
                       law_shard           branch_factor       theory_unit_removal nomadic_extract     derivation_contractionat_move             
             insts.in  10                  10                  10                  10                  10                  10                  
             insts.out 10                  10                  10                  10                  10                  10                  
             time(ms)  17.346              0.803               0.355               0.275               0.219               0.206               
             TOTAL     inst.in 2   inst.out 2   time(ms) 21.022
         apply sub-stages (avg ms):
           split        0.021    0.0%
           apply       80.929  100.0%
           next         0.015    0.0%
         per-instruction (per iteration):
                       from      count     
             in.monad  0         1         
             in.coeff  0         37008     
             out.monad 1         1         
             out.coeff 37008     1         
             time(ms)  80.929    0.000     
         flow       monads=15 coeff-sum=185045 compression=12336.33 processors=10
         cache     hits=73348 misses=0 hit=100.0%
       //2   apply 86.725 ms, a leaf, objs 37194
         stage     min (ms)   max (ms)
         rewrite      2.756      4.975
         resolve      0.022      0.034
         apply       86.725     99.311
         insts     2
         resolve sub-stages (avg ms):
           inst-resolve         0.079   11.8%
           generic-binding      0.377   56.0%
           inst-composition     0.217   32.3%
         rewrite rules:
                       law_shard           branch_factor       theory_unit_removal nomadic_extract     derivation_contractionat_move             
             insts.in  10                  10                  10                  10                  10                  10                  
             insts.out 10                  10                  10                  10                  10                  10                  
             time(ms)  14.123              0.548               0.216               0.205               0.192               0.174               
             TOTAL     inst.in 2   inst.out 2   time(ms) 17.130
         apply sub-stages (avg ms):
           split        0.020    0.0%
           apply       79.394  100.0%
           next         0.014    0.0%
         per-instruction (per iteration):
                       from      count     
             in.monad  0         1         
             in.coeff  0         37194     
             out.monad 1         1         
             out.coeff 37194     1         
             time(ms)  79.394    0.000     
         flow       monads=15 coeff-sum=185975 compression=12398.33 processors=10
         cache     hits=72643 misses=0 hit=100.0%
       //3   apply 80.388 ms, a leaf, objs 34504
   ...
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
| **Peer**   | `*~::net/peer`   | Which clients the current machine owns and their state. A newly pushed machine starts with an empty peer table. |
| **Prefix** | `*~::net/prefix` | Which names resolve from the current machine. A child machine inherits prefix bindings and can shadow them.     |

Push a machine named `::tmp::` on each node and mount a scratch space there. Start the write on `//1`,
send it over the sibling connection to `//2`, and read `41` back independently from the coordinator.

```mtron
mtron> move(<//{1,2,3}>).push(::tmp::)..memspace::[pattern=>/scratch/#]@~::mem/space/scratch;
mtron> 41.cut(//1,to(<//2::tmp::/scratch/value>))
==>41
mtron> *<//2::tmp::/scratch/value>
==>41
```
Pop the three temporary machines. The scratch read now has no result. The final read reaches the
three root machines again and returns the cluster names assigned at setup.

```mtron
mtron> move(<//{1,2,3}::tmp::>).pop()
mtron> *<//2::tmp::/scratch/value>
mtron> 1.-<[//1=>*<//1::net/ghost>,//2=>*<//2::net/ghost>,//3=>*<//3::net/ghost>]
==>[//1=>//1,//2=>//2,//3=>//3]
```