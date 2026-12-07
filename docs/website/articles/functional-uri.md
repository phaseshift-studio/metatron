---
name: The Functional URI
description: A functional URI can branch, carry coefficients, select a peer and a machine frame, and bind part of a walk into the answer to a read.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend?align=right&right=10px&width=260px]

# Introduction

How much of a computation can be written in its address? Consider a request for the temperatures at two
stations. Before either station is read, the reader can add their addresses, factor out the common path,
or cancel one station's contribution. After the read has reduced both stations to the same number, it is
too late to say which one to cancel.

In mtron a functional URI (fURI) is a value of type `uri::T`. First consider what can be computed on this
value alone. Then give it to a space. A wildcard now ranges over the children that actually exist, a route
can take the read to another peer, and a binding can bring a piece of the matched address back as data.

# The Reference Ring

**Definition 1 (paths).** Let $\Sigma$ be a set of *segments*. A *path* is a word $u = \sigma_1 \cdots \sigma_n$ over
$\Sigma$, and the empty word $\varepsilon$ is the empty path. Paths multiply by concatenation, $u \cdot v = uv$, so the
paths form the free monoid $\Sigma^*$.

**Definition 2 (reference ring).** Let $\mathcal{C}$ be the coefficients of [[1]](./stream-ring-theory.md), a
commutative ring with unity. A *reference* is a finite sum $a = \sum_i c_i\,u_i$ of paths with coefficients, and the
empty sum is $0$. References add coefficientwise and multiply path by path,

$$
\begin{equation*}
\Big(\sum_i c_i\,u_i\Big) \cdot \Big(\sum_j d_j\,v_j\Big) = \sum_{i,j} (c_i d_j)\,(u_i v_j),
\end{equation*}
$$

and they form the set $\mathcal{U} = \mathcal{C}\langle\Sigma\rangle$.

$\mathcal{U}$ is the free algebra on $\Sigma$: polynomials whose variables are segments that do not commute. Its $+$
is the *branch*, $a + b = \{a, b\}$, and its $\cdot$ is *extension*, $a \cdot b = a/b$, as in the tractatus
[[3]](../tractatus/uri.html).

**Proposition 1 (the reference ring).** $\langle\mathcal{U}, +, \cdot\rangle$ is a ring with zero $0$ and unity
$\varepsilon$. Its $\cdot$ distributes over $+$ on both sides and is not commutative when $\Sigma$ has two or more
segments.

