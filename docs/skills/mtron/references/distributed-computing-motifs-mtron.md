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
| **peer graph**   | machine `a` dials machine `b` and now `b` is a peer `a`.                                                               |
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

```mtron_pre
import(/m/struct,struct)
import(*<fs:lib/phaseshift/clstr/clstr.instset.mtron>,clstr)
```

On a graph, `spread(code)` stores the instruction on each edge and returns a `clstr:spread_program`.
Each step has the form `[target => code]`, so `>|` applies the code to that target.
Calling `spread()` on the program evaluates each step at its source with the target as input.

| stage          | source and input                          | Code passed to `spread(code)`                                                                                             | result                                                                                         |
|----------------|-------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------|
| spawn peers    | coordinator is given spawn locations      | `/m/mach/inst/spawn(<//localhost/${host()}>,_)`                                                                                | a listener URI for each child.                                                                 |
| reach peers    | coordinator is given the spawn result     | connect directly to the three returned listeners (bootstrap step below).                                                       | the coordinator can send work to each child.                                                   |
| share prefixes | each peer is assigned a name and a prefix | `inst(){ rshift(name).to(::net/ghost) }` for the name and <br/>`inst(){ join(*::net/prefix).to(::net/prefix) }` for the prefix | each peer resolves its own name to `//local` and its siblings to their listeners.              |
| peer clique    | each peer creates peers of their siblings | `inst(){ split().rng().is(neq(//local)).-<[host=>_].as(ws_client::T).barrier().rshift(host).count() }`                         | each peer dials the listeners in its row. each of the three children reaches its two siblings. |

## Spawn Graph

A spawn graph is specified by the user. It is a single vertex graph with relations to prefixes that will be populated
with endpoints on spawn.

```mtron_pre
[//local=>{//1,//2,//3}].to(motifs/spawn)
```

Next, `spread(code)` forms a product of the lhs rec and code argument. The result is a graph that specifies
code to be evaluated at each node. There is only one node thus far, so the usefulness of this `clstr:inst` is yet to be
fully demonstrated.

```mtron_pre
*motifs/spawn.spread(spawn(<//localhost/${host()}>,_)).to(motifs/program)
```

The instruction `spread()` visits each reachable source node and applies the edge instruction to its target.
Here all three edges start at the coordinator. For target `//1`, the arguments to `spawn()` are
`//localhost/1` and `//1`. This triggers the booting of new metatron nodes. The result is a rec of the listener
associated with each child.

```mtron_pre
*motifs/program.spread().to(motifs/listeners)
*::net/prefix
```

<aside class="deep-dive" id="nested-spawn">

**Recursive Spawns**

In the main example the coordinator spawns three siblings. In this separate example the coordinator
spawns `//left`, then `//left` spawns its own child under the name `//right`. We run the example in
`::spawn_example::` so its peers can be released together. The returned listener is dialed by its
parent before the next expression crosses that hop.

```mtron_pre
push(::spawn_example::)
[NO_PROMPT] [== ... ==]
[HIDDEN] move(::spawn_example::)..@::proc/tracer/timeout >>= [future=>millis::120000.0]
move(::spawn_example::).spawn(<//localhost/left>,//left).to(motifs/left_listener)
[NO_PROMPT] [== ... ==]
[HIDDEN] move(::spawn_example::).*motifs/left_listener.-<[host=>_].as(ws_client::T).barrier()
[HIDDEN] move(::spawn_example::).move(//left)..@::proc/tracer/timeout >>= [future=>millis::120000.0]
move(::spawn_example::).timeout(millis::120000.0).move(//left).spawn(<//localhost/right>,//right).to(motifs/right_listener)
[NO_PROMPT] [== ... ==]
[HIDDEN] move(::spawn_example::).move(//left).*motifs/right_listener.-<[host=>_].as(ws_client::T).barrier()
```

The coordinator resolves the first hop of `move(//left//right)`. The left child resolves the second.
Read a value stored at the grandchild through that route:

