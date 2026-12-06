---
name: Ring Theoretic Distributed Structures
description: A data structure is an address with objects at its leaves, a term of a ring of references. A uri is the compressed form of a reference, records extend a structure through space and lists through time, its layouts are the factorizations of the term, and the laws that distribute a program decide where its data may be split.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend?align=right&right=10px&width=260px]

**DRAFT**: This article is being developed alongside a refactor. As of December 1, 2026, metatron implements the
reference ring and its spans, record merge, join and spans, the list ring, and the layout invariance of reads, and
every example answers as the text states. The claims are stated precisely but not yet proven, and the notes marked
*Directions* point to where the work goes next. The article is being re-scaffolded around its thesis, a structure is
an address with objects at its leaves, and the threads that thesis adds are marked *To be written*.

# Introduction

In Ring Theoretic Distributed Computing [[4]](./ring-theoretic-distributed-computing.md), a program is a term of the
stream ring. Its $+$ branches a stream into computations that share nothing, its $\cdot$ composes them in series, and
distribution stops only where a reduce function contracts a stream. This article reads data the same way. A data
structure is a term of a ring of *references*, whose $+$ branches an address into independent references and whose
$\cdot$ extends an address. The question a distributed store asks is the one a distributed program asks: where may the
term be split?

A **data structure** is an address with objects at its leaves. Strip a structure of its objects and what remains is a
reference, the addresses over which it is laid out in space. Addresses, plural, because a structure occupies more than
one memory location.

```mtron
[a=>[b=>[d=>1],c=>[d=>2]]]    [== a nested rec w/ int leaves          ==]
 ↳ [a=>[b=>[d],c=>[d]]]       [== a nested rec w/ noobj leaves        ==]
 ↳ a/{b/d,c/d}                [== a left factored branching uri path  ==]
 ↳ a/{b,c}/d                  [== a right factored branching uri path ==]
 ↳ {a/b/d,a/c/d}              [== two isolated uri paths              ==]
```

$$
\begin{equation*}
\begin{array}{lclll}
\{a/b/d,a/c/d\} &=& a/\{b,c\}/d && \\ (a \cdot b \cdot d) + (a \cdot c \cdot d)  &=& a(b+c)d \\
\end{array}
\end{equation*}
$$

A **memory space** stores a structure expanded, leaf by leaf: one `uri => obj` per path, `a/b/d => 1` and
`a/c/d => 2`. A record stores it factored, its shared prefix written once: `[a=>[b=>[d=>1],c=>[d=>2]]]` writes $a$ one
time for both leaves. Only the bare address factors on both sides. Objects enter at the leaves, so two paths that end at
different objects cannot share their suffix while they hold them. Stripped of $1$ and $2$, the reference factors around
what differs from both ends, `a/{b,c}/d`.

Where may the term be split? Distributivity answers, as it does for a program:

$$
\begin{equation*}
\underbrace{a \cdot (b\,d + c\,d)}_{\text{colocated}} \;=\; \underbrace{a\,b\,d + a\,c\,d}_{\text{dislocated}}
\end{equation*}
$$

The product is a *dependent* relationship: the record is one object, and whatever holds $a$ holds both leaves with it.
The sum is *independent*: $a\,b\,d$ may sit in a document store in Japan and $a\,c\,d$ in a file in Ohio. The two terms
are one element of the ring, so a read of every leaf below $a$ answers $\{1, 2\}$ either way, only at a different cost
in time and space [[5]](../tractatus/uri.html).

A read cannot tell which of the two it reads, and the ambiguity is a feature: a store free to refold or expand its
data behind every read can follow how that data is read, and only the cost changes.

<!-- figure source: images/ring-theoretic-distributed-structures/fig-01.tex (the PDF surface typesets it; the svg is its render) -->
![figure 1](images/ring-theoretic-distributed-structures/fig-01.svg)

Factoring data colocates it, and expanding data dislocates it, just as factoring a program shares work and expanding a
program parallelizes it. A reduce is where a program must synchronize, and an overwrite is where data must.

