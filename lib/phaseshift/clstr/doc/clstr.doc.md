# clstr

Instruction set `/phaseshift/clstr`

Use `clstr` to grow graphs of metatron peers using any topology algorithm with `line`, `ring`, `clique`, and `tree`
provided for use with `harvest()`. Peer naming can be relative or global. For relative naming fURI locations
paths such as `//a//b` means "local `//a`, then `//a`'s `//b`." Each machine resolves the next name in its own
`::net/prefix` table. Peer graphs can have code propagated using `spread()`.

## Spawn Graph and Peer Graph

The **spawn graph** records which metatron node spawned which other metatron node. Spawn graphs are always trees, and
they govern peer lifetime. Parent shutdown propagates down its branch. During `harvest()`, the parent also connects to
the child's `ws_server::T` listener. This bare bones directed hierarchical peer graph is sufficient for `spread()` to
operate. However, more complicated peer communication configurations are possible.

The **peer graph** records which peers have connections to which listeners. In the two-peer session, `prefix()` gives
each child a local name for its sibling's listener. A spread over the chosen peer graph applies `peer()` at each source
to its target. The parent keeps its original connections, and the spawn graph doesn't change.

### One Coordinator and Two Children

```tikzd width="55%"
\begin{tikzpicture}[>=stealth, font=\small,
  fork/.style={->,thick}, peer/.style={->,thick,cyan!50!white},
  machine/.style={inner sep=3pt,font=\small\ttfamily}]
  \foreach \x/\panel/\heading in {0/L/spawn,4.8/R/peer}{
    \begin{scope}[xshift=\x cm]
      \node at (0,2.2) {\textbf{\heading}};
      \node[machine] (\panel-root) at (0,1.5) {coordinator};
      \node[machine] (\panel-a) at (-1,0) {//a};
      \node[machine] (\panel-b) at (1,0) {//b};
    \end{scope}
  }
  \foreach \child in {a,b}{
    \draw[fork] (L-root) -- (L-\child);
    \draw[peer] (R-root) -- (R-\child);
  }
  \draw[peer,<->] (R-a) -- (R-b);
\end{tikzpicture}
```

A spawn edge points from the parent metatron node to the child it created. A peer edge points from the machine that
initiated communication with the listener it reached. After the session below, the coordinator has as a peer each child,
and the children each have each other as peers.

### Two Children, Four Grandchildren, and a Full Clique

```tikzd width="55%"
\begin{tikzpicture}[>=stealth, font=\small,
  machine/.style={inner sep=2pt,font=\footnotesize\ttfamily},
  member/.style={circle,inner sep=1.9pt,fill=cyan!50!white},
  link/.style={draw=cyan!50!white,thin}]
  \node at (0,2.45) {\textbf{spawn}};
  \node[machine] (root) at (0,1.65) {coordinator};
  \foreach \p/\x in {a/-1.4,b/1.4}{
    \node[machine] (\p) at (\x,0.3) {//\p};
    \draw[->,thick] (root) -- (\p);
    \foreach \c/\offset in {x/-0.7,y/0.7}{
      \node[machine] (\p\c) at (\x+\offset,-1.25) {//\p//\c};
      \draw[->,thick] (\p) -- (\p\c);
    }
  }
  \begin{scope}[xshift=6cm]
    \node at (0,2.45) {\textbf{peer}};
    \foreach \i/\name/\anchor in {
      1/coordinator/south,2/{//a}/west,3/{//a//x}/west,
      4/{//a//y}/north west,5/{//b//x}/north east,
      6/{//b//y}/east,7/{//b}/east}{
      \coordinate (v\i) at ({90-(\i-1)*360/7}:1.48);
      \node[member] at (v\i) {};
      \node[machine,anchor=\anchor] at ({90-(\i-1)*360/7}:1.58) {\name};
    }
    \foreach \j in {2,...,7}{
      \foreach \i in {1,...,\the\numexpr\j-1\relax}{
        \draw[link] (v\i) -- (v\j);
      }
    }
  \end{scope}
\end{tikzpicture}
```

