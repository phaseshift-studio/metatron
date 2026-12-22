# fURI — location and data

*Status: design record, 2026-12-04, from a session between Marko and Claude. Phase 1 is built: a fURI carries the
machine part, single hop, and nothing consumes it yet (§16). The rest is theory. Two earlier commits prepare for it:
`back()` (`768ebe0a2`), and route moves that go hop by hop (`a24398c05`). Companion to `addressable-architecture.md` (one contract under the machine's sources) and
`docs/skills/mtron/references/distributed-computing-mtron.md` (the nomadic extractor and the cut).*

---

## 0. The thesis, in one paragraph

A uri in metatron carries three dimensions: the **network** (hosts, routes), the **machine** (frames pushed in a
process) and the **data** (addresses into spaces). The network has its own delimiter, `//`, and was never
conflated. Machine and data share `/`, and that is the source of a family of surprises. Give machines their own
delimiter, `::`, and the result is not a third context. It is RFC 3986's own split: a **location** (the
authority, now with an internal hierarchy) and **data** (the path). A machine is a sub-authority, a name its host
delegates inside its own process. Every rule below falls out of that.

## 1. The problem

A machine's memory is mounted at its vid. A frame's log shows it: `closed space /a/b/space [pattern: /a/b/#]`.
So `/a/b/c` is either the child machine `c` of `/a/b` or the key `c` in `/a/b`'s memory, and nothing in the
address says which. The console makes the cost concrete:

```
mtron> 2334.move(//1/c/d).to(zzz)
==>2334
mtron> *//1/c/d/zzz                       [-- nothing --]
mtron> move(//0//1).move(/c/d).*zzz
==>2334
```

`move` reads `/c/d` as a machine and lands in it. The read hands `//1` the localized `/c/d/zzz`, which `//1`'s
ROOT machine reads (`Machine.read(name.localize().q(HOP, 0))`). A pushed frame is its own scope, so the root never
sees `/c/d`'s value. The two readings of one address disagree, and the read has no way to say "machine `/c/d`, its
`zzz`".

Today's rule, that a variable stack can only be reached by moving to its machine, is the same gap seen from the
other side.

## 2. The three contexts and the four operators

| delimiter | context | segments                                  |
|-----------|---------|-------------------------------------------|
| `//`      | network | hops of a route; a host's labels and port |
| `::`      | machine | frames on a host, root first              |
| `/`       | data    | the address in that machine's spaces      |

`.`, `..`, `+` and `#` are operations on the uri itself, the same in every context. **The prefix names the
context the operator acts in:**

| operator | `//` network                      | `::` machine        | `/` data              |
|----------|-----------------------------------|---------------------|-----------------------|
| `.`      | here                              | this machine        | this segment          |
| `..`     | pop a hop, with its machine part  | pop a machine level | pop a data segment    |
| `+`      | one hop, or one host label        | one machine level   | one segment           |
| `#`      | any number of hops                | any depth, the root included | any depth    |

```
::a::b::..::c::  is machine ::a::c::
/a/b/../c        is data /a/c
//a//b//..//c    is network //a//c
```

Data keeps `/` because it is the de facto spatial address everywhere (`/m/inst/plus`, `/data/g`). Machines are
addressed far less, so they take the rare delimiter, and the codebase does not turn over.

## 3. Machines are sub-authorities

The location `//host:8555::a::b::` is an authority with an internal hierarchy that grows rightward. It lines up with
a DNS subdomain:

- **Resolution is delegated level by level.** The host resolves `::a::`, and `::a::` resolves `::b::`. DNS does the same
  (`com` resolves `host.com`, which resolves `a.host.com`), and so does XRI. It is the rule route reads already
  keep and route moves now keep: the machine that owns a level resolves its names.
- `::..` drops a label, as `a.host.com` to `host.com` does. `host::+::` is `*.host.com`.

It differs from a DNS subdomain in ways that keep the spelling `::`:

| | DNS subdomain | machine |
|---|---|---|
| reach | may resolve to another host, with its own port | same process (`push` refuses a host), shares the host's connection |
| port | each may have its own | binds to the host, before the machines: `host:8555::a::b::` |
| lifecycle | independent authorities | a tree: `push` mints the leaf, `pop` discards the subtree |
| direction | grows leftward (`b.a.host`) | grows rightward (`host::a::b::`), like a path |

Spelling machines as DNS labels would collide with real hostnames, whose `a.b.c` labels are already authority
segments. It would also hide the guarantee a machine label gives: it never changes transport.

## 4. Normal form

```
[scheme:] ( //host ::machine:: )*  [ part ]  ( /data | :[prefix:]data )
```

Hosts and machines are on the left, as a sequence of host::machine hops split by `//`. Data is always on the
right: absolute after `/`, or relative after a machine's closing `:`, a namespace prefix leading it (`//1:::fs:a`,
ruling 23; the prefix path `//scheme:` this form once had is retired). **A uri traverses from a machine to its data, never from data to a machine** (Marko, 2026-12-04): `::x::/a/b`
is the machine `::x::` and its data `/a/b`, while `/a/b::x` names no machine, as no step leads from data back to a
machine. So a machine part is written where a location leads and nowhere else, and a `::` written after data is
data, as a file name holds one (`Data::Dumper.pm`). An earlier draft of this section let a uri be written in any
order and normalized it (`/a/b::a` as `::a/a/b`, `//0::a//1/c/d::b` as `//0::a//1::b/c/d`); that rule is gone.

**Past the location every character is data** (Marko, 2026-12-04): `//a::b::c::/x/y//z` is the data `/x/y//z` at
`//a::b::c::`, and `/x/y//z` is a legal uri that a key may need to name. A `//` or a `::` after data is never a hop
or a machine, the crossroads below aside, and a hop written after data (`//a/b/c//d`, which that draft read as
`//a//d/b/c`) is the data `/b/c//d` on host a. Phase 3 (b) made the route readers agree: `//0/a//1/b` is one
machine's data, and a route spells each hop's machine with `::` (`//0::a:://1::b::`).

**The crossroads: a uri is a point on a grid, not a node in a tree** (Marko, 2026-12-04). Network, machine and
data are dimensions, and a uri reads `[dimension].[dimension].[dimension]`: a `.` is "here" on the dimension its
delimiter names. On the dimension the uri is on it is a no-op (`[a].[a]` is `[a]`), so `//a//.//e` is `//a//e` and
`/a/./b` is `/a/b`, as RFC 3986 folds a path's `.`. On one the uri already passed it is the crossroads, "you are
here: which dimension now?" Each move after it goes along the dimension its own delimiter names and leaves the
others as they are, so there is always a way to jump in a particular dimension, and the jump needs only the
uri's parts and the dimension, never its text.

**The algorithm** (Marko, 2026-12-04). A point is a route, a machine and data: the route is the hosts taken, each
named by the host before it (the reader names the first); the machine is where the uri stands on the last host;
the data is the address there. A move changes only its dimension, from here, and the other two ride along and are
resolved again at the new place:

| move | dimension | from here |
|---|---|---|
| `//f` | network | append f, as the last host names it, dialed from that host's root |
| `//..` | network | drop the last host (`fail::T` at home, ruling 2) |
| `::x::y::`, `::x::p` | machine | `::x::y::` from this host's root, or its part `p` |
| `~::x::`, `~::p`, `::..` | machine | a child, a part of here, the parent |
| `/x`, `x`, `..` | data | merged the way RFC 3986 merges paths |

Reading a uri is the same fold, left to right, from where its reader stands. So `//f` has one meaning everywhere,
a hop from here: at the start of a uri it is f as the reader names it, and after `//e` it is f as e names it. A
network name is relative, as each peer has its own table: `//a//e::b::/c/d` and `//e::b::/c/d` are the same place only
if a and the reader both send `e` to one peer, and since names are references (ruling 4) a uri never assumes it.
The crossroads never names again, so it never needs to know.

```
//a//.//e                  =  //a//e                 the no-op
//a::b::/c/d//.//e            =  //a//e::b::/c/d       a jump in the network: e as a names it
//a::b::/c/d//.//e::x::       =  //a//e::x::/c/d       in the network and the machine
//e::a::b::/d/e/f//.//..//f   =  //f::a::b::/d/e/f     home first, then f as the reader names it
//a::b::/c/d::.::x::y::       =  //a::x::y::/c/d       in the machine
//a::b::/c/d::./x             =  //a::b::/x            in the data
//0::a:://1::b::/c::.::x::    =  //0::a:://1::x::/c    a route's last machine
//a::b::/c::.~::proc          =  //a::b::proc/c        a part of here
```

A crossroads hop is dialed from the host's root, which keeps the dimensions orthogonal: the route holds hosts and
the machine dimension holds machines. A route that must dial from a pushed machine, because reach belongs to the
machine that dialed (below), spells it in the location (`//0::a::b:://1`); the crossroads never builds one. It folds
away when the uri is read, so a fURI keeps one spelling, and it is the one exception to the rule above: after
data, `//.` and `::.` are the crossroads, not data. Each dimension's own algebra is in §18.

