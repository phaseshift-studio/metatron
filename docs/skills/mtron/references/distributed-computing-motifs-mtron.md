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

```mtron_pre
import(/m/strct,strct)
import(*<fs:lib/phaseshift/clstr/clstr.instset.mtron>,clstr)
```

## Spawn Graph

At the coordinator, give `harvest()` an ordered list of child names. It starts the local JVMs in parallel, dials
their listeners, and returns the coordinator's bindings. The operating system chooses the ports.
A second harvest of the same names from this coordinator reuses its live children.

```mtron_pre
[//1,//2,//3].harvest().to(motifs/listeners)
*motifs/listeners.dom().-<[//local=>_].sum?rec<=rec{*}().to(motifs/spawn)
*::net/prefix
1.cut(<//{1,2,3}>,plus(1))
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

## Prefix Graph

A name resolves at the machine using it. The coordinator can already resolve all three children.
Publish its bindings to the children so that an instruction running at `//1` can resolve `//2`.

```mtron_pre
*motifs/spawn.clstr:spread(clstr:prefix()).to(motifs/prefix_program)
*motifs/prefix_program.clstr:spread().to(motifs/prefix_rows)
*<//1::net/prefix>
```

In the row read from `//1`, the entry for `//1` is `//local`. The entries for `//2` and `//3`
are their listener URIs. Each of the other children has its own corresponding local entry.
Publishing these rows gives the peers names to dial.

Store each child's cluster name at `::net/ghost` as well. The data example uses these names to
label its counts. Here the coordinator supplies the name as both the destination and the value to write.

```mtron_pre
{//1,//2,//3}.(child=>uri::T){ *child.cut(*child,to(::net/ghost)) }
1.-<[//1=>*<//1::net/ghost>,//2=>*<//2::net/ghost>,//3=>*<//3::net/ghost>]
```

## Peer Graph

A ring needs an order. Give `clstr:topo/ring()` the list `[//1,//2,//3]`. `push_pop()` evaluates
the generator in a temporary machine and returns its adjacency record to the coordinator, where
we can save it and inspect it.

```mtron_pre
[//1,//2,//3].push_pop(clstr:topo/ring()).to(motifs/ring)
*motifs/ring
```

The result is `[//1=>//2,//2=>//3,//3=>//1]` of type `/m/strct/adj_rec::T`.
Read each row as an instruction to its source: `//1` should dial `//2`, `//2` should dial `//3`,
and `//3` should dial `//1`. Draw the proposed ring before dialing. Follow the arrows from left to right.
The lower pipe carries the edge from `//3` back to `//1`.

```mtron_pre
*motifs/ring.as(/m/strct/pipe_str::T)
```

The matrix view shows who can dial whom in one lookup. Read across a source’s row to a
destination’s column. A dot means zero, and each other cell gives the edge coefficient.
The axes include destination-only vertices and use the same order by label in every view.

```mtron_pre
*motifs/ring.as(/m/strct/mtrx_str::T)
[//1,//2,//3,//4,//5,//6,//7].push_pop(clstr:topo/clique()).as(/m/strct/mtrx_str::T)
```

A matrix reads back into an adjacency record. Each cell that is not a dot is an edge from its row's
vertex to its column's vertex, and the record lists the sources in the matrix's label order.

```mtron_pre
*motifs/ring.as(/m/strct/mtrx_str::T).as(/m/strct/adj_rec::T)
```

```mtron_pre
*motifs/ring.clstr:spread(inst(dst=>uri::T){ /
  *::net/prefix.rshift(*dst).-<[host=>_].as(ws_client::T).barrier().>>host /
}).to(motifs/dial_program)
*motifs/dial_program.clstr:spread().to(motifs/ring_listeners)
*::net/topology >> format
```

The first `spread(code)` puts the instruction on every edge as `[target=>code]`. The second
`spread()` evaluates it at the source, with the target as its input. On the edge `//1=>//2`,
the lookup therefore uses **the prefix table on `//1`**, and `//1` creates the client.
The resulting row is `//1=>[//2=>listener]`.