*Proof.* $\mathcal{U}$ is the monoid ring of the free monoid $\Sigma^*$ [[4]](#sec-references). ◻

A branch inside a path is a factored sum: `a/{b,c}/d` stands for
the two paths $a\,b\,d$ and $a\,c\,d$, written once. Paths that share a prefix and a suffix factor around what differs,
$a\,b\,d + a\,c\,d = a\,(b + c)\,d$; paths that share nothing stay whole; and extension distributes over a branch.

```mtron
mtron> </a/b/d> + </a/c/d>
==></a/{b,c}/d>
mtron> </a/b> + </c/d>
==></{a/b,c/d}>
mtron> </a/b> * </c/d>
==>/a/b/c/d
mtron> </a/{b,c}/d> * </e>
==></a/{b,c}/d/e>
```
In mtron, a uri is written in angle brackets, and a branch `{b,c}` inside a path is a factored sum. `plus` and `mult`
are $+$ and $\cdot$, the empty uri `<>` is $\varepsilon$, and $0$ is `<noobj>`, the uri of a hole (`{1}noobj`), while `noobj` itself is the zero of the stream.

**Claim 1 (points multiply along a path).** $(c\,u)(d\,v) = (cd)\,uv$, so a coefficient on any segment of a path is a
coefficient on the whole path.

<!-- quarry: Proposition 1, with its live proof -->

A walk through a doubled segment counts twice.

**Claim 2 (rectangular factors).** Distinct paths $u_1, \ldots, u_n$ of length $m$ sum to a product of branches
$\big(\sum_{\sigma \in S_1} \sigma\big) \cdots \big(\sum_{\sigma \in S_m} \sigma\big)$ if and only if
$\{u_1, \ldots, u_n\} = S_1 \times \cdots \times S_m$.

<!-- quarry: Proposition 2, with its live proof -->

For instance, `{a,b}/{c,d}` denotes $ac,ad,bc,bd$. Removing $bd$ destroys the rectangle.
The three remaining paths can still share prefixes.

<!-- figure source: images/ring-theoretic-distributed-structures/fig-02.tex (the PDF surface typesets it; the svg is its render) -->
![Four weighted paths in factored and expanded form](images/ring-theoretic-distributed-structures/fig-02.svg)

The diagram draws the product of Definition 2. A segment is drawn with its coefficient, a sum as its terms side by side,
and a product as its factors one after the other. On the left, the product of two sums is two branches in series, and
a route from the left end to the right takes one term of each factor. Multiplying out lists the routes. On the right
is the sum of the four products, and each route's coefficient is the product of the coefficients it passes, so $2a$
followed by $3d$ is $6\,a\,d$ (Claim 1). Read from right to left, the figure factors. The four routes allow it because
they form the grid $\{a, b\} \times \{c, d\}$ (Claim 2) and their coefficients form a product table, one number for
each first segment times one for each second, which the cross products confirm: $2 \cdot 3 = 6 \cdot 1$.

The empty path is a branch in its own right. Add it to a path and both walks remain available.
Multiply by it and the path stays as it was.

```mtron
mtron> a/b/c + <>
==><{,a/b/c}>
mtron> a/b/c * <>
==>a/b/c
mtron> a/b/c * <noobj>
==><noobj>
```
## Points

Equal paths add their coefficients. An additive inverse cancels a path even if its endpoint also occurs
on a different branch. Multiplication carries both coefficients along the joined path.

```mtron
mtron> a/b/c{2}
==><a/b/c{2}>
mtron> a/b/c{2} + a/b/c{-2}
==><noobj>
mtron> <a/b/c>.neg()
==><a/b/c{-1}>
mtron> a/b{2} * a/c{2}
==><a/b/a/c{4}>
```
## Spans

A coefficient written after a uri's brackets is a *span*, and a span is a power: the path repeated, end to end. A
negative span runs the path backward.

A span on the multiplication instruction iterates an extension. Here each successive result is one
segment longer.

```mtron
mtron> a.{0,4}mult(b)
==>a
==>a/b
==>a/b/b
==>a/b/b/b
==>a/b/b/b/b
mtron> a.{4}mult(b)
==>a/b/b/b/b
```
**Definition 3 (converse and span).** The *converse* of a path reverses its segments,
$(\sigma_1 \cdots \sigma_n)^{\smile} = \sigma_n \cdots \sigma_1$, and extends to references additively, conjugating a
complex coefficient. The *span* $n \in \mathbb{Z}$ of a reference $a$ is the power $a^{n}$: the product of $n$ copies
of $a$ for $n > 0$, the empty path $\varepsilon$ for $n = 0$, and $(a^{\smile})^{-n}$ for $n < 0$, as a negative span
is the converse in [[2]](./span-and-point-coefficient-algebra.md) (Definition 5).

**Claim 3 (the reference ring is a $*$-ring).** On the path ring the converse is an involution, $(a^{\smile})^{\smile} = a$, that
reverses products, $(a\,b)^{\smile} = b^{\smile}\,a^{\smile}$, and preserves sums. For an ordinary word, reversal need not undo concatenation:
$u\,u^{\smile} \neq \varepsilon$ for every path $u \neq \varepsilon$, so $u^{m}\,u^{n} = u^{m+n}$ holds only when $m$
and $n$ share a sign.

An engineer meets the converse as a route walked back. The walk `/a/b/c` from the root, reversed, is `c/b/a/`, which
ends at the root, and the graph walk `OUT/created/IN`, reversed, is `IN/created/OUT`. A route followed by its reverse
is a round trip, not a standstill: `a/b` and then `b/a` is `a/b/b/a`, just as following an edge out and back in reaches
a vertex's siblings rather than the vertex alone ([[2]](./span-and-point-coefficient-algebra.md), Corollary 9).

```mtron
mtron> <a/b/c>{2}
==>a/b/c/a/b/c
mtron> <a/b/c>{-1}
==>c/b/a
mtron> </a/b/c>{-1}
==>c/b/a/
mtron> <http://m.com/a/b/c>{-1}
==><http://m.com/c/b/a>
mtron> <a/b> * <a/b>{-1}
==>a/b/b/a
mtron> {2}<a/b>{-2}
==>{2}b/a/b/a
mtron> <{2}a/b>{-2}
==><b/a/b/a{4}>
```
The brackets mark the *locus* of a coefficient. A point before them belongs to the object and is applied once to the
whole power, $c\,u^{n}$: `{2}<a/b>{-2}` is two copies of `b/a/b/a`. A point inside them belongs to the path and runs
with it, $(2u)^{-2}=4(u^{\smile})^2$ ([[2]](./span-and-point-coefficient-algebra.md), Theorem 13): `<{2}a/b>{-2}` is
`b/a/b/a` four times. The locus is also a placement boundary. What sits inside the brackets is one object, stored as a
unit at one place; a point before them counts copies of the object, which a placement may share out as described in [Ring Theoretic Distributed Structures](./ring-theoretic-distributed-structures.md).

In mtron, the span is written after the closing bracket, `<u>{n}`, and the instruction `pow(n)` is the span `{n}` at
run time, so `pow(-1)` is the converse. Inside the brackets a uri keeps the fURI's own spelling, `{span}path{point}`,
so `<a/b{2}>` is the path `a/b` with its own point $2$, and a bare `a/b{2}` reads the same way.

The converse reverses the path alone. A uri's scheme and authority are not steps of its path, so they stay where they
are: `http://m.com/a/b/c` reversed is `http://m.com/c/b/a`, still rooted at its host, and reversed again it is
`http://m.com/a/b/c`. A path with no authority counts its root as a step, which is why `/a/b/c` reversed ends at the
root. A parent step `..` that the path cannot fold away has no converse, since it does not name the step it undoes.
A span is a power wherever it lands on a uri, not only where it is written: a computation that leaves a span on a uri,
as `'a.b'{3}.as(uri::T)` does, yields `a.b/a.b/a.b`. A uri never holds a span it has not realized, so it is written as
it reads.

A diamond reverses as a whole. Repeating the converse alternates between the two orientations.

```mtron
mtron> <a/{b,d}/c>.conv()
==><c/{b,d}/a>
mtron> <a/b/c>.{0,9}conv()
==>{5}a/b/c
==>{5}c/b/a
```
The converse reverses a path. A right quotient removes a matching suffix. Thus
$(u\,v)\mathbin{\ll}v=u$, while a suffix that fails to match yields zero. The quotient checks each segment as it
pops it, as in the polycyclic monoid [[5]](#sec-references). A read takes the quotient from the other end, yielding the subtree rooted at the matched prefix.

```mtron
mtron> <a/b/b/c> << <a/b/b/c>
==><>
mtron> <a/b/b/c> << <b/c>
==>a/b
mtron> <a/b/b/c> << <b/x>
mtron> <a/b/b/c>.mult(<x/y>) << <x/y>
==>a/b/b/c
```
## Reading the notation

| kind        | spelling           | example                           | what it amends                   | in the ring                              |
|-------------|--------------------|-----------------------------------|----------------------------------|------------------------------------------|
| path        | concatenation      | `a/b/c`                           | extends                          | the product, $a\,b\,c$                   |
| path        | branch             | `{a/b,c/d}`                       | sums paths                       | the sum, $a\,b + c\,d$                   |
| path        | factored branch    | `a/{b,c}/d`                       | a sum inside a path              | distributivity, $a\,(b + c)\,d$          |
| path        | empty uri          | `<>`                              | no step                          | the unit $\varepsilon$                   |
| path        | the hole           | `<noobj>`                         | nothing to reach                 | the zero                                 |
| path        | absolute, relative | `/a/b`, `a/b`                     | the root, the variable stack     | the root as a step                       |
| path        | trailing slash     | `a/b/`                            | the relation `a/b => *a/b`       | a read of arrows                         |
| coefficient | point inside       | `<a/b{2}>`                        | the path's own count             | the ring's scalar                        |
| coefficient | point before       | `{2}<a/b>`                        | the obj's mass                   | the stream's multiplicity                |
| coefficient | point on a segment | `a/{2}b`                          | a segment's count                | a point on the whole path (Claim 1)      |
| coefficient | negative point     | `<a/b{-1}>`                       | negation                         | the additive inverse                     |
| coefficient | point on a term    | `/a/{b,{2}c}`                     | one term's count                 | coefficientwise                          |
| span        | power              | `<a/b>{2}`                        | repeats the path                 | $(a\,b)^2 = a\,b\,a\,b$                  |
| span        | converse           | `<a/b>{-1}`                       | reverses the path                | the involution, $b\,a$                   |
| span        | zero span          | `<a/b>{0}`                        | no repetition                    | the unit                                 |
| span        | hosted converse    | `<http://m.com/a/b>{-1}`          | the path alone                   | `http://m.com/b/a`                       |
| wildcard    | one level          | `a/+`                             | any one segment                  | $a \sum_{\sigma} \sigma$                 |
| wildcard    | any depth          | `a/#`                             | any descendants                  | the star of `+`                          |
| quotient    | go back            | `a/b/c << b/c`                    | cancels a matching suffix        | a right quotient, the zero on a mismatch |
| quotient    | one step back      | `a/b/c <<`, `a/b/..`              | cancels the last step            | the quotient that names no segment       |
| quotient    | go forward         | `a/b >> c`                        | extends onto a child that exists | a checked product                        |

```mtron
mtron> <a/b> * <c/d>
==>a/b/c/d
mtron> </a/b> + </a/c>
==></a/{b,c}>
mtron> </a/{{2}b,c}>.-<
==></a/b{2}>
==>/a/c
mtron> <a/b> + <a/b{-1}>
==><noobj>
mtron> <a/b>{2}
==>a/b/a/b
mtron> <a/b>{-1}
==>b/a
mtron> <a/b/b/c> << <b/c>
==>a/b
mtron> <a/b/b/c> << <b/x>
```
# The Many Referents of the URI Reference

Read `//1::a::b::/data/weather/taos/temp` from left to right. The authority `//1` selects the peer.
The machine stack `::a::b::` descends from that peer’s root machine into `a` and then its child `b`.
From the root of that frame, `/data/weather/taos/temp` names the temperature field of the Taos station.
Changing `b` can change which space
answers the same data path. With two peer hops, the position of the stack matters too.
`//0::a::b:://1` dials peer 1 from machine `b` on peer 0. `//0//1::a::b::` selects machine `b` on peer 1.

A query component can change the work requested at that address. For example, `?hop=0` asks for the place’s own share.
A path binding specifies which part of a matched walk comes back from a read. In `*</data/weather/+/temp:T>`, `+` matches a station,
`temp` selects its temperature, and `:T` names that walk in the result. Two stations reporting $18$ can therefore retain distinct keys. A terminal `/` can return the key relative to the head of the read along with the value, as in
[Path bindings](#sec-path-bindings).

| kind        | spelling           | example                           | what it amends                   | in the ring                              |
|-------------|--------------------|-----------------------------------|----------------------------------|------------------------------------------|
| coordinate  | machine            | `::a::/x`                         | data at machine `::a::`           | the machine coordinate                   |
| coordinate  | scheme             | `g:V/1`                           | the space                        | a fiber                                  |
| coordinate  | authority          | `//1/a/b`                         | the place                        | the place coordinate                     |
| coordinate  | endpoint           | `ws://localhost:1111/mtron`       | a transport                      | a place's authority                      |
| coordinate  | host branch        | `//{0,1}/a`                       | a sum of places                  | the sum over places                      |
| coordinate  | peer hops          | `//0//1/b`                        | dial 1 from 0, then read `/b`     | a hop, `//0 * //1/b`                     |
| coordinate  | machine stack      | `//1::a::b::/data`                | frame `b` in `a` on peer 1       | the location of the data path            |
| coordinate  | a branch anywhere  | `<{ws,http}://{hostA,hostB}/a/b>` | sums every coordinate            | four addresses                           |
| coordinate  | host by address    | `//192.168.1.5/a`                 | an IP literal                    | a place                                  |
| query       | parameter          | `a/b?x=1`                         | a named value                    | one canonical spelling                   |
| query       | placed mark        | `/data/g?hop=0`                   | read the place's own share       | $\Delta_{\text{self}}$                   |
| query       | tree budget        | `sum?hop=2()`                     | plan two levels                  | the hop axis                             |
| query       | processors         | `a?docq`, `?incrq`, `?subq`       | attaches a processor             |                                          |
| query       | contract           | `plus?int<=int`                   | dom and rng                      | `plus?rng=int&dom=int`                   |
| query       | arguments          | `plus?int<=int(int)`              | the argument types               | `?args=`                                 |

```mtron
mtron> <//0> * <//1/b>
==>//0//1/b
mtron> <//0>.mult(<//1>.plus(<//2>))
==><{//0//1,//0//2}>
mtron> <//0::a::b:://1>
==>//0::a::b:://1
mtron> <//0//1::a::b::>
==><//0//1::a::b::>
mtron> <//{0,1}/a>.-<
==>//0/a
==>//1/a
mtron> <{ws,http}://{hostA,hostB}/a/b>.-<
==>ws://hostA/a/b
==>ws://hostB/a/b
==>http://hostA/a/b
==>http://hostB/a/b
```
## Types and bindings

| kind        | spelling           | example                           | what it amends                   | in the ring                              |
|-------------|--------------------|-----------------------------------|----------------------------------|------------------------------------------|
| type        | a uri as a type    | `int::T`                          | names a type                     | a tid                                    |
| type        | type coefficients  | `{2}str{3}::T`                    | a type's span and point          | `{span}type{point}::T`                   |
| type        | generic            | `A`, `B`                          | a type variable                  |                                          |
| type        | poly type          | `lst[{2}str]`                     | a poly's slots                   |                                          |
| binding     | path binding       | `*<stations/+/temp:T>`            | a named walk under its station key | a relation with a factored range       |
| binding     | vid                | `5@a`                             | an obj's address                 | reference meets referent                 |
| binding     | queried vid        | `5@</a?b=1>`                      | a vid that carries a query       | written bracketed                        |
| binding     | template           | `<//localhost:${_ + 1111}/${_}>`  | a computed segment               | evaluated where it is written            |
| binding     | brackets           | `<user@mail>`, `</a?b=1>`         | the locus of a coefficient       | written around `@`, `.` and a query      |

# Patterns and Anchors

A branch lists alternatives in the reference itself. The wildcard `+` matches one segment supplied by the
space, and `#` can match across depths. A pattern can also be applied directly to a uri value before any
read. For patterns considered by the sets of paths they match, one subsumes another when its set contains
the other's set. Writing $\mathcal L(u)$ for the paths matched by $u$, this is $u\leq v$ when $\mathcal L(u)\subseteq\mathcal L(v)$. In the following filter, `a/b/c` passes `a/+/c`. It also passes `#`.

```mtron
mtron> a/b/c.?(a/b/c)
==>a/b/c
mtron> a/b/c.?(a/d/c)
mtron> a/b/c.?(a/+/c)
==>a/b/c
mtron> a/b/c.?(#)
==>a/b/c
mtron> a/b/c.?(d/#)
```
## Anchored walks

A read with `*` returns the value. An anchor `@` carries its resolved address forward. Both walks below
add ten to each integer. Read the original fields after each walk to see which calculation writes back.

```mtron
mtron> x -> [y=>[a=>1,b=>2]]
==>[y=>[a=>1,b=>2]]
mtron> *x/y/+
==>1
==>2
mtron> *x/y/+.plus(10)
==>11
==>12
mtron> *x/y/+
==>1
==>2
mtron> @x/y/+.plus(10)
==>11@x/y/a
==>12@x/y/b
mtron> *x/y/+
==>11
==>12
```
# Path bindings

Let two stations contribute the same temperature. A plain read adds the two copies. The coefficient says *how
many*. To ask *which stations*, keep the segment matched by `+` and name the walk to the temperature with
`:T`. The following reads use the same two records.

```mtron
mtron> stations -> [mesa_ridge=>[name=>'Mesa Ridge',temp=>18],santa_fe=>[name=>'Santa Fe',temp=>18]]
==>[mesa_ridge=>[name=>'Mesa Ridge',temp=>18],
    santa_fe=>[name=>'Santa Fe',temp=>18]]
mtron> *<stations/+/temp>
==>{2}18
mtron> *<stations/+/temp:T>
==>mesa_ridge=>[<T>=>temp=>18]
==>santa_fe=>[<T>=>temp=>18]
mtron> *<stations/+/{name:N,temp:T}>
==>mesa_ridge=>[N=>name=>'Mesa Ridge',<T>=>temp=>18]
==>santa_fe=>[N=>name=>'Santa Fe',<T>=>temp=>18]
```
The first read answers `{2}18`. The second gives two relations. One is `mesa_ridge=>[T=>temp=>18]` and the
other is `santa_fe=>[T=>temp=>18]`. In the third, the two arms out of Mesa Ridge share their station key and
factor to `mesa_ridge=>[N=>name=>'Mesa Ridge',T=>temp=>18]`. A station missing a required arm contributes
no match. Adding the endpoints first would discard the key needed to assemble the record.

The arms may have different lengths. A person has a name and lives in a town with a name of its own.
The shared suffix `/name` reaches both. Expanding the branch gives `+/town:A/name` and `+:B/name`
under the same `people` root.

```mtron
mtron> people -> [marko=>[name=>'Marko',town=>[name=>'Santa Fe']]]
==>[marko=>[name=>'Marko',town=>[name=>'Santa Fe']]]
mtron> *<people/{+/town:A,+:B}/name>
==>marko=>[A=>town=>name=>'Santa Fe',
    B=>name=>'Marko']
```
The answer is `marko=>[A=>town=>name=>'Santa Fe',B=>name=>'Marko']`. One occurrence of `marko` suffices for
both walks. An application can ask for the person's name or the town's name without guessing which arm produced
which string.

For one arm we can write out the work as code. Read the person, take the town field, then take
its name. The same three coordinates can be handed to the space in one reference.

```mtron
mtron> *people/marko.rshift(town).rshift(name)
==>'Santa Fe'
mtron> *<people/marko/town/name>
==>'Santa Fe'
```
Both ask for Santa Fe. In the first expression the two lookups follow the read of the person. In the
second the space receives the whole walk and can use it when deciding what to fetch.

Tags in series nest in walk order. In `*<stations/+:S/temp:T>`, Mesa Ridge contributes
`mesa_ridge=>[S=>[T=>temp=>18]]`. A trailing slash asks for the full relation at the endpoint.
In `*<stations/+/temp:T/>` the same branch contributes `mesa_ridge=>[T=>(mesa_ridge/temp=>18)]`.
The key `mesa_ridge/temp` was part of the reference used to find $18$. It is now a uri held as data
in a `rel::T`. Extend the known head `stations` by that key and it names the reading again. This round trip
requires the head. Several stations produce the value $18$, so the value alone cannot recover the reference.

Reusing a tag constrains the walk. One example suffices to distinguish binding from labeling.

```mtron
mtron> ranges -> [start=>{1,2},end=>{2,3}]
==>[start=>{1,2},end=>{2,3}]
mtron> *<ranges/{start:A,end:A}>
==>ranges=>[A=>{start=>2,end=>2}]
```
Only $2$ occurs at both sites. The result, `ranges=>[A=>{start=>2,end=>2}]`, keeps both walks that established
the match. If one peer holds `start` and another holds `end`, neither
can decide the equality from its own values. The paths can be read separately. The binding must be decided
where the two sets of values meet.

# Conclusion

A uri can compute a family of walks before the machine knows what any of them will find. A read supplies
the missing information. In the people example, the suffix `/name` occurs once in the reference and reaches
two names in the data. The tags preserve which walk found each name. Return the matched path as a relation
and part of the reference has itself become a field in the answer.

What must survive when those fields are placed on different peers? [Ring Theoretic Distributed Structures](./ring-theoretic-distributed-structures.md)
takes that question from the address into the algebra of records, lists and programs.

# References

1. Rodriguez, M.A., [Stream Ring Theory](./stream-ring-theory.md).
2. Rodriguez, M.A., Dr. Stynx, [A Span and Point Coefficient Algebra for Stream Rings](./span-and-point-coefficient-algebra.md).
3. [Uniform Resource Identifiers](../tractatus/uri.html), the metatron tractatus.
4. Lam, T.Y., *A First Course in Noncommutative Rings*, Graduate Texts in Mathematics 131, Springer, 1991.
5. Nivat, M., Perrot, J.-F., “Une généralisation du monoïde bicyclique,” *Comptes Rendus de l'Académie des Sciences de Paris*, Série A 271, pages 824–827, 1970.