What to colocate is an old question. A scalable graph store places its data so that what is read together in time is
stored together in space, from a processor's registers through a page of disk and a server to a data center
[[29]](#references). The uri makes that principle an identity. `a/b/d` is the walk that reads $1$ and the place where
$1$ is stored, so walks that share a prefix share a place, and factoring their addresses colocates exactly what one
walk reads.

Expanding repeats the address the two leaves share: $a$ is written once in $a \cdot (b\,d + c\,d)$ and twice in
$a\,b\,d + a\,c\,d$, once in each summand, so that each summand is whole wherever it is put. Database practice calls
this *denormalization*: data repeated so that each part can be read where it lies, without a join that reaches the
others. Distributed stores denormalize for that reason, and the ring tells the free repetition from the costly one.
Distributivity repeats a factor, never a value. Each of $1$ and $2$ is still stored once, so the two layouts are one
term and answer every read alike (Claim 5). Replication repeats a whole term, $x + x = 2\,x$, which is another term:
a fold over it answers as over the original only when the fold cannot count copies, that is, when it is idempotent
(Claim 9). Either repetition is paid for at writes: a delete at $a$ must reach every place that holds a term below
$a$ (Claim 12).

The sections define the reference ring, its compression, its spans and the many referents of a uri, structures and
their reads, layouts, placements across machines, and writes and deletes. They then read the polys every program
builds: records, which extend a structure through space, and lists, which extend it through time, and set both beside
paths and programs. The last section sets the two articles side by side.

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
[[5]](../tractatus/uri.html).

<!-- figure source: images/ring-theoretic-distributed-structures/fig-02.tex (the PDF surface typesets it; the svg is its render) -->
![figure 2](images/ring-theoretic-distributed-structures/fig-02.svg)

Figure 2 draws the product of Definition 2. A segment is drawn with its coefficient, a sum as its terms side by side,
and a product as its factors one after the other. On the left, the product of two sums is two branches in series, and
a route from the left end to the right takes one term of each factor. Multiplying out lists the routes. On the right
is the sum of the four products, and each route's coefficient is the product of the coefficients it passes, so $2a$
followed by $3d$ is $6\,a\,d$ (Claim 1). Read from right to left, the figure factors. The four routes allow it because
they form the grid $\{a, b\} \times \{c, d\}$ (Claim 2) and their coefficients form a product table, one number for
each first segment times one for each second, which the cross products confirm: $2 \cdot 3 = 6 \cdot 1$.

**Proposition 1 (the reference ring).** $\langle\mathcal{U}, +, \cdot\rangle$ is a ring with zero $0$ and unity
$\varepsilon$. Its $\cdot$ distributes over $+$ on both sides and is not commutative when $\Sigma$ has two or more
segments.

*Proof.* $\mathcal{U}$ is the monoid ring of the free monoid $\Sigma^*$ [[8]](#references). ◻

The laws of the ring are the engineering of addresses. A branch inside a path is a factored sum: `a/{b,c}/d` stands for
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
are $+$ and $\cdot$, the empty uri `<>` is $\varepsilon$, and $0$ is `<noobj>`, the uri of a hole (`{1}noobj`), as
the list ring's is `[noobj]`: `noobj` itself is a zero address, the stream's zero, which flows nothing.

**Claim 1 (points multiply along a path).** $(c\,u)(d\,v) = (cd)\,uv$, so a coefficient on any segment of a path is a
coefficient on the whole path.

<!-- quarry: Proposition 1, with its live proof -->

A coefficient counts copies of a whole path wherever it is written: a path through a doubled segment is a doubled path.

**Claim 2 (rectangular factors).** Distinct paths $u_1, \ldots, u_n$ of length $m$ sum to a product of branches
$\big(\sum_{\sigma \in S_1} \sigma\big) \cdots \big(\sum_{\sigma \in S_m} \sigma\big)$ if and only if
$\{u_1, \ldots, u_n\} = S_1 \times \cdots \times S_m$.

<!-- quarry: Proposition 2, with its live proof -->

In practice, a set of addresses is one factored uri exactly when it is a grid: `{a,b}/{c,d}` is the four paths $ac$,
$ad$, $bc$ and $bd$, and any other set needs a sum of such grids.

## Compression

A uri is the compressed form of a reference.

[To be written, an outline:

- *Factored and expanded.* A record's entries are a sum of products, the expanded form, and a uri with branches is a
  product of sums, the factored form. Distributivity converts one into the other, and both are one element of
  $\mathcal{U}$.
- *The criterion.* Claim 2 decides when a set of paths compresses to one uri: exactly when it is a grid. A sum that
  does not factor is what cannot be compressed.
- *Wildcards.* `+` is the sum of every segment, a level in one symbol, and `#` its star, every depth, in the completion
  $\mathcal{C}\langle\langle\Sigma\rangle\rangle$. With branches, `+` and `#`, a uri is a rational series
  [[25]](#references), [[26]](#references), which a finite weighted automaton generates, and the best compression of a
  reference is the smallest automaton that generates it.
- *Time.* A read by a factored uri walks a shared prefix once, $(p\,q)^{-1}D = q^{-1}(p^{-1}D)$ (Claim 4).
- *Colocation.* Compressing a name and colocating data are one factorization, read on the two sides of an arrow: a
  factored address names more with less, and a factored structure holds more in one object (Claim 8).]

[To be written, the waveform reading:

- The paths are a basis of $\mathcal{U}$, and a reference's unique expansion $\sum_u c_u\,u$ is its spectrum; a
  factored uri is the compact waveform.
- Coefficients are amplitudes. They multiply along a path (Claim 1) and add across paths with the same ends, a sum over
  histories, and a negative point interferes.
- The converse is time reversal, and it conjugates a complex coefficient (Definition 3).
- Products are cheap factored, a juxtaposition, and sums cheap expanded, coefficientwise, as convolution and pointwise
  product trade places under a transform: store and read factored, expand to place.
- Where the analogy stops: paths form a free monoid, with no inverses (Claim 3) and so no characters.]

A negative point interferes, taking one path out of a factored sum:

```mtron
mtron> </a/{b,c}/d> + {-1}</a/c/d>
==>/a/b/d
```
## Spans

A coefficient written after a uri's brackets is a *span*, and a span is a power: the path repeated, end to end. A
negative span runs the path backward.

**Definition 3 (converse and span).** The *converse* of a path reverses its segments,
$(\sigma_1 \cdots \sigma_n)^{\smile} = \sigma_n \cdots \sigma_1$, and extends to references additively, conjugating a
complex coefficient. The *span* $n \in \mathbb{Z}$ of a reference $a$ is the power $a^{n}$: the product of $n$ copies
of $a$ for $n > 0$, the empty path $\varepsilon$ for $n = 0$, and $(a^{\smile})^{-n}$ for $n < 0$, as a negative span
is the converse in [[2]](./span-and-point-coefficient-algebra.md) (Definition 5).

**Claim 3 (the reference ring is a $*$-ring).** The converse is an involution, $(a^{\smile})^{\smile} = a$, that
reverses products, $(a\,b)^{\smile} = b^{\smile}\,a^{\smile}$, and preserves sums. It is no inverse:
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
with it, $(c\,u)^{n} = c^{n}\,u^{n}$ ([[2]](./span-and-point-coefficient-algebra.md), Theorem 13): `<{2}a/b>{-2}` is
`b/a/b/a` four times. The locus is also a placement boundary. What sits inside the brackets is one object, stored as a
unit at one place; a point before them counts copies of the object, which a placement may share out (Claim 10).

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

[To be written: the quotient, where cancellation lives. The converse is no inverse (Claim 3), and a negative point is
the additive inverse: `<a/b/b/c> + <a/b/b/c{-1}>` is the zero, the point inside the brackets the path's own, where a
point before them is the stream's multiplicity, `{-1}<a/b> + <a/b>` being $-1 \cdot (a\,b + a\,b)$. The multiplicative
cancellation is the quotient `u << v`, which cancels a matching suffix segment by segment, `c` against `c`, `b` against
`b`, `b` against `b`, `a` against `a`, and answers the zero on a mismatch. Extension followed by its quotient is the
identity, $(u\,v)\,v^{-1} = u$. Paths with their quotients form the polycyclic monoid [[28]](#references), an inverse
monoid with zero, not a group: the free group would keep `a/b/b/c << x/y` as a formal inverse path, while a quotient
never invents an address [[5]](../tractatus/uri.html) and answers the zero, the algebra of a stack whose pops must
match its pushes. The read is the same quotient on the left, $p^{-1}(p \cdot D) = D$ (Claim 4), and a parent step `..`
is the quotient that does not name its segment.]

```mtron
mtron> <a/b/b/c> << <a/b/b/c>
==><>
mtron> <a/b/b/c> << <b/c>
==>a/b
mtron> <a/b/b/c> << <b/x>
mtron> <a/b/b/c>.mult(<x/y>) << <x/y>
==>a/b/b/c
```
**Directions.**

- *Rank.* A product of branches is a rank-one tensor, and Claim 2 says when a sum of paths is one. The fewest
  products that sum to a structure is its tensor rank, which is NP-hard to compute [[12]](#references). Is the most
  compact layout of
  a structure a rank decomposition?
- *Sharing.* mtron factors out a common prefix and suffix. Factoring out every shared subtree instead gives a directed
  acyclic graph: the minimal automaton of the structure's paths, whose states are its distinct subtrees (the
  Myhill–Nerode theorem [[13]](#references)). Is the minimal automaton the most shared layout, and how far is the sound
  sum from
  it? [To be written: `!*` makes that sharing explicit. Two leaves $b$ and $c$ that hold `!*<w>` have one quotient,
  $b^{-1}D = c^{-1}D = w^{-1}D$, so they are one state, and $b\,W + c\,W = (b + c)\,W$ with $W = w^{-1}D$ stored
  once: the right factoring a record cannot do by itself (Placement). Sharing is free for reads, not for writes. A
  store may share two equal subtrees behind every read (Claim 5) but must copy them apart before a write to either,
  while `!*` shares one identity, so a write at $w$ shows at both leaves.]

## The Many Referents of the Uri Reference

A uri is not a reference but a package of references. Its scheme refers to a space, its authority to a place, its
path to a location in the space, its query to the processors, contracts and marks that act there, its points to a
count, and its vid to where the uri itself is kept. Every way of amending a uri changes one of its referents, and each
is one of three things: ring algebra on the address, a coordinate of the address, or something bound at its leaf.

[To be written: the reading of the table, kind by kind. The three ways back, which are easily blurred: the quotient
goes back and cancels, the converse walks the route reversed and never cancels, and the negation takes away in a sum.
Which amendments are free to place apart (a sum, a branch, a host branch) and which colocate (a product, a factored
branch). The two loci of a point, inside the brackets the ring's scalar and before them the stream's mass. Each
component of the package is a projection onto its referent, which is the fiber bundle of a uri (*Placement*).]

| kind        | spelling           | example                           | what it amends                   | in the ring                              |
|-------------|--------------------|-----------------------------------|----------------------------------|------------------------------------------|
| path        | concatenation      | `a/b/c`                           | extends                          | the product, $a\,b\,c$                   |
| path        | branch             | `{a/b,c/d}`                       | sums paths                       | the sum, $a\,b + c\,d$                   |
| path        | factored branch    | `a/{b,c}/d`                       | a sum inside a path              | distributivity, $a\,(b + c)\,d$          |
| path        | empty uri          | `<>`                              | no step                          | the unit $\varepsilon$                   |
| path        | the hole           | `<noobj>`                         | nothing to reach                 | the zero                                 |
| path        | absolute, relative | `/a/b`, `a/b`                     | the root, the variable stack     | the root as a step                       |
| path        | own root           | `~/a`                             | the machine's own address        | the machine's coordinates                |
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
| coordinate  | scheme             | `g:V/1`                           | the space                        | a fiber                                  |
| coordinate  | authority          | `//1/a/b`                         | the place                        | the place coordinate                     |
| coordinate  | endpoint           | `ws://localhost:1111/mtron`       | a transport                      | a place's authority                      |
| coordinate  | host branch        | `//{0,1}/a`                       | a sum of places                  | the sum over places                      |
| coordinate  | prefix path        | `//0//1/b`                        | switches machines                | a hop, `//0 * //1/b`                     |
| coordinate  | a branch anywhere  | `<{ws,http}://{hostA,hostB}/a/b>` | sums every coordinate            | four addresses                           |
| coordinate  | host by address    | `//192.168.1.5/a`                 | an IP literal                    | a place                                  |
| query       | parameter          | `a/b?x=1`                         | a named value                    | one canonical spelling                   |
| query       | placed mark        | `/data/g?hop=0`                   | read the place's own share       | $\Delta_{\text{self}}$                   |
| query       | tree budget        | `sum?hop=2()`                     | plan two levels                  | the hop axis                             |
| query       | processors         | `a?docq`, `?incrq`, `?subq`       | attaches a processor             |                                          |
| query       | contract           | `plus?int<=int`                   | dom and rng                      | `plus?rng=int&dom=int`                   |
| query       | arguments          | `plus?int<=int(int)`              | the argument types               | `?args=`                                 |
| type        | a uri as a type    | `int::T`                          | names a type                     | a tid                                    |
| type        | type coefficients  | `{2}str{3}::T`                    | a type's span and point          | `{span}type{point}::T`                   |
| type        | generic            | `A`, `B`                          | a type variable                  |                                          |
| type        | poly type          | `lst[{2}str]`                     | a poly's slots                   |                                          |
| binding     | vid                | `5@a`                             | an obj's address                 | reference meets referent                 |
| binding     | queried vid        | `5@</a?b=1>`                      | a vid that carries a query       | written bracketed                        |
| binding     | template           | `<//localhost:${_ + 1111}/${_}>`  | a computed segment               | evaluated where it is written            |
| binding     | brackets           | `<user@mail>`, `</a?b=1>`         | the locus of a coefficient       | written around `@`, `.` and a query      |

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
mtron> <//0> * <//1/b>
==>//0//1/b
mtron> <//0>.mult(<//1>.plus(<//2>))
==><{//0//1,//0//2}>
mtron> <//{0,1}/a>.-<
==>//0/a
==>//1/a
mtron> <{ws,http}://{hostA,hostB}/a/b>.-<
==>ws://hostA/a/b
==>ws://hostB/a/b
==>http://hostA/a/b
==>http://hostB/a/b
```
# Structures and Reads

**Definition 4 (structure).** Let $X$ be the objects of [[1]](./stream-ring-theory.md). A *structure* is a finite
sum of arrows from paths to objects,

$$
\begin{equation*}
D = \sum_i c_i\,(u_i \Rightarrow x_i), \qquad u_i \in \Sigma^*,\quad x_i \in X,
\end{equation*}
$$

where an arrow into the zero is no arrow, $u \Rightarrow 0 = 0$. A reference extends a structure on the left,
$p \cdot (u \Rightarrow x) = (pu \Rightarrow x)$, bilinearly, and the structures form a left $\mathcal{U}$-module
$\mathcal{D}$.

An arrow $u \Rightarrow x$ stores the object $x$ at the address $u$. Its coefficient is the number of copies stored
there, the *point* of [[2]](./span-and-point-coefficient-algebra.md). A key-value store is a structure whose arrows
leave flat keys, a document store one whose arrows leave paths into nested documents, and a file system one whose
arrows leave directory paths. So is every store that keeps objects at addresses. A relational database is a structure
whose arrows leave a table, a row's key, and a column, and end at the cell where the row and the column cross. An HTML
or XML page is one whose arrows leave its nested tags and each child's place among its siblings, and a YAML, JSON, or
TOML file one whose arrows leave nested keys and list indices. A spreadsheet, a matrix, a property graph, a triple
store, a wide-column store [[23]](#references), an object store, the domain name system, a directory service, a message
broker's topics (whose wildcards, `+` and `#`, metatron's paths borrow), a web service's resources, a time series, and a
git repository are structures too, and each one's addresses are paths:

| space                 | its arrows leave                                 | an arrow                                                |
|-----------------------|--------------------------------------------------|---------------------------------------------------------|
| key-value store       | a flat key                                       | `/session_42 => 'marko'`                                |
| document store        | a path into nested documents                     | `/people/marko/address/city => 'Santa Fe'`              |
| file system           | directories, then a file's name                  | `/home/marko/todo.txt => 'sail south'`                  |
| relational database   | a table, a row's key, a column                   | `/person/42/name => 'marko'`                            |
| spreadsheet           | a sheet, a column, a row                         | `/budget/B/7 => 120.0`                                  |
| HTML, XML             | nested tags, and each child's position           | `/html/body/div/0/p/2 => 'ahoy'`                        |
| YAML, JSON, TOML      | nested keys and list indices                     | `/database/replicas/0/port => 5432`                     |
| matrix, tensor        | one index per axis                               | `/m/0/2 => 7`                                           |
| property graph        | a vertex, then a property or an edge's label     | `/g/V/1/knows => {/g/V/2,/g/V/4}`                       |
| triple store (RDF)    | a subject, then a predicate                      | `/marko/knows => josh`                                  |
| wide-column store     | a row key, a column family, a qualifier          | `/com.cnn.www/anchor/cnnsi.com => 'CNN'`                |
| object store          | a bucket, then a key whose slashes it keeps flat | `/photos/2026/11/sunset.png => 0x89504E47`              |
| domain name system    | its labels, read from the root                   | `/com/example/www => '203.0.113.7'`                     |
| directory (LDAP)      | a distinguished name, read from the root         | `/com/example/people/marko/mail => 'marko@example.com'` |
| message topics (MQTT) | topic levels                                     | `/home/kitchen/temperature => 21.5`                     |
| web resources (REST)  | collections and identifiers                      | `/users/42/orders/7/total => 19.99`                     |
| time series           | a metric, a series, a timestamp                  | `/cpu/host1/1795564800 => 0.42`                         |
| git repository        | a ref, or a commit and a path in its tree        | `/refs/heads/main => '4b472e6'`                         |

Two of them spell their paths backward. A domain name and a distinguished name write the leaf first,
`www.example.com`, so the path is the converse of the spelling (Definition 3). An edge of the graph ends at another
vertex's address, so a traversal reads through a value into the structure again, which is the join of records
(Definition 10). The definition does not tell them apart, and that is its purpose: one algebra for every space.

[To be written: the thesis stated formally. Forgetting the objects maps a structure to its skeleton,
$\sigma(D) = \sum_i c_i\,u_i$, the reference it answers to. The objects enter only at the leaves, so a structure is a
polynomial in the segments whose coefficients are objects, $u \Rightarrow x = u \otimes x$, the tensor reading of
arrows. A space is the expanded form, each `uri => obj` one leaf, and a record the factored form. Writing a record at a
path is the module action $p \cdot (u \Rightarrow x) = (p\,u \Rightarrow x)$, which the tractatus's cascading
resolution reads back [[5]](../tractatus/uri.html).]

[To be written: the dilated triple [[27]](#references) as the running example. A triple $(s, p, o)$ is the path
$s\,p\,o$, and its dilation $T_\tau$, the triples that contextualize it, is a structure at its leaf,
$s\,p\,o \Rightarrow T_\tau$: the context sits below the triple's path, so `*/marko/knows/apepe/#` reads it, and each
supplementary triple has a dilation of its own, so the structure nests. A named graph, the quad $(s, p, o, g)$, adds one
more coordinate to the address, as a place does.]

**Definition 5 (read).** The *read* of $D$ at a path $p$, the *subtree* of $D$ at $p$, and the *part* of $D$ below
$p$ are

$$
\begin{equation*}
D(p) = \sum_{u_i = p} c_i\,x_i,
\qquad
p^{-1}D = \sum_{u_i = p\,v_i} c_i\,(v_i \Rightarrow x_i),
\qquad
\pi_p(D) = \sum_{u_i = p\,v_i} c_i\,(u_i \Rightarrow x_i).
\end{equation*}
$$

A *wildcard* reads every child, $D(p \ast q) = \sum_{\sigma \in \Sigma} D(p\,\sigma\,q)$.

The read is a lookup, the subtree is a change of directory to $p$, and the part is everything below $p$ with its
address kept. A wildcard reads a whole level: on a matrix stored row by row, `*m/0/+` is the first row and `*m/+/0` the
first column.

A read by a factored address is the sum of the reads of its paths, and it walks their shared prefix once:

```mtron
mtron> [a=>[b=>[c=>1,d=>2],e=>4]].>>a/{b,e}
==>[c=>1,d=>2]
==>4
```
$$
\begin{equation*}
\big(a\,(b + e)\big)^{-1}D = (a\,b)^{-1}D + (a\,e)^{-1}D = \big((c \Rightarrow 1) + (d \Rightarrow 2)\big) + 4
\end{equation*}
$$

[To be written: the structure of a record reflects the structure of its address. The address that reads a record whole
is its skeleton, factored.]

[To be written: a read is an inner product. In the path basis, $\langle u, v\rangle$ is $1$ when $u = v$ and $0$
otherwise, so a read extracts a coefficient, $D(p) = \langle p, D\rangle$, and reading a structure by a reference $H$
is $\langle H, D\rangle = \sum_u H(u)\,D(u)$. The dilated triple's context comparison,
$|H \cap T_x| > |H \cap T_y|$ [[27]](#references), compares two such reads.]

**Claim 4 (reads are linear).** For structures $D, E$ and paths $p, q$: $(D + E)(p) = D(p) + E(p)$,
$p^{-1}(D + E) = p^{-1}D + p^{-1}E$, $(pq)^{-1}D = q^{-1}(p^{-1}D)$, and $p^{-1}(p \cdot D) = D$.

<!-- quarry: Theorem 2, with its live proof (referential distributivity through recs) -->

Linearity is the license to fan a read out. A read of a structure split across places is the sum of the reads of its
parts: each place answers for what it holds, and the answers add.

**Directions.**

- *Derivatives.* The subtree $p^{-1}D$ is a left quotient, Brzozowski's derivative [[6]](#references) taken by a whole
  path. His
  identity splits a language into its empty word plus each letter followed by its derivative. A structure splits the
  same way, $D = D_\varepsilon + \sum_{\sigma \in \Sigma} \sigma \cdot \sigma^{-1}D$, where $D_\varepsilon$ holds the
  arrows stored at the empty path, so a structure is determined by its reads. Is a layout a representation of a
  coalgebra, and is the equivalence of layouts bisimulation [[14]](#references)?
- *A fundamental theorem.* Extension undoes a read, $p^{-1}(p \cdot D) = D$. A read undoes extension up to the rest of
  the structure, $p \cdot p^{-1}D = \pi_p(D)$. Is there a calculus of data in which writes integrate what reads
  differentiate?

# Layouts

**Definition 6 (layout).** A *layout* of a structure $D$ is a sum $D = O_1 + \cdots + O_m$ of *objects*, each an
expression stored as one unit. Two layouts are *equivalent* when they denote the same structure.

A matrix $m$ with entries $a_{ij}$ has an entry-wise, a row-wise, and a nested layout, which are equivalent by
distributivity:

$$
\begin{equation*}
\sum_{i,j} \big(m\,i\,j \Rightarrow a_{ij}\big)
\;=\; \sum_{i} m\,i \cdot \Big(\sum_{j} \big(j \Rightarrow a_{ij}\big)\Big)
\;=\; m \cdot \Big(\sum_{i} i \cdot \sum_{j} \big(j \Rightarrow a_{ij}\big)\Big).
\end{equation*}
$$

The first stores every entry as its own object, the second one object per row, and the third the whole matrix as one
object. A column read answers alike in the row-wise layout `m` and the nested layout `n`:

```mtron
mtron> m/0 -> [0,1,2,3]
==>[0,1,2,3]
mtron> m/1 -> [4,5,6,7]
==>[4,5,6,7]
mtron> n -> [[0,1,2,3],[4,5,6,7]]
==>[[0,1,2,3],[4,5,6,7]]
mtron> *m/+/0
==>0
==>4
mtron> *n/+/0
==>0
==>4
```
**Claim 5 (layout invariance).** Equivalent layouts give the same answer to every read, subtree, and wildcard
read.

<!-- quarry: Theorem 3; the tractatus runs the three matrix layouts live -->

This is the guarantee a distributed store needs to move data without breaking its clients. Re-factor the term, by
splitting a document into keys or gathering keys into a document, and no read changes. Only the cost of a read
changes, which the tractatus tabulates for the three matrix layouts [[5]](../tractatus/uri.html).

**Claim 6 (what a layout shows).** The number of objects in a layout is not a function of the structure it
denotes.

<!-- quarry: Proposition 3, with its live proof (counts 1 and 2; the sum of the expanded layout is the nested one) -->

**Directions.**

- *Layout-safe instructions.* An operation survives every change of layout exactly when it factors through the
  structure. Reads do. Counting objects, ordering them, and measuring a poly's length do not. Is this the same
  partition of the instruction set as the floatable runs and the cuts of
  [[4]](./ring-theoretic-distributed-computing.md)?
- *Cost.* A read's cost accumulates along a path, and a planner keeps the cheapest layout. A factorization is priced
  by evaluating it in the tropical semiring $\langle \mathbb{R} \cup \{\infty\}, \min, + \rangle$. Choosing the
  cheapest factorization of a term generalizes choosing the cheapest parenthesization of a matrix chain, which dynamic
  programming solves [[15]](#references).

# Placement

**Definition 7 (placement).** A *placement* of a structure $D$ over places $1, \ldots, k$ assigns each object of a
layout to one place. Place $j$ holds $D_j$, so $D = D_1 + \cdots + D_k$. The maps $\pi_j$ that keep each place's
arrows form a complete set of orthogonal idempotents [[8]](#references):

$$
\begin{equation*}
\pi_1 + \cdots + \pi_k = 1, \qquad \pi_i\,\pi_j = 0 \;\; (i \neq j), \qquad \pi_j^2 = \pi_j.
\end{equation*}
$$

The idempotents are the shard predicates of a store: every arrow is held at exactly one place.

**Claim 7 (the data shard identity).** For a placement, a path $p$, and a cut $r$ of
[[4]](./ring-theoretic-distributed-computing.md) with combiner $C(r)$,
$D(p)\,r = \big(D_1(p)\,r + \cdots + D_k(p)\,r\big)\;C(r)$.

<!-- quarry: Theorem 4 -->

Read from right to left, the identity sends the program to the data: each place folds what it holds at $p$, and the
partials meet at home. This is entry B of the menu in [[4]](./ring-theoretic-distributed-computing.md), the data-local
shard.

**Claim 8 (factoring colocates).** A placement holds an object $p \cdot (E + F)$ at a single place. The
equivalent layout with the two objects $p \cdot E$ and $p \cdot F$ admits every placement of the first, and also
those that hold the two apart.

<!-- quarry: Theorem 5 -->

The object is the unit of placement, so the product in a term is what keeps data together.
`[a=>[b=>[d=>1],c=>[d=>2]]]` is one object and lives at one place. Its expansion is two objects that a placement may
send to two continents, and every read of the pair answers as before (Claim 5).

**Claim 9 (replication needs idempotence).** Suppose two places hold a common part $R$. A commutative monoid fold
over the sum of their reads answers as it would over $D$ alone, for every $R$, if and only if it is idempotent,
$x \oplus x = x$.

<!-- quarry: Theorem 6, with its live proof ({1,1} is {2}1; sup answers 1) -->

A maximum over two replicas of a part is the maximum; a sum over them counts the part twice.

**Claim 10 (a point is a share).** For $n = n_1 + n_2$,
$n\,(p \Rightarrow x) = n_1\,(p \Rightarrow x) + n_2\,(p \Rightarrow x)$.

<!-- quarry: Proposition 4 -->

[To be written: the place as a coordinate of the address. A route is the rule that computes the place from the path,
the hash of its leaf, so $\pi_j$ keeps the fiber over place $j$, and a placed read (`?hop=0`) reads inside one fiber.
The address is the protocol: no envelope carries an arrow, and each part of its address is matched by what a place
already has, a name in its prefix table, a space's pattern, a route's hash, its own store ([[24]](#references), figure
7). The fiber bundle of a uri: locally an address is the product of its coordinates, but the place coordinate depends
on the leaf, which is the twist. The prefix tables are its charts, whose transitions are identities when every place
names the others alike, a flat bundle; a door's `localize()` projects an address onto the place's own coordinates; and
a `?hop` tree nests the place coordinate, a tower of bundles. In the waveform reading the $\pi_j$ are spectral
projectors, each place holding a band of paths.]

[To be written, co-retrieval is colocation [[29]](#references):

- *The walk is the place.* A uri is read two ways at once: `a/b/d` is the walk that retrieves $1$ and the address where
  $1$ is stored. Address data by the walk that reads it, and what is retrieved together is stored together by
  construction. The "non-random morphism between logical and physical adjacency" a scalable store needs is the route.
- *The hashed segment is the cluster boundary.* A route hashes one segment of the path. Below that segment the subtree
  is one fiber and stays together; across siblings the placement is uniform. So colocation is a schema decision: the
  key that walks share belongs at the hashed depth.
- *The memory hierarchy as the anatomy of a uri.* The post's table, re-read as address components:

  | structure               | memory level     | in the address                                   |
  |-------------------------|------------------|--------------------------------------------------|
  | id                      | register         | the vid                                          |
  | property                | L1 cache         | an entry, `v/name`                               |
  | incidents               | L2/L3 cache      | the fold of arrows by tail, `[v=>{…}]`           |
  | adjacents               | a block of RAM   | one step, `v/+`                                  |
  | clique, cluster         | a page, a server | a prefix subtree, and the segment a route hashes |
  | super cluster, filament | a rack, a center | the authority, `//host:port`, a peer             |

- *Colocation is additive.* The fold of a bag of rels into a rec, `>-[=>]`, colocates the arrows of one tail, and it is
  rec's own sum: $\{x, y\}$ folds to the sum of the folds of $x$ and $y$, and the empty bag folds to `[=>]`. Partial
  colocations made at each place therefore recombine exactly, which is Claim 7's combiner for a fold of arrows.
- *The process carries its place.* The post ends with data hauled to a fixed processor. A traverser is a process at an
  address, and a step that crosses places ships its continuation to the data, which the target compiles where it
  lands.]

[To be written, colocated, dislocated, disconnected: a walk reaches a part of a structure by pointer, by address, or
not at all.

- *Three levels.* Colocated parts are incident in memory, one object at one place walked by pointer, as
  `[a=>[b=>[d=>1],c=>[d=>2]]]` is (Claim 8). Dislocated parts lie apart in memory and are walked by address:
  $a\,b\,d + a\,c\,d$ at Japan and Ohio, one root across two places. Disconnected parts share no walk: with $c$'s
  branch under another root, $a\,b\,d + y\,c\,d$ has no common left factor, and no read at $a$ reaches $2$ at any
  cost. Disconnection is relative to a root, since $2$ still reads at $y\,c\,d$; only the walk from $a$ is missing.
- *Reads wait on places.* A read or a delete at $p$ visits each place $j$ with $D_j(p) \neq 0$. Factored, the read at
  $a$ is one visit; expanded, it waits on Japan and on Ohio, and so does a delete at $a$ (Claim 12). A read of the
  whole across places also joins instants: a writer updates Japan and then Ohio, and a reader that reads Japan before
  the first write and Ohio after the second holds a whole that never existed.
- *Writes meet in objects.* The object is the unit of placement (Claim 8), so it is also the unit a write rewrites.
  Overwrites at $a\,b\,d$ and $a\,c\,d$ touch disjoint paths and need no order between them (Claim 11), yet factored
  they rewrite one record and take turns, while expanded they touch two objects and run apart.
- *Space and time.* Colocation constrains space: the writers of the parts meet at one place, and a read of the whole
  is one visit. Dislocation constrains time: a read of the whole waits on every place, and the writers of the parts
  never meet. Disconnection constrains neither, because it relates nothing. This is [[29]](#references) read both
  ways: what is read together in time is stored together in space, and what is stored apart in space is read
  together only over time.
- *`!*` glues.* An auto reference `!*<q>` held at $p$ replaces the leaf with the structure under $q$, so
  $p^{-1}D = q^{-1}D$. Holding `!*</y/c>` at $a\,c$ makes the read at $a$ answer
  $(b\,d \Rightarrow 1) + (c\,d \Rightarrow 2)$ again, the colocated record's answer, while $2$ stays at $y\,c\,d$:
  one copy, two addresses. A disconnected part becomes a dislocated one without moving. Reads resolve `!*`, so the
  same code runs on a record held inline and on one spread through `!*`: Claim 5 holds across the glue, and only the
  cost differs, since each read crosses to $q$'s place. When $p$ and $q$ lie at different places, the glue is an
  entry of an off-diagonal block (Directions, *Peirce blocks*).

In mtron, one walk crosses every scope a uri names. `x` is a variable on the machine's stack and holds a glue to
`/usr/marko/data`, a path in a space the machines of the JVM share. The record stored there glues its key `a/b` to `c`,
a variable on the stack again, and `c` glues to a page on the web. A `|` stores a glue unfired, as the record does for
the glue it holds, though echoing the write of `c` already reads the page through it. The reads of `x` and `x/a` fire
only the glues on their walk, and the cast at the end turns the page itself into mtron, a record:

```mtron
mtron> x -> |!*/usr/marko/data
mtron> /usr/marko/data -> [a=>[b=>!*c]]
==>[a=>[b=>!*c]]
mtron> c -> |!*<http://markorodriguez.com>
==>
   html::"""<!DOCTYPE html>
   <html lang="en"><head>
   ...
mtron> *x
==>[a=>[b=>!*c]]
mtron> *x/a
==>[b=>!*c]
mtron> *x/a/b.as(rec::T)
==>[html=>[head=>[
            title=>'Marko A. Rodriguez',
            out=>[
             [tag=>meta,charset=>'utf-8'],
             [
              tag=>meta,
              http-equiv=>'X-UA-Compatible',
              content=>'IE=edge'],
             [
              tag=>meta,
   ...
```
- *Three references, three levels.*

  | reference | binds                                        | what it holds                       | level                |
  |-----------|----------------------------------------------|-------------------------------------|----------------------|
  | `*q`      | once, when it runs (by value)                | a copy, no longer the data          | disconnects          |
  | `!*q`     | at every read (by name)                      | the address, followed on every read | dislocates           |
  | `@q`      | to the defacto location (by value@reference) | a value whose writes go home        | colocates the writes |

  `*` cuts, `!*` reconnects by address, and `@` names the one place where the object's writes meet, where data must
  synchronize (Claim 11).
- *Replication is colocation once per reader.* A copy beside each reader is read in place and paid for at writes,
  since a delete must reach every copy (Claim 12), and it folds as the original only under an idempotent fold (Claim 9).
- *Factoring is a layout, gluing is a meaning.* A store may refold or expand behind every read (Claim 5), but it may
  not glue on its own. A glue shares one identity, so a write under $q$ shows at $p$ too, and parts that are merely
  equal stay apart for writes (Compression, *Sharing*).
- *Figure.* Figure 1's two layouts and a third beside them, $c$'s branch under $y$ and cut off from $a$, with the glue
  $a\,c \to y\,c$ drawn as the arrow that reaches across.]

**Directions.**

- *Peirce blocks.* A complete set of orthogonal idempotents cuts a ring into blocks $e_i R\, e_j$, the way a block
  matrix is cut [[8]](#references). When the objects of a structure are themselves addresses, as references are, the
  structure is a
  relation between addresses, and its blocks $\pi_i D \pi_j$ with $i \neq j$ hold the references from place $i$ to
  place $j$. Is the communication cost of a placement the mass of its off-diagonal blocks? Is the best placement then
  a minimum cut of the reference graph [[16]](#references), approximated from its spectrum [[17]](#references)?
- [To be written: a triple and its dilation as one unit of placement. Factored, $s\,p\,o \cdot T_\tau$ is one object at
  one place (Claim 8), and a dilation's arrows that cross places are the off-diagonal blocks above, its communication
  cost [[27]](#references).]
- *Overlapping shares.* The deal of [[4]](./ring-theoretic-distributed-computing.md) needs only
  $\sum_j \pi_j = 1$, while a placement needs orthogonality too. Shares that overlap are replication, and Claim 9
  states what it costs. What does a deal with overlapping shares compute?
- *Entry B.* `law_shard` lowers Claim 7 for an address that names its machines (`*//{0,1}/…`) and for a data set its
  space places by route, each part read where it lives [[24]](#references). A bag of rels is not yet placed by row.
  The fold `>-[=>]` now keys a bag's arrows by their tail into one rec, and what remains is a routed write that places
  that rec's entries by row, untested end to end.
- *Following the writes.* A store free to refold behind every read can follow its writes as well: factor what is read
  whole and expand what is written in parts. Is the best layout a function of the read and write mix alone, and can a
  store move between layouts while both run?
- *Writes below a glue.* Does a write at $p\,r$, below a glue at $p$, land at $q\,r$ or cut the glue? Does a delete at
  $p$ remove the glue and leave the data under $q$ (Claim 12)?
- *Whose `c`.* A relative uri is relative to the machine whose processor runs the code. The record at `/usr/marko/data`
  lies in a space every machine of the JVM shares, and its `!*c` glues to the `c` of whichever machine reads it: a
  relative glue is scoped dynamically, while `!*<../b>` reads the record that holds it and is scoped lexically. A walk
  shipped to another place resolves its relative glues there. Is a relative glue then a parameter of the structure,
  which is one structure per machine that walks it?
- *The connection.* In the bundle of the place coordinate above, is `!*` the connection: the rule that carries the
  fiber over one place into the fiber over another?

# Writes and Deletes

**Definition 8 (writes).** A *write* adds, $D \mapsto D + E$. A *delete* at a path $p$ removes the part below it,
$\delta_p = 1 - \pi_p$. An *overwrite* stores $x$ at $p$ alone,
$\omega_{p,x}(D) = \delta_p(D) + (p \Rightarrow x)$.

**Claim 11 (sums commute, overwrites do not).** Writes commute. For overwrites at one path,
$\omega_{p,y} \circ \omega_{p,x} = \omega_{p,y}$, so the order of two overwrites decides the result.

<!-- quarry: Theorem 7, with its live proof (plus in either order; update keeps the last) -->

Writes that are sums need no coordination: replicas that receive them in any order agree, which is the reading of
conflict-free replicated data types as sums [[9]](#references). Two overwrites racing on one path need an order.

**Claim 12 (two ways to delete).** A delete distributes over a placement,
$\delta_p(D_1 + \cdots + D_k) = \delta_p(D_1) + \cdots + \delta_p(D_k)$, and needs to know nothing about what it
removes. A subtraction $D - c\,(p \Rightarrow x)$ removes an arrow only when it knows the arrow.

<!-- quarry: Theorem 8, with the two live deletes: a sum with the anti-object, and >>= [b=>none] -->

**Claim 13 (the zero names no delete).** Since $k \Rightarrow 0 = 0$, the record $[k \Rightarrow 0]$ is the empty
record, and writing it changes nothing.

<!-- quarry: Proposition 5, with its live proof ([b=>noobj] is [=>]; >>= [b=>none] deletes) -->

`none` is a scar: a mark outside the ring that an update reads as $\delta_k$, because the ring's own zero cannot say
*delete*. The ring may have a delete of its own.

**Claim 14 (a delete is an idempotent).** Read records as relations (Definition 9), and take the parametric unity
$1 \Rightarrow 1$ of [[3]](./parametric-identities-in-ring-theory.md). Then
$\big((1 \Rightarrow 1) - (k \Rightarrow k)\big) \cdot D = \delta_k(D)$, and
$(1 \Rightarrow 1) - (k \Rightarrow k)$ is idempotent.

<!-- quarry: Theorem 9. Live today: [(b=>b)].mult([(a=>1),(b=>2)]) keeps b. The difference waits on an arrow's coefficient being placed once ([{-1}(b=>b)] prints [{-1}b=>{-1}b]). -->

**Directions.**

- *Traces.* Two writes commute when they touch disjoint paths, or when both are sums. A log of writes, taken up to
  swapping independent neighbors, is a Mazurkiewicz trace [[18]](#references). Do replicas converge exactly when they
  hold the same
  trace? Is the coordination-free fragment exactly the additive one? That would be a data analogue of the CALM
  theorem [[19]](#references), with conflict-free replicated data types [[9]](#references) as its sums.
- *Relational algebra.* A type is a predicate, and a predicate $P$ is a diagonal idempotent,
  $\Delta_P = \sum_{x \in P} (x \Rightarrow x)$. Composing with $\Delta_P$ selects, composing with $1 - \Delta_P$
  deletes, composing with a bijection renames, and composing with a relation joins. Are Codd's
  operators [[7]](#references) the
  relation ring acting on structures?
- *Complement.* Tarski's algebra of relations [[20]](#references) has union, composition, converse, identity, and
  complement. The
  record ring of the next section has union, composition, identity, and the converse as its span $-1$ (Claim 18). The
  complement of a key, $(1 \Rightarrow 1) - (k \Rightarrow k)$, exists because the unity is parametric. Is the scar
  the missing complement?

# Polys: Space and Time

> **Monos, polys, and calls.** metatron's type system has three kinds of object. A *mono* is one value: a `bool`, an
> `int`, a `real`, a `str`, a `uri`, or `bytes`. A *call* computes: an `inst` or a `code`. A *poly* binds objects
> together: a `rec`, a `lst`, or a `rel`, the single arrow a record sums. The tractatus calls the polys *polynomial data
> structures* [[22]](../tractatus/poly.html), and the name is exact. A polynomial is a sum of terms, each a coefficient
> times a product of variables. A record is such a sum,
> $[a \Rightarrow 1, b \Rightarrow 2] = (a \Rightarrow 1) + (b \Rightarrow 2)$ (Definition 9). A list is such a
> product, $[x, y, z] = x\,y\,z$, a monomial whose variables do not commute (Definition 11), and a brace in a slot
> makes it a sum, $[x, \{y, z\}] = x\,y + x\,z$. In both, a coefficient counts a term's copies, the point of
> [[2]](./span-and-point-coefficient-algebra.md). The variables are objects of every kind, polys included, and a
> poly's operations read a variable only by equality or a predicate (Claim 27). A uri is a mono, one address, though
> its own value is a polynomial in segments (Definition 2).

A record and a list are the polys that collect, and every program builds both. They extend a structure in two
directions. A record extends it through *space*. It is a branch of arrows out of its keys, so its comma is a $+$, and
two records superpose wherever their keys meet. A list extends it through *time*. It is a word of objects, so its comma
is a $\cdot$: a timeline whose moments follow one another. In both, $+$ branches and $\cdot$ composes.

In both, too, the operations rearrange structure only. A poly compares what it holds, by equality or by a
predicate, and never applies its contents' own operations: adding two lists of numbers never adds a number. The
contents' operations enter at one place, where a poly is run as a program (Claim 22).

| poly               | extends through | its comma | $+$    | $\cdot$       | converse  |
|--------------------|-----------------|-----------|--------|---------------|-----------|
| record `[k=>v, …]` | space           | $+$       | merge  | join          | transpose |
| list `[x, y, …]`   | time            | $\cdot$   | branch | concatenation | reversal  |

## Records

**Definition 9 (record).** A record is the sum of the arrows out of its keys,
$[k_1 \Rightarrow v_1, \ldots, k_n \Rightarrow v_n] = \sum_i (k_i \Rightarrow v_i)$. A record nested at a key extends
the key, $\big(k \Rightarrow [j \Rightarrow v]\big) = (kj \Rightarrow v)$.

**Claim 15 (merge is the sum).** Records merge the way structures add. Below a shared key they merge,
$(k \Rightarrow E) + (k \Rightarrow F) = k \cdot (E + F)$; at a shared address their values branch; and a key into the
zero vanishes. Merge is a commutative monoid whose identity is the empty record.

<!-- quarry: Theorem 10, with its live proof -->

Merge is what a multimap does: put two records together, and a key they share holds both values.

```mtron
mtron> [a=>b,c=>d] + [b=>e,d=>f]
==>[a=>b,c=>d,b=>e,d=>f]
mtron> [a=>b] + [a=>c]
==>[a=>{b,c}]
mtron> [a=>[x=>1]] + [a=>[y=>2]]
==>[a=>[x=>1,y=>2]]
```
The first answers `[a=>b,c=>d,b=>e,d=>f]`. The second branches the values at the shared key, `[a=>{b,c}]`, and the
third merges below it, `[a=>[x=>1,y=>2]]`, because a nested record extends its key.

The record's product is a lookup through two records: follow an arrow out of a key, then continue along the arrow out
of the value it reached.

**Definition 10 (join).** For arrows $a \Rightarrow b$ and $h \Rightarrow r$,

$$
\begin{equation*} (a \Rightarrow b) \cdot (h \Rightarrow r) = [\,b \vDash h\,]\;\big(a \Rightarrow (b \Rightarrow r)\big),
\end{equation*}
$$

where $[\,b \vDash h\,]$ is $1$ when the second record holds $h$ at $b$'s address (the key, a path through it, or a
stored pattern $b$ matches, read as every read is, in any layout), or when $h$ is a program or a type that answers
$b$, and $0$ otherwise. The join keeps the middle: its product is the walk $a \Rightarrow b \Rightarrow r$. The range
$r$ is a value, a program included, and is never run, so `[a=>5] * [_=>plus(1)]` is `[a=>5=>plus(1)]`. A span is the
object's, so `<b>{5}` is the one object `b/b/b/b/b`, and only a key equal to it, or a pattern it matches, meets it. As
$\Rightarrow$ nests to the right, a walk ends at its innermost range and the join splices there, and a record held at a
key is the walks through its keys (Definition 9). The join extends bilinearly to records, a point multiplying onto the
joined walk. A predicate's test is a filter: it keeps or drops an arrow, and never counts it.

**Claim 16 (the record ring).** Records in merge's normal form (no empty record held at a key, a key's records merged
into one) form a ring under merge and join, with the empty record $[\Rightarrow]$ as zero and the parametric unity
$1 \Rightarrow 1$ of [[3]](./parametric-identities-in-ring-theory.md) as unity (`[_=>_]`, the walk of length zero at
every object). On records whose keys and ranges are values it is the path algebra of the graph their arrows draw, and
contracting each walk to its endpoints maps it onto the ring of finitely supported matrices over the objects with the
parametric unity adjoined, the join onto the matrix product. A key that is a predicate $P$ is the diagonal idempotent
$\Delta_P$ followed by the arrow's head.

A database engineer has met this ring under other names. A record is a sparse matrix, or a two-column table, and the
join is the relational join of the first record's values with the second's keys, keeping the joined column, with
bag semantics: two routes through different middles are two walks, and projecting to the outer columns, the
contraction, counts them in the coefficient of $a \Rightarrow e$. A predicate key is a `WHERE` clause, and the unity is
the table that maps everything to itself.

```mtron
mtron> [a=>b,c=>d] * [b=>e,d=>f]
==>[a=>b=>e,c=>d=>f]
mtron> [1=>2] * [?>1=>3]
==>[1=>2=>3]
mtron> [a=>b,a=>c] * [b=>e,c=>e]
==>[a=>{b=>e,c=>e}]
```
These answer `[a=>b=>e,c=>d=>f]`; `[1=>2=>3]`, since `2` satisfies the predicate `?>1` and stays as the middle; and
`[a=>{b=>e,c=>e}]`, the two routes from `a` to `e`, which contract to `[a=>{2}e]`. A record negates arrow by arrow, with
the point on the value, `[a=>b].neg()` is `[a=>{-1}b]`: a point on both ends of an arrow would cancel itself.

**Claim 17 (a record's sum forgets its rows).** Merge adds arrows at their keys and keeps no record of which arrows
arrived together: if $r'$ and $s'$ exchange the values of $r$ and $s$ at a shared key, then $r + s = r' + s'$. Arrows
stay together only below a shared address, as in $(p \Rightarrow r) + (q \Rightarrow s)$, and the address that keeps
them together also colocates them (Claim 8).

```mtron
mtron> [name=>marko,age=>29] + [name=>josh,age=>32]
==>[name=>{marko,josh},age=>{29,32}]
mtron> [name=>marko,age=>32] + [name=>josh,age=>29]
==>[name=>{marko,josh},age=>{32,29}]
```
Both answer the same record, `[name=>{marko,josh},age=>{29,32}]` (the second prints its ages as `{32,29}`, an order a
sum does not keep): which name went with which age is gone. In space an address is all a value has, so this is right.
Two records stay two rows only when they are filed under two row keys, the primary key of a table, and that key is also
what keeps each row in one place.

**Claim 18 (the record converse).** The converse of a record transposes its arrows,
$\big(\sum_i (k_i \Rightarrow v_i)\big)^{\smile} = \sum_i (v_i \Rightarrow k_i)$, an involution that reverses joins.
A record's span is its power under the join: $r^{2}$ reaches two arrows away, $r^{0}$ is the unity, and $r^{-1}$ is
the transpose. A span range is the sum of its powers ([[2]](./span-and-point-coefficient-algebra.md), Definition 3),
so $r^{[1,\infty)}$ is the transitive closure, finite when some power of $r$ is zero, as it is when $r$ has no cycle. A
key that is a predicate has no converse a record can list: it relates its value to every object the predicate admits.

The transpose is an inverted index, filing each key under the value it held. The square is the two-hop query, friends
of friends, and the closure is reachability. On a cycle the closure counts routes without end, so it is finite only
where the relation is acyclic.

```mtron
mtron> [a=>b]{-1}
==>[b=>a]
mtron> [a=>b,b=>c]{2}
==>[a=>b=>c]
mtron> [a=>b,b=>c]{+}
==>[a=>{b,b=>c},b=>c]
```
These answer `[b=>a]`, `[a=>b=>c]`, and `[a=>{b,b=>c},b=>c]`, every walk the arrows draw, which contract to every
pair they connect.

| record                                     | relational and graph practice                                 |
|--------------------------------------------|---------------------------------------------------------------|
| merge, $r + s$                             | multimap put, bag union                                       |
| join, $r \cdot s$                          | equi-join of $r$'s values with $s$'s keys, joined column kept |
| predicate key, $\Delta_P$                  | `WHERE` on the key                                            |
| transpose, $r^{-1}$                        | inverted index                                                |
| power, $r^{n}$                             | $n$-hop traversal                                             |
| closure, $r^{[1,\infty)}$                  | transitive closure, reachability                              |
| complement, $(1 \Rightarrow 1) - \Delta_P$ | delete the keys in $P$ (Claim 14)                             |

**Directions.**

- *Contracted or slotted.* Settled: the join keeps the middle, so the nested arrow
  $a \Rightarrow (b \Rightarrow e)$ is the route a graph traversal's `path()` reports, and contracting it to
  $a \Rightarrow e$ maps the record ring onto the relation ring. A list of records is still the join not yet taken
  (Claim 28).
- *A join through a nested record.* Settled: a nested record is the walks through its keys, so it joins on its leaves,
  and the join reads its argument by address, as every read does (Claim 5), so its layout does not matter:
  `[x=>a] * [a/b=>1]` and `[x=>a] * [a=>[b=>1]]` both answer `[x=>a=>b=>1]`.
- *Matrices.* The relation ring is the ring of finitely supported matrices, so the matrix multiplication of entry M in
  [[4]](./ring-theoretic-distributed-computing.md) is composition in this ring, and that entry's addressed union is the
  indexed sum of the next section.
- *A zero inside the type.* Settled: a sum of relations is a bag of relations, and the bag is the carrier, a bag of
  one being a bag. Its zero is the empty bag, `noobj`, which annihilates composition on both sides, and the fold
  `>-[=>]` sends a bag into the record ring's sum (*Placement*). So far mtron declares only rel's multiplicative
  monoid.
- [To be written: spreading activation [[27]](#references) is a sum over histories with decaying amplitudes,
  $H \sum_{t} (\lambda\,r)^{t} = H\,(1 - \lambda\,r)^{-1}$, a closure (Claim 18) with a point $\lambda$ on each step; at
  places it is the powers of graph traversal rings [[24]](#references), summed. A traverser that carries its walk as a
  reference ranks its next step by $\langle \text{walk}, T_\tau\rangle$.]

## Lists

A list is a timeline: a moment, then the next. It adds as alternatives add, two timelines side by side, and it
multiplies as time does, one timeline after another.

**Definition 11 (list).** A list is a word of objects, $[x_1, \ldots, x_n] = x_1 \cdots x_n \in
\mathcal{C}\langle X\rangle$, and the empty list $[\,,]$ is the empty word. A brace in a slot is a sum at that
moment, $[x, \{a, b\}, y] = x\,(a + b)\,y$, a branch, and a list in a brace is a sub-word that splices, as a path's
branch holds sub-paths: $[x, \{[a,b], c\}, y] = x\,(a\,b + c)\,y$. A stream of lists is a sum of words. The converse
of a list reverses its letters, and its span is its power (Definition 3).

**Claim 19 (the list ring).** Lists form the free algebra $\mathcal{C}\langle X\rangle$, a ring with zero $0$, the
list of one hole `[noobj]` through which no word runs, and unity $[\,,]$: the reference ring over objects instead of
segments. A list multiplies by concatenation and adds as a path adds, factoring out a common prefix and suffix,
$[a,b,c] + [a,d,c] = [a,\{b,d\},c]$, as $a\,b\,c + a\,d\,c = a\,(b + d)\,c$.

<!-- quarry: Theorem 12; its live proof runs on uris -->

A list and a uri are one algebra over two alphabets: a uri is a word of segments, a list a word of objects. What holds
for paths holds for lists: rectangular factors (Claim 2), points along a path (Claim 1), and the converse (Claim 3).

**Claim 20 (structure, not objects).** The list ring reads its letters only by equality. No sum, product, or converse
of lists applies a letter's own operations.

**Claim 21 (the list converse).** Lists with the reversal form a $*$-ring, as paths do (Claim 3), and the converse is
no inverse: $[a,b] \cdot [a,b]^{\smile} = [a,b,b,a]$. A list's converse never needs a letter's. A value run as a step
has no converse that can be listed, since a constant relates its value to every object
([[2]](./span-and-point-coefficient-algebra.md), *Negative Spans: the Converse*), but a letter is held, not run.

```mtron
mtron> [1,2,3] * [4,5,6]
==>[1,2,3,4,5,6]
mtron> [a,b,c] + [a,d,c]
==>[a,{b,d},c]
mtron> [1,2,3] + [4,5,6]
==>[{[1,2,3],[4,5,6]}]
mtron> [1,2,3]{-1}
==>[3,2,1]
mtron> [1,2]{2}
==>[1,2,1,2]
```
These answer `[1,2,3,4,5,6]`; `[a,{b,d},c]`; `[{[1,2,3],[4,5,6]}]`, two timelines that share no moment, branched at
the list's one slot, as `<1/2/3> + <4/5/6>` is `<{1/2/3,4/5/6}>`; `[3,2,1]`; and `[1,2,1,2]`. A span after a list's
closing bracket is that list's power, while a span on a letter repeats the letter in its place: `[3{2}]` is `[3,3]`.
As with uris, `x + y` is the instruction `plus(y)` applied to `x`, so a point on `x` floats over it
([[2]](./span-and-point-coefficient-algebra.md), Theorem 3), and the sum of two pointed lists is written as their
stream.

A list of steps is a program that has not been run: it can be built, spliced, and reversed as a list, and run when it
is ready.

**Claim 22 (the fold).** The ordered fold, $\mathrm{fold}$ (`>|`), is the unique ring homomorphism from the list ring
into the stream ring of [[4]](./ring-theoretic-distributed-computing.md) that sends each letter to the step it denotes,
a value to the constant that answers it and an instruction to itself:

$$
\begin{equation*}
\mathrm{fold}(u\,v) = \mathrm{fold}(u)\,\mathrm{fold}(v), \qquad
\mathrm{fold}(u + v) = \mathrm{fold}(u) + \mathrm{fold}(v), \qquad
\mathrm{fold}([\,,]) = 1.
\end{equation*}
$$

A brace in a slot folds to a branch, and a program is a list modulo the laws of its steps. The homomorphism holds up to
the cuts of [[4]](./ring-theoretic-distributed-computing.md): before a reduce, a branch folds to one reduction of the
merged stream, while the list ring distributes it. The fold commutes with the converse only where each step is its own
converse, as a filter is ([[2]](./span-and-point-coefficient-algebra.md), Theorem 14). Otherwise
$\mathrm{fold}(w)^{\smile}$ is the fold of the reversed list with each step replaced by its converse.

```mtron
mtron> [1,plus(2),plus(3)]>|
==>6
mtron> {[1,plus(2),plus(3)],[1,mult(2),plus(5)]}>|
==>6
==>7
mtron> [1,{plus(2),mult(2)},{plus(3),plus(5)}]>|
==>5
==>6
==>7
==>8
```
These answer `6`; `{6,7}`, two timelines run as two programs; and `{6,5,8,7}`. The third has a branch at each step
instead of two whole timelines, and its fold crosses them: $1 + 2 + 5$ and $1 \cdot 2 + 3$ are timelines neither list
held (Claim 26).

Written to a space, a list is laid out by its positions, as a matrix's rows are in *Layouts*: its moments become
addresses.

**Definition 12 (layout of a list).** Laid out, a list is the sum of the arrows out of its positions,
$[x_0, \ldots, x_{n-1}] \mapsto \sum_{i<n} (i \Rightarrow x_i)$.

A list is one object, and its order is a dependency, so a placement holds it whole (Claim 8). Laid out, its positions
are independent arrows that a placement may separate, and a read of the timeline needs every position back.

**Claim 23 (the indexed ring).** Laid-out lists add slot by slot and multiply by composition,
$(u \cdot v)_i = v_{u_i}$. Their zero is the empty list, and a slot holding the zero is no slot. Their unity is the
parametric unity $1 \Rightarrow 1$, which no list is.

<!-- quarry: Theorem 11, with its live proof (composition through lists of arrows) -->

**Claim 24 (linear and multilinear).** A laid-out list is linear in its slots and a list is multilinear:
$[c\,x_1, \ldots, c\,x_n]$ is $c\,[x_1, \ldots, x_n]$ in the indexed ring and $c^{n}\,[x_1, \ldots, x_n]$ in the list
ring. A list therefore negates as a whole, $-[x_1, \ldots, x_n] = (-1)\,[x_1, \ldots, x_n]$, while a point $-1$ on
every slot multiplies it by $(-1)^{n}$.

<!-- quarry: Proposition 6, with the live proof of how mtron lays out a negated span -->

**Claim 25 (no hybrid ring).** On lists that keep their empty slots, let $\oplus$ be the slot sum of the indexed
ring and $\otimes$ the concatenation of the list ring. The two share the empty list as their identity, so together
they form no ring, and $\otimes$ distributes over $\oplus$ on neither side. They satisfy the interchange law
$(a \oplus b) \otimes (c \oplus d) = (a \otimes c) \oplus (b \otimes d)$ whenever $|a| = |b|$.

<!-- quarry: Theorem 13, with the Clifford-monoid and well-definedness clauses -->

**Claim 26 (lockstep is no sum).** The slot sum, read back as words, advances two lists slot against slot:
$[x_1, \ldots, x_n] \oplus [x_1, \ldots, x_n] = 2^{n}\,[x_1, \ldots, x_n]$, where a sum doubles, and $u \oplus v$
holds every timeline that crosses from $u$ to $v$ between slots. It is lockstep, the synchronous product of
SCCS [[10]](#references),
and it lives outside the list ring.

Lockstep is the right sum for space and the wrong one for time. A record merges the values at a shared key because a
key is an address (Claim 17). A moment's address is the history that reaches it: slot $i$ of $u$ and slot $i$ of $v$
share an index, not a past, and superposing them by index reads time as space.

**Directions.**

- *A list in a brace.* Settled: a path's branch holds whole sub-paths, `<x/{a/b,c/d}/y>`, and a list in a brace is a
  sub-word, so `[x,{[a,b],[c,d]},y]` is the spliced $x\,(a\,b + c\,d)\,y$, while a list outside a brace is a letter.
- *A sum that does not factor.* Settled: $[1,2,3] + [4,5,6]$ is one list with a branch of sub-lists,
  `[{[1,2,3],[4,5,6]}]`, since a stream of the two would not stay their sum under the next $+$, which maps over a
  stream.
- *The list ring's zero.* Settled (Marko, 2026-11-25): noobj is not in the list ring's carrier; `[noobj]` is. No word
  runs through a hole, so the list of one hole is the sum of nothing and of words that cancel, `[a,b,c] - [a,b,c]` is
  `[noobj]`, and it absorbs a product, `[1,2] * [noobj]` is `[noobj]`. Any list through a hole holds no word, so it
  is the zero too: `[1,2] * [noobj,noobj]` is `[noobj]`. A record can name it, so mtron declares the
  list ring, its additive group and its monoids, as it does the record ring's.
- *The reference ring's zero.* Settled (Marko, 2026-11-25): as with lists, noobj is not in the carrier; `<noobj>`,
  the uri of a hole (`{1}noobj`), is. It adds nothing to a sum, a sum whose terms cancel answers it,
  `</a/b/c> + </a/{-1}b/c>` is `<noobj>`, and it absorbs a product on either side. A point on any segment negates
  its term, so the ring's inverses are in the points. Only the uri written `noobj` alone is the hole: a path through
  a segment named noobj is an address. A record can name it, so mtron declares the reference ring, its additive group
  and its monoids.
- *Spans on nested lists.* The span after an inner list's bracket is that list's power, so `[[1,2]{2}]` is
  `[[1,2,1,2]]`, and the outer list's span repeats it, `[[1,2]]{2}` is `[[1,2],[1,2]]`. Is the bracket the span
  follows always the one whose ring takes the power?
- *Strings.* A string is a word of characters and adds by concatenation today, which is the list ring's product. Does
  it follow lists?
- *Lockstep's name.* Lockstep deserves an operation of its own. What does mtron call it?
- *Positions as exponents.* A third reading sends position $i$ to the monomial $t^{i}$, so a list becomes a
  polynomial in $t$: lists add slot by slot and multiply by convolution. mtron's slot product is this convolution with
  its terms ungrouped.
- *Interleavings.* The free algebra carries a second product, the shuffle, which sums every interleaving of two words
  that keeps each word's own order [[21]](#references). A sorted merge picks the one sorted interleaving of two sorted
  runs. Does
  `kmerge`, and with it the causal law of top-k in [[4]](./ring-theoretic-distributed-computing.md), live in the
  shuffle algebra?

## Polys in Polys

A poly may hold anything, other polys included, and its operations do not look inside what it holds.

**Claim 27 (polys hold letters).** A poly's sum, product, and converse read what its slots hold only by
equality or a predicate. A record held at a key is the exception that is none: it extends the key (Definition 9), so
merge recurses into it.

```mtron
mtron> [a=>[1,2]] + [a=>[1,3]]
==>[a=>{[1,2],[1,3]}]
mtron> [[a=>b],c,d] + [[a=>b],d,e]
==>[[a=>b],{[c,d],[d,e]}]
mtron> [[a=>b],c] * [[b=>e]]
==>[[a=>b],c,[b=>e]]
```
The first branches two list letters at one key, `[a=>{[1,2],[1,3]}]`, which the list ring factors to
`[a=>[1,{2,3}]]`. The second has a record as a shared first moment, and its sum is
$[a \Rightarrow b]\,(c\,d + d\,e)$: the record appears once, neither doubled, as lockstep would have it, nor merged
into a neighbor, which would apply a record's operation from inside a list. The third concatenates,
`[[a=>b],c,[b=>e]]`, and the records' join waits for a fold.

## Polys and Code

Paths, lists, records, and programs are four readings of one ring pattern. Each has a branch for its $+$, a way of
following one thing with another for its $\cdot$, and a converse for its span $-1$. They differ in what the product
tests where two pieces meet.

|                         | list (time)   | path          | record (space)            | program [[4]](./ring-theoretic-distributed-computing.md) |
|-------------------------|---------------|---------------|---------------------------|----------------------------------------------------------|
| its comma               | $\cdot$       | $\cdot$ (`/`) | $+$                       | $\cdot$ (`.`)                                            |
| $+$                     | branch        | branch        | merge                     | branch                                                   |
| $\cdot$                 | concatenation | extension     | join                      | composition                                              |
| tested at the joint     | nothing       | nothing       | the value against the key | the range against the domain                             |
| zero                    | $0$           | $0$           | $[\Rightarrow]$           | the step that answers nothing                            |
| unity                   | $[\,,]$       | $\varepsilon$ | $1 \Rightarrow 1$         | the identity                                             |
| converse, the span $-1$ | reversal      | reversal      | transpose                 | the program run backward                                 |

**Claim 28 (records are steps).** An arrow is a guarded step, $(k \Rightarrow v) \mapsto \mathrm{is}(k) \cdot v$:
keep what equals or satisfies $k$, then answer $v$. This maps the record ring into the stream ring, merge to branch
and join to composition, forgetting the middle a walk keeps. A list of records folds to their join,
$\mathrm{fold}([\,r_1, \ldots, r_n]) = r_1 \cdots r_n$: a program written as a timeline of steps through space. The
join runs no code a record holds as a value, while a key that acts runs as the `WHERE` it is (Claim 16) on the ends it
meets, so the fold is the product whatever the records hold. A live record holds no walks and applies as itself,
running whatever its apply runs: a space passes a value on, and a parser parses a str. A walk through a branch that
does not connect is the zero, $[\Rightarrow]$, which drops from what the branch answers as it drops from a sum, and a
branch none of whose walks connects is the zero.

```mtron
mtron> [[a=>b],[b=>e]]>|
==>[a=>b=>e]
```
This answers `[a=>b=>e]`.

A list is a program that does not yet connect: its steps sit side by side until the fold feeds each one's output to the
next one's input. A record is a step already connected, a lookup table with an arrow per key. Between them they cover
what a program is: what happens at a moment, and the order of the moments.

**Directions.**

- *Arrows as products.* In the object ring of the tractatus [[5]](../tractatus/uri.html), the product of two objects
  is an arrow, $x \cdot y = (x \Rightarrow y)$. A list is then a product of letters with no joint, and the join
  splices two arrows at the joint they share. Is the list ring the tensor algebra of the objects and the join its
  splice, so that a list being a program not yet connected says that composition is contracted concatenation?

# The Mirror

|                 | Distributed Computing [[4]](./ring-theoretic-distributed-computing.md)  | Distributed Structures                                                   |
|-----------------|-------------------------------------------------------------------------|--------------------------------------------------------------------------|
| term            | a program in the stream ring                                            | a structure in the reference ring                                        |
| $+$             | branch: placement is free                                               | branch: placement is free                                                |
| $\cdot$         | composition in series                                                   | extension, which colocates (Claim 8)                                     |
| linear part     | the floatable run                                                       | the read (Claim 4)                                                       |
| synchronization | the cut, a reduce                                                       | the overwrite (Claim 11)                                                 |
| identity        | the shard identity                                                      | the data shard identity (Claim 7)                                        |
| partition       | the deal, $\sum_j \pi_j = 1$                                            | the placement, orthogonal idempotents                                    |
| crossing        | the program sent to its data, entry B                                   | a reference across places, which every read follows (`!*`)               |
| redundancy      | entry H                                                                 | replication needs idempotence (Claim 9)                                  |
| invariance      | the answer at every hop and schedule                                    | every read in every layout (Claim 5)                                     |
| converse        | the program run backward [[2]](./span-and-point-coefficient-algebra.md) | the path and the list reversed, the record transposed (Claims 3, 18, 21) |

## The Menu

Every data structure motif and algorithm below falls out of one of the structure rings or their module action,
mirroring the computing menu of [[4]](./ring-theoretic-distributed-computing.md). A $\checkmark$ marks a pattern
implemented in metatron today; an empty status means the law holds and the lowering or optimizer rule remains open.
The first group compresses and refactors layouts by distributivity alone (A, B, C, L). The placement entries
partition, replicate, or balance fibers across machines (D, E, W, V). Six are classical database and graph
structures—inverted indexes, equi-joins, adjacency folds, $n$-hop closures, sparse matrices, and spreading
activation—appearing as native operations on `rec`, `rel`, and `uri` (F, G, H, I, J, K). Another group governs
updates, navigation, staged code, ordering, and layout optimization (M, N, O, P, Q, R, S, T, U, X), and the final
two govern cluster host coordinates and data/frame mobility across machines (Y, Z).

|       |              | pattern                                | law                                                                                                                     | description                                                                                                                            |
|-------|--------------|----------------------------------------|-------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------|
| **A** | $\checkmark$ | trie / prefix-suffix compression       | $a\,b\,d + a\,c\,d = a\,(b + c)\,d$                                                                                     | common prefixes and suffixes factor into one branched uri `<a/{b,c}/d>`, compressing a grid of paths without loss (Claim 2)            |
| **B** | $\checkmark$ | layout-invariant views                 | $D = \sum_i O_i = \sum_j O'_j \implies D(p) = D'(p)$                                                                    | entry-wise, row-wise, and nested layouts trade `+` for `·` (`[]`) behind the same reads (`*m/0/+`, `*m/+/0`) (Claim 5)                 |
| **C** | $\checkmark$ | colocation vs. dislocation             | $p \cdot (E + F) = p \cdot E + p \cdot F$                                                                               | factoring keeps parts in one object at one place (cache); expanding splits them across tiers or continents (Claim 8)                   |
| **D** | $\checkmark$ | data-local shard & routed fiber        | $D(p)\,r = \big(\sum_j (\pi_j D)(p)\,r\big)\,C(r)$                                                                      | a route hashes a key segment to its orthogonal fiber $\pi_j$; each place folds its own rows natively (`?hop=0`) (Claim 7)              |
| **E** | $\checkmark$ | replicated reads                       | $x \oplus x = x \implies (D + R)\,\oplus = D\,\oplus$                                                                   | copying a subtree to every place (`<//{0,1}/data/a>`) serves reads locally; idempotent folds answer unchanged (Claim 9)                |
| **F** | $\checkmark$ | inverted index                         | $\big(\sum_i (k_i \Rightarrow v_i)\big)^{\smile} = \sum_i (v_i \Rightarrow k_i)$                                        | the converse of a record (`r{-1}`, `r.conv()`) flips keys and values into a reverse lookup table (Claim 18)                            |
| **G** | $\checkmark$ | equi-join & relational `WHERE`         | $(a \Rightarrow b) \cdot (h \Rightarrow r) = [b \vDash h]\,(a \Rightarrow b \Rightarrow r)$                             | multiplying records joins values to keys keeping the middle walk (`path()`); a predicate key (`?>1`) acts as $\Delta_P$ (Def. 10)      |
| **H** | $\checkmark$ | adjacency list colocation              | $\mathrm{fold}_{[=>]}\big(\sum_i (u_i \Rightarrow v_i)\big) = \sum_u \big(u \Rightarrow \sum_{u_i=u} v_i\big)$          | `>-[=>]` folds edge bags into row adjacency records (and `>-[#=>_]` into in-adjacency); partial folds merge additively                 |
| **I** | $\checkmark$ | $n$-hop traversal & transitive closure | $r^n = r \cdots r,\quad r^+ = \sum_{k=1}^{\infty} r^k$                                                                  | a positive span on a record (`r{2}`) walks $n$ hops; an open span (`r{+}`) computes reachability on acyclic graphs (Claim 18)          |
| **J** | $\checkmark$ | sparse matrix mult & walk counting     | $\varphi(R \cdot S) = \varphi(R)\,\varphi(S),\quad (i \Rightarrow l)(l \Rightarrow j) = i \Rightarrow j$                | contracting intermediate nodes maps walks onto `rel::T` matrix units (`{c}(i=>j)`), multiplying matrices natively via `*`              |
| **K** |              | spreading activation                   | $H \sum_{t=0}^{\infty} (\lambda\,r)^t = H\,(1 - \lambda\,r)^{-1}$                                                       | a closure weighted by a decay point $\lambda$ sums walk histories with exponentially attenuated mass                                   |
| **L** | $\checkmark$ | shared-tail DAG (symlink / CSE)        | $p^{-1}D = q^{-1}D \implies (b + c)\,W$                                                                                 | right-factoring a shared subtree via `!*<q>` turns a tree into a single-state DAG and bridges disconnected roots                       |
| **M** | $\checkmark$ | subtree quotient & checked descent     | $(u\,v) \cdot v^{-1} = u,\quad p^{-1}(p \cdot D) = D$                                                                   | right quotient (`<<`) pops matching suffixes (zero on mismatch); `>>` descends existing paths; $p^{-1}D$ is Brzozowski's derivative    |
| **N** |              | additive CRDTs & CALM writes           | $D + E = E + D,\quad (D + E)(p) = D(p) + E(p)$                                                                          | purely additive writes commute and converge in any order without coordination (Mazurkiewicz traces); overwrites synchronize (Claim 11) |
| **O** | $\checkmark$ | algebraic deltas & refcounting         | $c\,u + (-c)\,u = 0 = \langle\text{noobj}\rangle$                                                                       | negative points subtract terms from factored sums (`</a/{b,c}/d> + {-1}</a/c/d>`) for lossless diffs, undo, and refcounting            |
| **P** |              | distributed delete broadcast           | $\delta_p(D_1 + \cdots + D_k) = \delta_p(D_1) + \cdots + \delta_p(D_k)$                                                 | prefix deletion ($\delta_p = 1 - \pi_p$) distributes across every place in a placement without reading target values first (Claim 12)  |
| **Q** |              | relational key complement              | $\big((1 \Rightarrow 1) - (k \Rightarrow k)\big) \cdot D = \delta_k(D)$                                                 | subtracting a key's diagonal unit from the parametric unity gives an idempotent algebraic delete inside the ring (Claim 14)            |
| **R** | $\checkmark$ | in-place anchored mutation             | $v@p \xrightarrow{f} f(v)@p$                                                                                            | carrying a resolved vid across pure walks commits computed updates back to the original leaf or poly slot in space                     |
| **S** | $\checkmark$ | staged & reversible programs           | $\mathrm{fold}(u\,v) = \mathrm{fold}(u)\,\mathrm{fold}(v),\,\mathrm{fold}(u + v) = \mathrm{fold}(u) + \mathrm{fold}(v)$ | a `lst` of steps/records can be spliced, factored, or reversed (`{-1}`) as data before `>                                              |
| **T** | $\checkmark$ | pattern subsumption & specificity      | $u \le v \iff \mathcal{L}(u) \subseteq \mathcal{L}(v)$                                                                  | wildcards (`+`, `#`) induce a `poset_theory` on `uri::T` for route priority (`order()`), ACL filtering (`?`), and disjoint writes      |
| **U** |              | minimal automaton / layout optimizer   | $\min_{\text{layout}} \mathrm{cost}(D) \in \langle\mathbb{R} \cup \{\infty\}, \min, +\rangle$                           | minimizing distinct subtrees (Myhill–Nerode) or pricing parenthesizations in the tropical semiring chooses the cheapest layout         |
| **V** |              | Peirce block partitioning              | $D = \sum_{i,j} \pi_i D \pi_j$                                                                                          | cutting the reference graph by orthogonal idempotents isolates cross-place `!*` glues in off-diagonal blocks $\text{min-cut}$          |
| **W** | $\checkmark$ | point-share load balancing             | $n\,(p \Rightarrow x) = n_1\,(p \Rightarrow x) + n_2\,(p \Rightarrow x)$                                                | splitting an object's point multiplicity across places distributes weighted/replicated entries evenly (Claim 10)                       |
| **X** |              | sorted merge / interleaving            | $u \; \text{shuffle} \; v,\quad \mathrm{take}(k)$                                                                       | lifting list concatenation to the shuffle algebra models sorted merges (`kmerge`) and causal top $k$ push-downs                        |
| **Y** | $\checkmark$ | cluster hosts, hops & crossroads       | $(//+_h)\,p = \sum_h //h/p,\quad //a \cdot //b/p = //a//b/p$                                                            | `+` or branching on `//` fans across peers (`//+/data/g`); `//a * //b` composes relative hops; Crossroads `.` jumps dimensions         |
| **Z** | $\checkmark$ | data & frame mobility                  | $\mathrm{from}(//h/p) \leftrightarrow \mathrm{move}(//h) \cdot \mathrm{from}(p),\quad \mathrm{to}(p/)$                  | `from()` (`*//h/p`) pulls remote data, `to()` pushes or merges into routed/trailing-`/` paths, and `move(//h)` migrates the frame      |

**Directions.**

- *A module.* Programs act on data: a read, a fold, and a write are each a function applied to a structure. If
  structures form a module over the code ring, then the data shard identity is the computing shard identity acting
  through the module. "Data and code compile alike" would then be a theorem rather than an analogy.
- [To be written: rows for compression, a factored program running a shared prefix once beside a factored uri naming
  it once, and for the place as a coordinate, where the deal's hash and the route's hash are one function
  [[24]](#references).]

# Conclusion

**NOTES**:

- A structure is an address with objects at its leaves. A space writes it out leaf by leaf, `uri => obj`, a record
  factors it, and a uri is the compressed form of a reference: distributivity is the codec between the factored and the
  expanded forms.
- Data distributes by the same reading as programs. A structure is a term of the reference ring, $+$ is independence
  and $\cdot$ is dependence, and factoring colocates while expanding dislocates.
- Every layout of a structure is a factorization of one term, so every read answers alike in every layout; only its
  cost changes.
- Records extend a structure through space and lists through time. Their $+$ superposes and their $\cdot$ composes,
  and their converse, the span $-1$, transposes a record and reverses a list or a path.
- The record ring is the path algebra of its keys' graph, and contracting its walks maps it onto the matrix ring.
  Merge, join, transpose, powers, and closures are the relational and graph operations, and a record's sum forgets its
  rows unless an address keeps them, which also colocates them.
- The list ring is the reference ring over objects. A list is a program not yet run, and the fold runs it.
- Lockstep, the slot sum, is space's sum read onto time: it belongs to records, not to lists.
- [To be written: what is open — spans on nested lists, the tensor reading of arrows, rational references and their
  smallest automata, the fiber bundle of a uri, writes below a glue, and a span after a read that powers the value
  read.]

# References

1. Rodriguez, M.A., "[Stream Ring Theory](./stream-ring-theory.md)," S/V Red Herring's Ship's Log: Chronicles in the Sea
   of Cortez, pages 10–40, Mulegé, Baja California Sur, México, February 2019.
2. Rodriguez, M.A., Dr. Stynx,
   "[A Span and Point Coefficient Algebra for Stream Rings](./span-and-point-coefficient-algebra.md)."
3. Rodriguez, M.A., Dr. Stynx, "[Parametric Identities in Ring Theory](./parametric-identities-in-ring-theory.md)."
4. Rodriguez, M.A., Dr. Stynx, "[Ring Theoretic Distributed Computing](./ring-theoretic-distributed-computing.md)."
5. "[Uniform Resource Identifiers](../tractatus/uri.html)," the metatron tractatus.
6. Brzozowski, J.A., "Derivatives of Regular Expressions," Journal of the ACM 11(4), pages 481–494, 1964.
7. Codd, E.F., "A Relational Model of Data for Large Shared Data Banks," Communications of the ACM 13(6), pages
   377–387, 1970.
8. Lam, T.Y., "A First Course in Noncommutative Rings," Graduate Texts in Mathematics 131, Springer, 1991.
9. Shapiro, M., Preguiça, N., Baquero, C., Zawirski, M., "Conflict-free Replicated Data Types," Stabilization, Safety,
   and Security of Distributed Systems (SSS 2011), Lecture Notes in Computer Science 6976, pages 386–400, 2011.
10. Milner, R., "Calculi for Synchrony and Asynchrony," Theoretical Computer Science 25(3), pages 267–310, 1983.
11. Howie, J.M., "Fundamentals of Semigroup Theory," London Mathematical Society Monographs, Oxford University Press,
    1995.
12. Håstad, J., "Tensor Rank is NP-complete," Journal of Algorithms 11(4), pages 644–654, 1990.
13. Nerode, A., "Linear Automaton Transformations," Proceedings of the American Mathematical Society 9(4), pages
    541–544, 1958.
14. Rutten, J.J.M.M., "Universal Coalgebra: a Theory of Systems," Theoretical Computer Science 249(1), pages 3–80,
    2000.
15. Cormen, T.H., Leiserson, C.E., Rivest, R.L., Stein, C., "Introduction to Algorithms," third edition, MIT Press,
    2009.
16. Kernighan, B.W., Lin, S., "An Efficient Heuristic Procedure for Partitioning Graphs," Bell System Technical Journal
    49(2), pages 291–307, 1970.
17. Fiedler, M., "Algebraic Connectivity of Graphs," Czechoslovak Mathematical Journal 23(2), pages 298–305, 1973.
18. Mazurkiewicz, A., "Concurrent Program Schemes and their Interpretations," DAIMI Report PB-78, Aarhus University,
    1977.
19. Hellerstein, J.M., Alvaro, P., "Keeping CALM: When Distributed Consistency Is Easy," Communications of the ACM
    63(9), pages 72–81, 2020.
20. Tarski, A., "On the Calculus of Relations," Journal of Symbolic Logic 6(3), pages 73–89, 1941.
21. Ree, R., "Lie Elements and an Algebra Associated with Shuffles," Annals of Mathematics 68(2), pages 210–220, 1958.
22. "[Polynomial Data Structures](../tractatus/poly.html)," the metatron tractatus.
23. Chang, F., Dean, J., Ghemawat, S., Hsieh, W.C., Wallach, D.A., Burrows, M., Chandra, T., Fikes, A., Gruber, R.E.,
    "Bigtable: A Distributed Storage System for Structured Data," 7th USENIX Symposium on Operating Systems Design and
    Implementation (OSDI 2006), pages 205–218, 2006.
24. Rodriguez, M.A., Dr. Stynx, "[Graph Traversal Rings](./graph-traversal-rings.md)."
25. Schützenberger, M.P., "On the Definition of a Family of Automata," Information and Control 4(2–3), pages 245–270,
    1961.
26. Berstel, J., Reutenauer, C., "Noncommutative Rational Series with Applications," Encyclopedia of Mathematics and its
    Applications 137, Cambridge University Press, 2011.
27. Rodriguez, M.A., Pepe, A., Shinavier, J., "[The Dilated Triple](https://arxiv.org/abs/1006.1080)," Emergent Web
    Intelligence: Advanced Semantic Technologies, Advanced Information and Knowledge Processing, Springer, pages 3–16,
    2010.
28. Nivat, M., Perrot, J.-F., "Une généralisation du monoïde bicyclique," Comptes Rendus de l'Académie des Sciences de
    Paris, Série A 271, pages 824–827, 1970.
29. Rodriguez, M.A., "[Scalable Graph Computing: Der Gekrümmte
    Graph](https://thinkaurelius.wordpress.com/2013/07/22/scalable-graph-computing-der-gekrummte-graph/)," Aurelius,
    July 22, 2013.