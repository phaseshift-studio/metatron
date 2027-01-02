---
name: mtron-language-reference
description: a practical mtron language reference — mono, poly, and call types, operators, expression chaining, and syntax.
---

# mtron language reference

A data-flow language over the metatron object graph. Every value is an **Obj** — int, str, real, bool, uri, rec, lst,
inst, code, bytes, etc. Expressions chain left-to-right: `lhs.inst(rhs)`.

---

## 1. mono types

```mtron
mtron> 1           [-- int (64-bit signed) --]
==>1
mtron> 1.0         [-- real (double) --]
==>1.0
mtron> true        [-- bool --]
==>true
mtron> false       [-- bool --]
==>false
mtron> "metatron"  [-- str (double-quoted) --]
==>'metatron'
mtron> 'mtron'     [-- str (single-quoted) --]
==>'mtron'
mtron> """mtron""" [-- str (triple double-quoted, multi-line) --]
==>'mtron'
mtron> <a.b.c>     [-- uri (angle-bracket necessary if uri has . or space) --]
==><a.b.c>
mtron> <a–b(c)>    [-- uri (angle-bracket necessary if uri has a character a bare name refuses: – ( ) ; …) --]
==><a–b(c)>
mtron> <-ism>      [-- uri (angle-bracket necessary if uri leads with a sugar's - * ! or _) --]
==><-ism>
mtron> <true>      [-- uri (a keyword in angle brackets is a uri: true is a bool, <true> a uri) --]
==><true>
mtron> /foo/bar    [-- uri (path literal) --]
==>/foo/bar
mtron> a           [-- uri (bare name — no angle brackets if alphanumeric) --]
==>a
mtron> <a/b/c>{2}  [-- uri (a span after the brackets is a power: the path repeated) --]
==>a/b/c/a/b/c
mtron> <a/b/c>{-1} [-- uri (a negative span is the converse: the path reversed) --]
==>c/b/a
mtron> <a>{1,3}    [-- uri (a span range is the sum of its powers: a + a/a + a/a/a) --]
==><a{,/a,/a/a}>
mtron> 0x0F        [-- bytes (hex literal) --]
==>0x0f
mtron> noobj       [-- "no obj" (empty, none) --]
```
A `'…'` or `"…"` str decodes exactly three escapes — `\\`, `\'` and `\"` — and keeps every other `\x` as written (`'\s'`
is backslash-s, a regex; `'C:\temp'` keeps its backslash). The writer uses them only when no delimiter is
safe: it quotes with the character the value does NOT hold, and falls back to escaped `'…'` when the value holds both
quote kinds and its own `"""` run would close the triple-quoted form early. `"""…"""` is raw, the form for code and
documents, which carry backslashes by the dozen.

### the four ways a spelling becomes an address

They are distinct, and knowing which is which is most of the uri grammar:

| spelling     | resolved by                                                         | declared by                                                                                   |
|--------------|---------------------------------------------------------------------|-----------------------------------------------------------------------------------------------|
| `math:cos`   | an **isa prefix** — a scheme with no host names a vocabulary        | `import(/m/math, math)`; the table is `*<::instset/prefix>`                                   |
| `//ginger/a` | a **network name** — a host with no scheme and no port names a peer | `::net/prefix -> [//ginger => <ws://ginger.local:8555>]`, or `<::net/prefix/ginger>` by label |
| `cos`        | a **redirect** — the short name an address already has              | derived from what is mounted; `*<::instset/redirect>`                                         |
| `/mcp`       | a **route** — a path prefix a space serves                          | the space's own `route` field, e.g. `http_server::[route=>[/mcp => mcp_mtron]]`               |

`big()` / `small()` covers the first three: a primordial uri helper at metatron's own level, for humans. A space's
`route` is **not** part of it — a space routes the addresses it serves, on its own behalf.

And a **rewrite** is none of these: it is the compiler's code-transform rule (`instSet.rewrites()`), a different word
for
a different thing. When in doubt: a rewrite changes *code*, a redirect changes *what a name means*.

### the words, one line each

The vocabulary above is small and every term is load-bearing, so the confusions are specific. These are the ones that
have actually cost someone an afternoon.

**addresses**