`*::net/topology >> format` draws the snapshot where it was collected. To bring another
machine’s view home, evaluate the projection on that machine, for example
`1.cut(//1,*~::net/topology.rshift(format))`. Fetching the topology record itself brings home
its adjacency rows.

```tikzd width="75%" fig=fig-02 alt="spawn graph S supplies the prefix bindings used to realize desired peer graph D"
\begin{equation*}
\begin{tikzpicture}[>={Stealth},box/.style={draw,rounded corners,align=center,inner sep=6pt}]
\node[box] (spawn) at (-3,0) {spawn graph $S$\\\texttt{[//local => \{//1,//2,//3\}]}};
\node[box] (peer) at (3,0) {desired peer graph $D$\\\texttt{[//1 => //2, //2 => //3, //3 => //1]}};
\node[box] (prefix) at (-3,-2) {prefix graph $P$, one binding at \texttt{//1}\\\texttt{//2 => listener}};
\node[box] (client) at (3,-2) {live peer edge\\\texttt{//1 => [//2 => listener]}};
\draw[->] (spawn) -- node[left]{\texttt{spread(prefix()).spread()}} (prefix);
\draw[->] (peer) -- node[right]{\texttt{spread(code).spread()}} (client);
\draw[->] (prefix) -- node[above]{resolve \texttt{//2}} (client);
\end{tikzpicture}
\end{equation*}
```

Use the same adjacency record with a different instruction to check the live peer graph.
At each source, count the entries in `::net/peer` whose host matches the intended target's listener.

```mtron_pre
*motifs/ring.clstr:spread(inst(dst=>uri::T){ /
  *::net/peer.>>.>>host.is(eq(*::net/prefix.rshift(*dst))).count() /
}).clstr:spread().to(motifs/ring_clients)
```

The shared console returned `[//1=>[//2=>1],//2=>[//3=>1],//3=>[//1=>1]]`.
Each planned edge has one matching outgoing client.

<aside class="deep-dive" id="topology-generators">

**One set of peers, four topologies**

Keep the three children and their prefix rows. Change only the generator to choose a different
peer graph. These expressions construct adjacency records in temporary machines.

```mtron_pre
[//1,//2,//3].push_pop(clstr:topo/line())
[//1,//2,//3].push_pop(clstr:topo/ring())
[//1,//2,//3].push_pop(clstr:topo/tree())
[//1,//2,//3].push_pop(clstr:topo/clique())
```

```tikzd width="75%" fig=fig-03 alt="the same ordered list of three peers generates a binary tree, a line, a directed ring, or a clique."
\begin{equation*}
\begin{tikzpicture}[>={Stealth},edge/.style={->,thick},fork/.style={->,color=linkcolor},
  peer/.style={circle,draw,inner sep=2pt,font=\small\ttfamily},box/.style={draw,rounded corners,align=center,inner sep=5pt},
  title/.style={font=\small\bfseries}]
\node[box] (s) at (0,2) {ordered peers\\\texttt{[//1,//2,//3]}};
\foreach \x/\kind in {-6/tree,-2/line,2/ring,6/clique}{
  \node[title] (t\kind) at (\x,0.55) {\kind};
  \draw[fork] (s.south) -- (t\kind.north);
  \node[peer] (a\kind) at (\x-0.85,-1.15) {1};
  \node[peer] (b\kind) at (\x,-0.32) {2};
  \node[peer] (c\kind) at (\x+0.85,-1.15) {3};
}
\draw[edge] (atree) -- (btree); \draw[edge] (atree) -- (ctree);
\foreach \k in {line,ring}{\draw[edge] (a\k) -- (b\k); \draw[edge] (b\k) -- (c\k);}
\draw[edge] (cring) -- (aring);
\draw[<->,thick] (aclique) -- (bclique);
\draw[<->,thick] (bclique) -- (cclique);
\draw[<->,thick] (aclique) -- (cclique);
\end{tikzpicture}
\end{equation*}
```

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