The spawn tree has six parent–child edges. To build the clique on the right, give **every machine, including the
coordinator**, a reachable listener and bindings for the other six machines, then have each connect those listeners.
Each line represents connection/peer-relations in both directions: 21 pairs, or 42 directed connections. For example,
`//a//x` can send work directly to its cousin `//b//y` while its own parent `//a` continues to govern its lifetime.

## A Two-Peer Cluster

Run these examples in order on one machine with a space mounted at `lib:` containing the module `lib` directory.

```mtron_pre
import(/m/strct,strct)
import(*<lib:phaseshift/clstr/clstr.instset.mtron>,clstr)
```

Harvest the two children together. Send the module to both children so each source can execute `clstr:peer()`, publish
their names, then create peer edges of a two-member ring.

```mtron_pre
[//a,//b].clstr:harvest("[== | [jvm=>[options=>'-Xms16m -Xmx128m']] | ==] memspace::[pattern=>/probe/#]@~::mem/space/probe;")
*clstr:.cut(<//{a,b}>,import(_,clstr))
<//{a,b}>.clstr:spread(clstr:prefix())
[//a,//b].push_pop(clstr:topo/ring()).clstr:spread(clstr:peer()).clstr:spread()
```

| After                     | What you can observe                                                                                                                        |
|---------------------------|---------------------------------------------------------------------------------------------------------------------------------------------|
| `harvest()`               | the coordinator's `*~::net/prefix` contains the listener addresses for `//a` and `//b`. Each child has its own memory at `/probe/#`.        |
| `prefix()`                | on the coordinator, `*<//a::net/prefix>` shows `//a => //local` and the listener for `//b`. The sibling connections are still to be opened. |
| `spread(peer()).spread()` | the children can send each other work over WebSockets. The topology has the directed edges `//a => //b` and `//b => //a`.                   |

From the coordinator, `//b/probe/forward -> 65` writes directly to `//b`. To exercise the sibling connection, move to
`//a` and write through its name for `//b`. Read the value back from the coordinator.

```mtron_pre
move(//a)..<//b/probe/forward> -> 65
*<//b/probe/forward>
```

The spawned JVM starts a WebSocket listener after its boot runs. It serves mtron at `/mtron` and MCP at `/mcp`. At each
source, `peer()` resolves the target in `*~::net/prefix` and checks the resulting listener against `*~::net/peer`. Two
aliases for the same listener reuse one client. The source returns the listener for either alias. Its own `//local`
binding yields no result.

The spawn route determines **where an action runs**. A prefix row determines **what a name means there**. For example,
this gives `//a` the name `//next` for the endpoint the coordinator calls `//b`.

```mtron_pre
//a.spread(|prefix(-<[//next=>*~::net/prefix.split().is(dom().eq(//b)).rng()]))
```

Use explicit rows when different generations reuse a name for different endpoints. A prefix table maps one name to one
endpoint. Several names may map to the same endpoint.

## Routes and local names

`spread()` groups routes by their first hop. On the parent it applies the blocked action to that child name. For a
longer route it waits for the action, moves to the child, and repeats with the remaining route. This order lets
`harvest()` create a child before the next step needs to reach it.

To grow two generations, give the children a boot that imports `clstr` and provides WebSocket support. Each spawning
machine fetches the boot as text. Set the URL to a server reachable from that machine.

```mtron
<//{0,1}//{0,1}>.spread(inst(){ -<[_].harvest(*<http://localhost:8777/peer/boot?mimeq=text/plain>) })
```

The optional boot header can set a heap cap for each JVM.

```mtron
[== | [jvm=>[options=>"-Xmx5g"]] | ==]
```

## Siblings at each generation

Grow two parents, each with children named `//x` and `//y`, using the peer boot that imports `clstr`. Then introduce
siblings starting with the leaves.

```mtron
<//{a,b}//{x,y}>.spread(inst(){ -<[_].harvest(*<http://localhost:8777/peer/boot?mimeq=text/plain>) })
<//{a,b}>.spread(|inst(parent=>uri::T){ <//{x,y}>.cut(*parent,/phaseshift/clstr/inst/spread(|/phaseshift/clstr/inst/prefix()).count()) })
<//{a,b}>.clstr:spread(clstr:prefix())
//y.cut(<//{a,b}>,cut(//x,/phaseshift/clstr/inst/peer()))
//x.cut(<//{a,b}>,cut(//y,/phaseshift/clstr/inst/peer()))
[//a=>//b,//b=>//a].spread(clstr:peer()).spread()
```