**The machine part is per hop, never flat.** `//0::a::b:://1` dials 1 from `::a::b::` on host 0, while `//0//1::a::b::`
is `::a::b::` on host 1. Reach is per machine: `not reachable from /a/b ... reach belongs to the machine that dialed
it`. So a flat sort (all hosts, then all machines) would make the first route unwritable. Flat would hold only if
every hop were dialed from its host's root.

**Appending a context never moves the data address. It changes where that address is resolved.** Past the data a
bare `//..` is data (`//1//2/c/d//..` is host 2's data `/c/d//..`), so the step back is the crossroads'
(`//1//2/c/d//.//..` is host 1's `/c/d`) or the product's (§15, open 6): a uri is a location and its data, and the
product composes them part by part.

```
<//1//2/c/d> * <//..>    is host 1's /c/d: the same address, one hop back
<//a/b/c> * <//d>        is //a//d/b/c
```

## 5. Back is `//..`

The route is the history. After `move(//1).move(//2)` the location is `//home//1//2`, and `//..` is `//home//1`:
exactly where the last move was made. For the network, structure and history coincide, because a hop is a
relative reference.

Machines differ. `move(::a::b::)` is absolute and discards history, as `cd /a/b` does. So `::..` is the parent `::a::`,
not wherever you were before. That would be `cd -`, which a uri has no word for.

| location | `::..` | `//..` |
|---|---|---|
| `//0::a::b:://1::c::d::` | `//0::a::b:://1::c::` | `//0::a::b::` |
| `::p:://1` | `::p:://1` (a host with no machine part, unchanged) | `::p::` |

What this means for the `back()` that `768ebe0a2` landed:

- `move(<//..>)` replaces `back()`. Only host moves (and route hops) open a pair. An in-tree move inside a stretch
  changes the machine part, not the route, so `move(//1).move(::c::d::).move(//..)` is home.
- The in-tree return cut (`cut(<origin>, rest)`) goes away, because a host cut already comes home by itself. The
  machine case is plain `move(..)`, which is structural.
- A route move pushes one hop per authority (`a24398c05`), and one `//..` pops one.
- `//..` at home answers `fail::T` (Marko, 2026-12-04), as today's unmatched `back()` refuses: popping a hop that
  was never taken is a miscounted trail, not a no-op. `::..` at the root is no move either since ruling 18 (§15): it
  reaches the anti-machine, `{-1}::`, which a push, a move or a read refuses.

## 6. `~` is a location

`~` is where you stand: route and machine, never data. `~/x` is location plus data, here's `/x`.

After `move(//0//1::a:://2::c::)`, `*~` should answer the location in a form any machine can dial: host 2's own origin
plus `::c::`. `//2` is a name in `//1::a::`'s table, and host 2 may not know it is called `2`. The route home spells
(`//0//1::a:://2::c::`) is the trail, which `//..` walks.

The anchors are:

- `::` is this host's root machine;
- `~` is here;
- `~::c::` is a child of here, `~::proc` a part of here, and `~::..` its parent;
- `//host::…` is a peer.

**A peer is a host::machine** (Marko, 2026-12-04). When a peer talks to a peer, a host::machine talks to a
host::machine. So `::` after a hop is that host's root, and a machine part names a machine from there:

- `//0` is host 0's root machine;
- `//0::a::` is the peer `::a::` on host 0;
- a service outside metatron has no machines, so its peer is the host with the empty machine part.

## 7. Locations, reads and moves

`move` goes through locations, never through data. An argument with a data part is a type error. A move to what
data holds is spelled explicitly, as `move(*~/where)` already is.

| form | does |
|---|---|
| `move(<location>)` | goes there |
| `*<location/data>` | goes there and reads |
| `move(*<location/data>)` | goes where the data says |

An address read is a move followed by a local access, hop by hop, as `*//0//1/data/g` reads today:

```
*//1::c::d::/zzz  =  move(//1::c::d::).*<~/zzz>
```

## 8. Variables: `:name`

After a machine part, `/` makes the data absolute, so a relative name had nowhere to go. A single `:` gives it one:

| uri | names |
|---|---|
| `//0::a::/c` | memory `/c` on machine `::a::` of host 0 |
| `//0::a:::c` | variable `c` on that machine |
| `//0::a:::c/d` | field `d` of that variable (the stack is a relative data root) |
| `:::c` | variable `c` on the root machine (longest match: `::` first) |
| `//0:::fs:a` | `fs:a` as host 0's root binds the namespace prefix `fs:` (ruling 23) |

The old rule holds by definition. A stack is still reachable only by being there; the address IS the move:

```
*<//0::a:::c>  =  move(<//0::a::>).*c
```

A stack belongs to a computation, not a machine. The read sees what a tail moved to `::a::` sees: the machine's own
variables, never another running chain's arg frames, which stay private. Computations have addresses of their own
(`~/processor/computer/221`). On the trail, `//..:x` is variable `x` at this computation's previous stop. That is
the lazy, explicit and non-shadowing way to bring a variable over. `move(//1).plus(*<//..:size>)` pulls home's
`size` on its first read: a large value never ships unless it is touched, and it shadows nothing at the far end.
Read from the far side, it needs a way back home: the cut's own connection or a dialed peer.

A variable needs a machine part before it (`//0:::c` for host 0's root), so a single colon right after a host is
always a port.

## 9. Components are parts of a machine

Rulings 11 and 12 (Marko, 2026-12-04) replace what this section first said: components were reserved data roots
(`/compiler`, `/memory`, `/network`, `/processor`), so a machine's parts and its data competed for the same
addresses. They are now the machine dimension's leaves. A machine closes with `::`, and a part is a label left
unclosed:

| address | names |
|---|---|
| `::`, `::a::`, `::a::b::` | the root machine, machine a, machine b in a |
| `::proc`, `::a::proc`, `::a::b::proc` | their processors (ruling 13's short names) |
| `::a::/usr/marko/console` | a's data: a resource one of memory's spaces holds |
| `::a::mem/space/marko_space` | the space object that indexes it, not its contents |
| `::a::proc/fail` | the processor's branch of the datascape: its fail stack |

- Memory is the one component whose data is the machine's own: the data off a machine starts at memory's indexed
  spaces. Every other component's data is its own branch (`::a::net/peer/+`, `::a::compiler/typer/check`).
- The data dimension has no reserved roots, so `/processor` is data like any other address.
- `sys` is no part ("a 2 refactors ago blemish", Marko): `~/sys/log` is the machine's data, `::a::/sys/log`, until it
  is retired.
- Every component is addressable across the network: `//0::a::proc/comp/+` lists what runs on `::a::` at
  host 0.

## 10. Schemes

| use | where | example |
|---|---|---|
| transport | `hops[0]` only | `ws://0::a:://1::b::/x` |
| space family | the data part, a relative uri at a host | `//host:::fs:README.txt`, `g:V/1` |
| ISA alias | a name for a whole place, expanded by the instset's prefix table | `self:/a` is `loop://self/a` |

- **Transport.** Only the first hop's scheme is ever written. Every later hop's transport belongs to the machine that
  dials it, through its own `/network/prefix`. A scheme in the middle of a route would put the sender's
  denotation on a hop it does not take, and it would not parse (`::amqtt://1`).
- **Space family.** `fs:` and `g:` are namespace prefixes, not schemes (ruling 23): the data's, bound by the space
  whose pattern claims them. At a host one is a relative uri, `//host:::fs:README.txt`, which that host expands; the
  prefix path `//host//fs:README.txt` is retired.

RFC 3986 holds: a scheme followed by `//` is a transport, and a name without one is opaque data, which metatron reads
as a namespace prefix (ruling 23).

## 11. Coefficients, polys, queries

- **A coefficient is the count of what the whole uri denotes.** There is one span and one point per uri, at its
  ends. With a data part it counts the obj (`//0::a::/x/y{3}`). With none it counts the location: `{2}//a` is two
  lanes at `a`, the place-set demand `?place=[{2}//a,//b]`. A count in the middle of a route (`//0{2}//1`) has no
  reading. This is today's `splitByAuthority`: every hop gets a point of one, and the last factor holds the point
  and the query.
- **Polys pick places, per component, as a product.** `//{0,1}::{a,b}::/{x,y}` is 2 × 2 × 2 places. `{::a::,::b::}/x` is
  two places.
- **Wildcards act per component**, and the receiver expands its own. `*//+::+::/a/b` fans out over this machine's
  dialed peers. Each peer expands `::+::` against its own registry and reads `a/b` in each match. The answer is a bag
  whose members' vids name their places.

## 12. Parsing

A leading `::` is unclaimed in mParser today. A bare uri cannot contain `::` (`seq(of("::").not(), …)`), and type
ascription always puts a name before its `::`. A token that starts with a machine anchor is a location, which runs
on through `::name` (closed by `::` for a machine), `//host`, `/data` and `:var`:

| starts with | example | today parses as |
|---|---|---|
| `::` | `move(::a::b::)` | nothing |
| `~::` | `move(~::c::)` | `c` typed `~` (no uses in src, docs/skills or conf) |
| `//host::` | `*//0::a::/x` | `a` typed `//0` (no uses) |

The authority ends at `::`, with no slash: `*//+::+::/a/b`. In the authority, `::` opens the machine part and a
single `:` followed by digits is the port, so `//localhost:1112::c::` is port 1112, then machine `c`. IPv6 hosts are
always bracketed (`[::1]`).

Still bracketed:

- **A leading span.** `{0}::T` is the noobj type, so `{2}::a` stays a type and a counted location is `<{2}::a::>`.
  A trailing point works bare after data or on a part (`::a::/x{2}`, `::a{2}`). A closed machine with no data has no
  bare point yet, as a brace after `::` is labels (`::a::{2}` names the label 2).
- **No data-first spelling.** `/a/b/c::x` starts with a name, so bare it is type ascription (`x` typed `/a/b/c`), as
  today, and `</a/b/c::x>` is data whose last segment holds a `::`. Neither names a machine: a uri goes from a machine
  to its data, never back (§4).

**Vids.** `nat::29@::a::b::/age` parses bare with the same anchor rule after `@`. It needs strict round-trip rows
(`nat::29@::a::b::/age`, `int{4}::T@::a::`, `x@//0::c::/y`): a vid the serializer writes but the parser misreads would
silently re-type the obj.

## 13. The fURI shape

```
fURI
  hops : List<Authority>   // the route; hops[0] is what this machine dials
  path : List<String>      // the data address: one per uri, the tail of the whole route
Authority
  scheme                   // written on hops[0] only
  host, port               // the host's labels and port
  machine : List<String>   // ::a::b:: on that host (a closing is an empty last label), possibly empty
```

- `host()`, `port()` and the scheme stay on `hops[0]`, so every caller that dials keeps working.
- `localize()` drops `hops[0]`.
- `splitByAuthority()` stops recomputing the route from empty path segments: today it, `localize()` and the route
  move each rebuild the route from `path`.
- `path()` becomes data only. `head`, `tail`, `retract`, `asNode` and space routing already treat it that way.
- `toString` writes the normal form, so a fURI keeps exactly one spelling.

## 14. What moves when this lands

| changes | stays |
|---|---|
| machine vids: `ROOT_MACHINE_VID` `/.` becomes `::`, `/a/b` becomes `::a::b::` | data paths |
| the memory mount pattern: `/a/b/#` becomes `::a::b::/#` | ISA tids |
| `push`, `move`, `pop` arguments | space routing |
| `splitByAuthority`, `localize()`, the route move | `~/x` |
| the component roots: `~/processor/…` becomes `~::proc/…` (rulings 11 to 13) | |
| the machine registry walk (`<vid>/+/`) | |
| mParser's anchors and vid rule; ObjmtronSerializer's vid writing | |
| `back()` becomes `move(<//..>)` | |

`/.` (today's root vid) is then free to be identity in data, as `::.` and `//.` are in theirs.

Migration: `move(</a/b>)` names a machine with a data path. Under the scheme that is the type error of §7. Every
move switches at once with the vids (ruling 10): `push`, `move` and `pop` refuse a `/` path, and no `/` spelling of a
machine is read alongside `::`.

## 15. Rulings and open questions

Ruled by Marko, 2026-12-04. The examples in rulings 1 to 10 predate ruling 11, when a machine part ended at its last
label: read their `::a/x` as `::a::/x`.

1. **After a hop, `::` is the host's root.** A peer is a host::machine (§6). A service outside metatron is the
   host with the empty machine part.
2. **`//..` at home answers `fail::T`** (§5).
3. **`//0::a:c` is the variable `c` of machine `::a` on host 0**, and `noobj` when there is none. Off the trail
   that is the machine's own variable; on the trail, `//..:x` is the previous stop's.
4. **Names are references, like data.** `::a` names whatever machine is at `::a` now. There is no persistent
   identity separate from the name: a popped and re-pushed `::a` is the new machine, and a trail that returns to
   `::a` returns to it. A trail whose machine is gone fails as a move to a missing machine does.
5. **A uri goes from a machine to its data, never from data to a machine** (§4). `::x/a/b` is the spelling, and
   `/a/b::x` names no machine.
6. **Past the location every character is data** (§4). `//a::b::c/x/y//z` is the data `/x/y//z` at `//a::b::c`:
   a `//` or `::` after data is plain data, never a hop or a machine, the crossroads (7) aside.
7. **A uri is a point on a grid, not a node in a tree** (§4). Network, machine and data are dimensions, and a `.`
   is "here" on the dimension its delimiter names: a no-op on the dimension the uri is on (`//a//.//e` is
   `//a//e`), and the crossroads on one it already passed. The algorithm (§4) moves along one dimension from here
   and carries the others: a network move appends a host as the last host names it, dialed from that host's root
   (`//a::b/c/d//.//e` is `//a//e::b/c/d`), a machine part that leads with `::` is absolute
   (`//a::b/c/d::.::x::y` is `//a::x::y/c/d`), and data merges as RFC 3986 merges a path. A network name is
   relative to the host that names it, so `//a//e` and `//e` are the same place only if both tables say so. Relative
   data rides along as relative data (`x/y::.::m` is `::m:x/y`), and a transport's metatron location, a machine part
   after its host, folds alike, its scheme on its first host (`ws://h::a/x//.//e` is `ws://h//e::a/x`); everywhere
   else a scheme's text reads as RFC 3986 reads it ("stick to RFC if possible and natural"; all Marko, 2026-12-04).
8. **`.` is the locking pivot, and RFC 3986 is respected** (Marko, 2026-12-04, approving the reading below: "`.` is
   the locking pivot point and it URI RFC is respected"). An accessor that reads another machine's component,
   `Machine.current().xxx(fURI)` (phase 3), holds the component's data frame while its argument turns the network and
   the machine. The argument's data names the frame with `.`: the first `.` of the data is the reader's data. At the
   peer accessor, whose frame is `/network/peer/`, `peer(f("//0::a::b/./+"))` is every peer of `::a::b` on host 0,
   and `peer(f("::..::.././+"))` every peer two machines up. A uri read alone has the root as its reader's data, so
   there `/./+` is `/+`, as RFC 3986 folds it. `~` stays a location (§6), never data, as it names here on the very
   dimensions the argument turns.
9. **An unlocated data address is the host root's** (Marko, 2026-12-04, choosing that `/x` is `::/x`, JVM-global as
   today, and `~/x` is here's). Inside `::a::b`, `/x` is the root's `/x`, as a pushed machine's `/x` falls through to
   the root today, and `~/x` is `::a::b/x`. Only the vid's spelling changes, so every program keeps its scoping.
10. **A machine is named only by a location** (Marko, 2026-12-04: "switch at once"). `push`, `move` and `pop` refuse
    a `/` path with §7's type error, and the tests and the legacy route reading (`//0/a//1/b`) respell with the vids,
    so a machine has one spelling.
11. **A machine closes with `::`, and a part is a label left unclosed** (Marko, 2026-12-04: `::`, `::a::` and
    `::a::b::` "are the machines", and `::processor`, `::a::processor` and `::a::b::processor` "are the components";
    "the :: gives us that dimensionality we needed"). A location is a path of machines, as a path's directories end in
    `/`, and a label without the closing `::` is the part it ends at. Data hangs off either: `::a::/x` is machine a's,
    `::a::processor/fail` is its processor's. `push`, `move` and `pop` take machines (`move(::a::b::)`), so
    `move(::a::processor)` names no machine.
12. **A machine's data is memory's, and each other component's data is its own branch** (Marko, 2026-12-04).
    `::a::/usr/marko/console` is a resource "indexed by `::a::memory/space/marko_space`", which is the space object,
    not its contents: memory "has the special situation in that the data component off the machine refers to the
    start of memory's indexed spaces", while `::a::processor/fail` is "on a different branch of the datascape than
    memory". So the data dimension holds no reserved roots, and `sys` ("a 2 refactors ago blemish") is plain machine
    data until it is retired.
13. **Component addresses and record keys share their spelling** (Marko, 2026-12-04, revised 2026-12-07).
    The machine parts are `::compiler`, `::instset`, `::mem`, `::net` and `::proc`. Four names take a short
    spelling: memory => mem, network => net, processor => proc, and computer => comp. For example,
    `::a::proc/comp/1` names a computer and `::a::net/roster` names the roster. Compiler stages use their
    full names, including `parser`, `rewriter`, `selector` and `binder`. A type keeps its name (`processor::T`).
14. **A parent holds a reference to each child, and each machine has its own space** (Marko, 2026-12-04: "the
    parent machine should maintain a *reference to the child machine in it's MachineSpace, but each machine has its
    own space and thus, the tree of machines are a collection of spaces with uri references linking them together in
    a tree"). The reference is an auto_from at the child's label, a part of the parent: "`::a::b -> !*::a::b::` then
    when you: `*::a::b` you automatically jump to `::a::b::`". A child is not held in its parent's space the way a
    component is; its reference is. The read decides the anchor (Marko, 2026-12-04): "if the user does @::a::b then the
    space will automagically anchor it. if the user does *::a::b then the space will ensure no vid anchor is
    attahed". Claude's readings, not ruled: the reference is a part of the parent, so a child's
    label cannot name a part the parent's rec holds (`::a::proc::` would put its reference on the processor, and
    `::a::child::` under the child slot); and the spaces form
    one collection that every machine routes into (§20), so the tree is the references alone. Superseded by ruling 15:
    the parent routes, it holds no reference, and there is no collection.
15. **A machine's space routes its children** (Marko, 2026-12-05, after (a2) landed): "So machine space :: has a
    different addressing scheme than data space / / ... MachineSpace, when getting a reference to a component that is
    not his, redirects the reference to obj he has indexed for it." Like the network's prefix table ("This is called
    the router of the space"), "MachineSpace also has a route => [] table": on `push(a)`, "::'s space has a ::+ route
    table with a direct Java pointer to the MachineSpace of ::a:: and redirects the write/read to
    ::a::.write()/read(). now when ::a::b:: is dereferenced, the closet space to it is ::a::, so then in the routing
    table of ::a::, there is [::a::b:: => pointer] to ::a::b::'s machine space." The pointer is an opaque inst:
    "the pointer can't be an auto_from because there is not "addr" that can be refered to and be the child machine.
    that's why I put it into a instLambda so its an opaque obj that is just a Java pointer." And: "I wouldn't mount
    every space in the root machine's index.the root machine,like any other machine only indexes his children through
    the route=> table." Non-descendants: "whatever is easiest and then over time we'll optimize the routing. we could
    even add known non ancestor/decscendent routes between machine spaces so things go fast."
16. **The read cascade** (Marko, 2026-12-05): "Does it have a host component that's not my host, yes -- ship it. no,
    continue. Is uri referencing a machine? yes, is it me? no. is a decscendent of mine? yes ... route table, find
    closest descendet pass it on. Does it end with a label prior to data path? Yes? give it to the respective
    component. No? Does it have a data path? Yes -- give it to Memory.read()." Reachability is unchanged: "Before, any
    machine couold address any other machine. Hence the ../../a/b to get to your siblings. Note that Network, InstSet,
    Compiler, and Memory have corresponding XXXUnionSpace that specifies the rules of what a child machine can see and
    what a parent machine can see".
17. **A machine's parts** (Marko, 2026-12-05): "child isn't needed. q can go away. pattern is necessary". Of
    `primary` he said "I don't know what that is"; Claude's reading, not ruled: it was a seed nothing read, so it
    went with the others. "anything that is a legal uri under the machine space's pattern can be mounted in the
    MachineSpace. thus, ::pattern ::network ::memory etc. however, once a / happens, then its now under the control of
    the last reference ::obj to handle it." Names: "types definately keep their longer names and proc, net, etc. for
    the segment ids." A part is a mount, and it names a resource (Marko, 2026-12-05): "The idea for the machine
    component of a fURI is that it represents a resource (much like the authority aspect of a fURI). If that resource
    doesn't exist, then fail. Unlike the data path which is not about referencing resources but addresses in and off
    themselves", and "mount is a good word for the components of a machine", the refusal reading
    "machine %s has nothing mounted at %s". What a child sees of a component is that component's own rule: "Each
    component has its own rules for which aspects a child inheretics and which it doesn't. See the XXXUnion classes."
18. **`.` switches dimensions; `..` past the root is the anti-machine** (Marko, 2026-12-05): "move(<.>) should be
    move(~) ... we should reseve <.> for context switching movements between dimensions." And `::..::d`: "I would say
    that is a throw. you are popping the root machine with ::..", refined the same day: "<./..> would be {-1}<.>.
    thus, it's the anti-machine", "a negative span it what it would be (not a negative point) . it's a machine that
    runs all its operations in reverse", "it's {-n} for each backwards step past the root", and "I don't think this
    should an error at the fURI level. It's an error at the push() or whatever level is using machine uri components.
    the furi level should return the negatively spanned uri", the refusal reading
    `fail("%s refers to the anti-machine which exists in theory, but in practice does not.", furi)` with the fURI
    printed as is. So `::..` is `{-1}::` and `::..::..` is `{-2}::`, and `::..::d::` is `{-1}::d::`, "the anti-machine's
    child. the same exception above should throw as that is an "anti-machine" just not the root anti-machine". The
    refusal stays off the fURI level because "There could be a complex set of calculation that create anti-machine and
    normal machines so the anti-machine fURI comes into exsitence, but then upon a final sum (or something calcultion)
    a normal machine fURI is the result, then great, push(), move() ,etc. works as expected." A branch distributes ("is there a
    problem that that would caues? if not, I say allow it to work"): `::a::{b,c}::..` is `::a::` twice ("ah... wow.
    clever and true ...... a/{b,c}/.. is {2}a"). `a/..` is the empty path `<>`, the product's one ("its the
    multiplicative identity path, not the zero path"), so `a/{..,b}` is `<{,a/b}>`.
19. **`/space` and `/sys` leave the data dimension** (Marko, 2026-12-05): "/space is dumb. it should go away. along
    with /sys/ ... perhaps /memory/sys so parallel to /memory/space where all the cross machine spaces are mounted",
    then "::mem/sys yea." The store's extra `::` (§20) goes where it can: "I wouldn't have it if you can avoid it."
20. **A uri is a pair, its location and its data** (Marko, 2026-12-05, of open 6 below as proposed: "you propsed (c)
    is good stuff"). The product composes the two parts part by part, the locations chaining and the data
    concatenating: `<//a/b/c> * <//d>` is `//a//d/b/c`, `<//1//2/c/d> * <//..>` is `//1/c/d`, and `</x> * <::b::>` is
    `::b::/x`. So a route is its hops and one data path at its final place (phase 3 (b) and (c), §19). The hops lead
    the path's text (Marko chose that over a stored list), so `path()` spells them first and the data after them.
21. **A uri's lst sorts itself out on the way back** (Marko, 2026-12-05, on the uri ↔ lst map under ruling 20: "when you
    turn the lst::t back into a uri::T, then it sorts itself back out"). A uri reads as one lst, its hops and then its
    data (`<//0//1/data/g>` is `[<//0>,<//1>,data,g]`), and lsts multiply as words do: `[<//a>,b,c]` times `[<//d>]` is
    `[<//a>,b,c,<//d>]`. Turned back into a uri, a lst sorts each letter into its part, a hop into the location and a
    segment into the data, so that lst is `//a//d/b/c`, the product of the two uris. Claude's reading: lst → uri is the
    homomorphism (the quotient in which a hop commutes past a segment), and uri → lst is its section, the normal form
    with the hops first. It is one wherever the product is associative, and since 2026-12-10 relative data stays
    relative under a stop it meets (§19 (c)), so `[a,<//1>,<//..>]` is `a`, as `<a>` times `[<//1>,<//..>]` read back
    is, and `[a,<//1>,b]` is `//1:::a/b`.
22. **`//local` is the current authority** (Marko, 2026-12-10): "//local as the sentinal meaning, the current
    authority", to be treated "like ~": "bare local is the current host and the current machine. push(::a::) puts as
    at ::a:: ... then //local is ::a::", and "push(//local::a::) is okay". So `//local` is to the authority what `~`
    is to the machine part, read where it is used (`Network.alignPrefix`): `//local` is `~`, `//local/x` is `~/x`,
    and `//local::b::` is this host's `::b::`. No prefix table holds it, and none may. "//local is the host name.
    renormed to the network aware host name should it leave the host" (open 7 builds that for the vid of each obj
    sent). A sum may hold it beside peers: `move(<//{local,0,1}>)` is a lane here and one at each peer. It is neither
    `localhost`, the OS loopback (`spawn(<//localhost/w>)` forks on this box, and `//localhost:1111` may be another
    server), nor `loop:`, the scheme of the identity client (`id_client::T`).
23. **A namespace prefix at a location is a relative uri there, and the prefix path retires** (Marko, 2026-12-21):
    "//1:::fs:asfas ... has to be 3 or //1::a::b:::fs:asdfad", and "make //1//fs:abc not work". A scheme is `xyz://`
    and `xyz:abc` a namespace prefix, bound by "the route table of the space and the spaces pattern". So `fs:abc` at
    `//1` is `//1:::fs:abc`, which //1 expands through the space whose pattern claims `fs:`, as it reads `//1:::x` from
    its stack. Both are relative uris, "the 3rd colon is just a demarcation", `//1:::fs:abc` a namespace prefix
    relative uri. A relative uri is read by its machine (§8): `Machine.read` reads `::a:::c` with `::a::` current and
    the reader's arg frames set aside ("it should move to ::a:: and dereference the x on a"), a machine that does not
    exist responds `fail::T` ("like // can't find host"), a hosted one is sent localized (`:::c`), and at_move moves
    `@<//1:::x> >>= +1` to //1 and `@<//1::a:::x> >>= +1` into `//1::a::`. `//1//fs:abc` is refused where it is
    localized, naming `//1:::fs:abc`, and a route writes `g:V/1` to //1 as `//1:::g:V/1`. The product keeps the prefix
    ("keep the namespace prefix"): `g:V/1` times `//1` is `//1:::g:V/1`.

Still open:

5. **Run-time `//..` needs the trail to travel.** Today `back()` is resolved when the chain compiles: the compiler
   sees the matching move and writes the origin into the cut. A uri read at run time is different. After
   `move(//1).move(//2)`, code on host 2 that reads `*<//..:x>` must know which host::machine it came from and how
   to dial it, and nothing tells host 2 that today. So each cut would ship its trail along with the tail: the
   list of host::machine stops so far, each as a dialable address (a few uris per cut). With that, `//..`, `//..:x`
   and the `*~` that answers where you are can all be answered where the code runs.
6. **The product of a uri and a location** (ruled: ruling 20, as proposed here; built in phase 3 (b) and (c), §19).
   Before, a hop was a letter of the uri's word, `a * //1/b` being `a//1/b`, which the uri ↔ lst map read back; past
   the data that spelling is plain data (ruling 6), so the product could no longer append a hop in the text. Proposed,
   and ruled: a uri is a pair, its location and its data, and the product composes them part by part, the locations
   chaining and the data concatenating (`<//a/b/c> * <//d>` is `//a//d/b/c`, `<//1//2/c/d> * <//..>` is `//1/c/d`,
   and `</x> * <::b::>` is `::b::/x`, as phase 1's product already does for machine parts). The crossroads already
   spells its network half (`//a/b/c//.//d` is `//a//d/b/c`); its data half concatenates where a crossroads would
   replace. Claude's finding while building it, not ruled: the two also differ on a machine part, §19 (c).
7. **A vid crosses the wire in its network form** (Marko, 2026-12-10, next after ruling 22): "when a obj goes over
   the wire, its vid, should it have a //local or ~, it's expanded to its network representation, not its machine
   relative representation". Ruled the same day: one helper, `Network.Helper.networkNormalize`, at the boundary of
   shipping in each protocol's client and server, for the vid of the obj sent, each obj of a stream in turn ("let's
   not recurse into an object"), named by `::net/host` over the transport the obj ships by, the bare host name where no
   listener serves it. `*` and `@` stay the gatekeepers ("this is all handled by FROM_INST_TID and AT_INST_TID. For the
   protocols (server/clients), they simply need to preserve the vid when it comes over the wire"): an obj fetched by
   `@` keeps the vid it arrives with, so a mutation writes back to its location across the network, and a `*` read
   strips it, a clone of its remote sibling. Built the same day: ws (both ends, `WebSocketObj.send`), mqtt (the
   broker's deliveries), mcp (a tool's rendered answer, named by the bare host name, as a tool cannot tell the listener
   that carries it) and http (a reply, and a client's POST body) normalize what they send, and a `*` bound to a peer's
   `from` detaches as the native `from` does. Narrowed the next day (Marko, 2026-12-11: "you simply need to be more
   selective on what vids you are networkNormalize()ing"): only plain data is renamed (`Space.Helper.plain`, the rule a
   store strips by and a read stamps by), its vid only where it was written. A type's, an instruction set's, a space's
   or a call's vid is its name, the same on either side, and travels as written, so a module built from a peer keeps
   its vocabulary (`/peer-build-example`), while a value written at the server's `/sys/trip/own` arrives as
   `ws://<host>:<port>/sys/trip/own`. A peer is found by the origin it was dialed at, and a spelling of this box is
   that origin at the port it states (Marko, 2026-12-10: "add ::net/host to the sameService() consideration",
   `Network.Helper.sameService`): a loopback alias or this machine's `::net/host`, so the test cluster's peer, dialed
   at `ws://localhost:<port>`, is found at its network name `ws://<host>:<port>`, and a mutation through it writes
   back. Every JVM on a box shares the box's name, so the port is what tells them apart, and a name with no port (an
   mcp tool's answer) is no service. Across boxes, a machine dialed at its address is found at its network name through
   the roster (Marko, 2026-12-11: "the problem is that we aren't adding it to the value listing", and "the announcer
   adds host=*<::net/host> to its TXT record"): an mDNS hearer files each endpoint at the name beside the addresses it
   resolved, and `Network.peerOf`, when no dialed origin matches, takes every name the machine's row lists it under
   (its key, its addresses, its announced name) at the scheme and port the name states. The machine table lists the
   endpoint once, at its address. The roster is knowledge, not reach (Marko: "Many machines can exist in the
   roster, it doesn't mean they are considered in computations until explicitly made a peer and a prefix is
   provided"). Two rows that list one name make it no machine's, and the name reaches neither. Two more the same day
   (Marko, 2026-12-11): a data obj's vid spelled by a loopback host leaves named too ("yes": `ws://localhost:1111/x` as
   `ws://<host>:1111/x`, scheme and port kept), and a name two machines answer to is a collision mDNS reports, with a
   warning, and nothing leaves a machine named by it ("do your WARN on mDNS fail on shipping"): `networkNormalize` ships
   a fail in its place while the roster lists this machine's `::net/host` as another's (`Network.Helper.contested`).

## 16. Phase 1 as built

Written before ruling 11, when a machine part ended at its last label: read its `::a/x` as `::a::/x`.

A fURI carries the machine part (`fURI.machine()`), parses it, prints it in the normal form and round-trips it
through mParser and the wire. Nothing reads it yet: vids, moves and the router are phase 3. The species are named by
seven slots with M after A (`XXXPXXX`, `SAXPXCQ`, ...); `XXMPXXX` and `SAMPXXX` hold a machine part beside a path,
and the full form `SAMPPCQT` holds one beside anything else. What the build decided that the sections above leave
open:

- **The representation is the anchor, then the labels**: `::a::b` is `["", "a", "b"]`, `::` alone `[""]`, and
  `~::c` is `["~", "c"]`. A uri with none has the empty list.
- **After a host the bare root collapses**: `//0::` is `//0` and `//0::/x` is `//0/x` (§15.1), unless a variable
  hangs from it (`//0:::c`).
- **A machine part is read only where a location leads**: the uri's text or the text right after its authority.
  Past it, and in a path that leads with none, a `::` is data, as RFC 3986 reads a path: fURIs carry file names and
  links (`fs:/usr/share/man/man3/Data::Dumper.3perl.gz`, `https://metacpan.org/pod/Data::Dumper`). A scheme with no
  authority names opaque data, so `fs:::a` is the data `::a`. No data-first spelling is read (§4: a uri goes from a
  machine to its data, never back), so `/a/b::x` is data.
- **A location's data is absolute unless it is a variable**: `::a` extended by `x` is `::a/x`, as an authority's
  is, under `extend`, `prepend` and the raw `path(List)` alike. A variable comes only from its own spelling
  (`::a:c`), and once there it stays relative (`::a:c` extended by `d` is `::a:c/d`, and its dots fold relative).
- **Past the data, `::` is data in the parse, while a `//` there is still read as a hop** by `splitByAuthority`,
  `localize` and the product: main's routes write machine paths with `/` (`//0/a//1/b`). Ruling 6 reaches the route
  readers when phase 3 respells those paths with `::`, and the product with §15's open item 6.
- **A later hop took no machine part** until phase 2 (§17): the product refused one (`//0 * //1::b/x`), and the
  readers of the route's text did not take `1::b` for a hop. `localize()` keeps the first hop's machine part:
  `//0::a//1/x` hands host 0 `::a//1/x`.
- **The bare anchors are `::`, `~::` and `//host[:port]::`**. A transport-led location (`ws://h:8555::a`), a span, a
  point, a branch and data holding a `::` are written bracketed. `~` alone is still a data segment, the frame prefix
  memory reads; it moves into the location in phase 3. `::` alone parses now: the fault corpus had it as a type
  marker with no name.
- **`~::` leads a location, never the scheme `~`**. Every other scheme reads as before, `uri{?}::T` and `[::1]`
  included.
- **Refused**: an empty label (`::a::::b`), a label crossing contexts (`::{b,::c}`, `::{b/x,c}`), a brace that is
  not a whole label (`::a{,::b}`), and a machine part on an empty authority, whose text would not read back
  (`file://::a` reads no host). A root branch of whole locations is a sum like any other (`{::a::b,::a::c}`).
- **Matching and prefixes read the machine part**: `test` matches it label by label (`+` one label, `#` any depth,
  the root included), and a prefix with no pattern needs the same machine part. Phase 3 relaxes the prefix to a
  machine prefix for the router.
- **`origin()` stays the authority alone**, the address a dial takes.
- **Gap for phase 5**: a word (`as(lst::T)`) keeps the machine part on its place letter, but it loses a variable's
  relativity: `::a:c` comes back as `::a/c`.

## 17. Phase 2 as built

Written before ruling 11, when a machine part ended at its last label: read its `::a/x` as `::a::/x`.

Phase 2 makes the route carry machine parts and reads the crossroads (ruling 7). It was planned as storing a route's
hops as a list, and that moves to phase 3: until phase 3 respells machine paths with `::`, a `/` path before a hop
(`//0/a//1/b`, a machine vid in today's route moves) is still read as the machine it spells, so `path()` keeps its
meaning for every route, and the hops stay in the path's text.

- **A later hop carries its machine part**: `//0::a//1::b/x`. `splitByAuthority` reads a hop segment as a host, at
  most a numeric port, and its machine part (`//0//1::b//2/x` is `//0`, `//1::b` and `//2/x`), so `localize()`
  (`//0//1::b/x` hands host 0 `//1::b/x`), the product (`//0 * //1::b/x` is `//0//1::b/x`) and the uri ↔ lst map
  read it. A route's bare anchor is `//host//host::` too (`move(//0//1::b)`), and the writer brackets the uri, as it
  does any path segment holding a `::`. A later hop's variable waits for §8: the product refuses `//0 * //1:::c`.
- **The parse folds the crossroads**: a location and its data that hold a dot read as moves first, and the normal form
  they fold to is what is parsed (`<//a::b/c/d//.//e>` is `//a//e::b/c/d`). The fold is the §4 algorithm over the
  text: a dot on the dimension the text is on is a no-op, and one on a passed dimension turns every later part into
  a move, data running on to the next crossroads (ruling 6). In mtron a crossroads is bracketed, as a bare uri ends
  at a `.`. A branch's members fold when the sum resolves, as their dots do: each term is a path of its uri, under the
  uri's scheme and location, so a member folds where the uri stands (`//a::b/c/{d//.//e,f}` is `//a//e::b/c/d +
  //a::b/c/f`, and `//h/{x//.//..,y}` is `/x + //h/y`) and a variable keeps its colon (`//h::a:{b,c}` is
  `//h::a:b + //h::a:c`).
- **A brace that is a whole later host's name names hosts**, a numeric one too, as a first host's brace does
  (`//east//{1,2}/x` is `//east//1/x + //east//2/x`). Only the route's own hops count: once the data starts a `//` is
  data (ruling 6), and a brace there reads as data's, a point before an atom (`/a//{2}b` is `/a//b`, point 2) and the
  uri's own coefficient at the end (`/a//{2}`). A brace that is part of a hop's name stays a point (`//east//{2}east`).
- **Written without a crossroads, a route is as it was taken**: a plain `//..` drops the hop with its machine part,
  as §5's table has it (`//0::a::b//1::c::d//..` is `//0::a::b`); only a move takes the machine back with it.
- **A variable hangs from a machine part**: where the host wrote none, from its root (`//a/c::.:v` is `//a:::v`,
  `:c//.//e` is `//e:::c`), and relative data rides along as relative data (`x/y::.::m` is `::m:x/y`, a variable
  path at the reader becoming one at `::m`: Marko, 2026-12-04).
- **A `..` past what the text wrote**: on the root it saturates (`::..` is `::`, §5), and below here it stays a
  reference (`~::..`, `~::..::b`), for phase 4 to resolve where the uri is read. After a crossroads a machine move
  that starts with `..` goes on from the parent, as RFC 3986's `../d` does (`//a::b::c/x::.::..::d` is `//a::b::d/x`),
  while one that starts with a label starts from the host's root (`::.::x::y`). That reading is as built, for Marko to
  rule.
- **Refused**: going back past the text's own first host (`//e/x//.//..//..`), which only a trail answers (§15,
  open 5); a machine below here moved onto a host, where here is not (`~::c//.//e`); a variable right after a host,
  where a colon reads a port (`//h:x//.//e`); and a later hop's variable (`//0:::c//.//1`), for §8. A leading `//..`
  stays as written, for phase 4, and a hop segment carrying a variable is no hop (`//0//1:::c`), as on main.
- **RFC 3986 reads a uri wherever it can** (Marko, 2026-12-04: "stick to RFC if possible and natural"). A scheme's
  text folds only where it spells a metatron location, a machine part after its host, and its scheme stays on the first
  host (`ws://h::a/x//.//e` is `ws://h//e::a/x`), so such a location may not go back past its host
  (`ws://h::a/x//.//..` is refused). Everywhere else a scheme's text reads as RFC 3986 reads it: a host with no machine
  part (`https://h/docs//./x`, `ws://h/x//.//e`), opaque data (`fs:a//.//b`) and an empty authority
  (`file:///home/me//./notes`). A scheme-less location is metatron's own and always folds.
- **What the fold reads of the data**: after a crossroads, `/x` sets the data, as an absolute path does when RFC 3986
  merges paths, and `:x` sets a variable. §4's row is the one Marko approved ("merged the way RFC 3986 merges paths");
  a relative reference (`x`, `..`) has no spelling after a crossroads yet, as the dot is followed by a delimiter.
- **Unchanged**: the product of a uri and a location (§15, open 6), and the legacy reading of a `/` path before a hop,
  both phase 3's. An IP literal as a later hop (`//0//[::1]:8555/x`) does not parse, on main as before, since a `[`
  in the path opens the poly.

## 18. The algebra of the three dimensions

The uri ring holds three algebras, one per dimension (Marko, 2026-12-04), and a uri is a point in their product: the
crossroads (§4) acts on one factor and leaves the other two as they are. Machine and data are the same kind of thing:
a machine part is a hierarchical path, as data is, so its algebra is a semiring like data's. The host is different: it
is not a hierarchy but an enumeration, so the hosts can be laid on a circle, and that makes them a cyclic group,
modulo n (Marko, 2026-12-04).

| dimension | algebra | with branching `{,}` |
|---|---|---|
| network | routes, a word of hops reduced by `//..`; modulo the host, a cyclic group | the group semiring: polynomials mod xⁿ − 1 |
| machine | the stack: push and pop, the root absorbing a pop | a semiring like data's, of parallel machines |
| data | the stack again, under RFC 3986's dots, and the classic factoring semiring | `/a/{b,c}/d` is `a(b+c)d` |

- **Network: modulo the host.** A hop is a displacement named by the host before it, and `//..` takes the last one
  back. Where every peer names the others by offset on one ring of n hosts, routes are the cyclic group ℤₙ: `//k`
  rotates by k, hops add mod n, `//0` is the identity, and `//k`'s inverse is `//(n−k)` (`//0.inv()` is `//n`,
  which is `//0`). With branching, hosts compose by convolution: `//{0,1}//{0,1}` is `//0 + {2}//1 + //2`. Going back
  past home has no hop to undo (ruling 2: `//..` at home is `fail::T`).
- **Machine: the stack.** `::x::` pushes and `::..` pops. A push then a pop is the identity, a pop then a push lands on a
  sibling, and the root absorbs a pop (§5): the polycyclic monoid, the algebra of a pushdown stack. A machine part is a
  hierarchical path, so branching makes it a semiring like data's, of parallel machines (`::a::{b,c}::` is
  `::a::b:: + ::a::c::`).
- **Data: the classic semiring** of the uri ring (the Tractatus' uri page): `·` extends and `+` branches, and
  distributivity factors a sum (`/a/{b,c}/d` is `a(b+c)d`). Its dots are the stack's too: RFC 3986's `..` pops a
  segment, and `/..` is `/`. Its −1 power is the converse, a different operation and no inverse.

Open: **does a pop distribute over a branch?** By the ring laws `::a::{b,c}::..` is `::a::b::.. + ::a::c::..`, that is
`{2}::a::`, and `/a/{b,c}/..` is `{2}/a`, as a read through a branch counts its places (`*a/{a,b}/c` is `{2}23`). The
dot fold reads a branch as one segment today, folding before it sums: `/a/{b,c}/..` is `/a`, and `::a::{b,c}::..` is
`::a::` in the crossroads.

## 19. Phase 3, as planned

Phase 3 respells machines with `::` and moves the route onto that spelling, in slices that each land on their own.
Marko, 2026-12-04: the vids go first. Rulings 11 and 12 move the components into the machine dimension, and ruling 13
sets their names there, in the same slice, as every spelling moves anyway.

- **(a1) A machine closes with `::` (ruling 11), in the grammar.**
  - fURI reads a closing `::` as the machine marker, where phase 1 refused it, and a label left unclosed as a part:
    `::a::b::/x` is machine b's data, and `::a::b/x` is the part b's.
  - The crossroads, the route readers (`splitByAuthority`, `localize()`), the product, mParser and the serializer
    follow.
  - Phase 1 and 2's rows, this document's examples and uri.adoc are respelled (`//0::a/x` becomes `//0::a::/x`).
- **(a2) Vids and components move to `::` (rulings 9 to 13), at run time.**
  - The root is `::` and a pushed child is `::a::b::`.
  - `push`, `move` and `pop` take machines only (rulings 10 and 11), and the address arithmetic
    (`Machine.Helper.machineAddress`) walks the machine part.
  - `~` is the machine stood on.
  - A machine's space answers a closed location as the machine, a part as its component, and data through memory.
    Its segment arithmetic and its reserved data roots go.
  - A machine is reached from any other through its parent, which answers its parts: components, and children as a
    live view of the machines it parents.
  - Every component spelling moves, to its part address (ruling 13): `~/processor/fail` becomes `~::proc/fail`,
    `~/processor/computer/1` becomes `~::proc/comp/1`.
  - mParser's vid rule and the serializer write `@::a::b::`.
  - An unlocated `/x` stays the root's (ruling 9), so `::/x` reads as `/x`.
- **(b) Route moves are respelled and a route's hops lead its path.**
  - `//0::a:://1::b::` replaces the legacy `//0/a//1/b`, and the `/`-before-hop reading retires from `splitByAuthority`
    and `localize()`.
  - A hop comes only before the data: after the data a `//` is data (ruling 6). The hops stay in the path's text as its
    leading run, the data after them (Marko, 2026-12-05, chose this over a stored list of hops, which every fURI form
    and every rebuild would have had to carry).
- **(c) The product as a pair** (ruling 20, Marko 2026-12-05). It lands with (b): once the hops lead the path, the
  product puts a hop before the data rather than after it, and a route holds one data path at its final place.
  Ruling 20's examples leave these open; Claude built them as proposals, for Marko to rule:
  - The product keeps the left's machine on its own stop (`<::a::/x> * <//e>` is `::a:://e/x`, `<//a::b::/c/d> * <//e>`
    is `//a::b:://e/c/d`), where a crossroads carries the machine stood on to the new host (`::a::/x//.//e` is
    `//e::a::/x`).
  - A `..` drops a machine stood on here as it drops a host (`<::a::/x> * <//..>` is `/x`), where the crossroads
    refuses the walk (ruling 2). A step back with nothing to drop is kept as an authority (`</x> * <//..>` is
    `//../x`).
  - A machine part on the right joins the stop the left stands at, its last (`<//0//1> * <::b::>` is `//0//1::b::`,
    where it joined the first, `//0::b:://1`), and a right that a machine part leads into hops follows it there
    (`</x> * <::b:://1>` is `::b:://1/x`).
  - Relative data stays relative under a location it meets (Marko, 2026-12-10, ruling on the proposal): `<a> * <//1>`
    is `//1:::a`, the variable `a` of host 1's root machine, as `<x> * <::b::>` is `::b:::x`, so
    `(<a> * <//1>) * <//..>` and `<a> * (<//1> * <//..>)` are both `a`. Data the right brings is the location's own
    and rooted (`<//1> * <a>` is `//1/a`). A later hop's variable waits for §8, so relative data that lands past a
    route's first stop is refused (Marko, 2026-12-10): `<a> * <//1> * <//2>` in either grouping, and
    `<x> * <::b:://1>`. Until then data under a location was rooted (`//1/a`), and the product depended on its
    grouping (`/a` or `a`). Still open: `<//h> * <//..> * <x>` is `x` or `/x`, as `<//..> * <x>` roots its data, and
    the open authority's slot (Marko, 2026-11-29) reads as a name what the pair reads as data:
    `(<http://> * <a.com>) * <//1>` is `http://a.com//1`, while `<http://> * (<a.com> * <//1>)` lands the variable
    `a.com` at a later hop and is refused. The product is associative otherwise, through every `..` that meets data.
- **(d) The component accessor** `Machine.current().xxx(fURI)` (ruling 8), through which a child reaches its
  ancestors' peers: `peer(f("::..::.././+"))`.

Phase 4 (`//..` for `back()`) and phase 5 (`:var` and the trail) follow.

## 20. Slice (a2), as designed

Slice (a1) is on main (f6f8e1723): the grammar reads a closing `::`. Slice (a2) moves the run time onto it. What follows
is the design, with the one question it could not answer alone settled by ruling 14 (the last item).

- **Component names (ruling 13).** The machine's record keys and addresses use the same tokens. Four have
  abbreviated tokens (`PROC`, `MEM`, `NET` and `COMP`). The other components use their full names in both
  places. Type ids use the full names, as in `processor::T` and `computer::T`.
- **Vids.** The root's vid is `::` (`ROOT_MACHINE_VID`, `BootLoader`). `push` mints a child below its parent and
  closes it (`::a::b::`). `Machine.Helper.machineAddress`, the one definition of `.`, `..` and `~` that `push`, `move`
  and `pop` share, walks the machine part: `::x::y::` from the host's root, `~::x::` below here, `::..` up (the root
  saturates), `~` here. A `/` path is refused (ruling 10), and so is a part (`move(::a::proc)`, ruling 11).
- **`~` is the machine stood on.** `~/x` is `<here>/x`, and `~::proc/fail` is here's processor, resolved once in
  `Machine.Helper` beside `machineAddress`. Memory's union resolves `~` through it, as it now extends the home vid.
- **A machine's space.** `MachineSpace` answers its machine's own addresses: the machine at its location, a part one
  label past it (`::a::proc/…` the processor, `::a::mem/…` memory's own fields, `::a::b` the reference to its child
  b), and the machine's data (`::a::/x`) in its store. One label past the machine covers the closing and the parts,
  never a child, which is two labels past (`::a::b::`). The root's data is unlocated (ruling 9), so the root covers
  `/#` beside its parts. The segment-depth arithmetic and the reserved data roots (`SPHERE`) go.
- **The tree is references (ruling 14).** `push` writes the child's reference into its parent's space,
  `::a::b -> !*::a::b::`, and `pop` deletes it, so `*::a::b` is the machine `::a::b::`, and the child slot reads a
  machine's references. A child's label that the parent's rec holds (a component, the child slot, its pattern) is
  refused, as the rec is read before the reference; so is an address with no location (`foo:bar`).
- **The store keys a location by its labels** (Marko, 2026-12-04). A store keys by path segments, so "::a::b::c::/d/e
  would be rewritten /::/a/::/b/::/c/::/d/e": every `::` is a `::` segment, "so you can nest your data structures", and
  a `+` or a `#` in the machine is the store's own wildcard. "You don't need a MachineDataSpaceWrapper. you need two
  directReaderWrapper and a directWriterWrapper", so "the spaces that leverage it maintain their types and outward
  form": `Space.Helper.directReaderWrapper` and `directWriterWrapper` wrap a space's raw reader and writer, and the
  machine's space wraps its own. Claude's one addition, not ruled: the `/` that opens a location's data is one `::`
  more (`::a::/b` was `/::/a/::/::/b`; gone in (a3), see §21), or a machine's data `::a::/kid` and its child's reference `::a::kid` would
  share a key. An unlocated pattern (the root's `/#`) lists no located key, so the root's data never shows a child's
  reference. A data segment that is itself `::` (`::a::/proc/::/x`) is keyed `/::/a/::/proc/::/x` and reads back as
  that datum, since a machine's store holds its own data alone (§21, a part is a mount).
- **An analq keys a located address's readings by its labels and then its path** (`::mem/space/logs` at
  `addr/mem/space/logs`, a machine's data `::a::/space` at `addr/a/space`), so addresses that differ only by location
  keep their own readings.
- **A located type name is bracketed** (a consequence, found building (a2)). A space mounted at `::mem/space/x` names
  its schema types there (`::mem/space/x/instset/person`), and a bare `…/person::T` reads as a uri: after a
  location's data `::T` is data (ruling 6), and after a part's label it is a machine's label (ruling 11). So the writer
  brackets a located name, `<::mem/space/x/instset/person>::T`, as it already brackets a uri the bare form misreads.
- **Another machine's address.** Every machine's space is mounted in the root's memory index, one collection
  (Claude's reading of ruling 14). Locations never overlap (§18: `::/#` holds none of `::a::/#`), so plain routing
  finds `::a::b::/x` from any machine, `move(::a::b::)` included, and a reference resolves wherever it is read. The
  cost: the root's routing weighs one more space per machine, where today each machine's space sits in its own
  level. A lookup keyed by location is the fix if that ever shows.
- **Spellings move at once (ruling 10).** A census on 2026-12-04 counted 1,243 component spellings in 227 files (746
  in tests, 185 in main code, 162 in skills, 52 in boot files, the rest docs), with the inner renames riding along
  (`processor/computer` 83, `network/roster` 39, `compiler/rewriter` 4, `compiler/parser` 3), and about 102 vid
  spellings. A root component spelled `/network/peer` must become `::net/peer`, as under ruling 9 it would read as the
  root's data, so the sweep is a script whose every change is read.

**Ruled: what holds machines by location (ruling 14).** `::a::b::` must be found from any machine. Today the root's
store registers each machine at its vid (`/a/b`, Marko 2026-12-02: "the root's registration of it"), and the child
slot walks that registration (2026-11-13: "a walk, not a list"); under ruling 12 `/a/b` is the root's data. Asked
whether a process-wide index or each parent should hold its children, Marko ruled that a parent holds a reference
to each child, an auto_from at the child's label, and that each machine has its own space. The registration and its
walk retire. The references live in the parent's space, which every handle of the parent shares, so the stored list
that failed on 2026-11-13 (a list on one Java copy of the frame) does not come back.

## 21. Slice (a3), as built

Rulings 15 to 19 (Marko, 2026-12-05) redesign (a2)'s machine index: no collection of every machine's space in the
root's memory, and no stored reference. A parent's space routes its children.

- **The route table (ruling 15).** A MachineSpace keeps a `route` rec keyed by each child's location,
  `[::a::b:: => λ]`, whose value is an opaque inst answering the child's MachineSpace (an `instLambda`, Marko's "direct
  Java pointer"). The rec is made once, in the constructor, and the space holds it alone: it is no field of the space's
  rec, where AbstractSpace would read it as data placement on every read and write. `MachineSpace.route(location,
  space)` writes a row, and `unroute(location, machine)` deletes it only while it answers that machine, atomically: a
  location pushed again routes the newer machine (ruling 4), whose route the older one's pop leaves alone.
  `child(location)` reads the row by a direct map read (a path walk would split the location) and follows the pointer
  by calling its function on the location, never through the processor. `spaceFor(vid)` follows the table down from a space to the one an address lies in. The
  table is the part `<location>route`, so a machine's children are `*<::a::route>.dom()`; the console's frame tree and
  the web machine panel read them there. `AbstractSpace` and `Space.Helper.places` read a space's `route` as data placement,
  so a MachineSpace answers no placement routes (`routes()` is empty). `space::T` declares `route` as `uri? => uri`,
  and a pointer passes because code and instructions type-check as any type today (Marko, 2026-12-05: "you don't know
  what the instruction or code will return so we consider it a "wildcard" ... in the futurue, we will type check
  code/inst to their rng specificaiton. that is, if a type slot requires str::T, only inst?str<=() will be accepted").
  Once they are checked by their range, a pointer, which answers a space and not a uri, no longer fits that
  declaration.
- **What memory holds.** Only a machine with no parent (the root, or one built outside push) mounts its space in its
  memory, at its location (the root's index key is `::`, no longer `/space`). Its pattern covers everything at or below
  it, `{/#,::#,::#/#}` (a `#` in the machine part spans any number of labels), and a child's space covers
  `{::a::#,::a::#/#}`. `BasicMemory.findSpace` follows the routes from the space it finds, so a caller handed "the
  space for this address" (a q-proc declared there, a raw store read) holds the machine's own; a MachineSpace's
  `read` and `write` also route when called directly.
- **A label before the closing.** `*::a::b::` is the child; the bare label `*::a::b` names no part and answers noobj.
  A write where no machine stands is refused with a fail filed nowhere (`MFail.transientFail`), and a read answers
  noobj. Filing the fail would recurse: a thread still standing in a popped frame files its fails in that frame's
  stack, whose route is gone, so the filing comes straight back to the refused write.
- **Push and pop.** A child's label may name no part of its parent: a key of the parent's rec (a component, its
  `pattern`) or `route`. Bootstrap routes a pushed child in its parent's space, and pop deletes its own route; a parent
  popped first (frames move across threads) has no route left to delete, and a push from a popped frame, or from any
  frame below one, is refused before anything is minted, so the thread stays where it stood. The machine rec's `child`, `q` and `primary` slots are gone (ruling 17).
- **The cascade (ruling 16), as it stands.** A foreign host is shipped by the network, as before. A located address
  goes to memory, whose root space routes it down to its machine: a part to its component, data to that machine's
  store, its default data space (ruling 12). An unlocated address is read through the current machine's memory union,
  as before (ruling 9: `/x` is the root's). Non-descendants route from the root (Marko: "whatever is easiest");
  shortcut routes between machine spaces can come later.

- **The anti-machine (ruling 18 as refined).** A `..` past the root is counted, not refused, both in fURI's crossroads
  fold (`::..` is `{-1}::`, `::a::..::..` is `{-1}::`, `::..::..` is `{-2}::`) and where a `~` is resolved
  (`Machine.Helper.locate`): the location carries its span -n after n steps (`fURI.s()`, which a fURI writes on
  the left, `{s}path{p}`). Whatever needs a machine there refuses it with
  "%s refers to the anti-machine which exists in theory, but in practice does not.", the fURI printed as is:
  `Machine.Helper.machineAddress` for push, move and pop, and `MachineSpace`'s read (a throw) and write (a fail filed
  nowhere). So `move()` at the root fails and the thread stays where it stood. `BranchInst.home` is `~` alone: `.` is
  reserved for dimension switches, so a branch keyed `<.>` is refused, and `move(<.>)` and `move(<..>)` name no machine
  (ruling 10).
- **A branch distributes over the dots that meet it (ruling 18).** In the machine part the sum is made as the uri is
  read (`fURI.Singleton.distributed`): a braced label that a later `..` pops, or one that holds a `..`, is the sum of
  its terms, each parsed and folded alone, so `::a::{b,c}::..` is `::a::{2}` and `::a::{..,b}::..` is the anti-machine
  plus `::a::`. Whether a `..` pops the brace is the fold's own answer: the brace is read once as a plain label, and a
  label gone from the folded text was popped. In the data the dots fold lazily, so `resolve()` folds each term before
  it sums them: `a/{b,c}/..` resolves to `a{2}` and `a/{..,b}` to `{,a/b}`. Two readings were fixed for this:
  - a location's point is written after its closing, `::a::{2}`, and now reads back as the point (a last label that
    is one whole number in braces, with no data after it), so the sum `::a:: + ::a::` round-trips;
  - in a sum of whole uris, a coefficient that opens a location after an element's point is that element's span
    (`{1}{-1}::`), as a uri is written, where it used to read as a second point.

- **A part is a mount (rulings 12, 17 and 19, Marko 2026-12-05).** The machine mounts its components and its pattern
  itself, in its rec. Any other label mounts what is written at it in the MachineSpace's mount table, beside its route
  table (Claude's reading of "can be mounted in the MachineSpace"), and never in the machine's rec: a bare name falls
  back to the rec's keys (`Memory.readAbsolute`), and a push copies it. (The first cut, bb569cac5, mounted in the rec,
  so `count` read a mount named `count`.) So the machine's store holds its data alone:
  - a write at such a label mounts its obj and noobj unmounts it, closing what it held, as a store's delete does; a
    label a child is routed under mounts nothing, and a label that holds a mount names no child;
  - below the label the mount answers and takes the write, as what follows the `/` is "under the control of the last
    reference ::obj": a rec at the path (a rec written at a branch below the label merges into it, as into data), a
    lst at its cells, a space through its own read, write and listing, its query and all, as the network answers
    below itself (its rec is its settings, no address below the label, and what it answers is stamped at the label's
    address, where an anchor writes back); a mono holds nothing below it, and neither does the pattern. A `/` right after a label parses away (`::a::notes/` is `::a::notes`), so a write at the label's own
    branch mounts, where `~/notes/` merges: open, for Marko;
  - a write below a label where nothing is mounted fails, "machine %s has nothing mounted at %s", a fail filed nowhere,
    as the space's other refusals are, and a read there answers noobj;
  - a mount is written through the space's own write, so its q-procs apply (a lock guards a mount, a subscription
    hears one); a query on a label reads the mount, and a pattern over the labels lands on every mount it matches,
    never on a component;
  - a write at a component or the pattern is refused, as the machine mounts those itself; the instset takes every
    write below `::instset` and refuses any name but its table doors (`~::instset/<table>/<name>`), as it would file it as a
    declaration that no door reads back and no noobj removes, while a read below `::instset` its rec does not answer is the
    instset's own read (`~::instset/plus` is the plus vocabulary);
  - an access the machine's own listener places (`?hop=0`) spends the mark first and meets every rule a plain one does;
    an unmount closes what it held but never a machine or a component; a mount and a push at one label check each
    other's table under one lock, so they never both land;
  - a pushed child's space is new, so it starts with no mounts, and a parent's stay the parent's, as they did when
    they sat in its store; what a child sees of each component is that component's union's rule.
  So the store's extra `::` goes: `::a::/b` is keyed `/::/a/::/b`, Marko's 12-04 encoding, and
  `Space.Helper.directReaderWrapper` reads a key back against the store's own location, its query kept, since each
  machine's store holds that location's data alone. The space's raw reader and writer answer a part where it is
  mounted, so neither a read nor a write of a part ever reaches the store.

Still to build in (a3): `/sys` moves to `::mem/sys` (Marko is taking it). Open:
`count()` after a one-member stream of uris resolves its rec variant under the strict typer (a lone child is named in
the isolation script instead of counted).
