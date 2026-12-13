# The clstr instruction set

How do we ask three peers to make two children apiece, then ask the children of each family to connect to one another? There are two expressions to write. The **spawn topology** says who creates whom. The **overlay topology** says who should be able to dial whom once those machines exist. Both expressions can be mtron values. The user should be able to provide a small seed and a rule even when the result has a hundred machines.

## Start with two peers

In Marko's console session, `harvest()` forked two JVMs on the same host, started a metatron VM in each, and dialed both listeners from the creator. Here is the session with the process logs omitted.

```mtron
mtron> {0,1}.harvest()
==>[0=>ws://localhost:1111/mtron,1=>ws://localhost:1112/mtron]
mtron> *::net/prefix
==>[//0=>ws://localhost:1111,//1=>ws://localhost:1112]
mtron> *<//{0,1}::net/prefix>
mtron> <//{0,1}/sys/x> -> 34
==>34
mtron> *<//{0,1}/sys/x>
==>{2}34
```

The creator can write and read both memories in parallel. Neither child has a prefix for its sibling or its creator. Preserve that convenient one-to-many operation. The two values printed above also matter: the harvest result describes listeners, while `::net/prefix` describes what a particular machine can name. The checked-in module explicitly constructs `//n` keys for its returned listener record. Code consuming a roster should use the keys the invoked instruction supplies.

The module defines `harvest`, `clique`, `cluster`, and `reach`. Today `clique()` visits the peers in a listener record and distributes the record. `cluster()` delegates shared machine stack construction to `/m/mach`. The proposed topology operations belong in mtron, as the types, instructions, rewrite, and sugar of `/phaseshift/mtrx` already do. Java supplies the underlying VM and transport operations. [clstr source](../../lib/phaseshift/clstr/clstr.instset.mtron) · [mtrx source](../../lib/phaseshift/mtrx/mtrx.instset.mtron)

## Grow a tree from a URI

Read each network stop from the machine reached at the previous stop. A host brace supplies siblings. Multiplication extends each route, and a span on a URI repeats the whole URI.

| Spawn expression | Peers requested, excluding the creator |
| --- | --- |
| `<//{0,1,2}>.mult(<//{0,1}>)` | Three children, each with two children of its own. |
| `<//{0,1}>{3}` | A binary tree three hops deep. Eight leaf routes share prefixes, giving fourteen peers. |
| `<//0//{1,2}>{2}` | One child, then two, then one, then two. Four routes reach depth four. |
| `<//{0//{a,b},1//c//d}>` | Peer 0 creates a and b. Peer 1 creates c, which creates d. |

The proposed execution is recursive. Harvest the next stops, deliver the remaining route to each new peer, and let that peer continue. The original sketch, `{2}map(harvest().dom().move(_))`, expresses where the next iteration runs. The asymmetric tree shows what must travel with it. This expression ran on the live evaluator:

```mtron
mtron> <//{0//{a,b},1//c//d}>.-<.group([as(lst::T).>>0=>localize().sum()])
==>[//0=><//{a,b}>,//1=>//c//d]
```

Splitting supplies complete routes. Grouping by first stop ensures the creator visits 0 once. Within its group, `localize()` removes the first stop and `sum()` collects the remaining routes. Repeating the expression on `<//{a,b}>` gives `[//a=><>,//b=><>]`. Each key still asks for a child. Its empty continuation ends the recursion. For a regular tree, passing the repeated factor and remaining depth would avoid expanding all the leaf routes at the root. That is a proposed execution strategy.

