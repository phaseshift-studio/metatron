---
name: Ring Theoretic Distributed Structures
description: A branching uri describes walks through a structure. Distributivity lets a space place their parts on different peers. A path binding makes the walks themselves part of the answer a placement must preserve.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend?align=right&right=10px&width=260px]

*Draft.* The numbered claims state the proposed algebra. The Menu records which operations are available in mtron. The two-peer examples test individual instances of the claims.

# Introduction

What must a data mutation preserve for subsequent reads to remain invariant? The question invites another.
*Invariant to what?* Every mutation changes something. What remains consistent along one axis while the others
are in flux is where the meaning of a read resides. The structure supporting that invariant is its scaffolding.
It is here that alterations may take place, so long as they preserve what the read observes.

A data structure gives an observer a way to distinguish one thing from another and a machine a way to
recover what the observer distinguished. Consider five aspects of that agreement.

- **Reference.** What counts as one thing the reader can name? In a matrix $M$, two coordinates name
  an entry, $M_{i,j}$. Fix $i$ and let $j$ vary to name a whole row. Fix $j$ instead to name a column.
  Entries, rows, and columns are each possible objects of inquiry.
- **Layout.** Which of those relations does the structure exploit? Group entries by row and link the
  row heads. The reader can then walk from row to row without passing through the intervening entries.
  Group by column and the same links give that privilege to columns.
- **Placement.** Where do the groups go? Place the rows end to end on a disk and a step to the right in
  the matrix advances one slot. Place the columns end to end and a step down advances one slot.
- **Route.** How can the machine reach the named object? To reach the second row it might follow a link
  from the first row head, scan the first row and follow its tail, or take an index directly to the second
  row head. All three routes can serve the same reference.
- **Evaluation.** What work does the machine do to answer a read? To sum a column it can read one
  contiguous run in column-major placement. In row-major placement it must gather the entries a row apart
  or scan through the intervening values.

<!-- figure source: images/ring-theoretic-distributed-structures/fig-00.tex -->
![A three-by-three matrix, its row and column groups with three routes to their heads, and their two linear placements on disk.](images/ring-theoretic-distributed-structures/fig-00.svg)

Follow the circled $6$. Its reference is $M_{2,3}$ in every drawing. In the middle layer it belongs to the
second row or to the third column. Each color traces a different way into those groups from the same
entry point. On disk, count from slot zero and the $6$ lies at slot five by rows or slot seven by columns.
*Reference and route meet at the referent.*

Layout and placement meet at the grouping of *like* referents. What makes two entries alike? The $6$ shares
a row with $4$ and $5$, and a column with $3$ and $9$. Suppose the unit of locality is one contiguous run
on disk. In row-major order the second row occupies slots $3,4,5$. Its entries are *colocated* for a row
read. The third column occupies slots $2,5,8$. Its entries are *dislocated* for a column read, which must
gather them or scan past other entries. Placing the matrix by columns exchanges those costs. With one copy
of each entry on a line, no ordering gives every row and every column of this matrix a run of its own.

The sacrifice is relative to the grouping and the scale. All nine entries still share a disk. A reference
imposes a different limit. Suppose a store exposes only numbered slots. To name the third column, a reader
needs the correspondence between coordinates and slots. With that correspondence it can gather a dislocated
column. Without it the reader cannot identify the column, even if its entries happen to lie side by side.

Let $D$ be the data and $q$ a reference. The layout $L$ groups the referents, the placement $P$ locates
each group, and the evaluation $E$ follows the routes $\rho$ and assembles the answer. Write $D'$ for the
data after a mutation. A rearrangement alone leaves $D'=D$. The read is invariant when

