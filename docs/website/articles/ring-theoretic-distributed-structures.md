---
name: Ring Theoretic Distributed Structures
description: A data structure is an address with objects at its leaves. Distributivity gives it equivalent layouts. A space’s route table places their parts, and the Menu tests which reads and writes survive a change of placement.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend?align=right&right=10px&width=260px]

*Draft.* The numbered claims state the proposed algebra. The Menu records which operations are available in mtron. The two-peer examples test individual instances of the claims.

# Introduction

A read of `*/data/weather/taos` returns a record. Suppose its name is stored on one machine and its temperature on
another. What must hold for the same read to return the same record?

In Ring Theoretic Distributed Computing [[4]](./ring-theoretic-distributed-computing.md), $+$ branches a program
and $\cdot$ composes it in series. This article asks the corresponding question of its data. The summands of
a structure may be placed on different machines. If a read distributes over their sum, the machines can read their
parts independently and their answers can be added. For a structure $D=D_0+D_1$ and a path $p$, the claim is

$$
D(p)=D_0(p)+D_1(p).
$$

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

<!-- figure source: images/ring-theoretic-distributed-structures/fig-01.tex (the PDF surface typesets it; the svg is its render) -->
![figure 1](images/ring-theoretic-distributed-structures/fig-01.svg)

