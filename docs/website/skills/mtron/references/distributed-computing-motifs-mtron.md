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
mtron> import(/m/struct,struct)
==>/m/instset::[pattern=>/m/struct/#,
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
                 str::T@/m/struct/mtrx_str,
                 str::T@/m/struct/pipe_str,
                 rec::T[?[<#{*}>::T=>#{+}::T]][ctor?adj_rec<=(#{*}::T){<j>}]@/m/struct/adj_rec,
                 rec[{*}#]::T[?[<#{*}>::T=>tree_rec::T]][ctor?tree_rec<=(#{*}::T){<j>}]@/m/struct/tree_rec,
                 rec[{*}#]::T[/m/inst/pred?#{?}<=(<#{*}>::T)][ctor?binary_rec<=(#{*}::T){<j>}]@/m/struct/binary_rec],
                inst=>[
                 as?pipe_str<=adj_rec(pipe_str::T){<j>},
                 as?mtrx_str<=adj_rec(mtrx_str::T){<j>}]]@/m/struct
mtron> import(*<fs:lib/phaseshift/clstr/clstr.instset.mtron>,clstr)
```
## Spawn Graph

At the coordinator, give `harvest()` an ordered list of child names. It starts the local JVMs in parallel, dials
their listeners, and returns the coordinator's bindings. The operating system chooses the ports.
A second harvest of the same names from this coordinator reuses its live children.

```mtron
mtron> [//1,//2,//3].harvest().to(motifs/listeners)
==>[//1=>ws://localhost:37167/mtron,
    //2=>ws://localhost:33099/mtron,
    //3=>ws://localhost:45303/mtron]
mtron> *motifs/listeners.dom().-<[//local=>_].sum?rec<=rec{*}().to(motifs/spawn)
==>[//local=>{//1,//2,//3}]
mtron> *::net/prefix
==>[//1=>ws://localhost:37167/mtron,
    //2=>ws://localhost:33099/mtron,
    //3=>ws://localhost:45303/mtron]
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
==>ws://localhost:39055/mtron
[== ... ==]
mtron> move(::spawn_example::).timeout(millis::120000.0).move(//left).spawn(<//localhost/right>,//right).to(motifs/right_listener)
==>ws://localhost:41413/mtron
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
==>[//local=>{[//1=>[//3=>ws://localhost:45303/mtron,
                     //2=>ws://localhost:33099/mtron,
                     //1=>//local]],[//2=>[//1=>ws://localhost:37167/mtron,
                                           //3=>ws://localhost:45303/mtron,
                                           //2=>//local]],[//3=>[
                                            //1=>ws://localhost:37167/mtron,
                                            //2=>ws://localhost:33099/mtron,
                                            //3=>//local]]}]
mtron> *<//1::net/prefix>
==>[//3=>ws://localhost:45303/mtron,
    //2=>ws://localhost:33099/mtron,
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
The result is `[//1=>//2,//2=>//3,//3=>//1]` of type `/m/struct/adj_rec::T`.
Read each row as an instruction to its source: `//1` should dial `//2`, `//2` should dial `//3`,
and `//3` should dial `//1`. Draw the proposed ring before dialing. Follow the arrows from left to right.
The lower pipe carries the edge from `//3` back to `//1`.

```mtron
mtron> *motifs/ring.as(/m/struct/pipe_str::T)
==>pipe_str::"""
   ┌─► //1 ─► //2 ─► //3 ─┐
   └──────────────────────┘
   """
```
The matrix view shows who can dial whom in one lookup. Read across a source’s row to a
destination’s column. A dot means zero, and each other cell gives the edge coefficient.
The axes include destination-only vertices and use the same order by label in every view.

```mtron
mtron> *motifs/ring.as(/m/struct/mtrx_str::T)
==>mtrx_str::"""
        //1  //2  //3
   //1    ·    1    ·
   //2    ·    ·    1
   //3    1    ·    ·
   """
mtron> [//1,//2,//3,//4,//5,//6,//7].push_pop(clstr:topo/clique()).as(/m/struct/mtrx_str::T)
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
==>[//1=>[//2=>fail::[inst rhs does not match inst range: expected # (got null) : /m/inst(dst=>//2){*::net/prefix./m/inst/rshift(*dst)./m/inst/split([host=>/m/inst/id()])./m/inst/as(web_socket::T[?[{?}host=>uri::T,{?}pattern=>uri::T,{?}protocol=><#>::T,{?}header_aware=>bool::T,{?}in=>uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}out=>uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}on_open=><#>::T,{?}on_message=><#>::T,{?}on_error=><#>::T,{?}on_close=><#>::T,{?}send=>inst::T,{?}send_recv=>inst::T,{?}close=>inst::T,{?}inst=>rec::T,{?}status=>bool::T]][/m/inst/ctor?/m/web/ws/web_socket<=(rec::T)]@ws_client)./m/inst/barrier()./m/inst/rshift(host)}@<1>]],
    //2=>[//3=>fail::[inst rhs does not match inst range: expected # (got null) : /m/inst(dst=>//3){*::net/prefix./m/inst/rshift(*dst)./m/inst/split([host=>/m/inst/id()])./m/inst/as(web_socket::T[?[{?}host=>uri::T,{?}pattern=>uri::T,{?}protocol=><#>::T,{?}header_aware=>bool::T,{?}in=>uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}out=>uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}on_open=><#>::T,{?}on_message=><#>::T,{?}on_error=><#>::T,{?}on_close=><#>::T,{?}send=>inst::T,{?}send_recv=>inst::T,{?}close=>inst::T,{?}inst=>rec::T,{?}status=>bool::T]][/m/inst/ctor?/m/web/ws/web_socket<=(rec::T)]@ws_client)./m/inst/barrier()./m/inst/rshift(host)}@<1>]],
    //3=>[//1=>fail::[inst rhs does not match inst range: expected # (got null) : /m/inst(dst=>//1){*::net/prefix./m/inst/rshift(*dst)./m/inst/split([host=>/m/inst/id()])./m/inst/as(web_socket::T[?[{?}host=>uri::T,{?}pattern=>uri::T,{?}protocol=><#>::T,{?}header_aware=>bool::T,{?}in=>uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}out=>uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}on_open=><#>::T,{?}on_message=><#>::T,{?}on_error=><#>::T,{?}on_close=><#>::T,{?}send=>inst::T,{?}send_recv=>inst::T,{?}close=>inst::T,{?}inst=>rec::T,{?}status=>bool::T]][/m/inst/ctor?/m/web/ws/web_socket<=(rec::T)]@ws_client)./m/inst/barrier()./m/inst/rshift(host)}@<1>]]]
mtron> *::net/topology >> format
==>pipe_str::"""
    ┌────┐
    ├────╪──────┐
    ├────╪──────╪──────┐
    │    │┌─────┤      │
    │    ││     │┌─────┤
    │    ├╪─────╪╪─────╪┐
    │    ▼│     ▼│     ▼│
   [::]  [//1]  [//2]  [//3]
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
<img src="images/distributed-computing-motifs-mtron/fig-03.svg" alt="the same ordered list of three peers generates a binary tree, a line, a directed ring, or a clique." width="75%">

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
==>[//1=>[//3=>fail::[inst rhs does not match inst range: expected # (got null) : /m/inst(dst=>//3){*::net/prefix./m/inst/rshift(*dst)./m/inst/split([host=>/m/inst/id()])./m/inst/as(web_socket::T[?[{?}host=>uri::T,{?}pattern=>uri::T,{?}protocol=><#>::T,{?}header_aware=>bool::T,{?}in=>uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}out=>uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}on_open=><#>::T,{?}on_message=><#>::T,{?}on_error=><#>::T,{?}on_close=><#>::T,{?}send=>inst::T,{?}send_recv=>inst::T,{?}close=>inst::T,{?}inst=>rec::T,{?}status=>bool::T]][/m/inst/ctor?/m/web/ws/web_socket<=(rec::T)]@ws_client)./m/inst/barrier()./m/inst/rshift(host)}@<1>]],
    //2=>[//1=>fail::[inst rhs does not match inst range: expected # (got null) : /m/inst(dst=>//1){*::net/prefix./m/inst/rshift(*dst)./m/inst/split([host=>/m/inst/id()])./m/inst/as(web_socket::T[?[{?}host=>uri::T,{?}pattern=>uri::T,{?}protocol=><#>::T,{?}header_aware=>bool::T,{?}in=>uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}out=>uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}on_open=><#>::T,{?}on_message=><#>::T,{?}on_error=><#>::T,{?}on_close=><#>::T,{?}send=>inst::T,{?}send_recv=>inst::T,{?}close=>inst::T,{?}inst=>rec::T,{?}status=>bool::T]][/m/inst/ctor?/m/web/ws/web_socket<=(rec::T)]@ws_client)./m/inst/barrier()./m/inst/rshift(host)}@<1>]],
    //3=>[//2=>fail::[inst rhs does not match inst range: expected # (got null) : /m/inst(dst=>//2){*::net/prefix./m/inst/rshift(*dst)./m/inst/split([host=>/m/inst/id()])./m/inst/as(web_socket::T[?[{?}host=>uri::T,{?}pattern=>uri::T,{?}protocol=><#>::T,{?}header_aware=>bool::T,{?}in=>uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}out=>uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}on_open=><#>::T,{?}on_message=><#>::T,{?}on_error=><#>::T,{?}on_close=><#>::T,{?}send=>inst::T,{?}send_recv=>inst::T,{?}close=>inst::T,{?}inst=>rec::T,{?}status=>bool::T]][/m/inst/ctor?/m/web/ws/web_socket<=(rec::T)]@ws_client)./m/inst/barrier()./m/inst/rshift(host)}@<1>]]]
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
<tr><td>Harvest result</td><td><pre class="nowrap"><code class="language-mtron">*motifs/listeners</code></pre></td><td><pre><code class="language-mtron">[//1=&gt;ws://localhost:37167/mtron,&#10; //2=&gt;ws://localhost:33099/mtron,&#10; //3=&gt;ws://localhost:45303/mtron]</code></pre></td><td>Each child name maps to its listener at the coordinator.</td></tr>
<tr><td>Spawn graph</td><td><pre class="nowrap"><code class="language-mtron">*motifs/spawn</code></pre></td><td><pre><code class="language-mtron">[//local=&gt;{//1,//2,//3}]</code></pre></td><td>The coordinator is the source of all three spawn edges.</td></tr>
<tr><td>Code on the spawn graph</td><td><pre class="nowrap"><code class="language-mtron">*motifs/prefix_program</code></pre></td><td><pre><code class="language-mtron">spread_program::[//local=&gt;{[//1=&gt;prefix()],[//2=&gt;prefix()],[//3=&gt;prefix()]}]</code></pre></td><td>At the coordinator, apply prefix() to each child name.</td></tr>
<tr><td>Published prefix rows</td><td><pre class="nowrap"><code class="language-mtron">*motifs/prefix_rows</code></pre></td><td><pre><code class="language-mtron">[//local=&gt;{[//1=&gt;[//3=&gt;ws://localhost:45303/mtron,&#10;                  //2=&gt;ws://localhost:33099/mtron,&#10;                  //1=&gt;//local]],[//2=&gt;[//1=&gt;ws://localhost:37167/mtron,&#10;                                        //3=&gt;ws://localhost:45303/mtron,&#10;                                        //2=&gt;//local]],[//3=&gt;[&#10;                                         //1=&gt;ws://localhost:37167/mtron,&#10;                                         //2=&gt;ws://localhost:33099/mtron,&#10;                                         //3=&gt;//local]]}]</code></pre></td><td>For each parent and child, the returned row records how that child resolves the names.</td></tr>
<tr><td>Ring graph</td><td><pre class="nowrap"><code class="language-mtron">*motifs/ring</code></pre></td><td><pre><code class="language-mtron">adj_rec::[//1=&gt;//2,//2=&gt;//3,//3=&gt;//1]</code></pre></td><td>Each source has one successor.</td></tr>
<tr><td>Code on the ring</td><td><pre class="nowrap"><code class="language-mtron">*motifs/dial_program</code></pre></td><td><pre><code class="language-mtron">spread_program::[//1=&gt;[//2=&gt;inst(dst=&gt;uri::T){&#10;  *::net/prefix.rshift(*dst).split([host=&gt;id()]).as(ws_client::T).barrier().rshift(host) }],&#10;                 //2=&gt;[//3=&gt;inst(dst=&gt;uri::T){&#10;                   *::net/prefix.rshift(*dst).split([host=&gt;id()]).as(ws_client::T).barrier().&#10;                   rshift(host) }],&#10;                 //3=&gt;[//1=&gt;inst(dst=&gt;uri::T){&#10;                   *::net/prefix.rshift(*dst).split([host=&gt;id()]).as(ws_client::T).barrier().&#10;                   rshift(host) }]]</code></pre></td><td>At each source, resolve the target and open a WebSocket client.</td></tr>
<tr><td>Ring dial results</td><td><pre class="nowrap"><code class="language-mtron">*motifs/ring_listeners</code></pre></td><td><pre><code class="language-mtron">[//1=&gt;[//2=&gt;fail::[inst rhs does not match inst range: expected # (got null) : /m/inst(dst=&gt;//2){*::net/prefix./m/inst/rshift(*dst)./m/inst/split([host=&gt;/m/inst/id()])./m/inst/as(web_socket::T[?[{?}host=&gt;uri::T,{?}pattern=&gt;uri::T,{?}protocol=&gt;&lt;#&gt;::T,{?}header_aware=&gt;bool::T,{?}in=&gt;uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}out=&gt;uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}on_open=&gt;&lt;#&gt;::T,{?}on_message=&gt;&lt;#&gt;::T,{?}on_error=&gt;&lt;#&gt;::T,{?}on_close=&gt;&lt;#&gt;::T,{?}send=&gt;inst::T,{?}send_recv=&gt;inst::T,{?}close=&gt;inst::T,{?}inst=&gt;rec::T,{?}status=&gt;bool::T]][/m/inst/ctor?/m/web/ws/web_socket&lt;=(rec::T)]@ws_client)./m/inst/barrier()./m/inst/rshift(host)}@&lt;1&gt;]],&#10; //2=&gt;[//3=&gt;fail::[inst rhs does not match inst range: expected # (got null) : /m/inst(dst=&gt;//3){*::net/prefix./m/inst/rshift(*dst)./m/inst/split([host=&gt;/m/inst/id()])./m/inst/as(web_socket::T[?[{?}host=&gt;uri::T,{?}pattern=&gt;uri::T,{?}protocol=&gt;&lt;#&gt;::T,{?}header_aware=&gt;bool::T,{?}in=&gt;uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}out=&gt;uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}on_open=&gt;&lt;#&gt;::T,{?}on_message=&gt;&lt;#&gt;::T,{?}on_error=&gt;&lt;#&gt;::T,{?}on_close=&gt;&lt;#&gt;::T,{?}send=&gt;inst::T,{?}send_recv=&gt;inst::T,{?}close=&gt;inst::T,{?}inst=&gt;rec::T,{?}status=&gt;bool::T]][/m/inst/ctor?/m/web/ws/web_socket&lt;=(rec::T)]@ws_client)./m/inst/barrier()./m/inst/rshift(host)}@&lt;1&gt;]],&#10; //3=&gt;[//1=&gt;fail::[inst rhs does not match inst range: expected # (got null) : /m/inst(dst=&gt;//1){*::net/prefix./m/inst/rshift(*dst)./m/inst/split([host=&gt;/m/inst/id()])./m/inst/as(web_socket::T[?[{?}host=&gt;uri::T,{?}pattern=&gt;uri::T,{?}protocol=&gt;&lt;#&gt;::T,{?}header_aware=&gt;bool::T,{?}in=&gt;uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}out=&gt;uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}on_open=&gt;&lt;#&gt;::T,{?}on_message=&gt;&lt;#&gt;::T,{?}on_error=&gt;&lt;#&gt;::T,{?}on_close=&gt;&lt;#&gt;::T,{?}send=&gt;inst::T,{?}send_recv=&gt;inst::T,{?}close=&gt;inst::T,{?}inst=&gt;rec::T,{?}status=&gt;bool::T]][/m/inst/ctor?/m/web/ws/web_socket&lt;=(rec::T)]@ws_client)./m/inst/barrier()./m/inst/rshift(host)}@&lt;1&gt;]]]</code></pre></td><td>Each edge carries the listener its source dialed.</td></tr>
<tr><td>Observed ring clients</td><td><pre class="nowrap"><code class="language-mtron">*motifs/ring_clients</code></pre></td><td><pre><code class="language-mtron">[//1=&gt;[//2=&gt;1],&#10; //2=&gt;[//3=&gt;1],&#10; //3=&gt;[//1=&gt;1]]</code></pre></td><td>Each edge carries the count of matching clients at its source.</td></tr>
<tr><td>Clique graph</td><td><pre class="nowrap"><code class="language-mtron">*motifs/clique</code></pre></td><td><pre><code class="language-mtron">adj_rec::[//1=&gt;{//2,//3},&#10;          //2=&gt;{//1,//3},&#10;          //3=&gt;{//1,//2}]</code></pre></td><td>Each source has both siblings as targets.</td></tr>
<tr><td>Clique minus ring</td><td><pre class="nowrap"><code class="language-mtron">*motifs/missing</code></pre></td><td><pre><code class="language-mtron">adj_rec::[//1=&gt;//3,//2=&gt;//1,//3=&gt;//2]</code></pre></td><td>Only these three edges still need clients.</td></tr>
<tr><td>Additional dial results</td><td><pre class="nowrap"><code class="language-mtron">*motifs/added_listeners</code></pre></td><td><pre><code class="language-mtron">[//1=&gt;[//3=&gt;fail::[inst rhs does not match inst range: expected # (got null) : /m/inst(dst=&gt;//3){*::net/prefix./m/inst/rshift(*dst)./m/inst/split([host=&gt;/m/inst/id()])./m/inst/as(web_socket::T[?[{?}host=&gt;uri::T,{?}pattern=&gt;uri::T,{?}protocol=&gt;&lt;#&gt;::T,{?}header_aware=&gt;bool::T,{?}in=&gt;uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}out=&gt;uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}on_open=&gt;&lt;#&gt;::T,{?}on_message=&gt;&lt;#&gt;::T,{?}on_error=&gt;&lt;#&gt;::T,{?}on_close=&gt;&lt;#&gt;::T,{?}send=&gt;inst::T,{?}send_recv=&gt;inst::T,{?}close=&gt;inst::T,{?}inst=&gt;rec::T,{?}status=&gt;bool::T]][/m/inst/ctor?/m/web/ws/web_socket&lt;=(rec::T)]@ws_client)./m/inst/barrier()./m/inst/rshift(host)}@&lt;1&gt;]],&#10; //2=&gt;[//1=&gt;fail::[inst rhs does not match inst range: expected # (got null) : /m/inst(dst=&gt;//1){*::net/prefix./m/inst/rshift(*dst)./m/inst/split([host=&gt;/m/inst/id()])./m/inst/as(web_socket::T[?[{?}host=&gt;uri::T,{?}pattern=&gt;uri::T,{?}protocol=&gt;&lt;#&gt;::T,{?}header_aware=&gt;bool::T,{?}in=&gt;uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}out=&gt;uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}on_open=&gt;&lt;#&gt;::T,{?}on_message=&gt;&lt;#&gt;::T,{?}on_error=&gt;&lt;#&gt;::T,{?}on_close=&gt;&lt;#&gt;::T,{?}send=&gt;inst::T,{?}send_recv=&gt;inst::T,{?}close=&gt;inst::T,{?}inst=&gt;rec::T,{?}status=&gt;bool::T]][/m/inst/ctor?/m/web/ws/web_socket&lt;=(rec::T)]@ws_client)./m/inst/barrier()./m/inst/rshift(host)}@&lt;1&gt;]],&#10; //3=&gt;[//2=&gt;fail::[inst rhs does not match inst range: expected # (got null) : /m/inst(dst=&gt;//2){*::net/prefix./m/inst/rshift(*dst)./m/inst/split([host=&gt;/m/inst/id()])./m/inst/as(web_socket::T[?[{?}host=&gt;uri::T,{?}pattern=&gt;uri::T,{?}protocol=&gt;&lt;#&gt;::T,{?}header_aware=&gt;bool::T,{?}in=&gt;uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}out=&gt;uri::T[/m/inst/union(application/bson,application/json,application/ld+json,application/zip,media/,media/mpeg,application/octet-stream,application/atom+xml,application/xml,application/x-mtron,application/x-mtron-ui,application/x-mtron+json,application/yaml,application/javascript,text/html,text/plain,text/css,text/markdown,text/javascript,text/x-shellscript,text/x-java,text/x-python,text/event-stream,image/png,image/jpeg,image/gif,image/svg+xml,image/x-icon,application/xhtml+xml)]@mime,{?}on_open=&gt;&lt;#&gt;::T,{?}on_message=&gt;&lt;#&gt;::T,{?}on_error=&gt;&lt;#&gt;::T,{?}on_close=&gt;&lt;#&gt;::T,{?}send=&gt;inst::T,{?}send_recv=&gt;inst::T,{?}close=&gt;inst::T,{?}inst=&gt;rec::T,{?}status=&gt;bool::T]][/m/inst/ctor?/m/web/ws/web_socket&lt;=(rec::T)]@ws_client)./m/inst/barrier()./m/inst/rshift(host)}@&lt;1&gt;]]]</code></pre></td><td>Each new edge carries its listener.</td></tr>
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
The qproc `?partq` splits the file into a specified number of disjoint byte ranges that are shifted to account for obj
boundaries. Each part is an address, so the node that dereferences it reads only its own bytes.

```mtron
mtron> *<fs:src/test/resources/output.mtron?partq=3>
==>[1=><fs:src/test/resources/output.mtron?partq=1-430475>,
    2=><fs:src/test/resources/output.mtron?partq=430475-860932>,
    3=><fs:src/test/resources/output.mtron?partq=860932-1291398>]
```
The partition map gives each data node an input address. Here all three peers run on one physical machine, so
each peer's `fsspace::T` can open the same file. Peer `//2`, for example, dereferences the URI at key `2` and reads
its byte range from disk.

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
`<//${dom()}>` projects its key to `//2`, and `_` uses that location. On `//2`, `rng()` gets the file partition uri,
`*_` reads that range through its fsspace, and `sum()` collects the relations into an adjacency list.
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
           rng().*_.sum().to?<=#{*}(/data/g/);)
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
               raw_computer=>[count=>counter::1],
               single_computer=>[count=>counter::79],
               swarm_computer=>[count=>counter::211]],
              eval=>counter::291,
              time=>timer::[
               count=>291,
               total=>151404881035,
               min=>126496,
               max=>9117838403]]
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
                  total=>132453265,
                  min=>132453265,
                  max=>132453265],
                 next=>timer::[
                  count=>1,
                  total=>8837,
                  min=>8837,
                  max=>8837],
                 split=>timer::[
                  count=>1,
                  total=>31689,
   ...
mtron> */data/results/run_1>>format
==>"""                                                                                                
    probe                                 meter   //local   //1       //2      //3      total      
    apply/apply                           timer   371919070 132453265 97143634 84394260 685910229  
    apply/next                            timer   46154     8837      8155     8676     71822      
    apply/split                           timer   248844    31689     18144    16872    315549     
    cache/hits                            counter 33383     13853     13712    13745    74693      
    flow/c_sum                            counter 27        37009     37195    34505    108736     
    flow/monads                           counter 39        3         3        3        48         
    flow/processors                       counter 22        2         2        2        28         
    per_inst/0/c_out                      counter 12        37008     37194    34504    108718     
    per_inst/0/monad_out                  counter 13        1         1        1        16         
    per_inst/0/time                       timer   174107825 132453265 97143634 84394260 488098984  
    per_inst/1/c_in                       counter 12        37008     37194    34504    108718     
    per_inst/1/c_out                      counter 10        1         1        1        13         
    per_inst/1/monad_in                   counter 13        1         1        1        16         
    per_inst/1/monad_out                  counter 12        1         1        1        15         
    per_inst/1/time                       timer   1307070                               1307070    
    per_inst/2/c_in                       counter 6                                     6          
    per_inst/2/c_out                      counter 6                                     6          
    per_inst/2/monad_in                   counter 4                                     4          
    per_inst/2/monad_out                  counter 6                                     6          
    per_inst/2/time                       timer   190293113                             190293113  
    per_inst/3/c_in                       counter 3                                     3          
    per_inst/3/c_out                      counter 1                                     1          
    per_inst/3/monad_in                   counter 3                                     3          
   ...
mtron> <//{local,1,2,3}::proc/analyzer/profile> -> noobj
```
For a single expression, `profile()` reports the work each node did on its part, which node finished last, and how
evenly the work was spread.

```mtron
mtron> */data/g/+.count().profile()>>format
==>"""
     master //local   apply 815.195 ms, 3 places
       places      3, gathered in 815.195 ms (the master's apply, its gather wait included)
       place      objs  apply (ms)   share
       //1       37008      93.584   36.8%  straggler
       //2       37194      84.060   33.0%
       //3       34504      76.800   30.2%
       apply       min 76.800   max 93.584   mean 84.815 (ms)
       imbalance   1.10 (max ÷ mean apply)
       efficiency  0.104 (Σ lane apply ÷ (k × gather wait))
       tree        depth 1   leaves 3   objs 108706   lane time 254.444 ms
       level 1     3 places, imbalance 1.10
       critical    //1 93.584 ms
       stage     min (ms)   max (ms)
       rewrite      5.182      8.098
       resolve      0.013      0.036
       apply      815.195    850.937
       insts     1
       resolve sub-stages (avg ms):
         inst-resolve         0.014    4.0%
         generic-binding      0.192   55.1%
         inst-composition     0.142   40.9%
       rewrite rules:
                     law_shard           branch_factor       theory_unit_removal nomadic_extract     gremlin_pushdown    form_map_unwrap     
           insts.in  20                  20                  20                  20                  20                  20                  
           insts.out 20                  20                  20                  20                  20                  20                  
           time(ms)  23.252              1.500               0.444               0.416               0.404               0.329               
           TOTAL     inst.in 1   inst.out 1   time(ms) 32.126
       apply sub-stages (avg ms):
         split        0.016    0.0%
         apply      830.550  100.0%
         next         0.001    0.0%
       per-instruction (per iteration):
                     branch    
           in.monad  0         
           in.coeff  0         
           out.monad 1         
           out.coeff 3         
           time(ms)  830.550   
       flow       monads=5 coeff-sum=0 compression=0.00 processors=10
       cache     hits=21256 misses=0 hit=100.0%
       //1   apply 93.584 ms, a leaf, objs 37008, straggler
         stage     min (ms)   max (ms)
         rewrite      2.819      4.172
         resolve      0.020      0.044
         apply       93.584    106.907
         insts     2
         resolve sub-stages (avg ms):
           inst-resolve         0.069   11.5%
           generic-binding      0.336   56.1%
           inst-composition     0.193   32.3%
         rewrite rules:
                       law_shard           branch_factor       theory_unit_removal nomadic_extract     at_move             law_poset           
             insts.in  10                  10                  10                  10                  10                  10                  
             insts.out 10                  10                  10                  10                  10                  10                  
             time(ms)  14.052              0.534               0.257               0.227               0.203               0.145               
             TOTAL     inst.in 2   inst.out 2   time(ms) 17.126
         apply sub-stages (avg ms):
           split        0.021    0.0%
           apply       86.695  100.0%
           next         0.004    0.0%
         per-instruction (per iteration):
                       from      count     
             in.monad  0         1         
             in.coeff  0         37008     
             out.monad 1         1         
             out.coeff 37008     1         
             time(ms)  86.695    0.000     
         flow       monads=15 coeff-sum=185045 compression=12336.33 processors=10
         cache     hits=72838 misses=0 hit=100.0%
       //2   apply 84.060 ms, a leaf, objs 37194
         stage     min (ms)   max (ms)
         rewrite      3.012      4.624
         resolve      0.020      0.044
         apply       84.060     94.070
         insts     2
         resolve sub-stages (avg ms):
           inst-resolve         0.091   11.3%
           generic-binding      0.509   62.7%
           inst-composition     0.211   26.0%
         rewrite rules:
                       law_shard           branch_factor       theory_unit_removal at_move             law_poset           nomadic_extract     
             insts.in  10                  10                  10                  10                  10                  10                  
             insts.out 10                  10                  10                  10                  10                  10                  
             time(ms)  15.546              0.432               0.240               0.228               0.204               0.204               
             TOTAL     inst.in 2   inst.out 2   time(ms) 18.503
         apply sub-stages (avg ms):
           split        0.021    0.0%
           apply       75.735  100.0%
           next         0.005    0.0%
         per-instruction (per iteration):
                       from      count     
             in.monad  0         1         
             in.coeff  0         37194     
             out.monad 1         1         
             out.coeff 37194     1         
             time(ms)  75.735    0.000     
         flow       monads=15 coeff-sum=185975 compression=12398.33 processors=10
         cache     hits=71743 misses=0 hit=100.0%
       //3   apply 76.800 ms, a leaf, objs 34504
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