```mtron_pre
[//1,//2,//3].push_pop(clstr:topo/clique()).to(motifs/clique)
*motifs/clique.minus(*motifs/ring).to(motifs/missing)
*motifs/missing.clstr:spread(inst(dst=>uri::T){ /
  *::net/prefix.rshift(*dst).-<[host=>_].as(ws_client::T).barrier().>>host /
}).clstr:spread().to(motifs/added_listeners)
*motifs/clique.clstr:spread(inst(dst=>uri::T){ /
  *::net/peer.>>.>>host.is(eq(*::net/prefix.rshift(*dst))).count() /
}).clstr:spread().to(motifs/clique_clients)
```

Each source now has one client for each of its two siblings. Its own prefix still resolves to
`//local`. The coordinator can reach all three owners and is ready to mount the data spaces.

### Cluster construction records

Follow `//1` through the records below. It starts as a child of `//local`, becomes the source of
the ring edge to `//2`, and finally acquires a second outgoing edge to `//3`. The table reads the
records saved during construction, so inspecting a program here leaves its clients alone.

```mtron_pre
[TABLE] *motifs/listeners [-- Harvest result | Each child name maps to its listener at the coordinator. --]
*motifs/spawn [-- Spawn graph | The coordinator is the source of all three spawn edges. --]
*motifs/prefix_program [-- Code on the spawn graph | At the coordinator, apply prefix() to each child name. --]
*motifs/prefix_rows [-- Published prefix rows | For each parent and child, the returned row records how that child resolves the names. --]
*motifs/ring [-- Ring graph | Each source has one successor. --]
*motifs/dial_program [-- Code on the ring | At each source, resolve the target and open a WebSocket client. --]
*motifs/ring_listeners [-- Ring dial results | Each edge carries the listener its source dialed. --]
*motifs/ring_clients [-- Observed ring clients | Each edge carries the count of matching clients at its source. --]
*motifs/clique [-- Clique graph | Each source has both siblings as targets. --]
*motifs/missing [-- Clique minus ring | Only these three edges still need clients. --]
*motifs/added_listeners [-- Additional dial results | Each new edge carries its listener. --]
*motifs/clique_clients [-- Observed clique clients | All six directed edges have a matching client. --]
```

++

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

A space declaring `partq::[=>]` splits a stream into disjoint byte ranges. Each range starts at an mtron bag member
or, for newline-delimited JSON, at the start of a line. Each entry holds a `from` instruction for one byte range.

```mtron_pre
*<fs:src/test/resources/output.mtron?partq=3>
```

Projection returns the instruction without reading the range. All three peers share a physical machine,
so each peer's `fsspace::T` can open the same file. Applying the instruction at key `2` on peer `//2` reads the second range there.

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
`<//${dom()}>` projects its key to `//2`, and `_` uses that location. On `//2`, `rng()` projects the entry's `from` instruction.
The call to `apply()` reads the range through the local fsspace. The instruction `sum()` collects the relations into an adjacency list.
The barrier write sends the batch to `/data/g/`. Its memspace stores each vertex locally or routes it to the peer
selected by `hash()`. Finally, `;` is sugar for
`end?{0}<=A{*}` (the terminal instruction -- the dual of `start?A{*}<={0}`). It ends the branch's computation by sinking
the output to `noobj` after the routed write. Only the stored graph is needed by the next computation.

```mtron_pre
move(<//{1,2,3}>).import(/m/math,math);
move(<//{local,1,2,3}>)..@::proc/tracer/timeout >>= [future=>second::60.0]
*<fs:src/test/resources/output.mtron?partq=3>.-<. /
  timeout(second::60.0). /
  partition(<//${dom()}> => _ => /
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
| **Peer**   | `*~::net/peer`   | Which clients the current machine owns and their state. A newly pushed machine starts with an empty peer table. |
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