The end goal is a language in which a programmer can write a structure once, change its layout by a uri rewrite,
and determine from the algebra which reads and writes survive the change. [The Menu](#sec-the-menu) develops that
language one construction at a time. Entry A factors two addresses and cancels one branch. Entry B asks whether a read survives a change of
layout. Entry C asks which machine holds each branch. The distinction between the last two matters. A store that copies the whole structure to both machines can
give the right answer to B and the wrong answer to C.

We first define the ring of references and its action on a structure. We then use a space's route table to place
the terms on machines and test what a read observes. Overwrites at the same address introduce an order.
Finally, the record and list operations give the Menu its indexes, joins and walks.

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

*Proof.* $\mathcal{U}$ is the monoid ring of the free monoid $\Sigma^*$ [[7]](#sec-references). ◻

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

For instance, `{a,b}/{c,d}` denotes $ac,ad,bc,bd$. Removing $bd$ destroys the rectangle.
The three remaining paths can still share prefixes.

## Compression

Consider the addresses of two station temperatures. Both paths begin at `/data/weather` and end in `temp`.
Distributivity gives a single address with a branch at the station. Entry A also requires the reverse operation.
Subtracting the Taos path from the factored address must leave the Mesa Ridge path.

```mtron
mtron> </data/weather/mesa_ridge/temp> + </data/weather/taos/temp>
==></data/weather/{mesa_ridge,taos}/temp>
mtron> </data/weather/{mesa_ridge,taos}/temp> + {-1}</data/weather/taos/temp>
==>/data/weather/mesa_ridge/temp
```
Cancellation takes place before the read. If both stations report the same temperature, subtracting a copy of
that number from the result would lose the identity of the station whose path was canceled.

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

The converse reverses a path. A right quotient removes a matching suffix. Thus
$(u\,v)\mathbin{\ll}v=u$, while a suffix that fails to match yields zero. The quotient checks each segment as it
pops it, as in the polycyclic monoid [[15]](#sec-references). A read takes the quotient from the other end (Claim 4).

```mtron
mtron> <a/b/b/c> << <a/b/b/c>
==><>
mtron> <a/b/b/c> << <b/c>
==>a/b
mtron> <a/b/b/c> << <b/x>
mtron> <a/b/b/c>.mult(<x/y>) << <x/y>
==>a/b/b/c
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

An arrow $u \Rightarrow x$ stores the object $x$ at the address $u$. Its coefficient counts copies, the
*point* of [[2]](./span-and-point-coefficient-algebra.md). A file system supplies a path of directories and a file
name. A wide-column store supplies a row key, a column family and a qualifier [[12]](#sec-references). A graph store
supplies a vertex and an edge label. An edge can end at the address of another vertex, so a traversal reads through
one value into another structure (Definition 10). In the weather record, one such arrow is
`/data/weather/taos/temp => 23`.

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


**Claim 4 (reads are linear).** For structures $D, E$ and paths $p, q$: $(D + E)(p) = D(p) + E(p)$,
$p^{-1}(D + E) = p^{-1}D + p^{-1}E$, $(pq)^{-1}D = q^{-1}(p^{-1}D)$, and $p^{-1}(p \cdot D) = D$.

<!-- quarry: Theorem 2, with its live proof (referential distributivity through recs) -->

Linearity is the license to fan a read out. A read of a structure split across places is the sum of the reads of its
parts: each place answers for what it holds, and the answers add.

Entry M uses $p^{-1}D$ directly. Descending two segments is two successive left quotients, the derivative
of the structure by its path [[6]](#sec-references).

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

A layout optimizer (entry U) therefore needs two observations. The logical read tells it which factorizations are
admissible. The number of objects or machines visited can distinguish their costs.

# Placement

**Definition 7 (placement).** A *placement* of a structure $D$ over places $1, \ldots, k$ assigns each object of a
layout to one place. Place $j$ holds $D_j$, so $D = D_1 + \cdots + D_k$. The maps $\pi_j$ that keep each place's
arrows form a complete set of orthogonal idempotents [[7]](#sec-references):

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

## Placing a station by field

A space's route table rewrites the uri at which a read or write arrives. An `http_server::T` can rewrite a request
uri to an address served by an `fsspace::T`. The client names a resource and the file system supplies its contents.
A distributed memory space can use the same mechanism to send different fields of one record to different places.

Consider four stations. Mesa Ridge and Santa Fe each report $18$ degrees, Taos reports $23$, and NvidiaBlackwell
reports $32$. Each station also records its name, wind speed, whether it is raining, and a stream of readings.
In the first layout, `/data/weather` hashes the station key. Each station lives whole at one place. For the second
layout, read each station record and write it at `/data/new/<station>`. At *that address* the keys presented to the
route are the station's fields. The following entries belong to the coordinator's route table.

```mtron
[/data/new        =>hash(<//{0,1}/data/new>),
 /data/new/+      =>hash(<//{0,1}/data/new/+>),
 /data/new/+/name=><//0/data/new/+/name>,
 /data/new/+/temp=><//1/data/new/+/temp>]
```

The two field routes carry the matched station name through the rewrite. All four names go to peer 0 and all
four temperatures to peer 1. The hash places the remaining fields. Each peer serves its own `/data/new` locally,
so a wildcard read can collect every field it holds. To reproduce the layouts on a two-peer cluster, load
`docs/articles/data/grph_build.mtron`, run `load_weather()`, then `split_weather()`.

| Read | Answer | What the read establishes |
|------|--------|---------------------------|
| `*/data/new.eq(*/data/weather)` | `true` | The routed read reconstructs all four station records, including their streams (B). |
| `*/data/new/+/temp` | `{23,{2}18,32}` | Mesa Ridge and Santa Fe each contribute one $18$. Point aggregation gives it coefficient two. |
| `from?hop=0(//0/data/new/taos/name)` | `'Taos'` | Peer 0 holds the name (C). |
| `from?hop=0(//1/data/new/taos/name)` | `noobj` | Peer 1 has no copy of the name. |
| `from?hop=0(//1/data/new/taos/temp)` | `23` | Peer 1 holds the temperature (C). |
| `from?hop=0(//0/data/new/taos/temp)` | `noobj` | Peer 0 has no copy of the temperature. |

The fields are *colocated* in the original Taos record and *dislocated* in the second layout. A read of
`*/data/new/taos` still reaches both. A field is *disconnected* from that root when no walk from the root reaches
it. The distinction has a cost. Reading the dislocated record as a whole brings two partial records together.
The temperature alone can be read at its owner. This is the placement question in scalable graph computing [[16]](#sec-references).

A reference stored in a field gives another way to reach data held elsewhere. For instance, writing a new value at
`source/a` changes the answer at `view/b` every time the latter follows the reference.

```mtron
mtron> source -> [a=>1]
==>[a=>1]
mtron> view -> [b=>!*<source/a>]
==>[b=>!*source/a]
mtron> *view/b
==>1
mtron> source/a -> 7
==>7
mtron> *view/b
==>7
```
Entry L uses this shared identity. If two equal subtrees are stored independently, a write to one can leave the
other alone. If two references lead to the same subtree, both reads see the write. An anchor `@p` keeps the
resolved location of a value so an update through the anchor can write back to $p$.

# Writes and Deletes

**Definition 8 (writes).** An *additive write* adds, $D \mapsto D + E$. A *delete* at a path $p$ removes the part below it,
$\delta_p = 1 - \pi_p$. An *overwrite* stores $x$ at $p$ alone,
$\omega_{p,x}(D) = \delta_p(D) + (p \Rightarrow x)$.

**Claim 11 (sums commute, overwrites do not).** Additive writes commute. For overwrites at one path,
$\omega_{p,y} \circ \omega_{p,x} = \omega_{p,y}$, so the order of two overwrites decides the result.

<!-- quarry: Theorem 7, with its live proof (plus in either order; update keeps the last) -->

Writes that are sums need no coordination: replicas that receive them in any order agree, which is the reading of
conflict-free replicated data types as sums [[8]](#sec-references). Two overwrites racing on one path need an order.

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

Entries N through Q ask how a writer can tell the difference. In mtron `p -> x` writes at an address and
`@p >>= [k=>none]` recursively updates the anchored record to remove $k$. An additive write has a further
requirement for convergence. Every replica must receive the same contributions with the same multiplicities.
Reordering two contributions preserves their sum. Delivering one twice can change it.

# Polys: Space and Time

> **Monos, polys, and calls.** metatron's type system has three kinds of object. A *mono* is one value: a `bool`, an
> `int`, a `real`, a `str`, a `uri`, or `bytes`. A *call* computes: an `inst` or a `code`. A *poly* binds objects
> together: a `rec`, a `lst`, or a `rel`, the single arrow a record sums. The tractatus calls the polys *polynomial data
> structures* [[11]](../tractatus/poly.html), and the name is exact. A polynomial is a sum of terms, each a coefficient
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

These operations account for entries F through J. Entry K asks what happens when each step of a walk also
carries a decay coefficient. Several walks may reach the same vertex, so a distributed implementation must add
their contributions with the correct multiplicities [[14]](#sec-references).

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
==>6
==>5
==>8
==>7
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
SCCS [[9]](#sec-references),
and it lives outside the list ring.

Lockstep is the right sum for space and the wrong one for time. A record merges the values at a shared key because a
key is an address (Claim 17). A moment's address is the history that reaches it: slot $i$ of $u$ and slot $i$ of $v$
share an index, not a past, and superposing them by index reads time as space.

Entry X asks for an interleaving of two ordered runs. A shuffle preserves the order within each run
[[10]](#sec-references). A sorted merge must also choose a next element by its value. That extra operation is where
to look for a distributed top-$k$ rule.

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

**Claim 28 (records are steps).** The arrow $k \Rightarrow v$ applies $k$ to $v$. As a program it reads
$\mathrm{is}(k) \cdot v$. An input that equals or satisfies $k$ passes through the guard and becomes the left-hand
side of $v$. This maps the record ring into the stream ring, merge to branch and join to composition, forgetting
the middle a walk keeps. A list of records folds to their join,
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

# The Menu

Each row names a construction, the law it uses and its expression in mtron. A check in the *mtron* column
records an available operation. An empty cell marks a proposed construction. Distributed verification requires a
layout, an experiment and an expected result for each row. For example, entry B has a two-peer test of separately
stored rows against one nested record. The field split in [Placement](#sec-placement) supplies the experiment for C.
The next test for C asks each peer for both fields. It must establish the two absences as well as the two values.

D and E then test what happens to a fold when the parts are partitioned or replicated. F–K apply converse, folds and products
to records to build indexes and walks. A distributed example is developed in Graph Traversal Rings [[13]](./graph-traversal-rings.md).
L–R introduce shared references and writes, where equality of reads alone is insufficient. S–Z ask which operations
can be staged, reordered, placed or moved. In particular, U depends on the earlier experiments. An optimizer needs
both a law that admits a layout and a way to measure the cost of its reads and writes.

| entry | mtron | pattern | law | description |
|-------|-------|---------|-----|-------------|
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
| **S** | $\checkmark$ | staged & reversible programs           | $\mathrm{fold}(u\,v) = \mathrm{fold}(u)\,\mathrm{fold}(v),\,\mathrm{fold}(u + v) = \mathrm{fold}(u) + \mathrm{fold}(v)$ | a `lst` of steps can be factored or reversed as data before the ordered fold runs it (Claim 22) |
| **T** | $\checkmark$ | pattern subsumption & specificity      | $u \le v \iff \mathcal{L}(u) \subseteq \mathcal{L}(v)$                                                                  | wildcards (`+`, `#`) induce a `poset_theory` on `uri::T` for route priority (`order()`), ACL filtering (`?`), and disjoint writes      |
| **U** |              | minimal automaton / layout optimizer   | $\min_{\text{layout}} \mathrm{cost}(D) \in \langle\mathbb{R} \cup \{\infty\}, \min, +\rangle$                           | minimizing distinct subtrees (Myhill–Nerode) or pricing parenthesizations in the tropical semiring chooses the cheapest layout         |
| **V** |              | Peirce block partitioning              | $D = \sum_{i,j} \pi_i D \pi_j$                                                                                          | cutting the reference graph by orthogonal idempotents isolates cross-place `!*` glues in off-diagonal blocks $\text{min-cut}$          |
| **W** | $\checkmark$ | point-share load balancing             | $n\,(p \Rightarrow x) = n_1\,(p \Rightarrow x) + n_2\,(p \Rightarrow x)$                                                | splitting an object's point multiplicity across places distributes weighted/replicated entries evenly (Claim 10)                       |
| **X** |              | sorted merge / interleaving            | $u \; \text{shuffle} \; v,\quad \mathrm{take}(k)$                                                                       | lifting list concatenation to the shuffle algebra models sorted merges (`kmerge`) and causal top $k$ push-downs                        |
| **Y** | $\checkmark$ | cluster hosts, hops & crossroads       | $(//+_h)\,p = \sum_h //h/p,\quad //a \cdot //b/p = //a//b/p$                                                            | `+` or branching on `//` fans across peers (`//+/data/g`); `//a * //b` composes relative hops; Crossroads `.` jumps dimensions         |
| **Z** | $\checkmark$ | data & frame mobility                  | $\mathrm{from}(//h/p) \leftrightarrow \mathrm{move}(//h) \cdot \mathrm{from}(p),\quad \mathrm{to}(p/)$                  | `from()` (`*//h/p`) pulls remote data, `to()` pushes or merges into routed/trailing-`/` paths, and `move(//h)` migrates the frame      |

# Conclusion

Mesa Ridge and Santa Fe have distinct paths to the same temperature. Reading both gives $18$ with point two. Entry A
factors the paths and can cancel either one before reading. Entry B changes how the fields are stored and checks
that the two observations still reach the reader. Entry C looks behind that equality and identifies the machine
that holds each field.

The next step is to run the same experiment through each transport, then take a fold to the data (D). With
the original station layout, peer 0 holds Mesa Ridge's $18$ and peer 1 holds $23+18+32=73$. Their partial sums
must give $91$, the sum at the public address. With the field layout, peer 1 supplies the entire sum. Replicating a field (E) puts a
limit on this argument. A second copy leaves a maximum unchanged and can change a sum.

An executable Menu entry gives the programmer a uri expression, a choice of layout or route, and a test that
says when the choice preserves the answer. Where a change can be observed, the entry should exhibit the read or write that distinguishes it.
These are the conditions a layout optimizer (U) would need before it could choose a cheaper placement on the
programmer's behalf.

# The Many Referents of the Uri Reference

A uri packages several references. Its scheme names a space or protocol, its authority names a place, and its
machine component selects a frame. Its data path names an address there. A query can name a processor or a
contract at that address. A point counts occurrences. The vid identifies where the uri itself is kept.

| kind        | spelling           | example                           | what it amends                   | in the ring                              |
|-------------|--------------------|-----------------------------------|----------------------------------|------------------------------------------|
| path        | concatenation      | `a/b/c`                           | extends                          | the product, $a\,b\,c$                   |
| path        | branch             | `{a/b,c/d}`                       | sums paths                       | the sum, $a\,b + c\,d$                   |
| path        | factored branch    | `a/{b,c}/d`                       | a sum inside a path              | distributivity, $a\,(b + c)\,d$          |
| path        | empty uri          | `<>`                              | no step                          | the unit $\varepsilon$                   |
| path        | the hole           | `<noobj>`                         | nothing to reach                 | the zero                                 |
| path        | absolute, relative | `/a/b`, `a/b`                     | the root, the variable stack     | the root as a step                       |
| coordinate  | machine            | `::a::/x`                         | data at machine `::a::`           | the machine coordinate                   |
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
# References

1. Rodriguez, M.A., "[Stream Ring Theory](./stream-ring-theory.md)," S/V Red Herring's Ship's Log: Chronicles in the Sea
   of Cortez, pages 10–40, Mulegé, Baja California Sur, México, February 2019.
2. Rodriguez, M.A., Dr. Stynx,
   "[A Span and Point Coefficient Algebra for Stream Rings](./span-and-point-coefficient-algebra.md)."
3. Rodriguez, M.A., Dr. Stynx, "[Parametric Identities in Ring Theory](./parametric-identities-in-ring-theory.md)."
4. Rodriguez, M.A., Dr. Stynx, "[Ring Theoretic Distributed Computing](./ring-theoretic-distributed-computing.md)."
5. "[Uniform Resource Identifiers](../tractatus/uri.html)," the metatron tractatus.
6. Brzozowski, J.A., "Derivatives of Regular Expressions," Journal of the ACM 11(4), pages 481–494, 1964.
7. Lam, T.Y., "A First Course in Noncommutative Rings," Graduate Texts in Mathematics 131, Springer, 1991.
8. Shapiro, M., Preguiça, N., Baquero, C., Zawirski, M., "Conflict-free Replicated Data Types," Stabilization, Safety,
   and Security of Distributed Systems (SSS 2011), Lecture Notes in Computer Science 6976, pages 386–400, 2011.
9. Milner, R., "Calculi for Synchrony and Asynchrony," Theoretical Computer Science 25(3), pages 267–310, 1983.
10. Ree, R., "Lie Elements and an Algebra Associated with Shuffles," Annals of Mathematics 68(2), pages 210–220, 1958.
11. "[Polynomial Data Structures](../tractatus/poly.html)," the metatron tractatus.
12. Chang, F., Dean, J., Ghemawat, S., Hsieh, W.C., Wallach, D.A., Burrows, M., Chandra, T., Fikes, A., Gruber, R.E.,
    "Bigtable: A Distributed Storage System for Structured Data," 7th USENIX Symposium on Operating Systems Design and
    Implementation (OSDI 2006), pages 205–218, 2006.
13. Rodriguez, M.A., Dr. Stynx, "[Graph Traversal Rings](./graph-traversal-rings.md)."
14. Rodriguez, M.A., Pepe, A., Shinavier, J., "[The Dilated Triple](https://arxiv.org/abs/1006.1080)," Emergent Web
    Intelligence: Advanced Semantic Technologies, Advanced Information and Knowledge Processing, Springer, pages 3–16,
    2010.
15. Nivat, M., Perrot, J.-F., "Une généralisation du monoïde bicyclique," Comptes Rendus de l'Académie des Sciences de
    Paris, Série A 271, pages 824–827, 1970.
16. Rodriguez, M.A., "[Scalable Graph Computing: Der Gekrümmte
    Graph](https://thinkaurelius.wordpress.com/2013/07/22/scalable-graph-computing-der-gekrummte-graph/)," Aurelius,
    July 22, 2013.