| term            | means                                                                                                                                                                    |
|-----------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `vid`           | where a value lives (`nat::29@/usr/marko/age` → the vid is `/usr/marko/age`)                                                                                             |
| `tid`           | the type constraining it (the same value's tid is `int`)                                                                                                                 |
| `origin`        | a service's full address: `scheme://host:port`. The unit peers are keyed by and dialed at                                                                                |
| `authority`     | `host:port` — an origin without the scheme. `hasAuthority()` demands **both** host and port                                                                              |
| `host`          | the host alone. The wire's gate: an address with a host is *someone else's to answer* (`Network.read`). An empty authority (`file:///a`, printed with its `//`) has none |
| `isPrefixed()`  | scheme, no host — the vocabulary's slot (`math:cos`), and an empty authority (`file:///a`)                                                                               |
| `isAddressed()` | just `hasHost()` — says nothing about ports or schemes                                                                                                                   |
| `isHosted()`    | host, **no scheme, no port** — the network name slot (`//ginger/a`)                                                                                                      |
| `noobj`         | the empty answer. A read that matches nothing returns it; a write of it is the universal close                                                                           |

**reach and knowledge**

| term               | means                                                                                                                                                      |
|--------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `roster`           | what the system **knows**: `machine/<host>/<protocol>/<transport> => uri{+}` and the `discover` protocols that fill it; connectionless, shared at the root |
| `peer`             | what this machine has **dialed**: one member per surface, keyed by the dial's path                                                                         |
| `listener`         | what it **answers on**: the sockets it serves; mDNS announces their mtron routes                                                                           |
| `prefix` (network) | what you **call** it: `<label> => origin`, one listing at the root                                                                                         |
| reach              | dialed peers — per frame, retractable, **not** inherited                                                                                                   |
| denotation         | what a spelling means — machine-global, inherited, never scoped                                                                                            |

**structure and process**

| term               | means                                                                                                                                               |
|--------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------|
| `space`            | a subset of the graph one address pattern serves (`memspace::[pattern=>/usr/#]`)                                                                    |
| `route`            | a space's own path→target table, applied when **it** serves a read or write                                                                         |
| `mount` / `import` | making a space or an instruction set available (`InstSet.mount`, `@vid` writes)                                                                     |
| `frame`            | a child machine: `push`/`pop` are the call stack, `move` chooses a machine without closing one                                                      |
| `redirect`         | a small uri's big uri, `big()`/`small()`. Exposed at `*<::instset/redirect>`, a small uri's big uris, rewritable deliberately; the one it resolves to is `*<::instset/precedence>`'s choice; its version counter at `*<::instset/redirect_version>` |
| `prefix` (isa)     | a vocabulary's short scheme, bound by the import that mounted it                                                                                    |
| `rewrite`          | a **compiler** rule over code. Not a name, not an address — it transforms programs                                                                  |

The rule of thumb: an address is *declared* (a prefix, a name, a route's key), a redirect is *derived* from what was
mounted, and a rewrite is *code*.

---

## 2. poly types

### lst::T (`[,]` — ordered, indexable)

```mtron
mtron> [1, 2, 3]             [-- lst of 3 int::T --]
==>[1,2,3]
mtron> [1, [2, 3]]           [-- nested lst --]
==>[1,[2,3]]
mtron> [,]                   [-- empty lst --]
==>[,]
mtron> [1,2,3]>>0
==>1
mtron> [1,2,3]==[?>1 => +2]  [-- select with rec::T for predicate keys --]
==>[noobj,noobj,5]
mtron> [1,2,3] * [4,5,6]     [-- the product concatenates: one timeline after another --]
==>[1,2,3,4,5,6]
mtron> [a,b,c] + [a,d,c]     [-- the sum branches, the shared prefix and suffix factored out --]
==>[a,{b,d},c]
mtron> [a,{b,d},c]-<         [-- split expands the sum into its monomials, one lst per word --]
==>[a,b,c]
==>[a,d,c]
mtron> [a,{b,d},c]-<.sum()   [-- and sum collects them back into the one lst --]
==>[a,{b,d},c]
mtron> [1,{2,5},3] =o= [_,2,_]  [-- the Hadamard product: words meet position by position, a value by equality --]
==>[1,2,3]
mtron> [1,2,3] =o= [_,_]        [-- the lengths must agree, so no word survives: the zero --]
==>[noobj]
mtron> [1,2,3] =o= [_,{*}_]     [-- a run of keeps stretches to fit, and [{*}_] is the one --]
==>[1,2,3]
mtron> [1,2]{2}              [-- a span after the brackets is a power: the lst repeated --]
==>[1,2,1,2]
mtron> [1,2,3]{-1}           [-- a negative span is the converse: the slots reversed --]
==>[3,2,1]
mtron> [a,b,a,c].cycle()     [-- how often [0] comes back in the word --]
==>1
```
### rec::T (`[key=>val, ...]` — unordered, keyed)

```mtron
mtron> [name=>'marko', age=>29]
==>[name=>'marko',age=>29]
mtron> [1=>2, 2=>3, 3=>4]
==>[1=>2,2=>3,3=>4]
mtron> [a=>1,b=>2]>>a
==>1
mtron> [a=>1,b=>[c=>2,d=>[e=>4]]]>>a/b
mtron> [a=>1,b=>[c=>2,d=>[e=>4]]]>>a/b/d
mtron> [a=>1,b=>[c=>2,d=>[e=>4]]]>>a/b/d/e
mtron> [a=>b,b=>c]{2}                [-- a span after the brackets is a power of the walk join: two hops --]
==>[a=>[b=>c]]
mtron> [a=>b,b=>c]{-1}               [-- a negative span is the converse: each walk reversed --]
==>[b=>a,c=>b]
mtron> [a=>b,b=>c]{+}                [-- a range is the sum of its powers: {+} is the transitive closure --]
==>[a=>{b,[b=>c]},b=>c]
mtron> [a=>{{2}b,c}].meet([a=>{b,d}])  [-- the lattice of walks: meet keeps the walks both hold, at the lesser mass --]
==>[a=>b]
mtron> [a=>{{2}b,c}].join([a=>{b,d}])  [-- join keeps the walks either holds, at the greater mass --]
==>[a=>{{2}b,c,d}]
mtron> [a=>[b=>1,c=>2]] =o= [a=>[b=>_]]  [-- the Hadamard product: entry by entry, key with key and value with value --]
==>[a=>[b=>1]]
mtron> [a=>1] =o= [#=>1]               [-- two uris meet where either tests the other, keeping the more specific --]
==>[a=>1]
mtron> [a=>{2}1] =o= [a=>{3}1]         [-- the points multiply --]
==>[a=>{6}1]
mtron> [a=>1,b=>2] =o= [_=>_]          [-- [_=>_] is the one --]
==>[a=>1,b=>2]
mtron> [a=>[b=>c]].rot(1)             [-- c moves to the front of the path --]
==>[c=>[a=>b]]
mtron> [a=>b].shuffle([x=>y])         [-- all six orders with a before b and x before y --]
==>[a=>[b=>[x=>y],x=>[b=>y,y=>b]],
    x=>[a=>[b=>y,y=>b],y=>[a=>b]]]
mtron> [a=>a].shuffle([a=>a])         [-- the six equal paths add --]
==>[a=>[a=>[a=>{6}a]]]
mtron> [a=>b,b=>a].cycle()             [-- no walk comes back to its key --]
==>0
mtron> [a=>b,b=>a]{2}.cycle()          [-- two hops: a=>b=>a and b=>a=>b each come back once --]
==>2
```
A span after a read binds to its address: `*hops{-1}` reads `*(hops{-1})`, the stored rec unchanged. To raise a
stored rec to a power, put the span on multiplication. A range there emits each power as its own rec, where a range
on a literal sums the powers into one.

<div hidden class="expected-failure-6"></div>

```mtron
mtron> hops -> [a=>b,b=>c]
==>[a=>b,b=>c]
mtron> *hops{-1}                       [-- the stored rec, unchanged: the span binds to the address hops --]
==>[a=>b,b=>c]
mtron> (*hops){-1}             [-- does not parse: put the span on the instruction --]
==>fail::[error at line 1, col 8:
     (*hops){-1}             [-- does not parse: put...
            ^
     expected an obj]
mtron> [#=>a].{2}mult(*hops)           [-- two hops from a --]
==>[<#>=>[a=>[b=>c]]]
mtron> [#=>a].{1,2}mult(*hops)         [-- one rec per power --]
==>[<#>=>[a=>b]]
==>[<#>=>[a=>[b=>c]]]
mtron> [a=>b,b=>c]{1,2}                [-- a literal's range: the powers summed in one rec --]
==>[a=>{b,[b=>c]},b=>c]
```
### fibered rec::T (`rec[a,b]::T` — a bundle and its fibers)

A declaration's bracket names the slots that may be **fibers**, and a value's bracket the ones that are: written
without one, a value fibers every slot its declaration names, and with `[,]` none. A fiber's type is the one the
declaration's shape gives its slot. A call about a fiber's type runs on every fiber it is about and
answers the bundle with those fibers moved (the lift). A call that changes a fiber's type answers the fibers' results
instead (the projection). A call about the bundle itself, such as `>>`, a typer or the bundle's own name, runs on the
bundle alone, and a key it asks of the bundle is asked of the fibers too: `>>hp` reads `>>{hp,a/hp,b/hp}`, and `>>=`
writes there. The compiler types what a lift answers on a bundle (`hurt` on a duo answers a duo), so the call after
it resolves against the duo. A slot takes coefficients, `{point}slot{span}`: `{0}` switches it off, and a span walks
its path's powers, so `node[next{+}]` reads every node of a list. The rules are in
[type-system-mtron.md](type-system-mtron.md), under "a fiber's keys are the bundle's", "a slot's coefficients" and
"lifting".

```mtron
a duo of ninjas: the brackets name the slots a and b, the shape types them
mtron> ninja -> rec::T[?[hp=>int::T,weapon=>uri::T]]@ninja
==>rec::T[?[hp=>int::T,weapon=>uri::T]]@ninja
mtron> duo -> rec[a,b]::T[?[a=>ninja::T,b=>ninja::T]]@duo
==>rec[a,b]::T[?[a=>ninja::T,
                 b=>ninja::T]]@duo
mtron> |inst?ninja<=ninja(x=>int::T){ >>= [hp=> - *x] }@hurt
==>inst?ninja<=ninja(x=>int::T){update([hp=>minus(*x)])}
mtron> |inst?ninja{?}<=ninja(){ is(>>hp.gt(60)) }@slay
==>inst?ninja{?}<=ninja(){is(rshift(hp).gt(60))}
mtron> team -> duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],b=>ninja::[hp=>50,weapon=>sai]]@team
==>duo[a,b]::[a=>ninja::[hp=>100,weapon=>uzi],
              b=>ninja::[hp=>50,weapon=>sai]]@team
mtron> *team>>hp                       [-- a key asked of the duo is asked of its fibers --]
==>100
==>50
mtron> *team>>hp/                      [-- a branch uri answers the paths that hold it --]
==>a/hp=>100
==>b/hp=>50
mtron> *team.hurt(2)                   [-- the lift: both ninjas move, and the duo answers --]
==>duo[a,b]::[a=>ninja::[hp=>98,weapon=>uzi],
              b=>ninja::[hp=>48,weapon=>sai]]
mtron> *team.hurt(2)>>b>>hp            [-- >> comes down to a fiber --]
==>48
mtron> *team.hurt?ninja<=(2)           [-- a written range that is not the bundle's projects to the ninjas --]
==>ninja::[hp=>98,weapon=>uzi]
==>ninja::[hp=>48,weapon=>sai]
mtron> *team.{3}hurt(2)>>b>>hp         [-- a span runs the lift three times, the fibers in lockstep --]
==>44
mtron> *team.hurt{3}(2).count()        [-- a point copies the lift: three duos, each hurt once --]
==>3
mtron> *team.slay().count()            [-- a lifted filter is a conjunction: b falls, so no duo --]
==>0
mtron> *team.hurt(-20).slay()>>b>>hp   [-- both ninjas pass, and the duo comes back --]
==>70
```
### rel::T (relation) — key/value pair

```mtron
mtron> name=>'marko'
==>name=>'marko'
mtron> int::T=>str::T             [-- a type binds tighter than =>: a relation of types --]
==>int::T=>str::T
mtron> (int::T=>str::T).dom()     [-- its domain is the type int::T --]
==>int::T
mtron> ({2}a=>b).rng()            [-- b: a count before a bare relation is its domain's, two a's related to b --]
==>b
mtron> {2}(a=>b)                  [-- a relation's own point and type stand before its parentheses --]
==>{2}(a=>b)
mtron> (a=>b){0}                  [-- the arrow a=>b with span zero on its type --]
==>(a=>b){0}
mtron> name=>'marko'=>age=>29
==>name=>('marko'=>(age=>29))
mtron> name=>'marko'=>age=>29.>>.>>.>>
==>29
mtron> a=>(b=>(c=>b))             [-- a chain: the tail a, then b, c and b --]
==>a=>(b=>(c=>b))
mtron> (a=>(b=>(c=>b))).cycle()   [-- the tail a never comes back --]
==>0
mtron> (a=>(b=>(c=>b))).conv()    [-- the converse runs back, every nested rel conversed --]
==>((b=>c)=>b)=>a
mtron> (a=>(b=>(c=>b))).conv().cycle()   [-- the converse's tail b comes back once --]
==>1
mtron> (a=>b=>c).reassoc()              [-- rotate the outer relation to expose c as the range --]
==>(a=>b)=>c
mtron> (a=>b=>c=>d).reassoc(rng)        [-- rotate inside the range --]
==>a=>((b=>c)=>d)
mtron> (a=>b=>c=>d).reassoc(rng).{-1}reassoc(rng)  [-- reverse the rotation at the same path --]
==>a=>(b=>(c=>d))
mtron> (a=>{b,c}) =o= (_=>c)      [-- the Hadamard product: end by end, a stream end member by member --]
==>a=>c
mtron> (a=>b) =o= (a=>c)          [-- two different arrows multiply to the zero --]
mtron> (1=>5) =o= (_=>is(gt(3)))  [-- code keeps a value for which it returns something --]
==>1=>5
mtron> (1=>5) =o= (_=>_)          [-- (_=>_) is the one --]
==>1=>5
```
`reassoc(path)` uses `dom` and `rng` to select the relation to rotate. The default path selects the outer relation.
Each rebuilt relation is an unaddressed `rel::T`. The three parts it rearranges keep their types, addresses, and counts.

### objs (`{,}` — unordered, streamed and bulked)

```mtron
mtron> {1,2,3}                                  [-- equivalent to {2,1,3} (unordered) --]
==>1
==>2
==>3
mtron> {1,2,3}.isa({1,2,3})                     [-- wrong assumption: checks 1, then 2, then 3 against isa arg --]
mtron> {1,2,3}.isa?int{*}<=int{*}({1,2,3})      [-- isa now a barrier and checks stream against stream --]
mtron> {1,2,3}.isa?int{*}<=int{*}({3,1,2})      [-- streams are unordered --]
mtron> {3,1,2,3}.isa?int{*}<=int{*}({1,{2}3,2}) [-- coefficients accounted for --]
```
---

## 3. coefficients (count/multiplicity)

Every obj has a coefficient. An omitted span or point is 1. The table shows every placement with span 2 and point 3:

| Written on              | Neither       | Span only        | Point only       | Both                |
|-------------------------|---------------|------------------|------------------|---------------------|
| Instruction             | `plus(1)`     | `{2}plus(1)`     | `plus{3}(1)`     | `{2}plus{3}(1)`     |
| Type as a predicate     | `int::T`      | `{2}int::T`      | `int{3}::T`      | `{2}int{3}::T`      |
| Value                   | `5`           | `5{2}`           | `{3}5`           | `{3}5{2}`           |
| Entry in a bracket type | `lst[int]::T` | `lst[int{2}]::T` | `lst[{3}int]::T` | `lst[{3}int{2}]::T` |

An instruction span repeats the step in sequence, and its point counts copies of the entire run. A type used as a
predicate follows instruction placement. On a value or a bracket entry, the prefix counts copies at one slot and the
suffix gives the extent in slots. A value's point is shorthand: `{n}obj` stands for `type{n}::obj`.

```mtron
mtron> 3                                        [-- coefficient {1} (default) --]
==>3
mtron> {0}3                                     [-- equivalent to noobj (0 3s) --]
mtron> int{5}::3                                [-- coefficient {5} represents 5 3s --]
==>{5}3
mtron> {5}3                                     [-- shorthand for the previous example (5 3s) --]
==>{5}3
mtron> {1,2,3}.sum{2}()                         [-- two parallel sums yields {2}6 --]
==>{2}6
mtron> {1,2,3}.sum{2}().sum()                   [-- {2}6 merged by sum is 12 --]
==>12
mtron> 1.{2}plus{3}(1)                          [-- {3}3: the span runs plus twice, the point copies the run --]
==>{3}3
mtron> [{3}5{2}]                                [-- the prefix copies at one slot, the suffix lays two slots --]
==>[{3}5,{3}5]
mtron> [5,5].isa(lst[int{2}]::T)                [-- a span on a bracket entry lays two slots --]
==>[5,5]
```
Coefficients propagate through arithmetic and affect count, sum, repeat:

```mtron
mtron> {1,2,3}.count()               [-- 3  (sum of coefficients) --]
==>3
mtron> {1,2,{10}3}.count()           [-- 12  (sum of coefficients) --]
==>12
mtron> int{50}::10.mult(10)          [-- int{50}::100 (coefficient account for) --]
==>{50}100
mtron> {int{2}::1,int{3}::2}.sum()   [-- int::8 (coefficients account for) --]
==>8
mtron> {3}'a'.sum()                  [-- 'aaa' (each copy is summed) --]
==>'aaa'
```
An open upper bound (`{*}`, `{+}`, `{n,}`) has no last copy. An open span stops where its step changes nothing, and
what it stopped on repeats without end, `{+}`. A reducer over an endless member refuses ("stream runs to infinity and
does not converge"), unless that member changes nothing: a zero in a sum, a one in a product. A mean tends to its
endless members, which weigh alike.

```mtron
mtron> {1,2,3}.{*}sum()              [-- {1,2,3,{+}6}: 6 repeats without end --]
==>1
==>2
==>3
==>{+}6
mtron> {*}0.sum()                    [-- 0: a zero adds nothing, however many copies --]
==>0
mtron> {+}1.prod()                   [-- 1: a one multiplies nothing --]
==>1
mtron> {1,2,35,{*}10}.mean()         [-- 10.0: the endless member outweighs the rest --]
==>fail::[inst apply failure: stream runs to infinity and does not converge (at /m/inst/count[,])]
```
---

## 4. Arithmetic & Logic

```mtron
mtron> 1.plus(2)                      [-- 3 --]
==>3
mtron> 1.plus(_)                      [-- 2  (underscore is the identity function = lhs) --]
==>2
mtron> 1 + 2                          [-- sugar sytnax for previous --]
==>3
mtron> {1,2,3}.plus(2)                [-- {3,4,5} (applied to each obj in the stream) --]
==>5
==>3
==>4
mtron> {1,2,3}.mult(10)               [-- {10,20,30} --]
==>30
==>10
==>20
mtron> {1,2,3} * 10                   [-- sugar syntax for previous --]
==>30
==>10
==>20
mtron> 1.plus(1.plus(1))              [-- 3 (nested) --]
==>3
mtron> {1,2,3,4}.prod()               [-- 24 --]
==>24
mtron> {(p=>q),(q=>r),(r=>s)}.prod()  [-- p=>s (compose the rels in stream order) --]
==>p=>s
mtron> {(q=>r),(p=>q)}.prod()         [-- the zero when the arrows do not meet --]
mtron> {(josh=>lop),{-1}created::(lop=>marko)}.prod?rel{-1,1}<=rel{**}()  [-- josh=>marko --]
==>josh=>marko
mtron> {1,2,3}.sum()                  [-- 6 --]
==>6
mtron> {1,2,3,4,5}.reduce(|plus(0))   [-- 15 (| necessary to block evaluation) --]
==>15
```
**lhs arguments** `_` (underscore) is the identity function — returns the unmodified lhs:

```mtron
mtron> 1.plus(_)                   [-- 2 --]
==>2
mtron> {1,2,3}.map(_).plus(2)      [-- {3,4,5} --]
==>5
==>3
==>4
```
**compound ops:** `inst?rng<=dom(args){body}` for inline insts (lambdas):

```mtron
mtron> {1,2,3}.inst?int<=int(a=>plus(2)){ plus(*a) }      [-- {4,8,18} --]
==>4
==>6
==>8
mtron> {1,2,3}.(a=>+2){ +*a }                             [-- sugar syntax for the above --]
==>4
==>6
==>8
mtron> {1,2,3}.inst?int<=int(plus(2)@a){ plus(*a) }       [-- an argument named by its own vid is read by that name --]
==>4
==>6
==>8
```
A call that names every argument with `@name` keys the body's argument frame by those names, so `(plus(2)@a)` reads
as `(a=>plus(2))` does. The instruction's own arguments stay positional.

A body reads its call by two names: `*lhs` is the obj it applies to, and `*args` its arguments as computed, a lst for
an ordered call and a rec for a keyed one. A positional argument is read by its index, `*0`. Any obj can key a keyed
call's arguments. Parenthesize a relation to make the whole relation the key: unwrapped, `a=>b=>c` is the key `a`
with the value `b=>c`.

```mtron
mtron> 5.inst(x=>3){ *lhs + *x }            [-- 8 --]
==>8
mtron> 5.inst(10,20){ *args }               [-- [10,20]  (ordered arguments are a lst) --]
==>[10,20]
mtron> 5.inst(x=>3){ *args }                [-- [x=>3]   (keyed arguments a rec) --]
==>[x=>3]
mtron> 5.inst({2}int::T){ *0 + *1 }         [-- 10       (a span lays two positions, each bound to the lhs) --]
==>10
mtron> 5.inst((a=>b)=>c){ *args>>(a=>b) }   [-- c        (a parenthesized relation keys as a whole) --]
==>c
mtron> 5.inst(a=>b=>c){ *args>>a }          [-- b=>c     (unwrapped, the key is a) --]
==>b=>c
```
An instruction stored at an address is defined the same way, `inst(args){body}@name` or `(args){body}@name`: its tid is
`inst` and its vid the name. Its signature is a contract. A bare type admits what it admits and refuses the rest with a
type error, where `?type` filters to nothing; a slot the call leaves empty is filled by the lhs, and a `{?}` slot may
stay empty. Positional slots are laid against the call, a range span taking between its bounds:

<div hidden class="expected-failure-6 expected-failure-12"></div>

```mtron
mtron> (x=>int::T){ *x + 2 }@bump; 10.bump(5)                  [-- 7 --]
==>7
mtron> (x=>int::T){ *x + 2 }@bump; 10.bump()                   [-- 12       (an empty slot is the lhs) --]
==>12
mtron> (x=>int::T){ *x + 2 }@bump; 10.bump('five')     [-- a type error: 'five' is not an int --]
==>fail::['five' is not a int::T (x)]@::proc/fail/4
mtron> (x=>?int::T){ *args }@bump; 10.bump('five')             [-- [=>]     (?int::T filters to nothing) --]
==>[=>]
mtron> inst({0,2}int::T){ *args }@pair; 5.pair(1)              [-- [1] --]
==>[1]
mtron> inst({0,2}int::T){ *args }@pair; 5.pair(1,2,3)  [-- an arity error: at most two --]
==>fail::[pair takes at most 2 args, given 3]@::proc/fail/9
```
An instruction made of instructions is pure when they all are, so its purity is deduced, never declared. The laws its
code cannot state are written on its tid, `inst?law=[involution](…){…}`.

### Boolean logic

With a code argument, `isa` keeps its input when the code answers on that input: `5.?(plus(1))` gives `5`. A rec
argument matches the entries it names: `[a=>1,b=>2].?([a=>int::T])` keeps the whole record. Use `eq` to compare
computed values.

```mtron
mtron> 3.is(gt(2))                        [-- 3  (filters: passes lhs through if true, noobj if false) --]
==>3
mtron> 3.is(eq(3))                        [-- 3  (filter based on equality) --]
==>3
mtron> 3.isa(3)                           [-- 3  (filter based on value-value testing) --]
==>3
mtron> 3.isa(int::T)                      [-- 3  (filter based on value-type testing) --]
==>3
mtron> 3.is(true)                         [-- 3 --]
==>3
mtron> {1,2,3,4,5}.is(gt(2))              [-- {3,4,5} --]
==>3
==>4
==>5
mtron> {1,2,3,4,5}.is(and(gt(2),lt(5)))   [-- {3,4} --]
==>3
==>4
mtron> {1,2,3,4,5}.?>2.?<5                [-- {3,4} (using sugar'd syntax)--]
==>3
==>4
mtron> 1.and(gt(2),lt(5))                 [-- false --]
==>false
mtron> 5.?(plus(1))                       [-- 5  (a code argument: plus(1) answers on 5) --]
==>5
mtron> [a=>1,b=>2].?([a=>int::T])         [-- [a=>1,b=>2]  (a rec argument matches the entries it names) --]
==>[a=>1,b=>2]
mtron> 5.is(eq(4.plus(1)))                [-- 5  (eq compares computed values) --]
==>5
```
### Derivative by a prefix

`P ∂ v` reads as “the remainder of P after v.” For a word, remove v at the beginning.
For a polynomial, apply this to each matching word, multiply its point by the prefix's point,
and sum the suffixes. A full word match contributes the empty word. A miss contributes zero.
Lists use `[,]` and `[noobj]` for these two answers, relative data words use `<>` and `<noobj>`, and
strings and bytes return the empty sequence or no result. Each string or byte sequence supplies one word under
concatenation.

A URI prefix selects the components it names. A data prefix consumes leading data segments with the
location carried along. A location prefix consumes leading stops and retains the remaining
address as seen from that location. For example, `<//h/a/b> ∂ a` yields `//h/b`, while
`<//h/a/b> ∂ <//h>` yields `/a/b`. A mixed prefix consumes both components in one call. A mismatch in either contributes
zero.
A query consumes matching key/value entries in any order. A bare query flag matches the same flag.
A bracketed poly consumes its leading parameter positions in order, including repeated positions.
A missing entry, a different value, or a different leading position contributes zero.

A list of URI prefixes acts on the URI from left to right. The empty list is the identity.
The second monoid action in `*uri?decq` names the list multiplication monoid, whose product
concatenates the steps. Thus `P.deriv(S.mult(T))` equals `P.deriv(S).deriv(T)`.

On rel walks, `deriv` consumes matching vertices and arrow types from the start of each walk. The last
vertex of the prefix starts the residual walk. A full match contributes the path ring's unit
`id()=>id()`. A miss contributes rel zero. Prefix points multiply the walk's point, and a list of
prefixes acts from left to right.

```mtron
mtron> (p=>q=>r).deriv((p=>q))                    [-- q=>r --]
==>q=>r
mtron> (p=>q).deriv((p=>q))                       [-- the rel unit --]
==>id?A<=A()=>id?A<=A()
mtron> (p=>q).deriv((x=>q))                       [-- rel zero --]
mtron> (p=>q=>r=>s).deriv([(p=>q),(q=>r)])       [-- r=>s --]
==>r=>s
```
On a rec, `deriv` compares the stored vertices of each path with each prefix. A nested record in a value
continues the path. A record key stays a single vertex. Instructions stay
unevaluated. The last matched vertex starts the residual path. A complete match contributes
`[_=>_]` and a miss contributes `[=>]`. The point coefficients multiply and equal residual paths add.

```mtron
mtron> [a=>[b=>{c,d}]].deriv([a=>b])         [-- both paths continue from b --]
==>[b=>{c,d}]
mtron> [a=>b].deriv([a=>b])                  [-- the empty path --]
==>[id()=>id()]
mtron> [a=>[b=>[c=>d]]].deriv([[a=>b],[b=>c]])  [-- consume two prefixes in order --]
==>[c=>d]
```
On `lst::T`, the same action consumes leading letters under list concatenation.
For relative data words made of ordinary segments, differentiation commutes with conversion. Differentiating `a/b/c` by
`a/b`
and converting to a list gives `[c]`, just as `[a,b,c].deriv([a,b])` does.
An fURI can also select a component inside a word, while a list prefix starts at the first letter.

A rooted data path retains its root. For example, `</x> ∂ </x>` yields `/` and
`</a>.mult(b).deriv(</a>)` yields `/b`. A trailing slash contributes an extra empty
letter on conversion to a list, while URI differentiation compares data segments.
Conversion also drops bracketed parameters, so `<x[int]> ∂ <x[str]>` misses even
though the converted lists match.

The word laws below apply to list words and to relative URI data words with ordinary
segments, without directory markers, query entries or bracketed parameters. Mixing
data and location in a URI product can move a network hop ahead of existing data.

```mtron
mtron> <//{0//{a,b},1//c}> ∂ <//0>
==><//{a,b}>
mtron> <//h/a/b> ∂ a
==>//h/b
mtron> <//h/a/b>.deriv([<//h>,a])
==>/b
mtron> <::a::b::c::/x/y> ∂ <::a::b::/x>
==>::c::/y
mtron> <a/b[int,int,str]> ∂ <[int]>
==>a/b[int,str]
mtron> <//h::a::b::/x/y[int,str]?q=red&k=blue> ∂ <//h::a::/x[int]?q=red>
==><::b::/y[str]?k=blue>
mtron> [{a,b},c] ∂ [{a,b}]
==>[{2}c]
```
For a fixed prefix v, write D(v) for the operator and ε(P) for the coefficient of the empty word.
The benchmark for these identities is a finite sum of exact words.

| Law                                                                       | Consequence                                                                                                                                                                    |
|---------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| D(v)(P + Q) = D(v)P + D(v)Q                                               | It distributes over word sums, including weighted and cancelling terms. Extending over a sum of prefixes gives linearity in the prefix as well.                                |
| D(empty) = identity, D(uv) = D(v) ∘ D(u)                                  | Consume successive letters from left to right. Composition reverses the written order of the prefix operators.                                                                 |
| D(a)(PQ) = (D(a)P)Q + ε(P)D(a)Q                                           | For a single letter a, a match enters Q only through the empty term of P. For multiple letters sum over all splits of the prefix across the product boundary.                  |
| D(a)(P shuffle Q) = (D(a)P) shuffle Q + P shuffle (D(a)Q)                 | The first letter of an interleaving came from one of its two inputs. This ordinary derivation law applies to the shuffle product on words, with multiplicities.                |
| D(v)(vP) = P for one unit-weight word v                                   | Prepending v is a right inverse of D(v). Prepending after differentiating projects onto the terms starting with v. Discarded terms prevent a two-sided inverse for nonempty v. |
| Reverse, take a right quotient by the reversed prefix, then reverse again | This gives the left quotient on a word carrier whose converse reverses those letters. URI converse reverses data and preserves network stops.                                  |

The transpose of D(v) on the word basis prepends v: the coefficient at w after differentiating
is the original coefficient at vw. This is the converse of the operator as a relation on words.
It is distinct from reversing the letters inside an input value. A derivative by a polynomial
can merge distinct residuals, so projection and single-prefix inversion need the unit-word hypothesis.


---

## 5. String Operations

```mtron
mtron> "goodbye".plus(" nowhere")                    [-- "goodbye nowhere" --]
==>'goodbye nowhere'
mtron> "goodbye" + " nowhere"                        [-- sugar sytnax for previous --]
==>'goodbye nowhere'
mtron> 'a b c'.split(' ')                            [-- ["a", "b", "c"] --]
==>['a','b','c']
mtron> 'a b c'-<' '                                  [-- sugar syntax for previous --]
==>['a','b','c']
mtron> {'a','b','c'}>-'-'                            [-- 'a-b-c'  (merge with separator) --]
==>'a-b-c'
mtron> 'ab3cd'.select('\d+')                         [-- ['3'] --]
==>['3']
mtron> 'ab3cd'.select('\d{2}')                       [-- [,]  (no match — empty pair) --]
==>[,]
mtron> 'abbc'>>=['a'=>'A','b{2}'=>'X']               [-- 'AXc' (update sugar syntax) --]
==>'AXc'
mtron> 'abbc'>>=['a'=>'A','b{2}'=>'X']=='[A-Z]{2,3}' [-- ['AX'] (update and select sugar syntax) --]
==>['AX']
```
---

## 6. uri dereferencing (`*` — `from()`)

`*` dereferences a uri to its referent in space:
`@` anchors a uri to its referent in space

A stored obj carries no vid: a write strips it, and a read returns a copy anchored at the address it was read at.
`*` drops that anchor, so the copy is a value; `@` keeps it, so a mutation of the copy writes back to the address.
A walk keeps the anchor: each step `>>` takes into an anchored read is anchored at its own address, so `@x>>a` is
`@x/a`, while `*x>>a` steps into a value.

```mtron
*/path/to/obj              [-- read obj at uri (detached: no vid) --]
@/path/to/obj              [-- read obj at uri (anchored: vid is the uri) --]
@/path/to/obj>>a           [-- a step of an anchored read (anchored: vid is /path/to/obj/a) --]
*local:software/           [-- its children, keyed below it --]
*</pa.th/to/o b .j>        [-- angle-bracket handles special chars --]
```

Put the query after `*` and the address in parentheses. The `hop=0` parameter on `from` reads the local shard.

```mtron
mtron> /deref-example/name -> 'Taos'
==>'Taos'
mtron> *?hop=0(/deref-example/name)     [-- 'Taos' --]
==>'Taos'
```
Inside a uri value, a point precedes the segment it counts and a span follows the segment it repeats.
For example, `<a/b/s{2}>` spells `a/b/s/s`, while `<a/b/s>{2}` spells `a/b/s/a/b/s`.
An open span such as `<a/b/+{*}/x/y>` keeps the repeated segment in the pattern.
Types and instruction signatures retain the `{span}type{point}` spelling.

A read counts as its uri counts: the copies of the uri value and an exact point on the address multiply what it
reads, and a sum's terms count by their points. A ranged point (`{?}`) is no count.

```mtron
mtron> *({2}</deref-example/name>)      [-- {2}'Taos' --]
==>{2}'Taos'
mtron> *</deref-example/{3}name>        [-- {3}'Taos' --]
==>{3}'Taos'
```
uri wildcards:

```mtron
*/path/+/obj               [-- + matches one segment --]
*/path/+/+                 [-- ++, children at depth 2 --]
*/path/#                   [-- matches all remaining segments (recursive) --]
*</path/+{*}/obj>          [-- obj at zero or more levels below /path --]
```

A space tries the zero-length arm first. Writing to `</path/+{*}/obj>` can therefore create `/path/obj`.
The space discovers the lengths of the longer arms by listing children under `/path` before it writes.
A level without an `obj` can still have children. The expansion ends when there are no children left to visit.

```mtron
mtron> /deref-example/tree/x/y/d -> 23
==>23
mtron> *</deref-example/tree/+{*}/d>       [-- 23 --]
==>23
mtron> </deref-example/tree/+{*}/d> -> 7
==>7
mtron> */deref-example/tree/d              [-- 7 --]
==>7
mtron> */deref-example/tree/x/y/d          [-- 7 --]
==>7
```
**uri::T** type drives URI-specific operations:

```mtron
mtron> http://abc:123/a/b/c.as(rec::T)>>scheme        [-- http --]
==>http
mtron> http://abc:123/a/b/c.as(rec::T)>>host          [-- abc --]
==>abc
mtron> http://abc:123/a/b/c.as(rec::T)>>port          [-- 123 (noobj if no port) --]
==>123
mtron> http://abc:123/a/b/c.as(rec::T)>>authority     [-- abc:123 --]
==>abc:123
mtron> http://abc:123/a/b/c.as(rec::T)>>{schema,path} [-- {http,/a/b/c} --]
==>[<>,a,b,c]
```
objs anchored to their address are specified with `@`.

```mtron
mtron> [a=>1]@a                 [-- rec anchored at uri myVid --]
==>[a=>1]@a
mtron> [1,2,3,4]@b              [-- lst anchored at *a --]
==>[1,2,3,4]@b
mtron> *a + [b=>2]
==>[a=>1,b=>2]
mtron> *a
==>[a=>1]
mtron> @b * [5,6]
==>[1,2,3,4,5,6]@b
mtron> *b
==>[1,2,3,4,5,6]
```
---

## 7. type casting (`as(type::T)`)

```mtron
mtron> 1.as(str::T)              [-- '1' --]
==>'1'
mtron> 1.0.as(int::T)            [-- 1 --]
==>1
mtron> "abc".as(bytes::T)        [-- 0x616263 --]
==>0x616263
mtron> "/a/b/c".as(uri::T)       [-- /a/b/c --]
==>/a/b/c
mtron> true.as(int::T)           [-- 1 --]
==>1
mtron> [a=>1,b=>2].as(lst::T)    [-- [(0=>(a=>1)),(1=>(b=>2))] --]
==>[0=>a=>1,1=>b=>2]
mtron> [a,b].as(rec::T)          [-- [0=>a,1=>b] --]
==>[0=>a,1=>b]
```
Custom types, created with `tid::T[predicate][constructor]@vid` (see the *type system* doc):

<div hidden class="expected-failure-5"></div>

```mtron
mtron> int::T[is(gt(0))]@posint     [-- a new type: positive integers --]
mtron> posint::2                    [-- posint::2  (admitted: the predicate lets it through) --]
==>posint::2
mtron> posint::-1           [-- refused: a predicate-only type has no constructor to rescue the value --]
==>fail::[error at line 1, col 1: -1 is not a int::T[/m/inst/is(/m/inst/gt(0))]@posint
   	while constructing: posint::-1]
```
---

## 8. mapping & filtering

```mtron
mtron> {1,2,3,4}.map(+2)                [-- {3,4,5,6} --]
==>5
==>3
==>6
==>4
mtron> {1,2,3,4}.map(_).plus(2)         [-- same --]
==>5
==>3
==>6
==>4
mtron> {1,2,3,4}.map(map(+2))           [-- nested --]
==>5
==>3
==>6
==>4
mtron> {1,2,3}.is(gt(1))                [-- {2,3}  (filter: keep the members the predicate admits) --]
==>3
==>2
```
### select (structural projection)

```mtron
mtron> [a=>1,b=>2,c=>3].select([_=>_])                            [-- [a=>1,b=>2,c=>3] --]
==>[a=>1,b=>2,c=>3]
mtron> [a=>1,b=>2,c=>3]==[_=>_]                                   [-- syntax sugar for above --]
==>[a=>1,b=>2,c=>3]
mtron> [a=>1,b=>2,c=>3]==[a=>_]                                   [-- [a=>1] --]
==>[a=>1]
mtron> [a=>1,b=>2,c=>3]==[a=>+10]                                 [-- [a=>11] --]
==>[a=>11]
mtron> {[a=>1],[a=>2],[a=>3]}==[a=>?>=2.+10]                      [-- {[a=>12],[a=>13]} --]
==>[a=>12]
==>[a=>13]
mtron> [1,2,3]==[_,plus(5),_]                                     [-- [1,7,3] --]
==>[1,7,3]
```
A uri selects with a lst of slots, a mask, one slot per data segment: `_` keeps a segment, a uri replaces it (`<>`
deletes it, `x/y` inserts), a value replaces it with the text it prints (`''` deletes it), `?(u)` keeps what the
segment shares with `u`, and code computes it, an int answer being a segment. The location (the scheme, the authority,
the hops, the machine, the root) and the query ride along, and the
positions present in both survive. The select is linear: a branched position keeps its mass, a sum of uris selects as
its terms do and a sum of masks as its words do. uri declares it as the action of its `action_theory` (see the
category graph's theories), the mask `[{*}_]` its one:

```mtron
mtron> a/b/c ==[_,<>,_]                                       [-- a/c --]
==>a/c
mtron> /bodies/jupiter/moons/io ==[_,saturn,_,titan]          [-- /bodies/saturn/moons/titan (the root rides along) --]
==>/bodies/saturn/moons/titan
mtron> <//jupiter//io::lander::/quakes/today> ==[_,yesterday] [-- the route rides along --]
==><//jupiter//io::lander::/quakes/yesterday>
mtron> a/b/c ==[_,_]                                          [-- a/b (the positions present in both) --]
==>a/b
mtron> a/b/c ==[1,_,3]                                        [-- <1/b/3> (a value replaces with the text it prints) --]
==><1/b/3>
mtron> <a/{b,d}/c> ==[_,x,_]                                  [-- <a/x/{2}c> (a branched position keeps its mass) --]
==><a/x/{2}c>
mtron> </bodies/+/moons/+> ==[_,?(jupiter),_,_]               [-- /bodies/jupiter/moons/+ (what both share) --]
==>/bodies/jupiter/moons/+
mtron> /bodies/jupiter/moons/io ==[{*}_,mult(radius)]         [-- {*}_ keeps every segment but the last --]
==>/bodies/jupiter/moons/io/radius
mtron> /flybys/1 ==[_,plus(1)]                                [-- /flybys/2 (plus(1) reads its segment as an int) --]
==>/flybys/2
```
A list mask on a rel walks its vertices in order. A keep slot preserves the vertex, a value
replaces it, and code runs on the vertex. The empty URI `<>` deletes a position. A surviving
edge keeps its type. A shortcut across deleted vertices is a plain rel. Fewer than two surviving
vertices contribute rel zero. Each walk in a sum contributes at its point.

```mtron
mtron> (p=>q=>r).select([_,<>,_])                 [-- p=>r --]
==>p=>r
mtron> (p=>q=>r).select([_])                      [-- rel zero --]
mtron> (1=>2=>3).select([{*}_,plus(1)])           [-- 1=>2=>4 --]
==>1=>(2=>4)
```
### filtering (`?` and `is()`)

`lhs ? predicate` is the filter: it keeps the lhs when the predicate admits it and yields `noobj` when it does
not. A rec predicate matches structurally — the value's field is checked against the field's type:

```mtron
mtron> {[a=>1],[a=>2],[a=>3]}?[a=>is(gt(1))]   [-- {[a=>2],[a=>3]}  (the rec predicate matches each rec's a-field) --]
==>[a=>2]
==>[a=>3]
mtron> {[a=>1],[a=>2],[a=>3]}?[a=>is(lt(3))]   [-- {[a=>1],[a=>2]}  (the same shape admits the low fields) --]
==>[a=>1]
==>[a=>2]
```
**`isa()` is for uris, not values.** Its live row is `where?uri<=uri(rec)`: the arg is a profile over the uri's
fields, the uri is projected against it, and the uri passes through only when the projection agrees with the
original — a profile matcher, and `noobj` when the profile is contradicted:

```mtron
mtron> <//2024.12:25/09/00/00/000?tz=-0500>?isa([host=>2024.12, port=>25])  [-- the uri (the profile matches) --]
mtron> <//2024.12:25/09/00/00/000?tz=-0500>?isa([host=>2024.12, port=>26])  [-- noobj  (the port contradicts the profile) --]
```
---

## 9. grouping

```mtron
mtron> {1,2,3}.group([_=>+10])                 [-- [1=>11, 2=>12, 3=>13] --]
==>[1=>11,2=>12,3=>13]
mtron> [a=>1,b=>2,c=>3].group([_=>_])          [-- [[a=>1,b=>2,c=>3]=>[a=>1,b=>2,c=>3]] --]
==>[[a=>1,b=>2,c=>3]=>[a=>1,b=>2,c=>3]]
```
---

## 10. Merging & Splitting

### merge (`>-`)

Unwraps collections: `{1,2,3}>-`   # {1,2,3} (flattens coefficient barriers). With no argument, merge collects a
stream of uris, rels or recs into one polynomial, their sum, which split (`-<`) expands again.

```mtron
mtron> {1,2,3}>-                            [-- {1,2,3}  (the bare members, unbarriered) --]
==>1
==>2
==>3
mtron> {<x/a>,<x/b>}>-                      [-- <x/{a,b}>  (uris collect into their sum) --]
==><x/{a,b}>
mtron> {(1=>2),(1=>3),(2=>4)}>-             [-- {1=>{2,3},2=>4}  (rels collect into their sum, one rel per head) --]
==>1=>2
==>2=>4
==>1=>3
mtron> {[a=>1],[a=>2]}>-                    [-- [a=>{1,2}]  (recs collect into one rec) --]
==>[a=>1]
==>[a=>2]
mtron> {1,2}>-[3,4]                         [-- [1,2,3,4]  (the barrier joins into the existing lst) --]
==>[1,2,3,4]
mtron> {1,2,3}>-1                           [-- {1,1,2,3}  (1 is added to the stream) --]
==>{2}1
==>2
==>3
mtron> {(a=>1),(b=>2)}>-[b=>2]             [-- [a=>1, b=>{2}2]  (the incoming 2 stacks under the existing 2 as a coefficient) --]
==>[a=>1,b=>{2}2]
mtron> {(a=>c),(a=>d),(b=>c)}>-[=>]        [-- [a=>{c,d}, b=>c]  (a rec of rels gathers a domain's ranges: rec's own sum, [a=>c] + [a=>d] + [b=>c]) --]
==>[a=>c,b=>c]
==>[a=>d]
mtron> {(a=>c),(b=>c),(a=>d)}>-[#=>_]      [-- [{a,b}=>c, a=>d]  (a _/# entry lays the arrows out: _ keeps that end one obj, # gathers it) --]
==>[{a,b}=>c]
==>[a=>d]
```
### split (`-<`)

Distributes elements:

```mtron
mtron> 1-<[_,_]                            [-- [1,1]  (duplicated along the branches) --]
==>[1,1]
mtron> {1,2,3}-<[plus(1),plus(2)]          [-- {[2,3],[3,4],[4,5]}  (each member against each branch) --]
==>[2,3]
==>[3,4]
==>[4,5]
mtron> ({a,b}=>c)-<                        [-- {a=>c, b=>c}  (a rel into its arrows, the inverse of the gathering merge) --]
==>a=>c
==>b=>c
mtron> [1=>2,2=>3,3=>4]-<                  [-- {[1=>2],[2=>3],[3=>4]}  (a rec into its monomials, a rec of one arrow each) --]
==>[1=>2]
==>[2=>3]
==>[3=>4]
mtron> <x/{a,b}>-<                         [-- {<x/a>,<x/b>}  (a uri into its words) --]
==>x/a
==>x/b
```
### partition (`partition(p => {k => c, …}, …)`)

Each member goes down the first route its key admits, where a branch sends it to every lane. The args are varargs of
relations, matched as the rec algebra joins a walk (`[# => p(x)] * [k => v, …]`, the first walk kept). A relation's key
selects or guards. A selector computes (`mod(2)`, a key template `<${mod(2)}>`), keys each member once, and looks what
it
answers up in the table under it. A guard answers its member or nothing (a type, `?k`, `_`, any filter), and once it
admits a member it opens its whole table. A value admits its equal. In a table, `?` on a value admits its equal, on a
type
its instances, a guard what it holds for, and `_` everything, so `_` written last is the else. Written paths factor
their
common key, `p => ?0 => a, p => ?1 => b` is `p => {?0 => a, ?1 => b}`, and an argument that is no relation fails the
call. A selector's key is what it answers, applied once as written, never unwrapped or applied again. A selector's key
of noobj forms no relation and drops its member, and a member no route admits fails the call. A partition is a barrier:
its dom gathers the whole lhs by default, and a smaller maximum makes it a lazy
barrier (`?<=int{2}` a page, `?<=int{?}` one member at a time). A key that names a place (`//a`) runs its lane there:
see
menu entry X of the [distributed computing reference](distributed-computing-mtron.md).

```mtron
mtron> {1,2,3,4}.partition(mod(2) => {?0 => plus(10), ?1 => plus(20)})   [-- the evens down ?0, the odds down ?1 --]
==>23
==>21
==>14
==>12
mtron> {1,2,3,4}.partition(mod(2) => {?0 => sum(), ?1 => sum()})         [-- {6,4}  (each route folds its whole share) --]
==>4
==>6
mtron> {1,2,3}.partition(mod(3) => {?0 => id(), _ => plus(100)})         [-- 3 keys 0, and _ takes 1 and 2 --]
==>101
==>102
==>3
mtron> {1,2,3,4}.partition(?>2 => plus(10), _ => plus(20))               [-- a guard, then the else --]
==>21
==>22
==>13
==>14
mtron> {1,2,7}.partition(1 => plus(10), 2 => plus(20), _ => plus(100))   [-- a value admits its equal --]
==>11
==>22
==>107
```
### conditional branch: `-<|[?pred=>a, _=>b]`

```mtron
mtron> 1-<|[?>1 => +100, _=> +2]          [-- 1=>3  (1 fails ?>1, so the default branch +2 takes it) --]
==>1=>3
mtron> {1,2}-<|[?>1 => +100, _=> +2]>>    [-- 1=>3, 2=>102  (each member takes its own branch) --]
==>3
==>102
```
---

## 11. right-shift / left-shift (`>>`, `<<`)

On a poly, `>>` selects by index from a `lst`, by key from a `rec`, or follows a `rel` to its second. A `rel` at an
address goes first to the `>>` its type declares: an edge of a graph (`pgrph:E`, a relation at the graph's `E/<id>`)
reads its properties, so `@g:E/7>>weight` is the edge's weight, and a relation whose type declares none follows the
`rel` as above. On a
`rec`, `<<` selects by value through the converse. On a uri, it drops trailing segments. On an anchored read (`@`), each
step by key or index carries its own address, so `@x>>a` is `@x/a`
and a mutation through the step writes back. Pattern matches, branches (`<{a,b}>`), relation reads with a
trailing `/`, `..`, keys with queries, rel steps, and steps into graph elements answer values.

### lsts

```mtron
mtron> [1,2,[a=>3],4]>>2                  [-- [a=>3]            (by index) --]
==>[a=>3]
mtron> [1,2,[a=>3],4]>>(-2)               [-- [a=>3]            (negative indices) --]
==>[a=>3]
mtron> [1,2,[a=>3],4]>>+                  [-- {1,2,[a=>3],4}    (selectors are uris) --]
==>1
==>2
==>[a=>3]
==>4
mtron> [1,2,[a=>3],4]>><2/a>              [-- 3                  (by index, then by key) --]
==>3
```
### recs

Bare `>>` and `>>#` enumerate the values, as `rng()` does. Bare `<<` and `<<#` enumerate the keys, as `dom()` does,
each as many as the values it heads, so a key carries its row's mass.
A selector can be one object or a stream. Each selected value contributes its matching keys, so a key that matches
two selected values contributes twice. A uri selects by value, never by address: `<</m/inst` answers the keys whose
value is that path, `<</m/inst/+` the keys of the values one segment below it, and a relative path walks back
reversed.

```mtron
mtron> [a=>1,b=>2,c=>[d=>3]]>>{a,c}      [-- {1,[d=>3]} --]
==>1
==>[d=>3]
mtron> [a=>1,b=>2,c=>[d=>3]]>>#          [-- {1,2,[d=>3]} --]
==>1
==>2
==>[d=>3]
mtron> [a=>1,b=>2,c=>[d=>[e=>3]]]>>c/d/e [-- 3 --]
==>3
mtron> [a=>{1,2},b=>2]<<2                [-- {a,b} --]
==>a
==>b
mtron> [a=>{1,2},b=>2]<<{1,2}            [-- {{2}a,b} --]
==>{2}a
==>b
mtron> [a=>{1,2},b=>2]<<#                [-- {{2}a,b} --]
==>{2}a
==>b
mtron> [inst=></m/inst>,plus=></m/inst/plus>]<</m/inst    [-- inst --]
==>inst
mtron> [inst=></m/inst>,plus=></m/inst/plus>]<</m/inst/+  [-- plus --]
==>plus
mtron> [a/b=>c]<<c                       [-- b/a --]
==>b/a
```
### rels

```mtron
mtron> (1=>(2=>3))>>                      [-- (2=>3)            (the second) --]
==>2=>3
mtron> (1=>(2=>3)).dom()                  [-- 1                 (the first is the dom) --]
==>1
```
### uris

On a uri both shifts are address arithmetic, and nothing resolves: `>>` enumerates the child uris in the address space,
and `<<` drops trailing segments (a uri carries its parent in its segments).

```mtron
mtron> a/b/c <<                  [-- a/b    (drop the rightmost segment) --]
==>a/b
mtron> a/b/c << 2                [-- a --]
==>a
mtron> a/b/c << 3                [-- <>     (empty) --]
==><>
mtron> a/b/c/d << c/d            [-- a/b    (retract a matching postfix) --]
==>a/b
```
---

## 12. skip / take

```mtron
mtron> {1,2,3,4}.take(2)        [-- {1,2} --]
==>1
==>2
mtron> {1,2,3,4}.skip(2)        [-- {3,4} --]
==>3
==>4
mtron> {1,2,3,4,5}.skip(2).take(2)   [-- {3,4} --]
==>3
==>4
```
`take(n)` fires once for nonnegative `n`. A pure open span hands its runs to a forward window as it makes them.
Demand travels backward through adjacent windows. A `take` caps demand and a `skip` adds its offset to positive
demand. A zero-length window needs no input. Both of the last two expressions below need the first ten copies.
A negative bound counts from the end and requires the end of the stream.

```mtron
mtron> 0.{*}plus(1).take(5)             [-- {0,1,2,3,4} --]
==>0
==>1
==>2
==>3
==>4
mtron> 0.{*}plus(1).skip(5).take(5)     [-- {5,6,7,8,9} --]
==>5
==>6
==>7
==>8
==>9
mtron> 0.{*}plus(1).range(5,5)          [-- {5,6,7,8,9} --]
==>5
==>6
==>7
==>8
==>9
```
---

## 13. block (`|`)

Delays evaluation — wraps in a monadic barrier:

```mtron
mtron> |(plus(30)).map(20)      [-- 20   (the barrier is not evaluated by map) --]
==>20
mtron> |(plus(30)).swap(20)     [-- 50   (swap applies the barrier's lhs) --]
==>50
```
### swap (`^`)

`swap` transposes the lhs and an instruction's first argument: `x.swap(|f(y))` is `y.f(x)`, the opposite product. `^`
is that swap with the block written for you, and like `|` it takes the next element only. The argument that becomes the
lhs is emitted as the instruction's domain asks, so a stream there runs member by member, or whole for a stream domain.

```mtron
mtron> 'a'.^plus('b')           [-- 'ba'      (the opposite of 'a'.plus('b')) --]
==>'ba'
mtron> a.^mult(x)               [-- x/a --]
==>x/a
mtron> 1.^plus(2).mult(3)       [-- 9         (^ binds plus(2) alone) --]
==>9
mtron> a.^^mult(x)              [-- a/x       (an involution) --]
mtron> 1.^plus({10,20})         [-- {11,21}   (the stream is emitted) --]
==>11
==>21
mtron> 1.^range({5,6,7,8},2)    [-- {6,7}     (the args after the first stay) --]
==>6
==>7
```
---

## 14. update (`>>=`)

Modifies a value at a uri address (or on stack if not addressed):

```mtron
mtron> @xyz >>= [a=>+2]                        [-- merge: add 2 to field 'a' at xyz --]
mtron> @xyz/c/d>>=10                           [-- write 10 to path --]
mtron> [1,2]@a >>= [_,+4]                      [-- [1,6]@a  (second element +4) --]
==>[1,6]
mtron> [a=>1,b=>2] >>= [b=>none]               [-- [a=>1]  (remove field b) --]
==>[a=>1]
mtron> [q=>[tz=>1]] >>= [q/tz=>plus(1)]        [-- [q=>[tz=>2]]  (a path rule is the nested rule [q=>[tz=>plus(1)]]) --]
==>[q=>[tz=>2]]
mtron> @<people/+>.>>= [name=>"Micky Mouse"]   [-- wildcard update --]
==>[name=>'Micky Mouse',
    town=>[name=>'Santa Fe']]
==>[name=>'Micky Mouse',
    town=>[name=>'Taos']]
```
A rule at a path updates below its first key, as the nested rule it spells does. Where the first key holds no poly, the
path is added as a key of its own: `[a=>5] >>= [a/b=>6]` is `[a=>5,a/b=>6]`.

`@` means "anchor the write-back to the VID" (persist).  `*` means "anonymous copy" (no write-back):

```mtron
mtron> @a/b/c>>= +10      [-- modifies *a/b/c and writes back   --]
mtron> *a/b/c>>= +10      [-- evaluates but discards the result --]
```
---

## 15. auto-references (`!*`, `!@`)

Lazy cross-reference via the Router:

```mtron
mtron> [company=>!*db:companies/101]     [-- auto_from — resolved on access            --]
==>[company=>!*db:companies/101]
mtron> [company=>!@db:companies/101]     [-- auto_at — resolved on access, with anchor --]
==>[company=>!@db:companies/101]
```
`!*` is sugar for `auto_from(uri)`. When you `.at(company)` on the record, the Router resolves `db:companies/101` and
returns the target Obj.

Chain through auto-refs:

```mtron
mtron> *a>>x>>x           [-- follows !* chain to the final target       --]
mtron> *a>>x/x            [-- reads a field after resolving the auto-ref --]
```
---

## 16. math instruction

Embedded mathematical expressions:

```mtron
mtron> math('1+2')                           [-- 3.0   --]
==>3.0
mtron> 10.to(a).math('a^2')                  [-- 100.0 --]
==>100.0
mtron> 10.to(a).plus(10).to(b).math('a+b')   [-- 30.0  --]
==>30.0
```
---

## 17. uri path operations

```mtron
mtron> a/b/c.split(/)                     [-- [a,b,c] --]
==>[a,b,c]
mtron> {a,b,c}>-/                         [-- a/b/c --]
==>b
==>c
==>a
mtron> a/b/c.split(/).merge(/)            [-- a/b/c --]
==>a/b/c
mtron> a/b/c.split(/).merge(/).mult(<.>)  [-- a/b/c  (identity) --]
==>a/b/c
```
### Draw a factored uri

Read the diagram from left to right, choosing one lane at each fork. Three authorities and two path
alternatives give six paths. The drawing keeps the shared segments together and leaves `+` unresolved.

```mtron
mtron> import(/m/strct,strct)
...
mtron> <//{1,2,3}/a/{b,c}/+/d>.as(pipe_str::T)
==>pipe_str::"""
        ╭── 1 ──╮         ╭── b ──╮
   // ──┼── 2 ──┼── /a/ ──┤       ├── /+/d
        ╰── 3 ──╯         ╰── c ──╯
   """
mtron> <//{1,2,3}/a/{b,c}/+/d>-<
==>//1/a/b/+/d
==>//1/a/c/+/d
==>//2/a/b/+/d
==>//2/a/c/+/d
==>//3/a/b/+/d
==>//3/a/c/+/d
```
### link

`a/b ~* b/c` spells `a/b.link(b/c)`. Each uri reads the last component it defines: its `/data`, else the
`::machine::` of its last hop, else its `//host` hops. The last letter on the left meets the first on the right, and
the linked uri includes their shared letter once. A `+` at either end accepts the other letter. A mismatch, two
components, or two uris whose other parts differ return the uri zero, `<noobj>`.

```mtron
mtron> a/b ~* b/c ~* c/d          [-- a/b/c/d --]
==>a/b/c/d
mtron> a/b ~* b/c ~* d/e          [-- <noobj> --]
==><noobj>
mtron> <a/+> ~* <b/c>             [-- a/b/c --]
==>a/b/c
mtron> /a/b/c ~* /c/e/f           [-- /a/b/c/e/f --]
==>/a/b/c/e/f
mtron> /a/b/c ~* /d/e/f           [-- <noobj> --]
==><noobj>
```
A coordinator names a node by its route through the spawn tree: `//a//b` reaches the child called `//b` from `//a`.
Two routes link where the left route ends at the first hop of the right route:

```mtron
mtron> //a//b ~* //b//c           [-- //a//b//c --]
==>//a//b//c
mtron> //a//b.link(//b//c)        [-- //a//b//c --]
==>//a//b//c
mtron> //a//b ~* //x//c           [-- <noobj> --]
==><noobj>
mtron> //a//b ~* //b              [-- //a//b --]
==>//a//b
mtron> //a//a ~* //a//b           [-- //a//a//b --]
==>//a//a//b
mtron> //a//b ~* //b//c ~* //c//d [-- //a//b//c//d --]
==>//a//b//c//d
```
A machine stack links at a shared machine. A matching name in another component, a hop or a segment, never meets a
machine:

```mtron
mtron> ::a::b:: ~* ::b::c::        [-- ::a::b::c:: --]
==>::a::b::c::
mtron> ::a::b::.link(::b::c::)     [-- ::a::b::c:: --]
==>::a::b::c::
mtron> ::a::b:: ~* ::x::c::        [-- <noobj> --]
==><noobj>
mtron> ::a::a::b:: ~* ::b::c::     [-- ::a::a::b::c:: --]
==>::a::a::b::c::
mtron> //h::a::b:: ~* //h::b::c::  [-- //h::a::b::c:: --]
==>//h::a::b::c::
mtron> //a//b ~* ::b::c::          [-- <noobj> --]
==><noobj>
mtron> ::a::b:: ~* <b/c>           [-- <noobj> --]
==><noobj>
```
### shuffle (the shuffle product)

`u.shuffle(v)` sums every interleaving of the two uris' data, each keeping the order of its own segments. It is a
second product over the path ring's sum, declared beside `mult`'s ring as `shuffle_ring`: it commutes and associates,
`<>` is its one, and it is bilinear. The concatenation `a/b` is one interleaving of `a` and `b`, and `b/a` the other.
The data interleaves at one place: a uri at no place (none, or the root alone) takes the other's, the root and the
branch marker are kept if either has one, and two places (two hosts, two machines, two queries) interleave nothing:

```mtron
mtron> <a>.shuffle(<b>)                   [-- both orders --]
==><{a/b,b/a}>
mtron> <a/b>.shuffle(<c>)                 [-- three words, a before b in each --]
==><{a/b/c,a/c/b,c/a/b}>
mtron> <a>.shuffle(<a>)                   [-- two interleavings spell a/a, so it counts twice --]
==><a/{2}a>
mtron> <b>.shuffle(</a>)                  [-- the root is kept --]
==></{a/b,b/a}>
mtron> <//0/a>.shuffle(<//1/b>)           [-- two places interleave nothing: the zero --]
==><noobj>
```
Two uris with no data interleave their `//host` hops, each keeping the order of its own hops. Two distinct peers give
both directed edges between them. The routes share one place, their scheme and query, which a bare side takes, and a
route keeps its own root, while a lone root (`/`) adds none, as `//a/` reads `//a`. A route and a uri with data
interleave nothing, and neither do two machine stacks, whose order is the stack's:

```mtron
mtron> <//a>.shuffle(<//b>)               [-- both directed edges --]
==><{//a//b,//b//a}>
mtron> <//a//b>.shuffle(<//c//d>)         [-- six routes, a before b and c before d in each --]
==><{//a//b//c//d,//a//c//b//d,//a//c//d//b,//c//a//b//d,//c//a//d//b,//c//d//a//b}>
mtron> <//a>.shuffle(<//a>)               [-- two interleavings spell //a//a, so it counts twice --]
==><//a//a{2}>
mtron> <ws://localhost>.shuffle(<//www.com>)  [-- the bare side takes the scheme --]
==><{ws://localhost//www.com,ws://www.com//localhost}>
mtron> <//0>.shuffle(<//0/b>)             [-- a route and data interleave nothing: the zero --]
==><noobj>
mtron> <::a::>.shuffle(<::b::>)           [-- two machines interleave nothing: the zero --]
==><noobj>
```
For recs, `shuffle` interleaves the vertices of each pair of paths. Each path keeps its own order.
The point coefficients multiply and equal paths add. The product commutes and associates,
`[=>]` absorbs and `[_=>_]` is the empty word. An instruction held as a vertex moves without running.

For rels, `shuffle?rel{*}<=rel{*}(rel{*}::T)` interleaves each lhs walk with each rhs walk. Each
vertex is the uri product of the current vertices, with the lhs coordinate first. Each step advances
one coordinate. Two edges give the two walks around their square in the box product. The points on
the two walks multiply. The identity is `id()=>id()`, and the zero absorbs on either side.

Shuffle distributes over sums written as streams and over stream ends. Rel `plus` takes its lhs
stream whole and adds its argument once, so two shuffle results add with `plus` or as one stream.
A stream the compiler cannot type, such as a read `*x`, is added one rel at a time, the argument to each.

```mtron
mtron> (p=>q).shuffle((x=>y))                [-- the two paths around the square --]
==>p/x=>(q/x=>q/y)
==>p/x=>(p/y=>q/y)
mtron> (p=>q=>r).shuffle((x=>y=>z)).count()  [-- six interleavings of two steps each --]
==>6
mtron> {a=>b,c=>d}.shuffle({y=>x,z=>w}).count()  [-- four pairs of edges, two walks per pair --]
==>8
mtron> {a=>b,c=>d}.shuffle({y=>x,z=>w}).-<(dom()=>rng().rng())  [-- each tensor edge occurs twice --]
==>{2}(a/y=>b/x)
==>{2}(a/z=>b/w)
==>{2}(c/y=>d/x)
==>{2}(c/z=>d/w)
```
### rot (rotation)

On a lst, `rot(k)` rotates each word by `k` positions modulo its own length. A positive shift
wraps the last slot to the front. A nested lst occupies one slot. The empty word `[,]` and
the zero `[noobj]` stay fixed.

```mtron
mtron> [a,b,c].rot(1)                    [-- [c,a,b] --]
==>[c,a,b]
mtron> [[a,b],c].rot(-1)                [-- [c,[a,b]] --]
==>[c,[a,b]]
mtron> [a,b].plus([a,c,d]).rot(1)       [-- [b,a] + [d,a,c] --]
==>[{[b,a],[d,a,c]}]
mtron> [a,b,c,d].{0,3}rot(1)            [-- all four cyclic arrangements --]
==>[a,b,c,d]
==>[d,a,b,c]
==>[c,d,a,b]
==>[b,c,d,a]
```
On a rec, `rot(k)` moves the vertices of each path forward by `k` positions modulo its length.
A negative shift moves them backward. Stored instructions move without running. A rec or rel key
cannot turn into the last vertex, where it would extend the path. Wherever converse
is defined, `R.rot(k).conv()` equals `R.conv().rot(-k)`. For paths of two vertices, one turn is the converse.

`u.rot(k)` pushes each term's data forward `k` positions, cyclically: the last segment wraps to the front, and a
negative `k` turns the other way. The location, the query and the branch marker ride along, and a sum turns term by
term, each by its own length. A shift is an integer, so one with a mass (`{2}1`, a sum of shifts) is refused, and so
is a uri holding an empty segment (`a//b`) or `#`, neither a letter a rotation can turn. The integers act on uris
through it, `rot(j)` then `rot(k)` being `rot(j+k)`, and with the converse it generates the dihedral group: `conv`
after `rot(k)` is `rot(-k)` after `conv`.

```mtron
mtron> <a/b/c>.rot(1)                     [-- the last segment to the front --]
==>c/a/b
mtron> <a/b/c>.rot(-1)                    [-- the first segment to the back --]
==>b/c/a
mtron> <a/b/c>.rot(3)                     [-- a full turn --]
==>a/b/c
mtron> </bodies/jupiter/moons/io>.rot(1)  [-- the root rides along --]
==>/io/bodies/jupiter/moons
mtron> <a/b/c>.conv().rot(1)              [-- the same as <a/b/c>.rot(-1).conv() --]
==>a/c/b
mtron> a/b/c.rot(2)                       [-- b/c/a --]
==>b/c/a
```
A uri with no data turns its `//host` hops the same way, modulo the number of hops. A uri that ends at a
`::machine::` stays as it is, since a stack has no turn, and a route whose earlier hop carries a machine part is
refused, since the turn would end the route at that machine:

```mtron
mtron> //1//2//3.rot(1)    [-- //3//1//2 --]
==>//3//1//2
mtron> //1//2//3.rot(2)    [-- //2//3//1 --]
==>//2//3//1
mtron> //1//2//3.rot(-1)   [-- //2//3//1 --]
==>//2//3//1
mtron> //1//2//3.rot(3)    [-- //1//2//3 --]
==>//1//2//3
mtron> //1//2//3.rot(4)    [-- //3//1//2 --]
==>//3//1//2
```
### meet and join (the lattice of paths)

`u.meet(v)` keeps each path at the lesser of the points the two uris give it, and `u.join(v)` at the greater, as rec's
meet and join do. A uri is a sum of patterns, `+` matching one segment and `#` a tail, and the point it gives a path is
the sum of the points of the terms that match it, so the bound is taken path by path, never term by term:
`(a/+ + a/b) ∧ a/b` is `a/b`, not `{2}a/b`. A join of overlapping patterns reads their common path once, so
`u + v = (u ∧ v) + (u ∨ v)`, and it prints as `u + v - (u ∧ v)`. A path is matched as a pattern: the bare `#`, as a
`#` scheme does, matches every path, so it meets any pattern as that pattern, a dot folds first, and a location meets
letter by letter as the data does, its `+` one hop and its `#` every hop after, the first stop's machine labels
likewise,
while hops and data never meet each other. A root and none meet at the zero, but a path that is only `#` (`fs:#`)
holds every path at its location, rooted or not, and an empty authority is none (`file:///a` is `file:/a`). A query
constrains the paths a pattern holds, so `a/b?x=1` is under `a/+`: a key either names is kept, and two values of one
key meet at the zero. A branch marker that closes a literal (`a/b/`, the branch) is one position more, which `+` meets
and `#` covers, while one after a wildcard (`a/#/`) reads relations: it holds the paths its pattern holds, and is kept
from either side. uri declares the pair as its `lattice`, with no bottom, as a point may be negative, and no top, as no
point is greatest. The zero, `<noobj>`, is the zero point, so `u ∨ <noobj>` and `u ∧ <noobj>` are u's positive and
negative parts. A ranged point, a dot the fold keeps and a segment or a hop after a `#` are refused: only a trailing
slash and a query may follow a `#`. So are a template, an open span, a wildcard machine past the first stop and a
wildcard query key, which the meet does not take yet.

```mtron
mtron> <bodies/+/moons/io>.meet(<bodies/jupiter/moons/+>)  [-- the one path both match --]
==>bodies/jupiter/moons/io
mtron> <bodies/+/moons/io>.join(<bodies/jupiter/moons/+>)  [-- both, their common path read once --]
==><bodies/{+/moons/io,jupiter/moons/+,{-1}jupiter/moons/io}>
mtron> <a/+>.plus(<a/b>).meet(<a/b>)                       [-- path by path: a/b, not {2}a/b --]
==>a/b
mtron> <a/b>.meet(<a/c>)                                   [-- two names meet at the zero --]
==><noobj>
mtron> <a/{b,{-1}c}>.join(<noobj>)                         [-- the positive part --]
==>a/b
mtron> <a/{b,{-1}c}>.meet(<noobj>)                         [-- the negative part --]
==><a/{-1}c>
mtron> <//+/a>.meet(<//1/a>)                               [-- a hop's + matches the hop --]
==>//1/a
mtron> <#>.meet(<//1/a>)                                   [-- the bare # is every path --]
==>//1/a
mtron> <a/b?x=1>.meet(<a/+>)                               [-- a query constrains: the path keeps it --]
==><a/b?x=1>
mtron> <a/#/>.meet(<a/+>)                                  [-- a read mode is kept --]
==>a/+/
```
The Hadamard product, `hmult` (`=o=`), is the same match with the points multiplied: a second ring over the sum, whose
one is the bare `#` and whose zero is the hole. Two paths at two locations, or of two lengths, multiply to the zero.

```mtron
mtron> <//+/a> =o= <//1/a>        [-- the path both match --]
==>//1/a
mtron> <//1> =o= <//+/+>          [-- two lengths: the zero --]
==><noobj>
mtron> <a/{2}b> =o= <a/{3}+>      [-- the points multiply --]
==><a/{6}b>
mtron> <a/b/c> =o= <#>            [-- the bare # is the one --]
==>a/b/c
```
uri declares a `poset` too (`order=>id()`), its order of specificity: over the scheme, the host, the machine and the
path, a pattern sorts before the patterns that hold it, a literal before `+` and `+` before `#`, the leftmost difference
deciding, and two names sort letter by letter (`a/b` before `a-b`, as the word `a` ends first). The lattice keeps two
names apart that the order still ranks, so `order()`, `gt` and the other comparisons answer on any two uris. A datetime
orders by its instant instead, so a datetime and a uri share no order.

```mtron
mtron> {</a/#>,</a/b>,</a/+>}.order()   [-- the most specific first --]
==>[/a/b,/a/+,/a/#]
mtron> {<b>,<c>,<a>}.order()            [-- two names by their text --]
==>[a,b,c]
mtron> <a/+>.lt(<a/#>)                  [-- + before # --]
==>true
```
For rels, meet and join take two signed streams (`rel{**}`) and compare them arrow by arrow. An absent arrow has point
zero.
Meet takes the lesser point and join takes the greater. A stream end contributes each of its terms.
A nested path retains its brackets and the type of each arrow. The lattice has no bottom or top.

```mtron
mtron> {a=>b,b=>c}.join({b=>c,c=>d})   [-- the common arrow occurs once --]
==>a=>b
==>{2}(b=>c)
==>{2}(c=>d)
mtron> {a=>b,b=>c}.meet({b=>c,c=>d})   [-- the common arrow --]
==>b=>c
mtron> {a=>b}.meet({c=>d})              [-- the zero --]
mtron> {{-1}(a=>b)}.join({a=>b})        [-- the greater of minus one and one --]
==>a=>b
mtron> {a=>b,a=>c}.mult({b=>d}.join({c=>d}))                  [-- two paths give point two --]
==>{2}(a=>d)
mtron> {a=>b,a=>c}.mult({b=>d}).join({a=>b,a=>c}.mult({c=>d})) [-- the greater of one and one --]
==>{2}(a=>d)
```
---

## 18. failure & error handling

```mtron
mtron> 1.plus('a').catch(34)                         [-- 34 --]
==>34
mtron> 1.plus('a').catch(cause().cause())            [-- noobj --]
mtron> 1.plus(mult(throw('bad'))).catch(34).plus(2)  [-- 36 --]
==>36
```
A statement's `;` (`end()`) ends its fails as well: an uncaught fail goes back with the answer, uncaught, and only `{0}`
walks into the next statement, which still runs. A caught fail is the program's own, so it ends at the `;` like any
other value:

```mtron
mtron> 1.throw('bad').catch(_);5                     [-- 5 --]
==>5
```
---

## 19. objs (coefficient collections `{ }`)

Braces create a multi-value Objs collection (coefficient barrier):

```mtron
mtron> {1,2,3}                        [-- three ints --]
==>1
==>2
==>3
mtron> >-.sum()                       [-- sum flattens the coefficient barrier --]
==>0
```
Collections distribute operations:

```mtron
mtron> {1,2,3}.plus(2)                [-- {3,4,5} --]
==>5
==>3
==>4
mtron> {1,2,3}>-                      [-- unmerge — flattens barriers --]
==>1
==>2
==>3
```
---

## 20. type annotations

Inline type predicates:

```mtron
mtron> ?int::T                        [-- test: is this an int? --]
mtron> ?uri::T                        [-- is this a uri? --]
mtron> isa(uri::T)                    [-- same, sugar --]
mtron> ?int{5}::3                     [-- coefficient-aware check --]
mtron> int{?}::10                     [-- optional coefficient {0,1} --]
==>{?}10
```
`==`

```mtron
mtron> [a=>1,b=>2,c=>3]==[a=>_]          [-- select with pattern match --]
==>[a=>1]
mtron> [a=>1,b=>2,c=>3]==[a=>is(gt(1))]  [-- select with filter --]
```
---

## 21. pattern matching (`?=` prefix)

```mtron
mtron> ?=1        [-- check if equal to 1 --]
mtron> ?>1        [-- check if greater than 1 --]
mtron> ?<5        [-- check if less than 5 --]
mtron> ?int::T    [-- check if type is int --]
```
`?x` is `isa(x)`. The comparison prefixes are filter sugar, `is(…)` around their instruction: `?=`, `?!=`, `?>`,
`?>=`, `?<`, `?<=`, and `?~` for `is(sorta(…))` (`?>5` is `is(gt(5))`; `??` alone is `sorta`). So `int::T[?gt(5)]` asks
whether an obj is an instance of the instruction `gt(5)`, and the filter is `int::T[?>5]`. A rec after `?` is a
structural type matched open-world: `?[name=>'marko']` passes any rec that holds that field, whatever else it holds,
and a field's value can itself be a predicate (`?[age=>?>30]`).

```mtron
mtron> {3,6,9}.?>5                                [-- 6, 9: the filter sugar --]
==>9
==>6
mtron> [name=>'marko',age=>29].?[name=>'marko']   [-- the rec: age is extra, and the match is open-world --]
==>[name=>'marko',age=>29]
```
---

## 22. code pattern matching

Code is data. A `poly` holds code without running it (`[plus(1).mult(2)]`), and `==[...]` applies an instruction to that
code as a value. `update()` (sugar'd `>>=`) to code changes the runs of instructions a **pattern** matches, as
`update()` on a str changes the sections a regex matches.

A code pattern is code whose parts are tests. The code tests the pattern, as a value tests a type:

* an instruction's **name** is a uri pattern: `</m/inst/{plus,mult}>` matches either (**branching uris**), `#` matches
  any.
* an **argument** is the type it must be: `int::T` is one int, `int{*}::T` a bag of them, `int::T[?>0]` a positive int.
* a predicate guards an argument (`plus(?>0)`), a literal matches itself (`plus(2)`), and an instruction pattern
  nests (`mult(#(mult(_)))` matches a `mult` whose argument is any instruction holding a `mult`).

```mtron
mtron> [plus(1).mult(2).plus(3)]==[>>=[plus(int::T)=>mult(5)]]                              [-- every match changes --]
==>[mult(5).mult(2).mult(5)]
mtron> [plus(1).plus(2).mult(3)]==[>>=[plus(int::T).plus(int::T)=>plus(3)]]                 [-- a run matches as a whole --]
==>[plus(3).mult(3)]
mtron> [plus(1).mult(2).plus(3)]==[>>=[</m/inst/{plus,mult}>(int::T)=>id()]]                [-- a uri pattern names the inst --]
==>[id().id().id()]
mtron> [start({1,2}).plus(1)]==[>>=[start(int::T)=>start(0)]]                               [-- int{2}::T is not int::T unchanged --]
==>[start({1,2}).plus(1)]
mtron> [start({1,2}).plus(1)]==[>>=[start(int{*}::T)=>start(0)]]                            [-- int{*} takes the bag --]
==>[start(0).plus(1)]
mtron> [mult(1).plus(2).mult(3)]==[>>=[plus(int::T).mult(int::T)=>[mult(int::T)=>mult(7)]]] [-- a rec changes inside the run --]
==>[mult(1).plus(2).mult(7)]
```
A pattern matches runs of consecutive instructions, left to right, never overlapping. A code change replaces the run,
and a rec applies its own rules inside the run. The rules run in order, each over what the last one left, and a change
is not matched again.

### in place: an instruction's args

A rule keyed by `args` (a uri, not a pattern) updates the arguments of each instruction in place, as `>>=` updates a
lst: a call transforms, a literal or a blocked `|x` replaces, `_` keeps a value, `#::T` keeps an argument that is itself
an instruction, and the rule's lst gives the new arity. An instruction updates itself the same way
(`update?inst<=inst(rec::T)`).

```mtron
mtron> [plus(5)]==[>>=[args=>[+10]]]                                    [-- an inst updates its own args --]
==>[plus(15)]
mtron> [branch(plus(1),mult(2))]==[>>=[args=>[#::T,|mult(3)]]]          [-- keep one, replace the other --]
==>[branch(plus(1),mult(3))]
mtron> [plus(5).mult(2)]==[>>=[plus(int::T)=>[args=>[+10]]]]            [-- in place, in the run a pattern matched --]
==>[plus(15).mult(2)]
```
### names and templates

`@name` on a pattern element names what it matched, at any depth, the instructions of a code argument included. A run
binds the pattern as any instruction binds its declaration, so a name met twice must meet the same value, and a
generic is pinned for the whole run. A name in all capitals is a generic, which is a type, so it names no value:
`int::T@A` binds `A` to `int`, and `int::T@a` captures the int. In a change, a `${...}` argument is a **template
parameter**: it is evaluated against what the run
holds in that place, it reads the names with `*name`, and its value (not its text) is the argument. Nest one template
inside another by alternating `${...}` and `{{{...}}}`. A named hole in a change is what its name matched
(`minus(#::T@b)` reads `${*b}`), so a rule and its reverse are one equation. Everything else in a change is literal:
`plus(+5)` stays `plus(plus(5))`.

A pattern's argument is matched as a value tests a type: a hole (`int::T`) takes what fits it, and a code argument is
typed by its range, so a value of that range meets it. A rule fires only when every name its pattern declares binds,
and a name inside a code argument binds only against code: `mult(2.0)` fits `mult(map(#::T@b).inv())` but binds no
`b`, so the rule passes it by. An argument the call leaves out is noobj, which only a hole admitting zero takes:
`order(#{?}::T@s)` takes a bare `order()`.

```mtron
mtron> [plus(5).mult(2)]==[>>=[plus(int::T)=>plus(${+10})]]                                             [-- evaluated against the 5 --]
==>[plus(15).mult(2)]
mtron> [plus(5).mult(2)]==[>>=[plus(int::T@a)=>plus(${*a.plus(10)})]]                                   [-- a named group --]
==>[plus(15).mult(2)]
mtron> [plus(2).plus(3).mult(4)]==[>>=[plus(int::T@a).plus(int::T@b)=>plus(${*a.plus(*b)})]]            [-- the plus monoid law, as data --]
==>[plus(5).mult(4)]
mtron> [mult(plus(mult(3))).plus(1)]==[>>=[mult(#(mult(int::T@k)))=>mult(plus(mult(${*k.mult(2)})))]]   [-- a name bound at depth --]
==>[mult(plus(mult(6))).plus(1)]
mtron> [plus(2).plus(3).mult(4)]==[>>=[plus(#::T@g).plus(#::T@h)=>plus(${*g.mult(10).plus(*h)})]]       [-- a g and an h that are anything --]
==>[plus(23).mult(4)]
mtron> [plus(map(3).neg()).mult(2)]==[>>=[plus(map(#::T@u).neg())=>minus(#::T@u)]]                    [-- a named hole reads its binding --]
==>[minus(3).mult(2)]
mtron> [minus(3).mult(2)]==[>>=[minus(#::T@u)=>plus(map(#::T@u).neg())]]                              [-- the rule reversed: the same equation --]
==>[plus(map(3).neg()).mult(2)]
mtron> [plus(2).mult(3).plus(2).mult(2)]==[>>=[plus(int::T@n).mult(int::T@n)=>mult(${*n.mult(*n)})]]   [-- n met twice: only plus(2).mult(2) --]
==>[plus(2).mult(3).mult(4)]
mtron> [mult(2.0).mult(map(3).inv())]==[>>=[mult(map(#::T@v).inv())=>div(#::T@v)]]                   [-- the 2.0 fits but binds no v: only the code folds --]
==>[mult(2.0).div(3)]
```
The names are the change's own argument uris: a frame on the thread's argument stack, pushed for the change and popped
after it, so threads never see each other's names. A name on a **typed hole** is also a type of the machine.
`int::T@a` defines `a::T` in the machine's root frame (the scope of relative uris), and a later plain `int::T@a` refers
to whatever `a` already is. A hole over `#` is the exception: `#::T@b` is a b that is anything, which constrains
nothing, so it defines no type. So:

* within one machine, a name means one type: reuse `@a` only for the same type, and give a different refinement its
  own name.
* threads that pattern-match concurrently each work in a machine of their own (`push`, then `pop`). Their types live
  and die there; in one shared machine their definitions collide.
* a name the argument stack itself answers (such as `q`) cannot be read back as a capture.

---

## 23. sugar & syntax summary

| Sugar     | Expansion        | Use                       |
|-----------|------------------|---------------------------|
| `*uri`    | `from(uri)`      | dereference uri           |
| `!*uri`   | `auto_from(uri)` | lazy cross-ref            |
| `@uri`    | `at(uri)`        | anchor to uri location    |
| `_`       | `id()`           | identity function         |
| `>>=`     | `update()`       | update-and-write-back     |
| `>>`      | `rshift()`       | descend to the children   |
| `P ∂ v`   | `P.deriv(v)`     | left quotient by a prefix |
| `<<`      | `lshift()`       | converse or uri retract   |
| `>-`      | `merge()`        | collect / merge barrier   |
| `-<`      | `split()`        | distribute into branches  |
| `\|`      | `block()`        | block/prevent evaluation  |
| `^`       | `swap(block())`  | swap lhs and first arg    |
| `_/...\_` | `within()`       | structural within-block   |
| `.`       | `.plus(1)`       | dot-instruction call      |
| `=>`      | `rel()`          | key → value relation      |
| `->`      | `ref()`          | write to URI reference    |
| `;`       | `end()`          | sequence separator        |
| `?type`   | `isa(type)`      | type/condition check      |
| `==`      | `select()`       | structural select         |
| `=o=`     | `hmult()`        | Hadamard product          |

An instruction query follows the sugar token, with its arguments in parentheses. For `?` (isa),
leave a space before the query so the two question marks stay separate. `??` is the token for
`sorta`. In a compound sugar the instruction taking the argument receives the query:
`?>?hop=0(3)` expands to `is(gt?hop=0(3))`. A wrap keeps its closing token, as in
`_/?hop=0(3)\_`. For multiplication the space after `*` distinguishes it from a read.
Use `key=value` on these sugars. A lone flag can also spell a predicate argument:
`+?eq(1)` means `plus(isa(eq(1)))`. Write the named call `plus?flag(1)` for a flag alone.
Dereference also accepts `*?flag(a)`.

```mtron
mtron> 2.+?hop=0(3)              [-- 5 --]
==>5
mtron> 2 * ?hop=0(3)             [-- 6 --]
==>6
mtron> 3.? ?hop=0(int::T)        [-- 3 --]
==>3
```
A brace glued to a prefix sugar is that sugar's leading brace, as `{2}` is in `{2}plus(1)`: `{1,2}?>5` is
`{1,2}is(gt(5))` with no lhs, while `{1,2}.?>5` filters the literal `{1,2}`. The stream sugars `-<`, `>-` and `-<|`
are the exception: they read a glued brace as their lhs. `;` takes no glued brace at all: the brace before it is its
statement's own, so `x -> {1,2}; *x` writes the stream `{1,2}` and reads it back, while `x -> 3{1,2}; *x` writes
`3{1,2}`, the int 3 with the span range `{1,2}`.

A program with zero instructions is the identity, written `id()`, and its coefficient is its point. A program with
point zero is `noobj`.

A blocked argument or key is applied once: `64.|mod(2)` answers the code `mod(2)`, and the receiving instruction keeps
that result.

After a group or a bag, postfix `@x` calls `at(x)`. `(a=>b)@x` applies it to the whole relation, which anchors the
relation at `x`, and `{a,b}@x` reads as `map({a,b}).at(x)`, applying it to each member. In `a=>b@x` the address
belongs to `b`. Two numbers in a glued brace are a coefficient, as above: `{1,2}@x` is `{1,2}at(x)`, a span range on
`at` with no lhs.

```mtron
mtron> 7.id()                    [-- 7       (no instructions: the identity) --]
==>7
mtron> 7.{0}plus(1)              [-- 7       (a span of zero runs no step) --]
==>7
mtron> 7.id{3}()                 [-- {3}7    (the identity's point) --]
==>{3}7
mtron> 7.id{0}()                 [-- noobj   (point zero) --]
mtron> 64.|mod(2)                [-- mod(2)  (the block answers the code it holds) --]
==>mod(2)
mtron> 64.map(|mod(2))           [-- mod(2)  (the receiving instruction keeps it) --]
==>mod(2)
mtron> (a=>b)@pin                [-- at(pin) on the whole relation --]
==>(a=>b)@pin
mtron> *pin                      [-- a=>b    (anchored at pin) --]
==>a=>b
mtron> (a=>b@pin).rng()          [-- b@pin   (in a=>b@pin the address is b's) --]
==>b@pin
mtron> |({a,b}@pin)              [-- map({a,b}).at(pin): at on each member --]
==>map({a,b}).at(pin)
mtron> |({1,2}@pin)              [-- {1,2}at(pin): a span range on at, with no lhs --]
==>{1,2}at(pin)
```
---

## 24. expression evaluation model

1. **left-to-right chaining:** `lhs.inst(rhs)` — `inst` receives `lhs` and `rhs`
2. **coefficient propagation:** ops distribute over collections; result coefficients combine
3. **space reads:** `*uri` fetches from the graph; `!*uri` fetches lazily on `.at()`
4. **write-back:** `@`-prefixed writes persist through `>>=` back to space
5. **no mutation of existing objects** — operations create new Objs (immutable)

```mtron
chains: every inst's output is the next inst's input
mtron> {1,2,3,4}.sum()                     [-- 10 --]
==>10
mtron> {1,2,3,4}.sum{2}()                  [-- {2}10  (the same job, run twice in parallel) --]
==>{2}10
mtron> {1,2,3,4}.sum{2}().sum()            [-- 20  (the outer sum folds the coefficient in) --]
==>20
mtron> {1,2,3,4}-<[plus(1), plus(10)]>-    [-- 2, 11, 3, 12, 4, 13, 5, 14  (distribute to each function, then merge) --]
==>2
==>11
==>3
==>12
==>4
==>13
==>5
==>14
mtron> {1,2,3,4}.skip(1).take(2)           [-- {2,3}  (window: drop the first, keep two) --]
==>2
==>3
```