# clstr

Instruction set `/phaseshift/clstr`

Use `clstr` to grow a tree of metatron peers and give those peers names for one another. A route such as `//a//b` means “my `//a`, then its `//b`.” Each machine resolves the next name in its own `::net/prefix` table.

## Spawn topology and communication topology

The **spawn topology** records which JVM forked each child. It is a tree, and it governs peer lifetime. Each child watches its parent process, so a parent's exit propagates down its branch. During `harvest()`, the parent also dials the child's WebSocket listener. Those connections give `spread()` a route through the tree from the start.

The **communication topology** records which peers have connections to which listeners. In the two-peer session, `prefix()` gives each child a local name for its sibling's listener. Then `connect()` dials that listener from the child. The coordinator keeps its original connections, and it still owns both children.

```text
Spawn topology                 Communication topology after connect()

   coordinator                            coordinator
     /     \                               /     \
    v       v                             v       v
   //a     //b                           //a <=> //b
```

On the left, an arrow means “forked.” On the right, it means “dialed,” and the sibling pair has a dial in each direction. In a deeper tree, a prefix row on one leaf can name a cousin's reachable listener. Once the leaf dials it, the two can exchange work directly while each remains under its original parent for cleanup.

## A two-peer session

Run these examples in order on one machine with WebSocket support and the module library mounted at `lib:`.

```mtron_pre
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
| `prefix()` | On the coordinator, `*<//a::net/prefix>` contains a binding for `//b`. The sibling connections are still to be opened. |
| `connect()` | The children can send each other work over WebSockets. The topology has the directed edges `//a => //b` and `//b => //a`. |

From the coordinator, `//b/probe/forward -> 65` writes directly to `//b`. To exercise the sibling connection, move to `//a` and write through its name for `//b`. Read the value back from the coordinator.

```mtron_pre
move(//a)..<//b/probe/forward> -> 65
*<//b/probe/forward>
```

The spawned JVM starts a WebSocket listener after its boot runs. It serves mtron at `/mtron` and MCP at `/mcp`. The later connect spread uses those existing listeners.

The spawn route determines **where an action runs**. A prefix row determines **what a name means there**. For example, this gives `//a` the name `//next` for the endpoint the coordinator calls `//b`.

```mtron_pre
//a.spread(|prefix(-<[//next=>*~::net/prefix.>-.is(dom().eq(//b)).rng()]))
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
| `spread(\|action)` | Route URI → stream of action results from terminal hops | Runs the action once per first-hop group at each level. |
| `prefix()` | Child URI → updated prefix record | Offers the parent’s known bindings except the child’s own name. |
| `prefix(row)` | Child URI and prefix record → updated prefix record | Joins the supplied bindings into the child's table. Repeating a binding leaves one entry. |
| `connect()` | Child URI → stream of listener URIs | On the child, opens WebSocket connections to its published endpoints. An empty table yields no endpoints. |
| `clique()` | Member record → member record | Publishes the full table on every member and dials its entries. |
| `cluster(prefixes,shared_machine_name)` | Prefixes and machine stack → prefix record | Sets up the named machine stack across the selected peers. |
| `reach()` | Current machine → sum of peer prefix tables | Visits known peers and reads the names visible from them. |

The `clstr:cluster` type is a record with a required `prefix` table and optional `name` and `machine` fields. The module tests exercise the spawn, prefix, and connect phases on live peer JVMs. [Module tests](../test/clstr.test.mtron)

## Maintaining this guide

Keep the worked session alongside the module tests so the examples follow the public instructions. To inspect the generated declaration reference, point `mdoc` at a separate output directory. Its default destination is the directory containing this authored guide and its HTML edition.

```mtron
mdoc::[module=><fs:lib/phaseshift/clstr/clstr.instset.mtron>,output=><fs:/tmp/clstr-reference/>].run()
```
