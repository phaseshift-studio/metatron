# clstr

Instruction set `/phaseshift/clstr`

Use `clstr` to grow a tree of metatron peers and give those peers names for one another. A route such as `//a//b` means “my `//a`, then its `//b`.” Each machine resolves the next name in its own `::net/prefix` table.

## Spawn topology and communication topology

The **spawn topology** records which JVM forked each child. It is a tree, and it governs peer lifetime. Each child watches its parent process, so a parent's exit propagates down its branch. During `harvest()`, the parent also dials the child's WebSocket listener. Those connections give `spread()` a route through the tree from the start.

The **communication topology** records which peers have connections to which listeners. In the two-peer session, `prefix()` gives each child a local name for its sibling's listener. Then `connect()` dials that listener from the child. The coordinator keeps its original connections, and it still owns both children.

### One coordinator and two children

```tikzd
\begin{tikzpicture}[>=stealth, font=\small,
  fork/.style={->,thick}, dial/.style={->,thick,cyan!50!white},
  machine/.style={inner sep=3pt,font=\small\ttfamily}]
  \foreach \x/\panel/\heading in {0/L/Spawn,4.8/R/Communication}{
    \begin{scope}[xshift=\x cm]
      \node at (0,2.2) {\textbf{\heading}};
      \node[machine] (\panel-root) at (0,1.5) {coordinator};
      \node[machine] (\panel-a) at (-1,0) {//a};
      \node[machine] (\panel-b) at (1,0) {//b};
    \end{scope}
  }
  \foreach \child in {a,b}{
    \draw[fork] (L-root) -- (L-\child);
    \draw[dial] (R-root) -- (R-\child);
  }
  \draw[dial,<->] (R-a) -- (R-b);
\end{tikzpicture}
```

A spawn arrow points from the parent JVM to the child it forked. A communication arrow points from the machine that dialed to the listener it reached. After the three spreads below, the coordinator has dialed each child, and the children have dialed each other.

### Two children, four grandchildren, and a full clique

```tikzd
\begin{tikzpicture}[>=stealth, font=\small,
  machine/.style={inner sep=2pt,font=\footnotesize\ttfamily},
  member/.style={circle,inner sep=1.9pt,fill=cyan!50!white},
  link/.style={draw=cyan!50!white,thin}]
  \node at (0,2.45) {\textbf{Spawn}};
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
    \node at (0,2.45) {\textbf{Communication}};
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

The spawn tree has six parent–child edges. To build the clique on the right, give **every machine, including the coordinator**, a reachable listener and bindings for the other six machines, then have each dial those listeners. Each line represents dials in both directions: 21 pairs, or 42 directed connections. For example, `//a//x` can send work directly to its cousin `//b//y` while its own parent `//a` continues to govern its lifetime.

## A two-peer session

Run these examples in order on one machine with WebSocket support and the module library mounted at `lib:`.

```mtron_pre
import(/m/struct,struct)
import(*<lib:phaseshift/clstr/clstr.instset.mtron>,clstr)
```

These three spreads use the same route. Each changes a different part of the cluster.

```mtron_pre
<//{a,b}>.spread(|harvest("[== | [jvm=>[options=>'-Xms16m -Xmx128m']] | ==] memspace::[pattern=>/probe/#]@~::mem/space/probe;"))
<//{a,b}>.spread(|prefix())
<//{a,b}>.spread(|connect())
```

| After | What you can observe |
| --- | --- |
| `harvest()` | The coordinator's `*~::net/prefix` contains the listener addresses for `//a` and `//b`. Each child has its own memory at `/probe/#`. |
| `prefix()` | On the coordinator, `*<//a::net/prefix>` shows `//a => //local` and the listener for `//b`. The sibling connections are still to be opened. |
| `connect()` | The children can send each other work over WebSockets. The topology has the directed edges `//a => //b` and `//b => //a`. |

From the coordinator, `//b/probe/forward -> 65` writes directly to `//b`. To exercise the sibling connection, move to `//a` and write through its name for `//b`. Read the value back from the coordinator.

```mtron_pre
move(//a)..<//b/probe/forward> -> 65
*<//b/probe/forward>
```

The spawned JVM starts a WebSocket listener after its boot runs. It serves mtron at `/mtron` and MCP at `/mcp`. The later connect spread uses those existing listeners.

The spawn route determines **where an action runs**. A prefix row determines **what a name means there**. For example, this gives `//a` the name `//next` for the endpoint the coordinator calls `//b`.

```mtron_pre
//a.spread(|prefix(-<[//next=>*~::net/prefix.split().is(dom().eq(//b)).rng()]))
```

Use explicit rows when different generations reuse a name for different endpoints. A prefix table maps one name to one endpoint. Several names may map to the same endpoint.

## Routes and local names

`spread()` groups routes by their first hop. On the parent it applies the blocked action to that child name. For a longer route it waits for the action, moves to the child, and repeats with the remaining route. This order lets `harvest()` create a child before the next step needs to reach it.