$$
E\big(q,\rho,P(L(D))\big) = E'\big(q,\rho',P'(L'(D'))\big).
$$

The public reference stays fixed across the equality. A change of placement may require a change of route.
A finer layout may require evaluation to join what it formerly read whole. The equality concerns the answer.
The cost depends on how often the structure is read and written. Suppose storing a joined result saves $s$
units of work per read and adds $m$ units of maintenance per write. Over $r$ reads and $w$ writes, it saves
work precisely when $r s > w m$, counting both costs in the same units and holding other costs fixed. A copy
can therefore pay for itself in a read-heavy workload and cost more than it saves in a write-heavy one.

In Ring Theoretic Distributed Computing [[4]](./ring-theoretic-distributed-computing.md), $+$ branches a
program and $\cdot$ composes it in series. Here they branch and extend a reference. Read the distributive
law $p(x+y)=px+py$ from left to right and two branches acquire independent addresses. Read it back
and their common prefix is stored once. The [Menu](#sec-the-menu) follows these changes from the reference
through the layout and its placement to the read that must still give the same answer.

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

<!-- figure source: images/ring-theoretic-distributed-structures/fig-01.tex (the PDF surface typesets it; the svg is its render) -->
![figure 1](images/ring-theoretic-distributed-structures/fig-01.svg)

Figure 1 expands a record with leaves at `a/b/d` and `a/c/d`. The expansion repeats `a` at each place.
It preserves which `d` holds $1$ and which holds $2$.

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

The running example is a record of four weather stations. Its keys name the stations. Each value is a record
with five fields. The braces at `readings` hold a stream of observations for that station.

```mtron
mtron> [mesa_ridge=>[name=>'Mesa Ridge',temp=>18,wind_kph=>12.5,raining=>false,readings=>{16,17,18}],taos=>[name=>'Taos',temp=>23,wind_kph=>4.5,raining=>true,readings=>{21,22,23}],santa_fe=>[name=>'Santa Fe',temp=>18,wind_kph=>8.0,raining=>false,readings=>{15,16,18}],nvidia_blackwell=>[name=>'NvidiaBlackwell',temp=>32,wind_kph=>96.0,raining=>false,readings=>{30,31,32}]]
==>[mesa_ridge=>[
     name=>'Mesa Ridge',
     temp=>18,
     wind_kph=>12.5,
     raining=>false,
     readings=>{16,17,18}],
    taos=>[
     name=>'Taos',
     temp=>23,
     wind_kph=>4.5,
     raining=>true,
     readings=>{21,22,23}],
    santa_fe=>[
     name=>'Santa Fe',
     temp=>18,
     wind_kph=>8.0,
     raining=>false,
     readings=>{15,16,18}],
    nvidia_blackwell=>[
     name=>'NvidiaBlackwell',
     temp=>32,
     wind_kph=>96.0,
     raining=>false,
     readings=>{30,31,32}]]
```
A datum brings two perspectives together. To the person observing the weather, the $23$ is a temperature
measured at Taos. To the machine, it is an integer reached by a walk. The record gives the observation a form
on which the machine can act, and in doing so makes a choice for each. Whether the thermometer stood in sun
or shade may matter to the observer, but the record has no field from which a reader could recover that
distinction. The machine is free to move the integer to another peer, but it must keep enough of the walk to
associate $23$ with Taos. Ask which peer holds the reading and a piece of the machine's scaffolding becomes
the very thing a person wants to know.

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

A factored address writes the shared prefix once. Reading its branches gathers the subtrees reached by their paths:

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

<!-- figure source: images/ring-theoretic-distributed-structures/fig-03.tex (the PDF surface typesets it; the svg is its render) -->
![Four weather stations under /data/weather, each with a name, temperature, wind speed, rain flag and stream of readings.](images/ring-theoretic-distributed-structures/fig-03.svg)

Figure 3 draws the logical structure. Follow the `temp` branch of Mesa Ridge and the `temp` branch of Santa Fe.
Both end at $18$. Follow their `readings` branches and the two streams differ. The station key identifies which
path contributed a value even when two leaves agree.

Let $s$ be the path to Santa Fe, $E$ the arrow `temp=>18`, and $F$ the arrow `wind_kph=>8.0`. Trace just
those two fields. Their part of the drawing reads $s \cdot E + s \cdot F$. Each product is a complete walk.

## Path bindings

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
the match. Claim 4 applies to the leaf reads. If one peer holds `start` and another holds `end`, neither
can decide the equality from its own values. The paths can be read separately. The binding must be decided
where the two sets of values meet.

## What a query can forget

How long must an invariant hold? A station archive may be asked for the temperature at a particular station
years after the observation. A query that asks for today's total needs the station keys only until it has
selected the readings to add. Consider two possible observations of Mesa Ridge and Santa Fe.

```mtron
mtron> morning -> [mesa_ridge=>18,santa_fe=>18]
==>[mesa_ridge=>18,santa_fe=>18]
mtron> evening -> [mesa_ridge=>17,santa_fe=>19]
==>[mesa_ridge=>17,santa_fe=>19]
mtron> *morning/+.sum()
==>36
mtron> *evening/+.sum()
==>36
```
Both sums are $36$. Once a peer has sent that partial sum, the next peer can add it to the other stations'
partials. Two readings and their keys have been reduced to one number in transit. Tomorrow a climatologist
asks which stations reported $18$ that morning. The archive can name both. An archive that kept only $36$
could equally well have held the evening observations. Take the converse of each station record and look up
$18$. The morning record names both stations and the evening record names none.

```mtron
mtron> *morning.conv().rshift(18)
==>mesa_ridge
==>santa_fe
mtron> *evening.conv().rshift(18)
```
No operation on $36$ can recover that answer.

Let $S(D)$ be what is kept at some point in a computation. A later read $R$ can be answered from it exactly
when there is a function $g$ such that $R(D)=g(S(D))$ for every admissible $D$. Apply this test at the point where a query can release its input. To compute a mean across peers with different numbers of readings, keep
the sum *and* the count until the final division. To classify a reading as below freezing, a Boolean suffices
once the comparison has been made. A later change of threshold can require the temperature again.

A long-lived store makes this choice for a family of future reads. Every member of that family must still
factor through what the store retains. A running query can choose a coarser equality for its own result and
leave the finer distinctions in the archive. The time at which a distinction is discarded matters as much as
the place where its data is held.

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
Figure 4 gives a row-wise layout of the weather graph in Figure 3. Each box is one stored record.
In the graph, take the edge labeled `temp` out of `santa_fe`. In the box at `/data/weather/santa_fe`,
look up the key `temp`. Both reads yield $18$. Look up `readings` instead and both yield the stream
`{15,16,18}`. For the two fields singled out in Figure 3, pull $s$ outside the sum to get $s \cdot (E+F)$.
Do the same with the remaining three fields and all five fit in the Santa Fe box. Distribute $s$ back over
the five arrows to recover the first drawing.

<!-- figure source: images/ring-theoretic-distributed-structures/fig-04.tex (the PDF surface typesets it; the svg is its render) -->
![The same twenty weather fields stored as four station records. Santa Fe's record pairs temp with 18 and readings with 15, 16 and 18.](images/ring-theoretic-distributed-structures/fig-04.svg)

**Claim 5 (layout invariance).** Equivalent layouts give the same answer to every read, subtree, and wildcard
read.

<!-- quarry: Theorem 3; the tractatus runs the three matrix layouts live -->

Claim 5 concerns reads of the structure in Definition 5. Splitting a document into keys can change how many
objects a store fetches for a column while preserving the column it returns. The tractatus tabulates the costs
for the three matrix layouts [[5]](../tractatus/uri.html). A client that asks for named walks observes more
than a column of values. Its station keys, branch names and coefficients also belong to the answer against
which the new layout must be tested.

**Claim 6 (what a layout shows).** The number of objects in a layout is not a function of the structure it
denotes.

<!-- quarry: Proposition 3, with its live proof (counts 1 and 2; the sum of the expanded layout is the nested one) -->

A layout optimizer (entry U) therefore needs two observations. The logical read tells it which factorizations are
admissible. The number of objects or machines visited can distinguish their costs.

## Denormalization

Suppose a query asks for each reading with the *current* name of its station. A normalized database can store
the name once under a station key and store that key with each observation. The query joins on the key.
A denormalized database can store the joined rows. The join has moved from the read to the construction and
maintenance of those rows [[17]](#sec-references).

In mtron, file Santa Fe's three readings under their temperatures. The arrows in the first record lead to the
station key. The second record continues from that key to the station name.

```mtron
mtron> by_reading -> [15=>santa_fe,16=>santa_fe,18=>santa_fe]
==>[15=>santa_fe,16=>santa_fe,18=>santa_fe]
mtron> by_station -> [santa_fe=>'Santa Fe']
==>[santa_fe=>'Santa Fe']
mtron> *by_reading.mult(*by_station).to(named_readings)
==>[15=>santa_fe=>'Santa Fe',
    16=>santa_fe=>'Santa Fe',
    18=>santa_fe=>'Santa Fe']
```
The product keeps the middle of each walk. One of them is `15=>santa_fe=>'Santa Fe'`. The $16$ and $18$
walks carry the same name. Distributivity explains the repetition: $(a+b+c)\,n=an+bn+cn$, where $a,b,c$
are the three arrows to `santa_fe` and $n$ continues to its name. Reading `*named_readings` now supplies
the joined walks directly. Counting the names in those walks gives three occurrences of `'Santa Fe'`.
Counting names in the station record gives one. To say the layout preserves a read, specify which of
those two counts the application asked for.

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

Read from left to right, the identity sends the program to the data: each place folds what it holds at $p$, and the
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
so a wildcard read can collect every field it holds. The experiment keeps both layouts available for comparison. Read the same path relative to the
old root `/data/weather` and the new root `/data/new`. On a two-peer cluster, load
`docs/articles/data/grph_build.mtron` and run `load_weather()`. The first expression below splits the records
and compares the result with the source.

| Read | Answer | What the read establishes |
|------|--------|---------------------------|
| `split_weather().eq(*/data/weather)` | `true` | Reassembling the second layout returns all four station records, including the streams of readings. |
| `from?hop=0(//0/data/new/+/name)` | `{'Mesa Ridge','Taos','Santa Fe','NvidiaBlackwell'}` | Peer 0 holds every name. |
| `from?hop=0(//1/data/new/+/name)` | `noobj` | Peer 1 holds none of the names. |
| `from?hop=0(//1/data/new/+/temp)` | `{{2}18,23,32}` | Peer 1 holds every temperature, including both observations of $18$. |
| `from?hop=0(//0/data/new/+/temp)` | `noobj` | Peer 0 holds none of the temperatures. |

Read `*</data/new/taos/{name:N,temp:T}>` after the split. It gives the same
`taos=>[N=>name=>'Taos',T=>temp=>23]` as `*</data/weather/taos/{name:N,temp:T}>` in the original layout. The routes have
two different authorities, yet the head of the relation is still `taos`. This is the experiment in entry C of
`AbstractDistributedStructuresTest` over WS, MCP and MQTT. An implementation that copied every field to both
peers could pass the equality check and would fail both checks for absence.

<!-- figure source: images/ring-theoretic-distributed-structures/fig-05.tex (the PDF surface typesets it; the svg is its render) -->
![Names on peer 0 and temperatures on peer 1. The Taos entry from each peer contributes a named arm to the same relation.](images/ring-theoretic-distributed-structures/fig-05.svg)

Figure 5 follows just the `name` and `temp` edges of Figure 3. Taos occupies different positions in the
two drawings of the peers' shares. Pairing the entries by position would attach the wrong temperature to
Taos. Pairing them by the station key gives the relation below the two shares. Write $t$ for the Taos key,
$N$ for the branch `[N=>name=>'Taos']` and $T$ for `[T=>temp=>23]`. On the peers the selected fields
are apart. Once the read has labeled them, their contributions are $t \cdot N$ and $t \cdot T$.
Their sum factors to $t \cdot (N+T)$. Drop $t$ before adding and the algebra has no station key left to factor.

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

Two layouts have just answered the same read. Now change Taos’s temperature. A second read should see the new
value through the public address. If two writers change it, the answer depends on what each write means.

Rename the station in the denormalization example, keeping its key `santa_fe`. The join follows the key to
the new name. The materialized walks still carry the name that was current when they were written.

```mtron
mtron> by_station/santa_fe -> 'Santa Fe Central'
==>'Santa Fe Central'
mtron> *by_reading * *by_station
==>[15=>santa_fe=>'Santa Fe Central',
    16=>santa_fe=>'Santa Fe Central',
    18=>santa_fe=>'Santa Fe Central']
mtron> *named_readings
==>[15=>santa_fe=>'Santa Fe',
    16=>santa_fe=>'Santa Fe',
    18=>santa_fe=>'Santa Fe']
```
For the current-name query to remain invariant across these layouts, the write that maintains the materialized
view must replace the name on all three walks. A partial update can give two different station names for the
same key. In Figure 5 the name has one owner even though the fields live apart. Denormalization introduces
a different obligation because the name itself has been copied.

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

# The Mirror

When does an object serve as a reference? Consider the slash in `stations/mesa_ridge/temp`.
In a uri value it joins segments. In a read those segments direct a walk. With a trailing slash the walk
returns an arrow whose key can be used in another uri. A poly supplies the other half of the walk. In
`[mesa_ridge=>[temp=>18]]`, the keys are objects in a record. Reading the record at `mesa_ridge/temp` follows
those same keys as successive segments of an address.

There is a corresponding passage from data to code. Two lists of steps can be different as lists and give
the same answer when run.

```mtron
mtron> [1,plus(2),plus(3)]>|
==>6
mtron> [1,plus(5)]>|
==>6
```
Both answer $6$. The first list still has a third position that the second lacks. The ordered fold takes
concatenation of lists to serial composition of steps (Claim 22). That is what the homomorphism preserves.
Inspecting a position and executing the composition are two observations of the same material. The first
distinguishes these lists, while the second gives the same integer.

The name and temperature reads can travel to their owners. A sum of temperatures can travel there too, provided
the partial sums are added once. A named read needs the station key to assemble its answer. An overwrite needs
the order of the writes. These are different reasons to bring parts of a computation together. The companion
article derives the corresponding rules for distributing a program.

|                 | Distributed Computing [[4]](./ring-theoretic-distributed-computing.md)  | Distributed Structures                                                   |
|-----------------|-------------------------------------------------------------------------|--------------------------------------------------------------------------|
| term            | a program in the stream ring                                            | a structure acted on by the reference ring                                        |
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

Read the Menu as a sequence of experiments on the same structure. In each experiment, specify the public
read or write, change the layout or its routes, and give an expression that would detect a wrong answer.
The *mtron* column records whether the operation is available. Entries A–C also have two-peer cases in
`AbstractDistributedStructuresTest`.

| Entries | Question for the experiment |
|---------|-----------------------------|
| A–C | Can the address be factored and a branch canceled? Can the same read survive a new layout? Can a read confined to one peer establish which field moved? |
| D–E | Which folds can be performed at the owners, and which still give the same answer if an owner holds a replica? |
| F–K | Which keys and intermediate vertices must an index, join or traversal keep when its partial results meet? The [record algebra](#sec-records) supplies the operations. |
| L–R | Does a write through one path become visible through another? What information or ordering does an update or delete require? |
| S–Z | Which steps can be reordered or moved, and at what cost? The [list algebra](#sec-lists) distinguishes preserving the order of a walk from preserving its endpoints. |

Entry U draws on all five questions. Before a layout optimizer can price two placements, it needs a way to
exclude one that changes a required answer.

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

The temperature column contains two copies of $18$. Binding the temperature walk under each station key tells us
whose temperatures they are. Binding name and temperature on sibling arms tells us which name goes with which temperature.
A route can move one arm across a peer boundary while leaving that answer intact. A hop-zero read exposes
exactly the change the public read hides.

The next experiment is D. Sum the temperature readings on each peer at hop zero, then add the two partials.
Under the station layout both peers contribute. Under the field layout peer 1 holds all four temperatures.
Both placements must give $18+18+23+32=91$ at the public address. Entry E changes one condition. Replicate Taos's $23$ and fold both physical copies. The
maximum should remain $32$ and the sum should become $114$. A test that checks only the maximum cannot tell
replication from partition.

The goal of U is to choose a placement for a given program. A candidate must satisfy the equality in the introduction for
every read the program requires, including reads after its writes. For the temperature sum, shipping
two partials may suffice. For the named station walk, the parts must retain a common key. For an overwrite,
the resulting value must respect the order of writes. For each proposed rewrite, the Menu owes the reader two expressions.
One establishes what the mutation preserves. The other exposes what is free to vary. For Taos they are the
named station walk and the read at its former owner.

# Polys: Space and Time

Two algebras account for what the Menu does with the objects a walk returns. A record keeps branches together at a key, as
`N` and `T` meet at Taos. A list keeps the order in which steps are to be taken. The following derivations
give the products, converses and folds used in F–K and S–X.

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
what lets a reader put a row back together when its fields live on different peers (entry C).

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

# The Many Referents of the Uri Reference

Read `//1::a::b::/data/weather/taos/temp` from left to right. The authority `//1` selects the peer.
The machine stack `::a::b::` descends from that peer’s root machine into `a` and then its child `b`.
From the root of that frame, `/data/weather/taos/temp` names the temperature field of the Taos station.
The query component can also carry a hint about how to carry out the read. Changing `b` can change which space
answers the same data path. With two peer hops, the position of the stack matters too.
`//0::a::b:://1` dials peer 1 from machine `b` on peer 0. `//0//1::a::b::` selects machine `b` on peer 1.

A path binding specifies which part of a matched walk comes back from a read. In `*</data/weather/+/temp:T>`, `+` matches a station,
`temp` selects its temperature, and `:T` names that walk in the result. The two stations at $18$ have
distinct keys. A terminal `/` can carry the matched address along with the value, as in
[Path bindings](#sec-path-bindings).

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
| type        | a uri as a type    | `int::T`                          | names a type                     | a tid                                    |
| type        | type coefficients  | `{2}str{3}::T`                    | a type's span and point          | `{span}type{point}::T`                   |
| type        | generic            | `A`, `B`                          | a type variable                  |                                          |
| type        | poly type          | `lst[{2}str]`                     | a poly's slots                   |                                          |
| binding     | path binding       | `*<stations/+/temp:T>`            | a named walk under its station key | a relation with a factored range       |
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
17. Microsoft, "[Modeling for Performance](https://learn.microsoft.com/en-us/ef/core/performance/modeling-for-performance#denormalization-and-caching),"
    *Entity Framework Core*, section on denormalization and caching.