The outer spread binds `parent` to `//a` and `//b` on their respective branches. The cut evaluates the entire inner
spread at that parent. It publishes the local sibling names and returns the number of rows. Do this before introducing
the parents to each other because `prefix()` shares the bindings a parent knows at the time it runs. The nested cuts
peers both directions inside each family. The final spread connects the parents.

A write from `//a//x` to its `//y` reaches `//a//y`. The same local name used from `//b//x` reaches `//b//y`.

## Child names and listeners

`[//1,//2,//3].harvest()` starts the missing local peers in parallel and returns their names bound to the allocated
listeners. The operating system chooses the ports. Repeating the call on the same coordinator reuses its live children.
Pass a topology generator such as `*clstr:topo/ring` to publish the prefix bindings create the directed peer graph in
list order. For example, `[//1,//2,//3].harvest(*clstr:topo/clique,*clstr:)` passes the coordinator’s cluster
instruction set as the peer boot value. `*clstr:topo/empty`, the empty graph, no child is a peer of another but, unlike
`harvest(boot)`, still imports the cluster instruction set on each child and publishes its prefix bindings, so each
child names itself `//local`.

## Peer lifetime

The machine that forks a local JVM owns its lifetime. Popping the owning frame or closing the machine reaps its
children. Each child also watches the PID that forked it and exits if that parent process dies, even after a crash. In a
tree of harvested JVMs this propagates down the spawn tree. Publishing aliases and opening sibling connections leave
process ownership with the spawning parent.

## Instruction reference

| Call                                                   | Input and result                                        | Effect                                                                                                                   |
|--------------------------------------------------------|---------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------|
| `harvest()`, `harvest(boot)`, `harvest(topology,boot)` | Nonempty list of child URIs → prefix record             | Starts missing children in parallel and connects the returned listeners.                                                 |
| `adjacency(children)`                                  | Nested record → adjacency record                        | At each node the supplied instruction selects its child table.                                                           |
| `row(destinations)`                                    | Source URI → adjacency row                              | Applies the supplied rule to the source and collects its outgoing edges.                                                 |
| `clstr:topo/{line,ring,tree,clique,empty}`             | Ordered peer list → `/m/strct/adj_rec::T`               | Constructs the outgoing neighbors for each source; `empty` has none.                                                     |
| `spread(c)`                                            | Adjacency record → `clstr:spread_program`               | Turns each edge `a => b` into `a => [b => c]`. The instruction remains unevaluated.                                      |
| `spread()`                                             | Code graph → result record                              | At each reachable source, apply the edge instruction to its target. Return `source => [target => result]` for each edge. |
| `spread(action)`                                       | Route URI → stream of action results from terminal hops | Runs the action once per first-hop group at each level.                                                                  |
| `prefix()`                                             | Child URI → updated prefix record                       | Publishes the parent's remote bindings and binds the child's own name to `//local`.                                      |
| `prefix(row)`                                          | Child URI and prefix record → updated prefix record     | Joins the supplied bindings into the child's table and sets its own entry to `//local`.                                  |
| `peer()`                                               | Target URI → listener URI, if remote                    | Looks up this target at the current source, skips its local binding, and reuses an existing client for the listener.     |
| `cluster(prefixes,shared_machine_name)`                | Prefixes and machine stack → prefix record              | Sets up the named machine stack across the selected peers.                                                               |

The `clstr:cluster` type is a record with a required `prefix` table and optional `name` and `machine` fields. The module
tests exercise the spawn, prefix, and peer graph construction on live peer
JVMs. [Module tests](../test/clstr.test.mtron)

## Maintaining this guide

Keep the worked session alongside the module tests so the examples follow the public instructions. To inspect the
generated declaration reference, point `mdoc` at a separate output directory. Its default destination is the directory
containing this authored guide and its HTML edition.

```mtron
mdoc::[module=><fs:lib/phaseshift/clstr/clstr.instset.mtron>,output=><fs:/tmp/clstr-reference/>].run()
```