A network hop and a machine stack have distinct roles. In `//0::a:://1/x`, host 0 receives `::a:://1/x`. Its machine `::a::` supplies the context for the next hop. The existing receiver-side import example, `*clstr:.move(//1).import(_,clstr)`, gives a newly created peer the instructions needed to continue. [Functional URI, “Topologies are Polynomials”](../articles/functional-uri.md#topologies-are-polynomials) · [Receiver-side import test](../../src/test/java/studio/phaseshift/metatron/isa/m/mach/instset/NetworkInstSetTest.java)

## Give a peer names where they are useful

`65.to(//{0,1}//0//1/a)` says “ask my 0 and 1 to ask their 0 to ask its 1 to store 65 at a.” Sibling-local uniqueness is enough for that rule. The full routes distinguish the two destinations. An overlay can give the same listener a cluster-wide alias wherever a direct connection is useful.

For numeric child labels, a parent with the alias `//0` can generate `//0_1` and `//0_2`. A child can apply the same rule again. This expression ran with the parent prefix supplied explicitly:

```mtron
<//0>.(parent=>uri::T){
  <//{1,2}>.-<.(child=>uri::T){
    *parent.host(<${*parent.host()}_${*child.host()}>)
  }.sum()
}
```

Building the host value first matters. Direct interpolation into `<//${*parent.host()}_${*child.host()}>` yielded `//0/_2` for child 2. Underscore-separated numeric labels have an unambiguous ancestry. Arbitrary labels would need an encoding or could use the entire spawn route as their vertex identity.

The current port convention, `1111 + n`, makes two parents requesting the same local child names contend for the same ports on one host. The proposed harvest operation accepts a logical prefix, lets the listener bind an available port, and returns the actual endpoint. The design still needs a way to give each child its own identity and, when a return connection is requested, a dialable listener for its creator.

## From spawn routes to a sparse adjacency matrix

A record can key each row by the full route from the creator. The empty route `<>` names the creator. Generate every nonempty prefix once and group each route under its parent. For a binary tree of depth two, the span below emits both generations:

```mtron
mtron> <//{0,1}>.{0,1}mult(<//{0,1}>).-<.group([mult(<//..>)=>_])
==>[<>=>{//0,//1},//0=>{//0//0,//0//1},//1=>{//1//0,//1//1}]
```

Here `mult(<//..>)` cancels the last known network stop. A written cousin route such as `<//0//1//0//..//..//0//1>` simplifies to `//0//0//1` before execution. A leading `//..` evaluated by a running child needs a trail or an explicit return route. URI `conv()` reverses the data path and preserves the network stops. Record `conv()` transposes the arrows. [Functional URI, “Here, Back, and the Crossroads”](../articles/functional-uri.md#here-back-and-the-crossroads) · [Runtime trail design](furi-location-data.md)

Let S be the record of parent-to-child edges. There are two useful products. Joining records retains the intermediate vertices. Multiplying individual relations contracts the walk to its endpoints.

```mtron
mtron> [r=>a,r=>b,a=>x,b=>y]{2}
==>[r=>{a=>x,b=>y}]
mtron> (x=>a) * (a=>b)
==>x=>b
```

| Desired communication | Derivation from the vertices and S |
| --- | --- |
| Children can dial their creator | Transpose S. Add it to S if both directions are wanted. |
| Siblings can dial one another | Join the transpose of S with S. The middle vertex is the parent who can introduce them. Contract to endpoints and drop self-pairs. |
| Grandparents can dial grandchildren | Square S, then contract. |
| One branch can dial selected cousins | Walk up to a common ancestor and down the selected branch. Use a predicate at the vertex where the choice is made. |
| Every member can dial every other member | Pair each vertex with every distinct vertex in the selected set. |

A predicate can participate in the join itself. In `[1=>2] * [?>1=>3]`, the intermediate 2 satisfies the guard and the result retains the walk `[1=>2=>3]`. Span ranges select walk lengths. Coefficients can count multiple walks that justify the same connection. When realizing an overlay, dial each desired ordered pair once. A clique of n machines has n(n−1) directed edges however briefly its rule is written.

```mtron
mtron> <//{a,b,c}>.(v=>uri::T){ *v.-<.group([_ => (s=>uri::T){ *v.-<.is(neq(*s)).sum() }]) }
==>[//a=><//{b,c}>,//b=><//{a,c}>,//c=><//{a,b}>]
```

The spawn parent can realize a sibling overlay without a global directory. Given its harvest record, the following body computes one listener record per recipient. It was evaluated with sample listeners. The remote installation and dial are proposed.

```mtron
(members=>rec::T){
  *members.>-.group([
    dom() => as(rec::T).(self=>rec::T){ *members.minus(*self) }
  ])
}
```

Each child receives the family record minus its own binding. Carry that record through `move(recipient)`, merge the sibling aliases into the recipient's prefix table, and dial their listeners. A qualified sibling alias such as `//p_0` leaves the local name `//0` available for the recipient's own child. [Record joins and matrix units](../articles/ring-theoretic-distributed-structures.md#records)

## A route as network code

The route `//0//1//2//3` has an ordered list of stops, `[//0,//1,//2,//3]`. Folding from the right yields a relation whose range is itself the remaining program. This expression ran on the live evaluator:

```mtron
<//0//1//2//3>
  -<[mult(<//..>), as(lst::T).rshift(-1)]
  .repeat(
    code  => -<[>>0.mult(<//..>),
                split([>>0.as(lst::T).rshift(-1) => >>1]).merge()],
    until => rshift(0).eq(<>))
  .rshift(1)
```

The result is `//0=>(//1=>(//2=>//3))`. One `>>` yields `//1=>(//2=>//3)`, and three yield `//3`. The proposed execution rule for `a=>b=>c=>d` is to evaluate the head here and send the range to the children it selects. A bare URI is a leaf. When two walks share a head, group their continuations before spawning that head. This form may also carry an instruction at a vertex. Its execution contract is an open design question.

## First practical increment

Start with Marko's two-peer example. Give the children sibling connections while preserving the creator's parallel read and write. The module can first exercise the pure roster calculation with zero, one, and three members. An isolated two-peer test should then prove that each child can read a value written on its sibling and that its preexisting prefixes still resolve. The source and destination of each read matter because reading both peers from the creator only exercises the original star.

Next, decouple listener allocation from the integer label and grow three parents with two children apiece. Check a repeated local route, a cluster-wide alias to the same leaf, and a return connection requested explicitly. These examples distinguish spawning, naming, and dialing. They also give a practical use for the tree reduction in the computing article: each parent can combine its children's partial results before sending one result home. [The shard identity](../articles/ring-theoretic-distributed-computing.md#the-shard-identity)
## Language questions raised by spread()

- **File access and migration.** Reading a boot as source, inspecting a route, or moving a file to another machine must preserve the file without running it. The peer explicitly evaluates the boot it receives. A deferred object is one possible way to preserve file-space semantics until a consumer calls `apply()`.
- **Private instructions.** The public URI overload of `spread()` delegates to a record overload carrying the remaining routes and the action. A private instruction should be referable by instructions at the same level under the owning instruction set's `inst` directory. A recursive call shipped to a peer should retain that scope. One proposed layout keeps the helper at `/phaseshift/clstr/sealed/spread` and exports only `inst/spread`. The public instruction would call `../sealed/spread()` relative to its declaration directory. Test that the same address resolves after a move and decide whether an explicit absolute call from outside the module is allowed.
- **Instructions declared on a type.** A module author should be able to define an instruction alongside the type it belongs to. The relationship should be explicit in the declaration. An open question is how such an instruction participates in the existing domain-based lookup when another instruction also accepts that type.