To grow two generations, give the children a boot that imports `clstr` and provides WebSocket support. Each spawning machine fetches the boot as text. Set the URL to a server reachable from that machine.

```mtron
<//{0,1}//{0,1}>.spread(|harvest(*<http://localhost:8777/peer/boot?mimeq=text/plain>))
```

The optional boot header can set a heap cap for each JVM.

```mtron
[== | [jvm=>[options=>"-Xmx5g"]] | ==]
```

## Siblings at each generation

Grow two parents, each with children named `//x` and `//y`, using the peer boot that imports `clstr`. Then introduce siblings starting with the leaves.

```mtron
<//{a,b}//{x,y}>.spread(|harvest(*<http://localhost:8777/peer/boot?mimeq=text/plain>))
<//{a,b}>.spread(|inst(parent=>uri::T){ <//{x,y}>.move(*parent).spread(|prefix()) })
<//{a,b}>.spread(|prefix())
<//{a,b}//{x,y}>.spread(|connect())
```

The outer spread binds `parent` to `//a` and `//b` on their respective branches. On each branch, `move(*parent)` carries the route `<//{x,y}>` onto that parent, where the inner spread publishes the local sibling names. Do this before introducing the parents to each other because `prefix()` shares the bindings a parent knows at the time it runs. The final spread opens the sibling connections at both levels.

A write from `//a//x` to its `//y` reaches `//a//y`. The same local name used from `//b//x` reaches `//b//y`.

## Choosing local ports

To request a contiguous run, pass `root_port` to integer harvest. The distinct integer names are sorted, so the same names receive the same ports regardless of stream order.

```mtron
{35,32}.harvest(root_port=>5000)
```

Here `//32` listens on port 5000 and `//35` on 5001. Harvest checks the whole run before starting the first JVM. If either port is already occupied, the call fails and leaves that listener alone. If a port is taken between preflight and bind, a failed fork reaps any children already started by this call. In the named-argument form, `root_port=>?int::T.else(1111)` supplies the default and `boot` can carry boot data. The original positional boot form uses port `1111 + i` for integer name `i`. URI harvest lets the OS select a port for each child.

## Peer lifetime

The machine that forks a local JVM owns its lifetime. Popping the owning frame or closing the machine reaps its children. Each child also watches the PID that forked it and exits if that parent process dies, even after a crash. In a tree of harvested JVMs this propagates down the spawn tree. Publishing aliases and opening sibling connections leave process ownership with the spawning parent.

## Instruction reference

| Call | Input and result | Effect |
| --- | --- | --- |
| `harvest(boot)` | Child URI → prefix record | Starts a local JVM on a free port and dials its listener from the parent. The boot argument is optional. |
| `harvest(boot)` | Integer stream → prefix record | Names each child by its integer and uses port `1111 + i`. |
| `harvest(root_port=>p,boot=>data)` | Integer stream → prefix record | Assigns one consecutive local port per distinct name, starting at `p`. The boot is optional. |
| `clstr:topo/{line,ring,tree,clique}` | Ordered peer list → `/m/struct/adj_rec::T` | Constructs the outgoing neighbors for each source. |
| `spread(c)` | Adjacency record → `clstr:spread_program` | Turns each edge `a => b` into `a => [b => c]`. The instruction remains unevaluated. |
| `spread()` | Code graph → result record | At each reachable source, apply the edge instruction to its target. Return `source => [target => result]` for each edge. |
| `spread(\|action)` | Route URI → stream of action results from terminal hops | Runs the action once per first-hop group at each level. |
| `prefix()` | Child URI → updated prefix record | Publishes the parent's remote bindings and binds the child's own name to `//local`. |
| `prefix(row)` | Child URI and prefix record → updated prefix record | Joins the supplied bindings into the child's table and sets its own entry to `//local`. |
| `connect()` | Child URI → stream of listener URIs | Opens or reuses WebSocket connections for remote endpoints. A table containing only `//local` yields no endpoints. |
| `clique()` | Member record → member record | Installs each member's own name as `//local` and dials its siblings. The result is the original member table. |
| `cluster(prefixes,shared_machine_name)` | Prefixes and machine stack → prefix record | Sets up the named machine stack across the selected peers. |
| `reach()` | Current machine → sum of peer prefix tables | Visits known peers and reads the names visible from them. |

Existing callers can use `generate_spread(c)` to produce a plain code-first record and `execute_spread()` to evaluate it.

The `clstr:cluster` type is a record with a required `prefix` table and optional `name` and `machine` fields. The module tests exercise the spawn, prefix, and connect phases on live peer JVMs. [Module tests](../test/clstr.test.mtron)

## Maintaining this guide

Keep the worked session alongside the module tests so the examples follow the public instructions. To inspect the generated declaration reference, point `mdoc` at a separate output directory. Its default destination is the directory containing this authored guide and its HTML edition.

```mtron
mdoc::[module=><fs:lib/phaseshift/clstr/clstr.instset.mtron>,output=><fs:/tmp/clstr-reference/>].run()
```
