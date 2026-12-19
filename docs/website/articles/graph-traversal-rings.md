---
name: Graph Traversal Rings
description: A graph is a sum of its edges and a traversal is a product of graphs. Three metatron types carry the algebra, uri::T, rec::T and rel::T, and distributivity is what lets a traversal be split across machines.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend]

**DRAFT**: This article is a scaffold. As of December 1, 2026, its sections are outlined and its examples run, and the
distributed sections, from a graph partitioned by rows to a shuffle between places, are written; the prose of the
others is to be written. The matrix notation follows the path algebra of [[8]](#references) and the distribution
notation
follows [[1]](./stream-ring-theory.md) and [[2]](./ring-theoretic-distributed-computing.md), so a reader can move
between
them.

# Introduction

[To be written: property graphs (TinkerPop's modern graph [[5]](#references)), traversals on one machine and across
many, and the correspondence between a graph and its adjacency matrix that the rest of the article makes exact.]

A graph $G = (V, E)$, $E \subseteq (V \times V)$, with $n = |V|$, is its adjacency matrix
$\mathbf{A} \in \{0,1\}^{n \times n}$, where $\mathbf{A}_{i,j} = 1$ when $(i,j) \in E$ [[8]](#references). By the rules
of
matrix multiplication,

$$
\mathbf{A}^{(t)}_{i,j} = \sum_{l \in V} \mathbf{A}^{(t-1)}_{i,l} \cdot \mathbf{A}_{l,j} \qquad t \geq 2,
$$

is the number of walks of length $t$ from $i$ to $j$: a traversal is a product, and a step of a traversal is a
multiplication by $\mathbf{A}$. Two algebras stand behind that sentence. One keeps the walks themselves, the other keeps
only how many there are. metatron has both, as types.

![figure 1](images/graph-traversal-rings/fig-01.svg)

Figure 1 draws one traversal both ways. On the left, a traverser walks the modern graph,
`g:V/1.out(knows).out(created)`: from marko along a `knows` edge to josh, and on along josh's `created` edges to ripple
and lop. The rec algebra keeps those walks, josh included. On the right, the label slices multiply, `*knows * *created`,
and the product sums over the join vertex,
$\mathbf{Z}_{i,j} = \sum_{l} \mathcal{A}^{\texttt{knows}}_{i,l}\, \mathcal{A}^{\texttt{created}}_{l,j}$, so it keeps how
many walks join each pair and forgets which. $\varphi$, defined
below, maps the one onto the other.

## Rings and distributivity

A ring $\langle R, +, \cdot, 0, 1 \rangle$ is an abelian group under $+$ and a monoid under $\cdot$, tied by the two
distributive laws

$$
a\,(b + c) = a\,b + a\,c \qquad\qquad (a + b)\,c = a\,c + b\,c.
$$

Read right to left, the laws factor: a sum of terms that share a factor becomes one term. Read left to right, they
distribute: one term becomes a sum whose summands share nothing, and summands that share nothing can be computed
anywhere [[1]](./stream-ring-theory.md), [[2]](./ring-theoretic-distributed-computing.md).

A graph split by its rows is a sum. Let each place $p$ own the vertices $V_{p}$, $V = \bigcup_{p} V_{p}$, and write
$\mathbf{R}_{V_{p}} = \sum_{i \in V_{p}} \mathbf{R}_{i}$ for the row filter of their rows [[8]](#references). The row
filters sum to $\mathbf{1}$, and the Hadamard product $\circ$ distributes over $+$, so

$$
\mathbf{A} = \mathbf{A} \circ \mathbf{1} = \sum_{p} \mathbf{R}_{V_{p}} \circ \mathbf{A}
\qquad\text{and}\qquad
\mathbf{A}\,\mathbf{A} = \sum_{p} (\mathbf{R}_{V_{p}} \circ \mathbf{A})\,\mathbf{A}
$$

by right distributivity: one product becomes one per place. This is the shard identity of
[[2]](./ring-theoretic-distributed-computing.md), with the seed's parts named by rows.

The same partition splits the unity. The unity of relations is the diagonal
$\Delta_{V} = \sum_{i \in V}^{} (i \Rightarrow i)$, the $\mathbf{I}$ of [[8]](#references), and a row filter is left
multiplication by the part of the diagonal a place
owns, $\mathbf{R}_{V_{p}} \circ \mathbf{A} = \Delta_{V_{p}}\,\mathbf{A}$. So
$\mathbf{A} = \Delta_{V}\,\mathbf{A} = \sum_{p}^{} \Delta_{V_{p}}\,\mathbf{A}$: one diagonal per place
[[9]](./parametric-identities-in-ring-theory.md).

[To be written: semirings (walk counting lives in $\mathbb{N}$, which has no additive inverses) against metatron's
rings (the uri and rec rings declare `neg`), and why traversal only needs the semiring.]

# Fundamental Types and their Algebras

Every type declares its algebra in its declarations, read at `?decq`: which instruction is its sum, which is its
product,
and what its zero and one are.

**Zero is not noobj.** In Stream Ring Theory [[1]](./stream-ring-theory.md) the zero is a function, $0(x) = \emptyset$,
and in mtron it is `noobj`: it outputs nothing, so a chain that meets it stops before its next instruction runs. A
type's ring cannot name its zero as noobj itself, or $0 + a$ would never be computed. Each type names its zero by a
value that stands for nothing: uri's sentinel `<noobj>`, lst's `[noobj]` (the lst of a hole), and rec's empty `[=>]`.
rel has no such value. Its zero is no arrow at all, the empty bag, so its declaration names the zero by the operation
that answers it, `zero()`, and a sum with that zero on its left is still never computed (*rel::T: relations*).

**A ring has one inverse under each operation.** Under $+$ the inverse is the $-1$ point, the coefficient that cancels.
Under $\cdot$ a type may have a *converse*, the span $-1$: a path reversed, a walk reversed, an arrow flipped. The
converse is the transpose $\mathbf{A}^{\top}$ of [[8]](#references), an involution that reverses products,
$(r\,s)^{\smile} = s^{\smile}\,r^{\smile}$ [[3]](./span-and-point-coefficient-algebra.md).

| type     | zero      | one            | the inverse under $+$        | the converse                       |
|----------|-----------|----------------|------------------------------|------------------------------------|
| `uri::T` | `<noobj>` | `<>`           | `/a/b.neg()`, `</a/b{-1}>`   | `</a/b>{-1}`, `b/a/`               |
| `rec::T` | `[=>]`    | `[id()=>id()]` | `[a=>b].neg()`, `[a=>{-1}b]` | `[a=>{b,c}].conv()`, `[b=>a,c=>a]` |
| `rel::T` | `zero()`  | `id()=>id()`   | `(a=>b).neg()`, `{-1}(a=>b)` | `(a=>b).conv()`, `b=>a`            |

## uri::T: paths

```mtron
mtron> *uri?decq
==>decs::[obj=>uri::T,
          theory=>[
           ring=>ring_theory::[
            add=>!*</m/inst/plus?rng=/m/uri&dom=/m/uri>,
            mul=>!*</m/inst/mult?rng=/m/uri&dom=/m/uri>,
            zero=><noobj>,
            one=><>],
           add_group=>group_theory::[
            op=>!*</m/inst/plus?rng=/m/uri&dom=/m/uri>,
            id=><noobj>,
            inv=>!*</m/inst/neg?rng=/m/uri&dom=/m/uri>],
           add_monoid=>monoid_theory::[
            op=>!*</m/inst/plus?rng=/m/uri&dom=/m/uri>,
            id=><noobj>],
           add_commutative_monoid=>commutative_monoid_theory::[
            op=>!*</m/inst/plus?rng=/m/uri&dom=/m/uri>,
            id=><noobj>],
           mul_monoid=>monoid_theory::[
            op=>!*</m/inst/mult?rng=/m/uri&dom=/m/uri>,
            id=><>],
           action=>action_theory::[
            action=>!*</m/inst/select?rng=/m/uri{?}&dom=/m/uri&args=[/m/lst]>,
            add=>!*</m/inst/plus?rng=/m/uri&dom=/m/uri>,
            scalar_add=>!*</m/inst/plus?rng=/m/lst&dom=/m/lst>,
            zero=><noobj>,
            one=>[{*}id()]],
           shuffle_ring=>ring_theory::[
            add=>!*</m/inst/plus?rng=/m/uri&dom=/m/uri>,
            mul=>!*</m/inst/shuffle?rng=/m/uri&dom=/m/uri>,
            zero=><noobj>,
            one=><>],
           shuffle_commutative_monoid=>commutative_monoid_theory::[
            op=>!*</m/inst/shuffle?rng=/m/uri&dom=/m/uri>,
            id=><>],
           monoid_action=>monoid_action_theory::[
            action=>!*</m/inst/rot?rng=/m/uri{?}&dom=/m/uri&args=[/m/int]>,
            add=>!*</m/inst/plus?rng=/m/uri&dom=/m/uri>,
            zero=><noobj>,
            one=>id(),
            monoid=>add_monoid],
           monoid_action_b=>monoid_action_theory::[
            action=>!*</m/inst/deriv?rng=/m/uri&dom=/m/uri&args=[/m/lst[{*}/m/uri{**}]]>,
            add=>!*</m/inst/plus?rng=/m/uri&dom=/m/uri>,
            zero=><noobj>,
            one=>id(),
            monoid=>mul_monoid],
           ...(2 more)]]
```
The product of two paths is their concatenation. The sum of two paths that share a prefix and a suffix factors into one
linear path that branches only where they differ:

```mtron
mtron> /a/b * /c/d
==>/a/b/c/d
mtron> /a/b/c + /a/d/c
==></a/{b,d}/c>
```
$$
/a/b/c \;+\; /a/d/c \;=\; /a\,(b + d)\,/c
$$

The factored form is both distributive laws read right to left at once: many paths layered into one.

The zero is `<noobj>` and the one is the empty path `<>`, the identity of concatenation. A span is a power, `{0}` is the
one, the inverse under $+$ is the $-1$ point on the path's last segment, and the span $-1$ is the converse, the path
reversed:

```mtron
mtron> </a/b>{2}
==>/a/b/a/b
mtron> </a/b>{0}
==><>
mtron> /a/b * <>
==>/a/b
mtron> /a/b.neg()
==></a/b{-1}>
mtron> </a/b>{-1}
==>b/a/
```
## rec::T: walks

```mtron
mtron> *rec?decq
==>decs::[obj=>rec::T,
          theory=>[
           ring=>ring_theory::[
            add=>!*</m/inst/plus?rng=/m/rec&dom=/m/rec>,
            mul=>!*</m/inst/mult?rng=/m/rec&dom=/m/rec>,
            zero=>[=>],
            one=>[id()=>id()]],
           add_group=>group_theory::[
            op=>!*</m/inst/plus?rng=/m/rec&dom=/m/rec>,
            id=>[=>],
            inv=>!*</m/inst/neg?rng=/m/rec&dom=/m/rec>],
           add_monoid=>monoid_theory::[
            op=>!*</m/inst/plus?rng=/m/rec&dom=/m/rec>,
            id=>[=>]],
           add_commutative_monoid=>commutative_monoid_theory::[
            op=>!*</m/inst/plus?rng=/m/rec&dom=/m/rec>,
            id=>[=>]],
           mul_monoid=>monoid_theory::[
            op=>!*</m/inst/mult?rng=/m/rec&dom=/m/rec>,
            id=>[id()=>id()]],
           lattice=>lattice_theory::[
            meet=>!*</m/inst/meet?rng=/m/rec&dom=/m/rec>,
            join=>!*</m/inst/join?rng=/m/rec&dom=/m/rec>,
            bottom=>[=>]],
           tensor=>tensor_theory::[
            add=>!*</m/inst/plus?rng=/m/rec&dom=/m/rec>,
            mul=>!*</m/inst/mult?rng=/m/rec&dom=/m/rec>,
            zero=>[=>],
            one=>[id()=>id()],
            converse=>!*</m/inst/conv?rng=/m/rec&dom=/m/rec>],
           polynomial=>polynomial_theory::[
            add=>!*</m/inst/plus?rng=/m/rec&dom=/m/rec>,
            mul=>!*</m/inst/mult?rng=/m/rec&dom=/m/rec>,
            zero=>[=>],
            one=>[id()=>id()],
            expand=>!*</m/inst/split?rng=/m/rec{*}&dom=/m/rec>,
            factor=>!*</m/inst/merge?rng=/m/rec&dom=/m/rec{*}>]]]
mtron> [a=>b] + [b=>c]
==>[a=>b,b=>c]
mtron> [a=>b] * [b=>c]
==>[a=>[b=>c]]
```
The sum merges entries. The product is the **walk join**: an entry whose value is $b$ extends by the entry keyed $b$,
and
the join vertex stays in the walk, $[a \Rightarrow b] \cdot [b \Rightarrow c] = [a \Rightarrow b \Rightarrow c]$. The
zero is the empty rec `[=>]` and the one is `[id()=>id()]`, the walk that goes nowhere, which the span `{0}` also
answers. The inverse under $+$ puts the $-1$ point on every value, and the converse reverses every walk: the span `{-1}`
on a rec literal, and `conv()` on any rec, a read's included.

```mtron
mtron> [a=>b]{0}
==>[id()=>id()]
mtron> [a=>b] + [=>]
==>[a=>b]
mtron> [a=>b].neg()
==>[a=>{-1}b]
mtron> [a=>{b,c}].conv()
==>[b=>a,c=>a]
```
## rel::T: relations

```mtron
mtron> *rel?decq
==>decs::[obj=>rel::T,
          theory=>[
           ring=>ring_theory::[
            add=>!*</m/inst/plus?rng=/m/rel&dom=/m/rel>,
            mul=>!*</m/inst/mult?rng=/m/rel&dom=/m/rel>,
            zero=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>,
            one=>(id?A<=A()=>id?A<=A())],
           polynomial=>polynomial_theory::[
            add=>!*</m/inst/plus?rng=/m/rel&dom=/m/rel>,
            mul=>!*</m/inst/mult?rng=/m/rel&dom=/m/rel>,
            zero=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>,
            one=>(id?A<=A()=>id?A<=A()),
            expand=>!*</m/inst/split?rng=/m/rel{*}&dom=/m/rel>,
            factor=>!*</m/inst/merge?rng=/m/rel{*}&dom=/m/rel{*}>],
           lattice=>lattice_theory::[
            meet=>!*</m/inst/meet?rng=/m/rel{**}&dom=/m/rel{**}>,
            join=>!*</m/inst/join?rng=/m/rel{**}&dom=/m/rel{**}>],
           add_group=>group_theory::[
            op=>!*</m/inst/plus?rng=/m/rel&dom=/m/rel>,
            id=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>,
            inv=>!*</m/inst/neg?rng=/m/rel&dom=/m/rel>],
           add_monoid=>monoid_theory::[
            op=>!*</m/inst/plus?rng=/m/rel&dom=/m/rel>,
            id=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>],
           add_commutative_monoid=>commutative_monoid_theory::[
            op=>!*</m/inst/plus?rng=/m/rel&dom=/m/rel>,
            id=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>],
           action=>action_theory::[
            action=>!*</m/inst/select?rng=/m/rel{**}&dom=/m/rel{**}&args=[/m/lst]>,
            add=>!*</m/inst/plus?rng=/m/rel{*}&dom=/m/rel{**}>,
            scalar_add=>!*</m/inst/plus?rng=/m/lst&dom=/m/lst>,
            zero=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>,
            one=>[{*}id()]],
           monoid_action_b=>monoid_action_theory::[
            action=>!*</m/inst/deriv?rng=/m/rel{**}&dom=/m/rel{**}&args=[/m/lst[{*}/m/rel{**}]]>,
            add=>!*</m/inst/plus?rng=/m/rel{*}&dom=/m/rel{**}>,
            zero=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>,
            one=>id(),
            monoid=>mul_monoid],
           shuffle_ring=>ring_theory::[
            add=>!*</m/inst/plus?rng=/m/rel{*}&dom=/m/rel{**}>,
            mul=>!*</m/inst/shuffle?rng=/m/rel{*}&dom=/m/rel{*}>,
            zero=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>,
            one=>(id?A<=A()=>id?A<=A())],
           shuffle_monoid=>monoid_theory::[
            op=>!*</m/inst/shuffle?rng=/m/rel{*}&dom=/m/rel{*}>,
            id=>(id?A<=A()=>id?A<=A())],
           ...(1 more)]]
mtron> (a=>b) + (b=>c)
==>a=>b
==>b=>c
mtron> (a=>b) * (b=>c)
==>a=>c
```
A rel is an arrow, and a relation is a finite sum of arrows with coefficients, a bag of rels. Under composition,
relations form the ring of finitely supported matrices whose rows and columns are objects
[[9]](./parametric-identities-in-ring-theory.md): the arrow $i \Rightarrow j$ is the matrix unit $\mathbf{E}_{i,j}$, a
rel's coefficient is its entry, and composition, which forgets the join vertex,
$(a \Rightarrow b) \cdot (b \Rightarrow c) = a \Rightarrow c$, distributes over the sum.

The unity is the diagonal $\Delta_{X} = \sum_{x \in X}^{} (x \Rightarrow x)$, which no finite sum holds when $X$ is
infinite. The parametric unity `id()=>id()` is that diagonal as one arrow, with the identity instruction at both ends
[[9]](./parametric-identities-in-ring-theory.md). The zero is no arrow, the empty bag, which prints nothing and
counts as nothing. The $-1$ point cancels an arrow in a sum. The converse flips it, and composes back to the identity at
the arrow's ends, $(a \Rightarrow b) \cdot (a \Rightarrow b)^{\smile} = a \Rightarrow a$:

```mtron
mtron> (a=>b).one()
==>id?A<=A()=>id?A<=A()
mtron> (a=>b).zero().count()
==>0
mtron> (a=>b) * (id()=>id())
==>a=>b
mtron> (a=>b).neg()
==>{-1}(a=>b)
mtron> {(a=>b),{-1}(a=>b),(c=>d)}
==>c=>d
mtron> (a=>b).conv()
==>b=>a
mtron> (a=>b).mult((a=>b).conv())
==>a=>a
```
`*rel?decq` declares the ring itself, as `*uri?decq` and `*rec?decq` do: `ring`, `add_group`, `add_monoid` and
`add_commutative_monoid` beside the `mul_monoid` it once declared alone. Its `add` is `plus`, its `inv` is `neg`, its
`mul` is composition and its `one` the parametric unity, while its `zero` points at the `zero` instruction rather than
holding a value: no arrow is no value, so no record could keep it as an entry, and the declaration names it by the
operation that answers it, as the parametric unity names the diagonal [[9]](./parametric-identities-in-ring-theory.md).
The declaration runs ahead of the sum in three places, and mtron's tests record each one: a sum with the zero on its
left answers nothing, as *Zero is not noobj* warns; an arrow with a point on the left of a sum weights a computed
argument by that point; and a bag on the left of a sum adds the argument once per arrow, so $(x + y) + z$ holds $z$
twice. All three close when the sum takes its left bag whole.

**Relations are graphs.** Read on a graph, each law of the relation ring is a fact about traversal.

- *An arrow is an edge, and a relation is a graph.* The arrow $i \Rightarrow j$ is the edge from $i$ to $j$, the matrix
  unit $\mathbf{E}_{i,j}$, and a bag of arrows is the graph they
  draw, $\mathbf{A} = \sum_{(i,j) \in E}^{} \mathbf{E}_{i,j}$,
  a coefficient counting parallel edges.
- *The sum is the union of edge multisets.* Two graphs on one vertex set add entry by entry, $\mathbf{A} + \mathbf{B}$,
  and an edge with the point $-1$ cancels its twin, so the sum is the free abelian group on edges.
- *The product is a step.* $(\mathbf{A}\mathbf{B})_{i,j} = \sum_{l}^{} \mathbf{A}_{i,l}\,\mathbf{B}_{l,j}$ is one arrow
  $i \Rightarrow j$ for each walk that takes an edge of $\mathbf{A}$ and then an edge of $\mathbf{B}$, counted in the
  coefficient, its middle vertex forgotten. Edges that do not meet compose to nothing: a walk that reaches a vertex
  with no next edge ends there, and the zero absorbs a product on either side.
- *A branched arrow is a biclique.* A rel is bilinear in its ends, so `{a,b}=>{c,d}` is the four edges from
  $\{a, b\}$ to $\{c, d\}$, the rank-one
  block $(\mathbf{e}_{a} + \mathbf{e}_{b})(\mathbf{e}_{c} + \mathbf{e}_{d})^{\top}$
  of the adjacency matrix. Composition is bilinear in the middle, so it distributes over the branches, and two blocks
  that meet at a hub compose to the block between their outer ends.
- *The unity and the converse.* The unity `id()=>id()` is the graph with a loop at every vertex, $\mathbf{I}$, and the
  converse reverses every edge, the transpose $\mathbf{A}^{\top}$.
- *Split and merge.* `-<` expands a factored relation into its edges, an edge list, and `>-[=>]` folds a bag of edges
  into a record keyed by tail, an adjacency list. The fold is rec's own sum, so adjacency lists folded at each place
  merge into the whole graph's.

```mtron
mtron> ({a,b}=>{c,d})-<
==>a=>c
==>a=>d
==>b=>c
==>b=>d
mtron> ({a,b}=>c) * (c=>{d,e})
==>{a,b}=>d
==>{a,b}=>e
mtron> (a=>b).mult((c=>d)).count()
==>0
mtron> {(a=>b),(a=>c),(b=>c)}>-[=>]
==>[a=>{b,c},b=>c]
mtron> {(a=>b),(a=>c),(b=>c)}>-[#=>_]
==>[a=>b,{a,b}=>c]
```
These answer the biclique's four edges; the block from $\{a, b\}$ to $\{d, e\}$ through the hub $c$, written as the two
factored arrows `{a,b}=>d` and `{a,b}=>e`; `0`, since $b$ is not $c$ and the walk ends; the adjacency list
`[a=>{b,c},b=>c]`; and the same graph keyed by head, each head under the branch of its tails, `[a=>b,{a,b}=>c]`.

## From walks to matrices

Forgetting a walk's interior, keeping its first and last vertex, maps the walk algebra onto the matrix algebra:

$$
\varphi(i \Rightarrow l_{1} \Rightarrow \cdots \Rightarrow j) = \mathbf{E}_{i,j} \qquad
\varphi(R + S) = \varphi(R) + \varphi(S) \qquad
\varphi(R \cdot S) = \varphi(R)\,\varphi(S)
$$

where $\mathbf{E}_{i,j}$, the entry filter of [[8]](#references), is the matrix
unit: $\mathbf{E}_{i,l}\,\mathbf{E}_{l,j}
= \mathbf{E}_{i,j}$ and $\mathbf{E}_{i,l}\,\mathbf{E}_{l',j} = \mathbf{0}$ for $l \neq l'$. A walk extends exactly when
its last vertex is the next entry's key.

| type                  | sum                | product       | zero      | one            | the join vertex    |
|-----------------------|--------------------|---------------|-----------|----------------|--------------------|
| `uri::T`              | branch, `/a/{b,d}` | concatenation | `<noobj>` | `<>`           | is the path        |
| `rec::T`              | entry merge        | walk join     | `[=>]`    | `[id()=>id()]` | kept               |
| `rel::T`, in a stream | bag                | composition   | `zero()`  | `id()=>id()`   | forgotten, counted |

[To be written: $\varphi$ as the homomorphism from rec::T's walks to the rel bags, and a figure of one graph seen three
ways (paths, walks, matrix).]

# Core Traversals

[To be written: a rundown of what the three algebras express on one machine, before any distribution.]

## An edge list is an adjacency list

A rec gathers the entries that share a key, so an edge list written as a rec is its adjacency list. The same edges as a
bag of rels are the matrix, and the barrier `?rel{*}<=rel{*}` writes the whole bag at one address:

```mtron
mtron> [a=>b,a=>c,a=>d,b=>c,b=>d,c=>a,c=>d]@g
==>[a=>{b,c,d},b=>{c,d},c=>{a,d}]@g
mtron> {a=>b,a=>c,a=>d,b=>c,b=>d,c=>a,c=>d}.to?rel{*}<=rel{*}(k)
==>a=>b
==>a=>c
==>a=>d
==>b=>c
==>b=>d
==>c=>a
==>c=>d
```
Folding the bag into a record makes the sentence an equation. Folded by tail, the bag `k` is the record `g`, and
folded by head it is the graph's in-adjacency, each head under the branch of its tails. The fold by tail builds the
rows of $\mathbf{A}$, which are the unit a row partition places (*A graph partitioned by its rows*):

```mtron
mtron> *k>-[=>]
==>[a=>{b,c,d},b=>{c,d},c=>{a,d}]
mtron> *k>-[#=>_]
==>[a=>b,{a,b}=>c,{a,b,c}=>d,c=>a]
```
## Powers are walks of a length

```mtron
mtron> *g * *g
==>[a=>[b=>{c,d},c=>{a,d}],
    b=>[c=>{a,d}],
    c=>[a=>{b,c,d}]]
mtron> *g.{1}mult(*g)
==>[a=>[b=>{c,d},c=>{a,d}],
    b=>[c=>{a,d}],
    c=>[a=>{b,c,d}]]
mtron> *k * *k
==>a=>c
==>{2}(a=>d)
==>a=>a
==>b=>a
==>b=>d
==>c=>b
==>c=>c
==>c=>d
```
$\mathbf{A}^{(2)}$ three ways: the rec keeps every walk of length two, and the bag keeps only $\mathbf{A}^{(2)}_{i,j}$,
as a coefficient. A span after a read binds to the address, so a stored graph is powered by a span on the product's
instruction: `.{1}mult(*g)` multiplies by $\mathbf{A}$ once more, and $\mathbf{A}^{(t)}$ is `*g.{t-1}mult(*g)`.

## A traversal is a vector

A one-row matrix is a traversal's frontier, the energy vector $\pi$ of [[8]](#references), and a step is
$\pi^{(t)} = \pi^{(t-1)}\,\mathbf{A}$:

```mtron
mtron> [s=>a] * *g
==>[s=>[a=>{b,c,d}]]
mtron> (s=>a) * *k
==>s=>b
==>s=>c
==>s=>d
mtron> {{2}(s=>a),{3}(s=>b)} * *k
==>{2}(s=>b)
==>{5}(s=>c)
==>{5}(s=>d)
```
The coefficients are weights: $\pi_{a} = 2$ and $\pi_{b} = 3$ put $(\pi\mathbf{A})_{c} = 5$ at $c$.

[To be written: closure `{+}` and range sums `{0,n}`; this graph is cyclic ($a \to c \to a$), so its closure does not
terminate and a breadth-first search needs a bound or a visited set.]

## Transpose and degree

The converse is the transpose $\mathbf{A}^{\top}$, and `conv()` takes it from a read, of the rec and of the bag
alike:

```mtron
mtron> *g.conv()
==>[b=>a,c=>{a,b},d=>{a,b,c},a=>c]
mtron> *k.conv()
==>b=>a
==>c=>a
==>d=>a
==>c=>b
==>d=>b
==>a=>c
==>d=>c
mtron> *g==[_=>count()]
==>[a=>3,b=>2,c=>2]
mtron> *g.conv()==[_=>count()]
==>[b=>1,c=>2,d=>3,a=>1]
mtron> *k.count()
==>7
mtron> *g.plus(*g.conv())
==>[a=>{b,{2}c,d},
    b=>{c,d,a},
    c=>{{2}a,d,b},
    d=>{a,b,c}]
```
The out-degree of $i$ is the row sum $\sum_{j}^{} \mathbf{A}_{i,j}$, the in-degree of $j$ the column sum
$\sum_{i}^{} \mathbf{A}_{i,j}$, and $|E|$ is the bag's count. $\mathbf{A} + \mathbf{A}^{\top}$ is the graph without
direction, with $\{2\}$ where an edge runs both ways ($a \to c$ and $c \to a$).

[To be written: $|V|$ as the keys of $\mathbf{A} + \mathbf{A}^{\top}$ (an isolated vertex has none) and $v^{\pm}$ of
[[8]](#references); bfs.]

## Multi-relational graphs

A label is a slice of its own, and a path pattern is a word in the slices [[4]](#references), [[8]](#references). In the
modern graph, what marko's friends created:

```mtron
mtron> [marko=>{vadas,josh}]@knows
==>[marko=>{vadas,josh}]@knows
mtron> [marko=>lop,josh=>{ripple,lop},peter=>lop]@created
==>[marko=>lop,
    josh=>{ripple,lop},
    peter=>lop]@created
mtron> *knows * *created
==>[marko=>[josh=>{ripple,lop}]]
mtron> {marko=>vadas,marko=>josh} * {marko=>lop,josh=>ripple,josh=>lop,peter=>lop}
==>marko=>ripple
==>marko=>lop
```
$\mathcal{A}^{\texttt{knows}} \cdot \mathcal{A}^{\texttt{created}}$: the rec keeps josh, the friend each walk passed
through, and the bag keeps only the endpoints.

**A multi-relational graph is a three-way tensor, and an abstract path is a program.** In the path algebra of
[[8]](#references), a graph with $m$ labels is $\mathcal{A} \in \{0,1\}^{n \times n \times m}$, one adjacency slice
$\mathcal{A}^{k}$ per label, and an abstract path maps the tensor to a single-relational path matrix,
$\sigma : \{0,1\}^{n \times n \times m} \rightarrow \mathbb{R}_{+}^{n \times n}$. An inverse label is a transpose,
$\mathcal{A}^{\texttt{createdBy}} = {\mathcal{A}^{\texttt{created}}}^{\top}$, `*created.conv()`, and coauthorship,
$\mathbf{Z} = \mathcal{A}^{\texttt{authored}} \cdot {\mathcal{A}^{\texttt{authored}}}^{\top} \circ n(\mathbf{I})$, is
co-creation in the modern graph: who made what someone made, without themselves.

```mtron
mtron> *created.conv()
==>[lop=>{marko,josh,peter},ripple=>josh]
mtron> *created.mult(*created.conv())
==>[marko=>[lop=>{marko,josh,peter}],
    josh=>[ripple=>josh,lop=>{marko,josh,peter}],
    peter=>[lop=>{marko,josh,peter}]]
```
| path algebra [[8]](#references)                    | what it does              | mtron                                            |
|----------------------------------------------------|---------------------------|--------------------------------------------------|
| $\mathcal{A}^{k}$                                  | one label's slice         | `*knows`, `*created`                             |
| $\mathbf{A} \cdot \mathbf{B}$                      | traverse: count the paths | `*a * *b`, a bag; a rec keeps the walks          |
| $\mathbf{A}^{\top}$                                | traverse backward         | `*a.conv()`                                      |
| $\mathbf{A} + \mathbf{B}$                          | merge                     | `*a + *b`                                        |
| $\lambda \mathbf{A}$                               | weight                    | a coefficient, `{2}(a=>b)`                       |
| $\mathbf{A} \circ \mathbf{F}$, $n$, $c$, $v^{\pm}$ | filter, not, clip, vertex | [To be written]                                  |
| $\pi^{(t)} = \pi^{(t-1)}\,\mathbf{A}$              | diffuse an energy vector  | a traversal vector, `{{2}(s=>a),{3}(s=>b)} * *k` |

[To be written: where metatron goes past [[8]](#references). $\sigma$ is a matrix of counts and forgets the walk, which
the rec keeps, so a path matrix $\mathbf{Z}$ is $\varphi$ of a rec program. The tensor's third index can be a path
segment, slices at `/g/knows` and `/g/created`, so a merge of labels is an address sum read once, `*/g/{knows,created}`.
And the weights of [[8]](#references) are real, $\mathbb{R}_{+}$, where a rel's coefficient is a natural number.]

## Graph motifs, two ways

The steps of a graph traversal language [[5]](#references) are products in the matrix algebra [[8]](#references). A
traverser at $v$ is a one-row matrix, the arrow $s \Rightarrow v$ from wherever it started, and a step multiplies it.
`out` multiplies by a slice, `in` by the slice's transpose, and `both` by their sum. The `E` steps keep the arrows
instead of their ends: the edges out of $v$ are $v$'s row, the diagonal at $v$ times the slice,
$\mathbf{E}_{v,v}\,\mathcal{A}^{\ell}$, and the edges into $v$ are its column, $\mathcal{A}^{\ell}\,\mathbf{E}_{v,v}$.
`path` is the walk itself, which the rec algebra keeps and $\varphi$ forgets.

| motif      | pointer chasing the graph at `g:`       | matrix                                                                        | matrix operations over recs and rels                    |
|------------|-----------------------------------------|-------------------------------------------------------------------------------|---------------------------------------------------------|
| `out(ℓ)`   | `*g:V/1.out(knows)`                     | $\pi\,\mathcal{A}^{\ell}$                                                     | `(s=>marko) * *knowsR`                                  |
| `in(ℓ)`    | `*g:V/4.in(knows)`                      | $\pi\,{\mathcal{A}^{\ell}}^{\top}$                                            | `(s=>josh).mult(*knowsR.conv())`                        |
| `both(ℓ)`  | `*g:V/4.both(knows)`                    | $\pi\,(\mathcal{A}^{\ell} + {\mathcal{A}^{\ell}}^{\top})$                     | `[s=>josh].mult(*knows.plus(*knows.conv()))`            |
| `outE(ℓ)`  | `*g:V/1.outE(knows)`                    | $\mathbf{E}_{v,v}\,\mathcal{A}^{\ell}$                                        | `(marko=>marko) * *knowsR`                              |
| `inE(ℓ)`   | `*g:V/4.inE(knows)`                     | $\mathcal{A}^{\ell}\,\mathbf{E}_{v,v}$                                        | `*knowsR * (josh=>josh)`                                |
| `bothE(ℓ)` | `*g:V/4.bothE(knows)`                   | $\mathbf{E}_{v,v}\,\mathcal{A}^{\ell} + \mathcal{A}^{\ell}\,\mathbf{E}_{v,v}$ | `start((josh=>josh) * *knowsR, *knowsR * (josh=>josh))` |
| `path()`   | `*g:V/1.out(knows).out(created).path()` | the walk, which $\varphi$ forgets                                             | `[s=>marko] * *knows * *created`                        |

The graph at `g:` is TinkerPop's modern graph, where vertex 1 is marko and vertex 4 is josh. Each motif in both forms:

```mtron
mtron> {marko=>vadas,marko=>josh}.to?rel{*}<=rel{*}(knowsR)
...
mtron> {marko=>lop,josh=>ripple,josh=>lop,peter=>lop}.to?rel{*}<=rel{*}(createdR)
...
mtron> *g:V/1.out(knows)>>name
==>'vadas'
==>'josh'
mtron> (s=>marko) * *knowsR
==>s=>vadas
==>s=>josh
mtron> *g:V/4.in(knows)>>name
==>'marko'
mtron> (s=>josh).mult(*knowsR.conv())
==>s=>marko
mtron> *g:V/4.both(knows)>>name
==>'marko'
mtron> [s=>josh].mult(*knows.plus(*knows.conv()))
==>[s=>[josh=>marko]]
mtron> *g:V/1.outE(knows)
==>knows::[weight=>0.5]@g:E/7
==>knows::[weight=>1.0]@g:E/8
mtron> (marko=>marko) * *knowsR
==>marko=>vadas
==>marko=>josh
mtron> *g:V/4.inE(knows)
==>knows::[weight=>1.0]@g:E/8
mtron> *knowsR * (josh=>josh)
==>marko=>josh
mtron> *g:V/4.bothE(knows)
==>knows::[weight=>1.0]@g:E/8
mtron> start((josh=>josh) * *knowsR, *knowsR * (josh=>josh))
==>marko=>josh
mtron> *g:V/1.out(knows).out(created).path()
==>software::[name=>'ripple',
              lang=>'java']@g:V/5
==>software::[name=>'lop',
              lang=>'java']@g:V/3
mtron> [s=>marko] * *knows * *created
==>[s=>[marko=>[josh=>{ripple,lop}]]]
```
The order of the steps is the order of the factors, and the product does not commute. The software marko created knows
no one, so $\mathcal{A}^{\texttt{created}}\,\mathcal{A}^{\texttt{knows}} \neq
\mathcal{A}^{\texttt{knows}}\,\mathcal{A}^{\texttt{created}}$:

```mtron
mtron> *g:V/1.out(knows).out(created)>>name
==>'ripple'
==>'lop'
mtron> *g:V/1.out(created).out(knows)>>name
mtron> (s=>marko) * *createdR * *knowsR
```
[To be written: `path()` over `g:` answers the walk's last vertices, not the walk, while path tracking's design is
open; the rec algebra keeps the walk already. An edge over `g:` is a record with its properties (its weight) and its
own address, `g:E/8`, where an arrow is its two ends.]

## Walks or counts: Pascal's triangle

Two walks from $a$ reach $d$, one through $b$ and one through $c$, so $\mathbf{A}^{(2)}_{a,d} = 2$. The bag says $2$;
the rec says which:

```mtron
mtron> {a=>b,a=>c,b=>d,c=>d} * {a=>b,a=>c,b=>d,c=>d}
==>{2}(a=>d)
mtron> [a=>b,a=>c,b=>d,c=>d] * [a=>b,a=>c,b=>d,c=>d]
==>[a=>[b=>d,c=>d]]
```
A vertex that either stays or steps, $\mathbf{P} = \sum_{j} \mathbf{E}_{j,j} + \mathbf{E}_{j,j+1}$, counts binomially:

$$
\mathbf{E}_{0,0}\,\mathbf{P}^{(t)} = \sum_{j=0}^{t} \binom{t}{j}\,\mathbf{E}_{0,j}
$$

```mtron
mtron> {0=>0,0=>1,1=>1,1=>2,2=>2,2=>3}.to?rel{*}<=rel{*}(p)
==>0=>0
==>0=>1
==>1=>1
==>1=>2
==>2=>2
==>2=>3
mtron> (0=>0) * *p * *p * *p
==>0=>0
==>{3}(0=>1)
==>{3}(0=>2)
==>0=>3
mtron> [0=>{0,1},1=>{1,2},2=>{2,3}]@pr
==>[0=>{0,1},1=>{1,2},2=>{2,3}]@pr
mtron> [0=>0] * *pr * *pr * *pr
==>[0=>[0=>[0=>[0=>{0,1},1=>{1,2}],
            1=>[1=>{1,2},2=>{2,3}]]]]
```
The bag computes a row of Pascal's triangle. The rec enumerates the $2^{t}$ walks whose count, under $\varphi$, is that
row.

## A traversal and its plan

[To be written: one complex traversal over the labels, and its plan with `.explain()>>format`.]

# Distributed Traversals

A graph split across places multiplies in three ways, one for each way to put the unity between its factors. Let each
place $p$ own the vertices $V_{p}$ and write $\Delta_{p} = \sum_{i \in V_{p}} \mathbf{E}_{i,i}$ for its part of the
diagonal. The parts sum to the unity and multiply as projections:

$$
\sum_{p} \Delta_{p} = \mathbf{I} \qquad \Delta_{p}\,\Delta_{p} = \Delta_{p} \qquad \Delta_{p}\,\Delta_{q} = \mathbf{0}
\;\; (p \neq q).
$$

$\Delta_{p}\mathbf{A}$ is $p$'s rows of $\mathbf{A}$, the row filter $\mathbf{R}_{V_{p}} \circ \mathbf{A}$ of
[[8]](#references), and $\mathbf{A}\Delta_{p}$ is its columns. Putting the unity between the factors of
$\mathbf{A}\,\mathbf{A}$ splits the product three ways:

$$
\mathbf{A}\,\mathbf{A}
= \sum_{p} (\Delta_{p}\mathbf{A})\,\mathbf{A}
= \sum_{p} \mathbf{A}\,(\Delta_{p}\mathbf{A})
= \sum_{p} (\mathbf{A}\Delta_{p})\,(\Delta_{p}\mathbf{A}).
$$

The first is right distributivity, the second left, and the third is both with $\Delta_{p}\Delta_{p} = \Delta_{p}$. Each
is a placement: what a place needs, what it computes, and where its result lands.

| split                                            | place $p$ needs                           | place $p$ computes             | its result lands     | what moves                    |
|--------------------------------------------------|-------------------------------------------|--------------------------------|----------------------|-------------------------------|
| $(\Delta_{p}\mathbf{A})\,\mathbf{A}$             | its rows, and all of $\mathbf{A}$         | its rows of $\mathbf{A}^{(2)}$ | where its rows are   | $\mathbf{A}$, once            |
| $\mathbf{A}\,(\Delta_{p}\mathbf{A})$             | all of $\mathbf{A}$, and its rows         | the walks through its vertices | by the middle vertex | $\mathbf{A}$, and each result |
| $(\mathbf{A}\Delta_{p})\,(\Delta_{p}\mathbf{A})$ | the edges into its vertices, and its rows | the walks through its vertices | by the middle vertex | every edge, every step        |

The sections below run each one on two places.

## Two places

`harvest`, an instruction from Dr. Stynx's boot file
[`drstynx.boot.mtron`](../skills/drstynx/assets/drstynx.boot.mtron), spawns a sibling JVM on this machine for each
integer it is given, boots it from the file it is handed, and dials each one as a `ws_client` peer.

```mtron
mtron> harvest?rec<=int{*}(uri{?}::T){
         spawn?uri<=int(<//localhost:${_ + 1111}/${_}>,<//${_}>,*0).
           -<[host=>_].as(ws_client::T).barrier()>>host.>-[,].as(rec::T)}@harvest
==>[=>]
mtron> {0,1}.harvest(<boot/space/grph/peer.boot.mtron>)
==>[0=>ws://localhost:1111/mtron,
    1=>ws://localhost:1112/mtron]
```
Home dials both places, but neither place dials the other, and a read never dials. Each place harvests both, which are
already up, so it dials them and names them in its prefix table, itself included, and `//0` and `//1` name the same
machines at every place. A computation that reads by address assumes that every place it reaches can reach every
address it reads:

```mtron
mtron> {0,1}.move(//0).harvest()
==>[0=>ws://localhost:1111/mtron,
    1=>ws://localhost:1112/mtron]
mtron> {0,1}.move(//1).harvest()
==>[0=>ws://localhost:1111/mtron,
    1=>ws://localhost:1112/mtron]
```
## A graph partitioned by its rows

Each place holds the rows of the vertices it owns, and which place owns a vertex is the graph's placement, stored in
the route of the space that holds it. A route maps a prefix to new prefixes, one at each place, and every data set below
`/data` is placed by `hash(<//{0,1}/data/+>)`, which sends a row to the one new prefix its key hashes to:
`/data/g/marko` is written at `//1/data/g/marko`, the data set's `+` carried into the new prefix. Every place boots the
same memspace, and home mounts it too. Its route for `/data/a` is a copy at every place, used below:

```mtron
mtron> memspace::[pattern=>/data/#,route=>[/data/+=>hash(<//{0,1}/data/+>),/data/a=><//{0,1}/data/a>]]@~::mem/space/data
```
The graph is written once, at home, and each place is written its share, the rows whose keys hash to it, replacing the
part it held. A route decides where a value is kept, never what it is: a read of the graph is the sum of the reads of
its parts under the rec's own sum, $\mathrm{from}(g) = \mathrm{from}(p_{0}\,g) + \mathrm{from}(p_{1}\,g)$
[[2]](./ring-theoretic-distributed-computing.md), so it answers the graph as it was written, and a place's part is read
at its address:

```mtron
mtron> [marko=>lop,marko=>josh,marko=>vadas,josh=>lop,josh=>ripple,peter=>lop]@modern
==>[marko=>{lop,josh,vadas},
    josh=>{lop,ripple},
    peter=>lop]@modern
mtron> *modern.to(/data/g)
==>[marko=>{lop,josh,vadas},
    josh=>{lop,ripple},
    peter=>lop]
mtron> */data/g
==>[josh=>{lop,ripple},
    peter=>lop,
    marko=>{lop,josh,vadas}]
mtron> *//0/data/g
==>[josh=>{lop,ripple},peter=>lop]
mtron> *//1/data/g
==>[marko=>{lop,josh,vadas}]
```
The hash places a key by its name, so marko's row is at place 1, and josh's and peter's at place 0; lop, vadas and
ripple have no out-edges, so no rows. $\mathbf{A} = \Delta_{0}\mathbf{A} + \Delta_{1}\mathbf{A}$. The blocks multiply
as they are read. $\mathbf{A}^{(2)} = (\Delta_{0}\mathbf{A} + \Delta_{1}\mathbf{A})^{2}$ has four terms, and in the
modern graph only one is not zero, $(\Delta_{1}\mathbf{A})(\Delta_{0}\mathbf{A})$: marko's walks through josh. In the
other order the product is zero, as software points to no one. A product of two blocks runs where its left factor
lives, and reads the right one by its address, so the first product runs at place 1:

```mtron
mtron> *//1/data/g * *//0/data/g
==>[marko=>[josh=>{lop,ripple}]]
mtron> *//0/data/g * *//1/data/g
==>[=>]
mtron> *//1/data/g.mult(*//0/data/g).explain()>>format
==>"""
    op      dom      rng      args                                                                 f    desc      c_dom  c_rng  c_out 
    branch  A{?}::T  #{*}::T  [cut(<ws://localhost:1112?hop=0>,                                    <j>  standard  {?}    {*}    {*}   
                                   *</data/g?hop=0>.mult(pure_from(ws://localhost:1111/data/g)))]                                     
   
   {*}────►//1─{*}─{*}─{*}───►//local─{*}
   
    (Δ₁g)·(Δ₀g)
   """
```
A block times the whole graph is its place's rows of the square. Place 0's rows end at software, so its rows of the
square are the empty rec, the zero of the rec's sum:

```mtron
mtron> *//0/data/g * */data/g
==>[=>]
```
The placements below split the whole product three ways, and each keeps the blocks where they are.

## Rows stay where they are: $(\Delta_{p}\mathbf{A})\,\mathbf{A}$

The product is associative, so a place's rows of the next power are its rows of this one times the whole graph:

$$
\Delta_{p}\,\mathbf{A}^{(t+1)} = (\Delta_{p}\,\mathbf{A}^{(t)})\,\mathbf{A}
\qquad\qquad
\mathbf{A}^{(t+1)} = \sum_{p} (\Delta_{p}\,\mathbf{A}^{(t)})\,\mathbf{A}.
$$

The plain product of the graph is this placement, and no branch or partition is written. Name the graph by its read:
`g -> |!*/data/g` binds `g` to an auto reference, which reads `/data/g` wherever `g` is read, so the product is written
as the core traversals wrote it, `*g * *g`, and the planner reads the alias as the address it names. The graph's read
is the sum of its parts, so the planner sends each place a program that multiplies the part it holds by the whole
graph. The program reads its part marked placed, `?hop=0`, so the place serves it from its own store, where a read of
the whole would count each walk once per place. It reads the whole graph by its address, as `pure_from` of the parts
aligned against this machine's prefix table, so the read means the same at every place, the place's own part included.
Each place answers its rows of the square, and the rows join at home into one rec, the square the product answers
when the graph is kept whole, so no sum is written:

![figure 2](images/graph-traversal-rings/fig-02.svg)

```mtron
mtron> g -> |!*/data/g
==>!*/data/g
mtron> *g * *g
==>[marko=>[josh=>{lop,ripple}]]
mtron> *g * *g.explain()>>format
==>"""
    op      dom        rng        args                                                                                                                              f    desc      c_dom  c_rng  c_out 
    branch  A{?}::T    rec{*}::T  [cut(<ws://localhost:1111?hop=0>,                                                                                                 <j>  standard  {?}    {*}    {*}   
                                       *</data/g?hop=0>.mult?rec<=rec(pure_from?<=rec{?}(<{ws://localhost:1111/data/g?hop=0,ws://localhost:1112/data/g?hop=0}>))),                                     
                                   cut(<ws://localhost:1112?hop=0>,                                                                                                                                    
                                       *</data/g?hop=0>.mult?rec<=rec(pure_from?<=rec{?}(<{ws://localhost:1111/data/g?hop=0,ws://localhost:1112/data/g?hop=0}>)))]                                     
    sum     rec{*}::T  rec::T                                                                                                                                       <j>  reducer   {*}    {1}    {1}   
   
        ┌─►//0─{*}─{*}─{*}─┐
   {*}──┤                  ├─►//local─{*}─{1}
        └─►//1─{*}─{*}─{*}─┘
   
    g·g = Σₚ (Δₚg)·g
   """
```
A step that does not distribute over that join, `count` of the set or a filter on it as a whole, reads the set at home,
folded, where it answers what a set kept whole answers: `*g.count()` is 1, the graph being one rec, not one per
place.

The law holds at every $t$, so a power can be computed a step at a time and left where its rows are. The modern graph
runs out of walks at the third step, $\mathbf{A}^{(3)} = \mathbf{0}$. Give ripple an edge back to marko and the walks
loop, so every power of
$\mathbf{C} = \mathbf{A} + \mathbf{e}_{\texttt{ripple}}\,\mathbf{e}_{\texttt{marko}}^{\top}$ has walks. Written below
`/data`, its rows go to their places as the graph's did:

```mtron
mtron> *modern + [ripple=>marko].to(looped)
==>[marko=>{lop,josh,vadas},
    josh=>{lop,ripple},
    peter=>lop,
    ripple=>marko]
mtron> *looped.to(/data/c)
==>[marko=>{lop,josh,vadas},
    josh=>{lop,ripple},
    peter=>lop,
    ripple=>marko]
mtron> *//0/data/c
==>[josh=>{lop,ripple},
    peter=>lop,
    ripple=>marko]
mtron> *//1/data/c
==>[marko=>{lop,josh,vadas}]
```
A step that ends with `;` answers nothing, so the planner ships it whole, its write and its end included: each place
multiplies its rows of $\mathbf{C}^{(t)}$ by $\mathbf{C}$ and writes them below `/data`. The hash places a row by its
key's name, alike in every data set, so the route keeps each row of $\mathbf{C}^{(t+1)}$ at the place that computed
it. Home starts each step, and no walk comes home:

```mtron
mtron> */data/c * */data/c.to(/data/c2);
mtron> *//0/data/c2
==>[josh=>[ripple=>marko],
    ripple=>[marko=>{lop,josh,vadas}]]
mtron> *//1/data/c2
==>[marko=>[josh=>{lop,ripple}]]
mtron> */data/c2 * */data/c.to(/data/c3);
mtron> */data/c3 * */data/c.to(/data/c4);
mtron> *//0/data/c4
==>[josh=>[ripple=>[marko=>[josh=>{lop,ripple}]]],
    ripple=>[marko=>[josh=>[ripple=>marko]]]]
mtron> *//1/data/c4
==>[marko=>[josh=>[ripple=>[marko=>{lop,josh,vadas}]]]]
mtron> */data/c4
==>[josh=>[ripple=>[marko=>[josh=>{lop,ripple}]]],
    ripple=>[marko=>[josh=>[ripple=>marko]]],
    marko=>[josh=>[ripple=>[marko=>{lop,josh,vadas}]]]]
mtron> *looped * *looped * *looped * *looped
==>[marko=>[josh=>[ripple=>[marko=>{lop,josh,vadas}]]],
    josh=>[ripple=>[marko=>[josh=>{lop,ripple}]]],
    ripple=>[marko=>[josh=>[ripple=>marko]]]]
```
The places' rows of $\mathbf{C}^{(4)}$ sum to the power home computes from `looped`, the same graph as a value.

Each step reads $\mathbf{C}$ where it lives, so an iterated power reads its right factor again at every step. Copy
the right factor to every place once instead, and every step after is local. A copy at every place is a placement, as
the hash is, and it is stated in the route: a route whose value is an address that names places,
`/data/a => <//{0,1}/data/a>`, keeps the whole data set below its prefix at each place it names. A write reaches every
copy, and a read is served by one, the reader's own when it is a place, as the sum of the copies would count each walk
once per place. Written once at home, $\mathbf{A}$ is at both places, and a read of it is one copy:

```mtron
mtron> *modern.to(/data/a)
==>[marko=>{lop,josh,vadas},
    josh=>{lop,ripple},
    peter=>lop]
mtron> *<//0/data/a?hop=0>
==>[marko=>{lop,josh,vadas},
    josh=>{lop,ripple},
    peter=>lop]
mtron> *<//1/data/a?hop=0>
==>[marko=>{lop,josh,vadas},
    josh=>{lop,ripple},
    peter=>lop]
mtron> */data/a
==>[marko=>{lop,josh,vadas},
    josh=>{lop,ripple},
    peter=>lop]
```
With $\mathbf{A}$ copied, the plain product is the placement again: each place multiplies its rows by its own copy, and
the rows of $\mathbf{A}^{(t)}$ are where the rows of $\mathbf{A}$ are, at every $t$. The planner reads the route, and a
read of a copy at every place names no place, so each lane reads `/data/a` where it runs:

![figure 3](images/graph-traversal-rings/fig-03.svg)

```mtron
mtron> */data/g * */data/a.explain()>>format
==>"""
    op      dom        rng        args                                                                f    desc      c_dom  c_rng  c_out 
    branch  A{?}::T    rec{*}::T  [cut(<ws://localhost:1111?hop=0>,                                   <j>  standard  {?}    {*}    {*}   
                                       *</data/g?hop=0>.mult?rec<=rec(pure_from?<=rec{?}(/data/a))),                                     
                                   cut(<ws://localhost:1112?hop=0>,                                                                      
                                       *</data/g?hop=0>.mult?rec<=rec(pure_from?<=rec{?}(/data/a)))]                                     
    sum     rec{*}::T  rec::T                                                                         <j>  reducer   {*}    {1}    {1}   
   
        ┌─►//0─{*}─{*}─{*}─┐
   {*}──┤                  ├─►//local─{*}─{1}
        └─►//1─{*}─{*}─{*}─┘
   
    g·a = Σₚ (Δₚg)·a
   """
mtron> */data/g * */data/a.to(/data/g2);
==>fail{2}::[inst apply failure: pure_from reads an address that names its machine, a scheme and a host: /data/a (at /m/inst/pure_from)]@::proc/fail/6
mtron> *//1/data/g2
mtron> */data/g2
mtron> *modern * *modern
==>[marko=>[josh=>{lop,ripple}]]
```
marko's walks through josh land at place 1, which owns marko's row; place 0's rows have no walks of length two. A
third step can multiply by any slice, and through the transpose it walks back along an edge.
$\mathbf{A}\,\mathbf{A}\,\mathbf{A}^{\top}$ asks who else made what marko's friend made, and
$\Delta_{p}(\mathbf{A}\,\mathbf{A}\,\mathbf{A}^{\top}) = (\Delta_{p}\mathbf{A}^{(2)})\,\mathbf{A}^{\top}$. The
transpose is the converse of the copy of $\mathbf{A}$ each place holds, taken in the product's argument where the step
runs, so the step stays local:

```mtron
mtron> */data/g2.mult(*/data/a.conv()).to(/data/g3);
mtron> *//1/data/g3
mtron> */data/g3
mtron> *modern.mult(*modern).mult(*modern.conv())
==>[marko=>[josh=>[lop=>{marko,josh,peter},ripple=>josh]]]
```
Each copy costs $|E|$ at every place, once, and no step after ships it.

## Walks through a place: $\mathbf{A}\,(\Delta_{p}\mathbf{A})$

Left distributivity splits the other factor. Each place composes the whole graph with its own rows, which gives the
walks whose middle vertex it owns. The whole graph is one rec, `*g.sum()`, and multiplying it by the graph's read is
this placement, again with no branch written: the planner copies the rec to every place that holds a part of the right
factor, each place joins it with the rows it owns, and home adds the places' walks,
$\mathbf{A}(\Delta_{0}\mathbf{A} + \Delta_{1}\mathbf{A}) = \mathbf{A}\Delta_{0}\mathbf{A} + \mathbf{A}\Delta_{1}\mathbf{A}$:

![figure 4](images/graph-traversal-rings/fig-04.svg)

```mtron
mtron> *g.sum() * *g
==>[marko=>[josh=>{lop,ripple}]]
mtron> *g.sum() * *g.explain()>>format
==>"""
    op      dom        rng        args                                       f    desc      c_dom  c_rng  c_out 
    from    #{?}::T    rec{*}::T  [g]                                        <j>  standard  {?}    {*}    {*}   
    sum     rec{*}::T  rec::T                                                <j>  reducer   {*}    {1}    {1}   
    branch  rec{?}::T  #{*}::T    [cut(<//0?hop=0>,mult(*</data/g?hop=0>)),  <j>  standard  {?}    {*}    {*}   
                                   cut(<//1?hop=0>,mult(*</data/g?hop=0>))]                                     
    sum     rec{*}::T  rec::T                                                <j>  reducer   {*}    {1}    {1}   
   
            ┌─►//0─{1}─{1}─┐
   {*}─{1}──┤              ├─►//local─{2}─{1}
            └─►//1─{1}─{1}─┘
   
    Σ(g)·g = Σₚ Σ(g)·(Δₚg)
   """
```
Capped with `;` (`end()`), the product answers nothing, so nothing comes home: each place keeps the walks it answers.

```mtron
mtron> *g.sum() * *g.to(/n/m2);
mtron> *//0/n/m2
==>[marko=>[josh=>{lop,ripple}]]
mtron> *//1/n/m2
==>[=>]
```
The walks now land at place 0, which owns josh, the vertex they pass through; no walk passes through marko, so place 1
has none. The whole graph is needed on the left. A place that composes only the other place's rows with its own
computes the cross terms, $(\Delta_{1}\mathbf{A})(\Delta_{0}\mathbf{A})$
and $(\Delta_{0}\mathbf{A})(\Delta_{1}\mathbf{A})$,
and misses the walks that stay on one place, $(\Delta_{0}\mathbf{A})(\Delta_{0}\mathbf{A})$ and
$(\Delta_{1}\mathbf{A})(\Delta_{1}\mathbf{A})$, which are zero in the modern graph and not in general.

The walks land by their middle vertex, not their first, so they are not where a next step needs them:
$\mathbf{A}^{(3)} = \mathbf{A}^{(2)}\mathbf{A}$ wants each walk at the place that owns its last vertex, and
$\mathbf{A}\,\mathbf{A}^{(2)}$ at the place that owns its first. The row split never moves its results; this split moves
them at every step.

## Home as the shuffle: $(\mathbf{A}\Delta_{p})\,(\Delta_{p}\mathbf{A})$

The third split sends each edge $i \Rightarrow l$ to the place that owns $l$, which composes it with its own rows. The
edges are a stream, each a walk of length one written as a rec, `[i=>l]`, a frontier of the traversal vector of
[[8]](#references), kept at home:

![figure 5](images/graph-traversal-rings/fig-05.svg)

```mtron
mtron> {[marko=>lop],[marko=>vadas],[marko=>josh],[josh=>ripple],[josh=>lop],[peter=>lop]}.to?rec{*}<=rec{*}(m)
==>[marko=>lop]
==>[marko=>vadas]
==>[marko=>josh]
==>[josh=>ripple]
==>[josh=>lop]
   ...
mtron> *m * *g.sum()
==>[marko=>[josh=>{lop,ripple}]]
mtron> *m * *g.sum().explain()>>format
==>"""
    op         dom        rng        args                                                                                                              f    desc      c_dom  c_rng  c_out 
    from       #{?}::T    rec{*}::T  [m]                                                                                                               <j>  standard  {?}    {*}    {*}   
    partition  rec{*}::T  #{*}::T    [rshift().hash(<//{0,1}/data/+>)=>{(<//0?hop=0>=>mult(*</data/g?hop=0>)),(<//1?hop=0>=>mult(*</data/g?hop=0>))}]  <j>  gather    {*}    {*}    {*}   
    sum        #{*}::T    #::T                                                                                                                         <?>  reducer   {*}    {1}    {1}   
   
        ┌─►//0─{*}─{*}─┐
   {*}──┤              ├─►//local─{*}─{*}
        └─►//1─{*}─{*}─┘
   
    Σ(m·g) = Σₚ (m·Δₚ)·(Δₚg)
   """
```
A stream times the graph's read is this placement, and no partition is written. The planner routes each edge by its
tail, `rshift()`, through the route's own call, which places the tail where it places the tail's row, as `hash` places
a uri by its name, and each place joins the edges it is sent with the rows it owns: an edge answers there what it
answers at home. An edge whose tail has no row, here every edge into software, joins nothing where it lands. Home keys
every edge and receives every lane's answer, so home is the shuffle at every step, and every edge crosses the wire
twice: out to the place that owns its tail, and back as walks.

## The shuffle between places

Capped with `;`, a step's walks stay at the places that answer them, and the next step starts where they are. A walk is
extended at its last vertex, so the place that extends it is the owner of its end, while a route places a walk by its
start. The converse exchanges the two. A rec's span $\{-1\}$ reverses each of its walks and keys it by the vertex it
ends at, so a walk with several ends becomes one walk per end:

```mtron
mtron> [marko=>{josh=>lop,josh=>ripple}]{-1}
==>[lop=>[josh=>marko],
    ripple=>[josh=>marko]]
```
The product reverses with it:

$$
(\mathbf{W}\mathbf{A})^{\top} = \mathbf{A}^{\top}\,\mathbf{W}^{\top}
= \sum_{p} (\Delta_{p}\mathbf{A})^{\top}\,(\Delta_{p}\mathbf{W}^{\top}).
$$

It is the third split once more, with each term at the place that holds both of its factors:
$(\Delta_{p}\mathbf{A})^{\top}$ is the converse of $p$'s own rows, and $\Delta_{p}\mathbf{W}^{\top}$ is the reversed
walks that end at $p$'s vertices. Each place joins the two and sends the longer walks to the places that own their new
ends, place to place, and home starts each step and reads the end.

![figure 6](images/graph-traversal-rings/fig-06.svg)

A step is one stage of two steps, as in message passing: a place drains its inbox, the walks the places sent it, and
sends what it computes into the inboxes of the places that own the new ends. Each walk is written below its new end and
the vertex that sent it, the vertex whose row extended it. A sender vertex is extended only at the place that owns it,
so
no two places write one address, and the walks two places send to one end land side by side under it. Read, a step's
inbox is its reversed walks, $\mathbf{W}^{\top}$, keyed by their ends and then by their senders.

In mtron, the inboxes are the space below `/i`, a walk at `/i/<step>/<end>/<sender>` placed by its end (`/i/+`), every
place booting the same memspace and home mounting it too. A rec written at an address that ends in `/` is laid out
below it, a merge: each key is written at its own address and what the rec does not name is kept, where a write at the
address itself replaces it. Home writes the walks of $\mathbf{C}$, the looping graph of the powers above, reversed into
the first inbox. A step is then the plain product of the rows' converse with the inbox, and no branch is written: the
converse keys each of a place's rows by its tail, a vertex the place owns, and the inbox is hashed over the same places,
so the planner runs each place's converse against its own part of the inbox. Capped with `;`, each place writes the
longer walks into the next inbox, below their new ends, and no walk comes home:

```mtron
mtron> memspace::[pattern=>/i/#,route=>[/i/+=>hash(<//{0,1}/i/+>)]]@~::mem/space/i
mtron> */data/c.conv().to(</i/w1/>)
==>[lop=>{josh,peter,marko},
    ripple=>josh,
    marko=>ripple,
    josh=>marko,
    vadas=>marko]
mtron> */data/c.conv() * */i/w1.explain()>>format
==>"""
    op      dom        rng      args                                                                      f    desc      c_dom  c_rng  c_out 
    branch  A{?}::T    #{*}::T  [cut(<//0?hop=0>,*</data/c?hop=0>.conv?rec<=rec().mult(*</i/w1?hop=0>)),  <j>  standard  {?}    {*}    {*}   
                                 cut(<//1?hop=0>,*</data/c?hop=0>.conv?rec<=rec().mult(*</i/w1?hop=0>))]                                     
    sum     rec{*}::T  rec::T                                                                             <j>  reducer   {*}    {1}    {1}   
   
        ┌─►//0─{*}─{*}─{*}─{*}─┐
   {*}──┤                      ├─►//local─{*}─{1}
        └─►//1─{*}─{*}─{*}─{*}─┘
   
    c.conv()·w1 = Σₚ (Δₚc).conv()·(Δₚw1)
   """
mtron> */data/c.conv() * */i/w1.to(</i/w2/>);
mtron> *//0/i/w2
==>[ripple=>[josh=>marko],
    lop=>[josh=>marko],
    marko=>[ripple=>josh]]
mtron> *//1/i/w2
==>[vadas=>[marko=>ripple],
    josh=>[marko=>ripple],
    lop=>[marko=>ripple]]
mtron> */i/w2.conv()
==>[marko=>[josh=>{ripple,lop}],
    josh=>[ripple=>marko],
    ripple=>[marko=>{vadas,josh,lop}]]
mtron> *looped * *looped
==>[marko=>[josh=>{lop,ripple}],
    josh=>[ripple=>marko],
    ripple=>[marko=>{lop,josh,vadas}]]
```
Read and reversed back, the inbox is $\mathbf{C}^{(2)}$, the square home computes from `looped`. The shuffle is the
third
split without home in the middle: a walk crosses the wire once per step, from the place that extends it to the place
that owns its new end, and home sends each step its code and reads the end.

The address is the protocol. A walk travels in no envelope, and no routing, matching or mailbox system is bolted on
beside the language: each part of a walk's address is matched by what a place already has, a name in its prefix table,
a space's pattern, a route's hash, its own store. That is the fURI machinery every read and every write in metatron
goes through, so a walk finds its place by pure uri reference. Figure 7 takes apart the address of one walk from the run
above, the walk //0 writes into marko's inbox at step w2, as marko's place reads it. `//1` is the place, a name every
place's prefix table holds; `/i` is the space whose pattern covers the path, the inbox; `w2` is the step, an inbox per
step; `marko` is the end, which the route hashes to the place that owns marko's row; `ripple` is the sender, the vertex
whose row extended the walk, which only its own place, //0, writes below; and `?hop=0` is the placed mark, which the
place serves from its own store, keeping what hashes to it. The value is the walk itself, reversed: what is left of it
past its sender.

![figure 7](images/graph-traversal-rings/fig-07.svg)

## The path algebra under a row partition

Each operation of [[8]](#references) either stays where the rows are or says what must move:

| operation [[8]](#references)       | under $\mathbf{A} = \sum_{p} \Delta_{p}\mathbf{A}$ | why                                                                                                                                        |
|------------------------------------|----------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------|
| merge, $\mathbf{A} + \mathbf{B}$   | stays                                              | $\Delta_{p}(\mathbf{A} + \mathbf{B}) = \Delta_{p}\mathbf{A} + \Delta_{p}\mathbf{B}$                                                        |
| weight, $\lambda \mathbf{A}$       | stays                                              | $\Delta_{p}(\lambda \mathbf{A}) = \lambda\, \Delta_{p}\mathbf{A}$                                                                          |
| filter, not, clip                  | stays                                              | entrywise: $\Delta_{p}(\mathbf{A} \circ \mathbf{F}) = (\Delta_{p}\mathbf{A}) \circ \mathbf{F}$                                             |
| vertex, $v^{+}$                    | stays                                              | a row's vertex is its own                                                                                                                  |
| vertex, $v^{-}$                    | gathers                                            | a column's vertices are at every place                                                                                                     |
| traverse, $\mathbf{A}\,\mathbf{B}$ | needs $\mathbf{B}$                                 | $\Delta_{p}(\mathbf{A}\mathbf{B}) = (\Delta_{p}\mathbf{A})\,\mathbf{B}$: a copy of $\mathbf{B}$, or a shuffle                              |
| transpose, $\mathbf{A}^{\top}$     | moves every edge                                   | $(\Delta_{p}\mathbf{A})^{\top} = \mathbf{A}^{\top}\Delta_{p}$: rows become columns                                                         |
| energy, $\pi\,\mathbf{A}$          | sums by column                                     | $\pi\mathbf{A} = \sum_{p} (\pi\Delta_{p})(\Delta_{p}\mathbf{A})$: each place's partial, then a sum, PageRank's messages [[7]](#references) |

## Counting walks across places

The rel split carries counts. $\varphi$ keeps a walk's first vertex, and $\Delta_{p}$ keeps the walks whose first
vertex $p$ owns, so the two commute,

$$
\varphi(\Delta_{p}\mathbf{W}) = \Delta_{p}\,\varphi(\mathbf{W}),
$$

and each split above holds of the bags as it holds of the walks. A place answers one arrow per pair of ends, counted,
rather than one walk per path, so walks that meet are summed where they meet, before they cross the wire.
$\mathbf{A}\,\mathbf{A}\,\mathbf{A}^{\top}$ walks from marko to josh twice, through lop and through ripple, so marko's
place answers one arrow counted twice, $\{2\}(\texttt{marko} \Rightarrow \texttt{josh})$. The arrow crosses the wire
with its count, and with the tag of the trip that asked for it on its last end.

The bag is placed as the graph was. Written below `/data`, each arrow is kept at the place its tail hashes to, as each
row was kept at the place its key hashes to, and the plain product is the row split once more, with no branch written:
each place multiplies its own arrows by the bag and the bag's converse, read by their address:

```mtron
mtron> {marko=>lop,marko=>josh,marko=>vadas,josh=>lop,josh=>ripple,peter=>lop}.to?rel{*}<=rel{*}(modernR)
...
mtron> *modernR.to?rel{*}<=rel{*}(/data/k)
...
mtron> *//0/data/k
==>josh=>lop
==>josh=>ripple
==>peter=>lop
mtron> *//1/data/k
==>marko=>lop
==>marko=>josh
==>marko=>vadas
mtron> */data/k.mult(*/data/k).mult(*/data/k.conv())
==>{2}(marko=>josh)
==>marko=>peter
==>marko=>marko
mtron> */data/k.mult(*/data/k).mult(*/data/k.conv()).explain()>>format
==>"""
    op      dom      rng        args                                                                                                                                                                                                                                                    f    desc      c_dom  c_rng  c_out 
    branch  A{?}::T  rel{*}::T  [cut(<ws://localhost:1111?hop=0>,                                                                                                                                                                                                                       <j>  standard  {?}    {*}    {*}   
                                     *</data/k?hop=0>.mult?rel{*}<=rel(pure_from?<=rel{?}(<{ws://localhost:1111/data/k?hop=0,ws://localhost:1112/data/k?hop=0}>)).mult?rel{*}<=rel(pure_from?<=rel{?}(<{ws://localhost:1111/data/k?hop=0,ws://localhost:1112/data/k?hop=0}>).conv())),                                     
                                 cut(<ws://localhost:1112?hop=0>,                                                                                                                                                                                                                                                          
                                     *</data/k?hop=0>.mult?rel{*}<=rel(pure_from?<=rel{?}(<{ws://localhost:1111/data/k?hop=0,ws://localhost:1112/data/k?hop=0}>)).mult?rel{*}<=rel(pure_from?<=rel{?}(<{ws://localhost:1111/data/k?hop=0,ws://localhost:1112/data/k?hop=0}>).conv()))]                                     
   
        ┌─►//0─{*}─{*}─{*}─{*}─┐
   {*}──┤                      ├─►//local─{*}
        └─►//1─{*}─{*}─{*}─{*}─┘
   
    (k·k)·k.conv() = Σₚ ((Δₚk)·k)·k.conv()
   """
mtron> *modernR.mult(*modernR).mult(*modernR.conv())
==>marko=>marko
==>{2}(marko=>josh)
==>marko=>peter
```
Place 1 answers marko's row of the count matrix, the arrow to josh counted twice, and place 0's rows have no walks of
length three. The rows are the counts home computes from the whole bag.

# Conclusion

**NOTES**:

- A graph is a sum of its edges and a traversal is a product. uri::T layers paths into one, rec::T keeps walks, and a
  bag
  of rel::T counts them; $\varphi$ maps the walks onto the counts, the path matrices of [[8]](#references).
- The unity splits into one diagonal per place, $\mathbf{I} = \sum_{p} \Delta_{p}$, and putting it between the factors
  of a product places the product. $(\Delta_{p}\mathbf{A})\,\mathbf{A}$ keeps every power's rows where the rows of
  $\mathbf{A}$ are, after one copy of $\mathbf{A}$. $\mathbf{A}\,(\Delta_{p}\mathbf{A})$ and
  $(\mathbf{A}\Delta_{p})(\Delta_{p}\mathbf{A})$ compute the walks through each place, which must move again at the next
  step, and the last moves every edge at every step.
- Under a row partition, the entrywise operations of [[8]](#references) stay where the rows are, a traverse needs its
  right factor, and the transpose moves every edge.
- The placement is the data set's own, stated in the route of the space that holds it, and the planner reads it: each
  split is written as a plain product, `*g * *g` with its rows where they are, `*g.sum() * *g` with the whole graph
  copied to the places, `*/data/g * */data/a` with a copy at every place that a route states and each lane reads
  where it runs, and a stream of edges times `*g` with each edge routed to its tail's owner, and `;` keeps a
  step's results at the places that answer them.
- The shuffle between places is the row split in the converse: each place drains its inbox, joins it with the
  converse of its own rows, and sends the longer walks to the places that own their new ends, each written below its
  end and the vertex that sent it, so no two places write one address, and a counted arrow crosses the wire with its
  count. Both are plain products the planner places: the converse of rows placed as the inbox is joined where the rows
  are, and a bag of rels is placed by its arrows' tails, as a rec is by its keys.

# References

1. Rodriguez, M.A., "[Stream Ring Theory](./stream-ring-theory.md)," S/V Red Herring's Ship's Log: Chronicles in the Sea
   of Cortez, pages 10–40, Mulegé, Baja California Sur, México, February 2019.
2. Rodriguez, M.A., Stynx, D.R., "[Ring Theoretic Distributed Computing](./ring-theoretic-distributed-computing.md)."
3. Rodriguez, M.A., Stynx, D.R.,
   "[A Span and Point Coefficient Algebra for Stream Rings](./span-and-point-coefficient-algebra.md)."
4. Rodriguez, M.A., Neubauer, P., "[A Path Algebra for Multi-Relational Graphs](https://arxiv.org/html/1011.0390),"
   Proceedings of the 2nd International
   Workshop on Graph Data Management (GDM'11), IEEE ICDE Workshops, 2011.
5. Rodriguez, M.A., "[The Gremlin Graph Traversal Machine and Language](https://arxiv.org/html/1508.03843v1),"
   Proceedings of the 15th Symposium on Database
   Programming Languages (DBPL), ACM, 2015.
6. Kepner, J., Gilbert, J. (editors), "Graph Algorithms in the Language of Linear Algebra," SIAM, 2011.
7. Malewicz, G., Austern, M.H., Bik, A.J.C., Dehnert, J.C., Horn, I., Leiser, N., Czajkowski, G., "Pregel: A System for
   Large-Scale Graph Processing," Proceedings of the ACM SIGMOD International Conference on Management of Data, 2010.
8. Rodriguez, M.A., Shinavier, J., "[Exposing Multi-Relational Networks to Single-Relational Network Analysis
   Algorithms](https://arxiv.org/abs/0806.2274)," arXiv:0806.2274.
9. Rodriguez, M.A., Stynx, D.R., "[Parametric Identities in Ring Theory](./parametric-identities-in-ring-theory.md)."