```mtron_pre
[NO_PROMPT] [== ... ==]
[HIDDEN] move(::spawn_example::).move(//left).move(//right)..right.to(::net/ghost)
move(::spawn_example::).move(//left//right).*::net/ghost
move(::spawn_example::).pop()
```

In the URI ring, `<//{left,right}>` is parallel: addition (`+`) gives one branch for each name.
`<//left//right>` is serial: multiplication (`*`) follows `//left` and then resolves `//right`
at the node reached. Multiply the parallel branches by that serial route and split the result
with `-<` to see the same two-hop suffix on each branch.

```mtron_pre
<//{left,right}>
<//{left,right}> * //left//right
<//{left,right}> * //left//right -<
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

```mtron_pre
*motifs/listeners.rng().rng().-<[host=>_].as(ws_client::T).barrier().rshift(host)
*motifs/spawn.rng().-<[_=>-<[name=>_]].sum?rec<=rec{*}(). /
  spread(inst(){ rshift(name).to(::net/ghost) }).spread()
1.-<[//1=>*<//1::net/ghost>,//2=>*<//2::net/ghost>,//3=>*<//3::net/ghost>]
```

## Dial Graph

Two children are siblings when they occur in the same parent's row. In a nested spawn plan,
`{*}>>` visits the child tables at every depth. Here `motifs/spawn` is already an adjacency
record. Read one whole relation per parent: for `//local=>{//1,//2,//3}`, the range holds all
three siblings. Give each child the other names from that range. A sole child contributes no edge.

```mtron_pre
inst(tree=>rec::T){ /
  *tree.as(lst::T).merge().rng().inst?rec{*}<=rel(row=>rel::T){ /
    *row.rng().(src=>uri::T){ -<[*src=>*row.rng().is(neq(*src))] } /
  }.sum?rec<=rec{*}() /
}@motifs/sibling_rule
```

```mtron_pre
*motifs/sibling_rule.apply(*motifs/spawn).to(motifs/siblings)
```

Follow one coordinator edge through the spread below. The sibling rule uses the whole family;
its row for `//1` contains `//2` and `//3`. The symbols `u1`, `u2`, and `u3` stand for the
listener URIs returned by spawning. Both peer-side spreads use the same prefix rows.

```tikzd width="52%" fig=fig-02 alt="Spawn adjacency becomes code and then listener results. The sibling rule and listeners determine each peer's prefix row, used first to install bindings and then to dial."
\begin{equation*}
\begin{tikzpicture}[>={Stealth},box/.style={draw,rounded corners,inner sep=6pt,align=center},
 op/.style={font=\small,align=center},flow/.style={->,thick}]
\node[box] (s) at (0,0) {Spawn graph $S$\\\texttt{[//local => \{//1,//2,//3\}]}};
\node[box] (c) at (-4,-2.4) {Spawn code, one edge\\\texttt{[//local => [//1 => spawn(\ldots)]]}};
\node[box] (r) at (-4,-5) {Spawn result $R$, one edge\\\texttt{[//local => [//1 => u1]]}};
\node[box] (d) at (4,-2.4) {Desired dial graph $D$, one row\\\texttt{[//1 => \{//2,//3\}]}};
\node[box] (p) at (4,-5) {Prefix graph $P$, one row\\\texttt{[//1 => [//1 => //local, //2 => u2, //3 => u3]]}};
\node[box] (done) at (4,-8) {At \texttt{//1}: three names, two sibling clients};
\draw[flow] (s.south west) -- node[midway,left,op]{\texttt{spread(code)}} (c.north);
\draw[flow] (s.south east) -- node[midway,right,op]{\texttt{sibling\_rule}} (d.north);
\draw[flow] (c) -- node[right,op]{\texttt{spread()}} (r);
\draw[flow] (r) -- node[above,op]{listeners} (p);
\draw[flow] (d) -- node[right,op]{look up targets} (p);
\draw[flow] (p) -- node[right,op]{spread 1: install row\\spread 2: dial listeners} (done);
\end{tikzpicture}
\end{equation*}
```

The spawn result `R` retains both the family and its listeners. Recover the spawn edges from its
parent and child keys and apply the sibling rule. For each child in the spawn result, collect its siblings' listener
bindings and add a binding from the child's own name to `//local`. A sole child gets just its own binding.

```mtron_pre
inst(tree=>rec::T){ /
  *tree.split().-<[dom()=>rng().dom()].sum?rec<=rec{*}(). /
    (spawn_graph=>rec::T){ *motifs/sibling_rule.apply(*spawn_graph) }. /
    (dial=>rec::T){ /
      *tree.rng().dom().dedup?uri{*}<=uri{*}().(src=>uri::T){ /
        *dial.split().is(dom().eq(*src)).rng().(dst=>uri::T){ /
          *tree.rng().is(dom().eq(*dst)) /
        }.sum?rec<=rec{*}().join(-<[*src=>//local]).-<[*src=>_] /
      }.sum?rec<=rec{*}() /
    } /
}@motifs/sibling_rows
```

```mtron_pre
*motifs/sibling_rows.apply(*motifs/listeners).to(motifs/prefix_rows)
```

The prefix graph already has the right shape for a spread: the source is the peer, and the target
is the row to install there. At `//1`, the row binds `//1` to `//local` and `//2` and `//3` to their listeners. The
coordinator keeps the listener for `//1` in its own table.

```mtron_pre
*motifs/prefix_rows.spread(inst(){ join(*::net/prefix).to(::net/prefix) }).spread()
```

Use the same rows again. Skip the `//local` value when dialing. Each peer opens two sibling WebSocket clients; its own
name already resolves locally. Read back the dial graph to check which peers those endpoints connect. Equality with the
planned sibling graph checks all six directed edges.

```mtron_pre
*motifs/prefix_rows.spread(inst(){ /
  split().rng().is(neq(//local)).-<[host=>_].as(ws_client::T).barrier().rshift(host).count() }).spread()
1.topology({//1,//2,//3},<::>).eq(*motifs/siblings)
```

```tikzd width="52%" fig=fig-01 alt="the roster, peer and prefix links from //local to //1, //2 and //3, and both ways among the three nodes"
\begin{equation*}
% a strand per listing: the roster is gray and dashed, a peer is the ink, a prefix is mred
\begin{tikzpicture}[
  >={Stealth[length=3.4mm, width=2.5mm]},
  machine/.style={draw, thick, rounded corners=3pt, minimum width=25mm, minimum height=11mm, font=\small\ttfamily},
  roster link/.style={very thick, dashed, color=linkcolor},
  peer link/.style={very thick},
  prefix link/.style={very thick, color=mred},
  relname/.style={font=\small\ttfamily, inner sep=1pt},
  flow/.pic={\draw[very thick, ->] (-0.5mm,0) -- (0.5mm,0);},
  midway flow/.style={pos=0.65, sloped, allow upside down},
  both ways/.style={thick, <->}
]
\node[machine] (L)  at (0,5)    {//local};
\node[machine] (n0) at (-6.7,0) {//1};
\node[machine] (n1) at (0,0)    {//2};
\node[machine] (n2) at (6.7,0)  {//3};
% //local to each node, one way: an arrow along each strand and one at its end; the roster
% bends right, the peer runs straight, the prefix bends left, and a bundle's ends sit 4.5 mm apart
\draw[roster link, ->] (L) to[bend right=12] pic[midway flow, color=linkcolor] {flow} node[relname, anchor=south east, color=linkcolor] {roster} ([xshift=-1mm]n0.north);
\draw[peer link, ->]   (L) -- pic[midway flow] {flow} ([xshift=3.5mm]n0.north);
\draw[prefix link, ->] (L) to[bend left=12] pic[midway flow, color=mred] {flow} ([xshift=8mm]n0.north);
\draw[roster link, ->] (L) to[bend right=24] pic[midway flow, color=linkcolor] {flow} ([xshift=-4.5mm]n1.north);
\path (L) -- node[relname] (peername) {peer} pic[midway flow] {flow} (n1);
\draw[peer link]       (L) -- (peername);
\draw[peer link, ->]   (peername) -- (n1);
\draw[prefix link, ->] (L) to[bend left=24] pic[midway flow, color=mred] {flow} ([xshift=4.5mm]n1.north);
\draw[roster link, ->] (L) to[bend right=12] pic[midway flow, color=linkcolor] {flow} ([xshift=-8mm]n2.north);
\draw[peer link, ->]   (L) -- pic[midway flow] {flow} ([xshift=-3.5mm]n2.north);
\draw[prefix link, ->] (L) to[bend left=12] pic[midway flow, color=mred] {flow} node[relname, anchor=south west, color=mred] {prefix} ([xshift=1mm]n2.north);
% the nodes to each other, both ways, under the row; the outer arcs are overlays (their control
% points would stretch the bounding box), so a path marks how deep they reach
\draw[roster link, both ways, overlay] ([xshift=-10.5mm]n0.south) to[out=-90, in=-90, looseness=0.504] ([xshift=10.5mm]n2.south);
\draw[peer link, both ways, overlay]   ([xshift=-7mm]n0.south) to[out=-90, in=-90, looseness=0.455] ([xshift=7mm]n2.south);
\draw[prefix link, both ways, overlay] ([xshift=-3.5mm]n0.south) to[out=-90, in=-90, looseness=0.401] ([xshift=3.5mm]n2.south);
\path ([yshift=-23mm]n1.south);
\draw[roster link, both ways] ([xshift=3.5mm]n0.south) to[out=-90, in=-90, looseness=0.642] ([xshift=-3.5mm]n1.south);
\draw[peer link, both ways]   ([xshift=7mm]n0.south) to[out=-90, in=-90, looseness=0.526] ([xshift=-7mm]n1.south);
\draw[prefix link, both ways] ([xshift=10.5mm]n0.south) to[out=-90, in=-90, looseness=0.382] ([xshift=-10.5mm]n1.south);
\draw[roster link, both ways] ([xshift=3.5mm]n1.south) to[out=-90, in=-90, looseness=0.642] ([xshift=-3.5mm]n2.south);
\draw[peer link, both ways]   ([xshift=7mm]n1.south) to[out=-90, in=-90, looseness=0.526] ([xshift=-7mm]n2.south);
\draw[prefix link, both ways] ([xshift=10.5mm]n1.south) to[out=-90, in=-90, looseness=0.382] ([xshift=-10.5mm]n2.south);
\end{tikzpicture}
\end{equation*}
```

<aside class="deep-dive" id="topology-generators">

** Kernel and Generators **

Keep the spawn graph `S` at `motifs/spawn` as the **kernel**. It records who spawned whom. We can
change who should dial whom by applying a different instruction to that same value. Call that
instruction the **topology generator**. For example, the ring gives `//1` one outgoing edge;
the sibling clique gives it two. Neither computation needs to start another JVM.

```tikzd width="52%" fig=fig-03 alt="One spawn graph supplies four possible dial graphs: tree, line, ring and clique. A selected graph supplies the prefix rows. Passing two different instructions to spread on those rows builds the install program and the dial program."
\begin{equation*}
\begin{tikzpicture}[>={Stealth},edge/.style={->,thick},fork/.style={->,color=linkcolor},
  peer/.style={circle,draw,inner sep=2pt,font=\small\ttfamily},box/.style={draw,rounded corners,align=center,inner sep=5pt},
  title/.style={font=\small\bfseries}]
\node[box] (s) at (0,2) {Spawn graph $S$\\\texttt{[//local => \{//1,//2,//3\}]}};
\foreach \x/\kind in {-6/Tree,-2/Line,2/Ring,6/Clique}{
  \node[title] (t\kind) at (\x,0.55) {\kind};
  \draw[fork] (s.south) -- (t\kind.north);
  \node[peer] (a\kind) at (\x-0.85,-1.15) {1};
  \node[peer] (b\kind) at (\x,-0.32) {2};
  \node[peer] (c\kind) at (\x+0.85,-1.15) {3};
}
\node[peer] (root) at (-6,-1.65) {local};
\foreach \v in {aTree,bTree,cTree}{\draw[edge] (root) -- (\v);}
\foreach \k in {Line,Ring}{\draw[edge] (a\k) -- (b\k); \draw[edge] (b\k) -- (c\k);}
\draw[edge] (cRing) -- (aRing);
\draw[<->,thick] (aClique) -- (bClique);
\draw[<->,thick] (bClique) -- (cClique);
\draw[<->,thick] (aClique) -- (cClique);
\node[box] (p) at (0,-3.45) {Chosen edges + listener bindings $\longrightarrow$ prefix rows $P$};
\draw[fork] (cRing.south) -- node[right,font=\small]{choose the ring} (p.north);
\node[box] (install) at (-4,-5.45) {Program 1: install each row\\\texttt{P.spread(install code)}};
\node[box] (dial) at (4,-5.45) {Program 2: dial its listeners\\\texttt{P.spread(dial code)}};
\draw[edge] (p.south) -- (install.north);
\draw[edge] (p.south) -- (dial.north);
\end{tikzpicture}
\end{equation*}
```

Take the three children of the coordinator in the order `[//1,//2,//3]`. The instructions under
`clstr:topo/+` construct values of `/m/struct/adj_rec::T` from that list. Each key is a source and its range
contains the destinations one step away. A demonstration of each `clstr:topo/+` instruction is presented below.

```mtron_pre
[//1,//2,//3].clstr:topo/clique()
[//1,//2,//3].clstr:topo/line()
[//1,//2,//3].clstr:topo/ring()
[//1,//2,//3].clstr:topo/tree()
```

In the clique, `//3` points to both other peers. The line ends at `//3`. In the ring, `//3` points back to `//1`.
The tree reads the list in breadth-first order, assigning up to two children per parent.
Here `//1` is the root and `//3` is a leaf, so it appears only as a destination.
This tree describes the three listed peers. The spawn tree in the figure also includes their coordinator.

Once we have chosen the edges and looked up their listeners, the rows $P$ are fixed.
This is where `spread(c)` is **higher order**: its argument `c` is an instruction,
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

```mtron_pre
inst(job=>rec::T){ /
  *job/tree.side(rng().rng().-<[host=>_].as(ws_client::T).barrier()). /
    side(rng().dom().(child=>uri::T){ *child.cut(*child,to(::net/ghost)) }). /
    (tree=>rec::T){ *job/rule.apply(*tree) }. /
    side(split().(row=>rec::T){ *row.dom().prefix(*row.rng()) }). /
    side(split().(row=>rec::T){ /
      *row.rng().cut(*row.dom(),split().rng().is(neq(//local)).-<[host=>_].as(ws_client::T).barrier()) /
    }) /
}@motifs/wire
```

A hash can select the node doing the lookup. Its own name resolves to `//local`, so the space can
store that vertex locally. The two sibling bindings take care of the other outcomes.

On a fresh coordinator with the definitions above, this single expression spawns, names and wires
the three owners for data loading with the same prefix rows and six sibling connections as the stepwise session.

```mtron
*motifs/wire.apply([//local=>{//1,//2,//3}].spread(/m/mach/inst/spawn(<//localhost/${host()}>,_)).spread().-<[tree=>_,rule=>*motifs/sibling_rows])
```

## Data Graph

Every node gets a `/data/#` space whose route sends each vertex of `/data/g` to the node identified by `hash()`, and
an `fs:` space that reads a file in parts.

```mtron_pre
[NO_PROMPT][== demonstrating the role of hash ==]
0.{0,100}plus(1).hash(<//{1,2,3}>)
```

```mtron_pre
[NO_PROMPT][== a distributed memspace share the same uri pattern ==]
move(<//{local,1,2,3}>).         /
  .memspace::[pattern=>/data/#,  /
              route=>[/data/g => hash(<//{1,2,3}/data/g>)]]@::mem/space/data
[NO_PROMPT][== each node needs a fsspace to reach its partition off disk ==]
move(<//{local,1,2,3}>).         /
  .fsspace::[pattern=>fs:#,      /
             q=>[partq::[=>],mimeq::[=>]], /
            route=>[fs:=><.>]]@::mem/space/fs;
```

The qproc `?partq` splits the file into a specified number of disjoint byte ranges that are shifted to account for obj
boundaries. Each part is an address, so the node that dereferences it reads only its own bytes.

```mtron_pre
*<fs:src/test/resources/output.mtron?partq=3>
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

```mtron_pre
[//local=>//2].to(motifs/bind_route)
[//2=><fs:src/test/resources/output.mtron?partq=1-430475>].to(motifs/bind_data)
*motifs/bind_route.mult(*motifs/bind_data).rshift().spread(inst(){ from(_).count() }).to(motifs/bound_read)
```

The shift removes the outer coordinator row. In the resulting program, the source is `//2`,
the input is the partition URI, and the instruction reads that URI and counts the relations.
Run the program to get the count keyed by peer and partition.

```mtron_pre
*motifs/bound_read.spread()
```

</aside>

Once the cluster is set up, you can turn off type checking for a bulk load if you have already verified the input is
intact and has the expected types. Skipping the type checks on each obj the generator emits can speed up the load.
The update below reaches the coordinator and all three peers. The coefficient `{4}` means all four returned the same
check settings. To resume type checking after the load, restore each node's previous settings.

```mtron_pre
@<//{local,1,2,3}::compiler/process/typer/check> >>= [_ => false]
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

```mtron_pre
*/m/math.move(<//{1,2,3}>).import(_,math)
move(<//{local,1,2,3}>)..@::proc/tracer/timeout >>= [future=>second::60.0]
*<fs:src/test/resources/output.mtron?partq=3>.-<. /
  timeout(second::60.0). /
  partition(<//${dom()}> => _ => /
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

```mtron_pre
1.-<[*<//1::net/ghost>=>*<//1/data/g/+>.count(), /
     *<//2::net/ghost>=>*<//2/data/g/+>.count(), /
     *<//3::net/ghost>=>*<//3/data/g/+>.count()]
*/data/g/+.count()
```

## Profile the computation

Read the accumulated analyzer statistics at the coordinator.

```mtron_pre
*::proc/analyzer/analysis
```

Another process analyzer can be created to record statistics for as long as it is alive. Thus, to analyze a particular
expression or series of expressions, create the analyzer, evaluate the expressions of interest, and then turn the
analyzer off.

```mtron_pre
<//{local,1,2,3}::proc/analyzer/profile> -> /data/results/run_1
*/data/g/+.count()
*::net/prefix.<<.-<[_ => mult(</data/results/run_1/analysis>).*_].sum?rec<=rec{*}().to(/data/results/run_1/peer);
[MAXOUTPUT 20]*/data/results/run_1
[MAXOUTPUT 25]*/data/results/run_1>>format
<//{local,1,2,3}::proc/analyzer/profile> -> noobj
```

For a single expression, `profile()` reports the work each node did on its part, which node finished last, and how
evenly the work was spread.

```mtron_pre
*/data/g/+.count().profile()>>format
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

```mtron_pre
move(<//{1,2,3}>).push(::tmp::)..memspace::[pattern=>/scratch/#]@~::mem/space/scratch;
41.cut(//1,to(<//2::tmp::/scratch/value>))
*<//2::tmp::/scratch/value>
```

Pop the three temporary machines. The scratch read now has no result. The final read reaches the
three root machines again and returns the cluster names assigned at setup.

```mtron_pre
move(<//{1,2,3}::tmp::>).pop()
*<//2::tmp::/scratch/value>
1.-<[//1=>*<//1::net/ghost>,//2=>*<//2::net/ghost>,//3=>*<//3::net/ghost>]
```
