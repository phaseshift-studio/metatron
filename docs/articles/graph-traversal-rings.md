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

A graph $G = (V, E)$, with $E \subseteq (V \times V)$ and $n = |V|$, has the adjacency matrix
$\mathbf{A} \in \{0,1\}^{n \times n}$, where $\mathbf{A}_{i,j} = 1$ when $(i,j) \in E$ [[8]](#references). By the rules
of
matrix multiplication,

$$
\mathbf{A}^{(t)}_{i,j} = \sum_{l \in V} \mathbf{A}^{(t-1)}_{i,l} \cdot \mathbf{A}_{l,j} \qquad t \geq 2,
$$

is the number of walks of length $t$ from $i$ to $j$ (with $\mathbf{A}^{(1)} = \mathbf{A}$ by convention). A traversal
is therefore a product, and a step of a traversal is a multiplication by $\mathbf{A}$. Two algebras stand behind that
claim: one keeps the walks themselves, and the other keeps only how many there are. metatron has both, as types.

```tikzd fig=fig-01 alt="figure 1"
\begin{equation*}
% the traversal takes the site's --mred (#7a2518): its walk on the left, the entries it uses on the right
    \definecolor{lanecolor}{RGB}{122,37,24}%
    \begin{tikzpicture}[
        vertex/.style={draw, rounded corners=2pt, thick, font=\small\ttfamily, inner sep=2.5pt},
        edge/.style={thin, ->, >=stealth, opacity=0.5},
        lane/.style={very thick, ->, >=stealth, color=lanecolor},
        elabel/.style={font=\scriptsize\ttfamily},
        cell/.style={draw, thick, minimum size=5mm, inner sep=0pt, font=\small},
        hot/.style={cell, fill=lanecolor},
        axis/.style={font=\scriptsize\ttfamily},
        note/.style={font=\small}
    ]
% ---- the network: a traverser walks the edges ----
        \node[note] at (2.1, 2.75) {a traverser walks the edges};
        \node[vertex] (marko)  at (0, 0)      {marko};
        \node[vertex] (vadas)  at (2.1, 1.3)  {vadas};
        \node[vertex] (josh)   at (2.0, -1.4) {josh};
        \node[vertex] (peter)  at (4.0, 1.4) {peter};
        \node[vertex] (lop)    at (4.0, 0.0)  {lop};
        \node[vertex] (ripple) at (4.3, -1.4) {ripple};
        \draw[edge] (marko) -- node[elabel, above left=-2pt] {knows} (vadas);
        \draw[edge] (marko) -- node[elabel, above=-1pt, pos=0.62] {created} (lop);
        \draw[edge] (peter) -- node[elabel, right=1pt] {created} (lop);
        \draw[lane] (marko) -- node[elabel, below left=-2pt] {knows} (josh);
        \draw[lane] (josh) -- node[elabel, above=-1pt, pos=0.4, sloped] {created} (lop);
        \draw[lane] (josh) -- node[elabel, below=-1pt, pos=0.4, sloped] {created} (ripple);
% ---- phi: the walks onto the counts ----
        \draw[thick, ->, >=stealth] (4.95, 0.3) -- node[above] {$\varphi$} node[elabel, below] {forget josh} (5.8, 0.3);
% ---- the matrix: the label slices multiply ----
        \node[note] at (9.6, 2.75) {the label slices multiply};
% A^knows: the row of marko, the columns of vadas and josh
        \node at (7.25, 2.05) {$\mathcal{A}^{\texttt{knows}}$};
        \node[cell] at (7.0, 0.4) {$1$};
        \node[hot]  at (7.5, 0.4) {$1$};
        \node[axis, anchor=east] at (6.7, 0.4) {marko};
        \node[axis, anchor=south west, rotate=60] at (6.95, 0.7) {vadas};
        \node[axis, anchor=south west, rotate=60] at (7.45, 0.7) {josh};
        \node[font=\large] at (8.1, 0.4) {$\cdot$};
% A^created: the rows of vadas and josh, the columns of lop and ripple
        \node at (9.65, 2.05) {$\mathcal{A}^{\texttt{created}}$};
        \node[cell] at (9.4, 0.65)  {$0$};
        \node[cell] at (9.9, 0.65)  {$0$};
        \node[hot]  at (9.4, 0.15)  {$1$};
        \node[hot]  at (9.9, 0.15)  {$1$};
        \node[axis, anchor=east] at (9.1, 0.65) {vadas};
        \node[axis, anchor=east] at (9.1, 0.15) {josh};
        \node[axis, anchor=south west, rotate=60] at (9.35, 0.95) {lop};
        \node[axis, anchor=south west, rotate=60] at (9.85, 0.95) {ripple};
        \node at (10.55, 0.4) {$=$};
% Z: the row of marko, the columns of lop and ripple, each a count of walks
        \node at (12.4, 2.05) {$\mathbf{Z}$};
        \node[hot] at (12.15, 0.4) {$1$};
        \node[hot] at (12.65, 0.4) {$1$};
        \node[axis, anchor=east] at (11.85, 0.4) {marko};
        \node[axis, anchor=south west, rotate=60] at (12.1, 0.7) {lop};
        \node[axis, anchor=south west, rotate=60] at (12.6, 0.7) {ripple};
% the join vertex: josh's column meets josh's row, and the product sums it away
        \draw[thick, dashed, color=lanecolor] (7.5, 0.1) .. controls (7.65, -0.6) and (8.45, -0.6) .. (8.65, 0.05);
        \node[elabel] at (8.1, -0.7) {join: josh};
        \node[note] at (9.6, -1.35) {$\mathbf{Z}_{i,j} = \sum_{l} \mathcal{A}^{\texttt{knows}}_{i,l}\,\mathcal{A}^{\texttt{created}}_{l,j}$};
% ---- the two realizations in mtron ----
        \node[font=\small\ttfamily] at (2.1, -2.45) {g:V/1.out(knows).out(created)};
        \node[elabel] at (2.1, -2.9) {*knows * *created over recs keeps the walks:};
        \node[elabel] at (2.1, -3.3) {[marko=>\{josh=>ripple,josh=>lop\}]};
        \node[font=\small\ttfamily] at (9.6, -2.45) {*knows * *created};
        \node[elabel] at (9.6, -2.9) {over rels, the counts:};
        \node[elabel] at (9.6, -3.3) {\{marko=>ripple,marko=>lop\}};
    \end{tikzpicture}
\end{equation*}
```

Figure 1 draws one traversal in both forms. On the left, a traverser walks the modern graph,
`g:V/1.out(knows).out(created)`: it leaves marko along a `knows` edge for josh, then follows josh's `created` edges to
ripple and lop. The rec algebra keeps those walks, josh included (the join vertex isn't forgotten). On the right, the
label slices multiply, `*knows * *created`. The product sums over the join vertex,
$\mathbf{Z}_{i,j} = \sum_{l} \mathcal{A}^{\texttt{knows}}_{i,l}\, \mathcal{A}^{\texttt{created}}_{l,j}$, so it keeps how
many walks join each pair and forgets which walk it was. $\varphi$ (defined
below) maps one expression onto the other.

## Rings and distributivity

A ring $\langle R, +, \cdot, 0, 1 \rangle$ is an abelian group under $+$ and a monoid under $\cdot$, tied together by
the two distributive laws

$$
a\,(b + c) = a\,b + a\,c \qquad\qquad (a + b)\,c = a\,c + b\,c.
$$

Read right to left, the laws factor: a sum of terms that share a factor becomes one term. Read left to right, they
distribute: one term becomes a sum of branches that can be computed independently, and independent branches can be
computed anywhere [[1]](./stream-ring-theory.md), [[2]](./ring-theoretic-distributed-computing.md).

A graph split by its rows is a sum. Let each place $p$ own the vertices $V_{p}$, with $V = \bigcup_{p} V_{p}$, and write
$\mathbf{R}_{V_{p}} = \sum_{i \in V_{p}} \mathbf{R}_{i}$ for the row filter of their rows [[8]](#references). The row
filters sum to the all-ones matrix $\mathbf{1}$, and the Hadamard product $\circ$ distributes over $+$, so

$$
\mathbf{A} = \mathbf{A} \circ \mathbf{1} = \sum_{p} \mathbf{R}_{V_{p}} \circ \mathbf{A}
\qquad\text{and}\qquad
\mathbf{A}\,\mathbf{A} = \sum_{p} (\mathbf{R}_{V_{p}} \circ \mathbf{A})\,\mathbf{A}
$$

by right distributivity: one product becomes one per place. This is, in effect, the shard identity of
[[2]](./ring-theoretic-distributed-computing.md), with the seed's parts named by rows.

The same partition splits the unity. The unity of relations is the diagonal
$\Delta_{V} = \sum_{i \in V}^{} (i \Rightarrow i)$, the $\mathbf{I}$ of [[8]](#references), and a row filter is left
multiplication by the part of the diagonal a place
owns, $\mathbf{R}_{V_{p}} \circ \mathbf{A} = \Delta_{V_{p}}\,\mathbf{A}$. Hence
$\mathbf{A} = \Delta_{V}\,\mathbf{A} = \sum_{p}^{} \Delta_{V_{p}}\,\mathbf{A}$: one diagonal per place
[[9]](./parametric-identities-in-ring-theory.md).

[To be written: semirings (walk counting lives in $\mathbb{N}$, which has no additive inverses) against metatron's
rings (the uri and rec rings declare `neg`), and why traversal only needs the semiring.]

# Fundamental Types and their Algebras

Every type declares its algebra in its declarations, read at `?decq`: the instruction that serves as its sum, the
instruction that serves as its product, and its zero and one.

**Zero is not noobj.** In Stream Ring Theory [[1]](./stream-ring-theory.md), the zero is a function, $0(x) = \emptyset$,
and in mtron it is `noobj`: it outputs nothing, so a chain that meets it stops before the next instruction runs. A
type's ring cannot name its zero as `noobj` itself, since $0 + a$ wouldn't then be computed. Each type instead names
a value that stands for nothing: uri's sentinel `<noobj>`, lst's `[noobj]` (the lst of a hole), and rec's empty `[=>]`.
rel has no such value (its zero is no arrow at all, the empty bag). Its declaration therefore names the zero by the
operation that answers it, `zero()`, and a sum with that zero on its left is still never computed (*rel::T: relations*).

**Each addition has one inverse; a product may have a converse.** Under $+$, the inverse is the $-1$ point, the
coefficient that cancels. Under $\cdot$, a type may carry a *converse*, the span $-1$: a path reversed, a walk
reversed, an arrow flipped (not a multiplicative inverse, which a ring need not provide). The converse is the transpose
$\mathbf{A}^{\top}$ of [[8]](#references), an involution that reverses products,
$(r\,s)^{\smile} = s^{\smile}\,r^{\smile}$ [[3]](./span-and-point-coefficient-algebra.md).

| type     | zero      | one            | the inverse under $+$        | the converse                       |
|----------|-----------|----------------|------------------------------|------------------------------------|
| `uri::T` | `<noobj>` | `<>`           | `/a/b.neg()`, `</a/b{-1}>`   | `</a/b>{-1}`, `b/a/`               |
| `rec::T` | `[=>]`    | `[id()=>id()]` | `[a=>b].neg()`, `[a=>{-1}b]` | `[a=>{b,c}].conv()`, `[b=>a,c=>a]` |
| `rel::T` | `zero()`  | `id()=>id()`   | `(a=>b).neg()`, `{-1}(a=>b)` | `(a=>b).conv()`, `b=>a`            |

## uri::T: paths

```mtron_pre
*uri?decq
```

The product of two paths is their concatenation. The sum of two paths that share a prefix and a suffix factors into one
linear path (it branches only where the two paths differ):

```mtron_pre
/a/b * /c/d
/a/b/c + /a/d/c
```

$$
/a/b/c \;+\; /a/d/c \;=\; /a\,(b + d)\,/c
$$

The factored form reads both distributive laws from right to left at once: many paths, layered into one.

The zero is `<noobj>`, and the one is the empty path `<>` (the identity of concatenation). A span is a power: `{0}` is
the one, the inverse under $+$ is the $-1$ point on the path's last segment, and the span $-1$ is the converse (the path
reversed):

```mtron_pre
</a/b>{2}
</a/b>{0}
/a/b * <>
/a/b.neg()
</a/b>{-1}
```

## rec::T: walks

```mtron_pre
*rec?decq
[a=>b] + [b=>c]
[a=>b] * [b=>c]
```

The sum merges entries; the product is the **walk join**. An entry whose value is $b$ extends by the entry keyed $b$,
and the join vertex stays in the walk, $[a \Rightarrow b] \cdot [b \Rightarrow c] = [a \Rightarrow b \Rightarrow c]$.
The zero is the empty rec `[=>]`, and the one is `[id()=>id()]`, the walk that goes nowhere (the span `{0}` answers the
same value). The inverse under $+$ puts the $-1$ point on every value. The converse reverses every walk, either by the
span `{-1}` on a rec literal or by `conv()` on any rec, a read's included.

```mtron_pre
[a=>b]{0}
[a=>b] + [=>]
[a=>b].neg()
[a=>{b,c}].conv()
```

## rel::T: relations

```mtron_pre
*rel?decq
(a=>b) + (b=>c)
(a=>b) * (b=>c)
```

A rel is an arrow, and a relation is a finite sum of arrows with coefficients (a bag of rels). Under composition,
relations form the ring of finitely supported matrices whose rows and columns are objects
[[9]](./parametric-identities-in-ring-theory.md). The arrow $i \Rightarrow j$ is the matrix unit $\mathbf{E}_{i,j}$, and
a rel's coefficient is its entry. Composition (which forgets the join vertex) is
$(a \Rightarrow b) \cdot (b \Rightarrow c) = a \Rightarrow c$, distributing over the sum.

The unity is the diagonal $\Delta_{X} = \sum_{x \in X}^{} (x \Rightarrow x)$, which no finite sum holds when $X$ is
infinite. The parametric unity `id()=>id()` is that diagonal as one arrow, with the identity instruction at both ends
[[9]](./parametric-identities-in-ring-theory.md). The zero is no arrow at all (the empty bag, which prints nothing and
counts as nothing). The $-1$ point cancels an arrow in a sum, and the converse flips the arrow, composing back to the
identity at its ends, $(a \Rightarrow b) \cdot (a \Rightarrow b)^{\smile} = a \Rightarrow a$:

```mtron_pre
(a=>b).one()
(a=>b).zero().count()
(a=>b) * (id()=>id())
(a=>b).neg()
{(a=>b),{-1}(a=>b),(c=>d)}
(a=>b).conv()
(a=>b).mult((a=>b).conv())
```

The declaration `*rel?decq` reads much as `*uri?decq` and `*rec?decq` do. It carries `ring`, `add_group`, `add_monoid`,
and `add_commutative_monoid` beside the `mul_monoid` it once declared alone. Its `add` is `plus`, its `inv` is `neg`,
its `mul` is composition, and its `one` is the parametric unity. Its `zero` points at the `zero` instruction rather than
holding a value, because no arrow is no value and no record could keep it as an entry. The declaration names the zero by
the operation that answers it, just as the parametric unity names the diagonal
[[9]](./parametric-identities-in-ring-theory.md). The declaration also runs ahead of the sum in three places (mtron's
tests record each one). A sum with the zero on its left answers nothing, as *Zero is not noobj* warns. An arrow with a
point on the left of a sum weights the computed argument by that point. A bag on the left of a sum adds the argument
once per arrow, so $(x + y) + z$ holds $z$ twice. All three close once the sum takes that left bag whole.

**Relations are graphs.** Read on a graph, each law of the relation ring is a fact about traversal.

- *An arrow is an edge, and a relation is a graph.* The arrow $i \Rightarrow j$ is the edge from $i$ to $j$, the matrix
  unit $\mathbf{E}_{i,j}$. A bag of arrows is the graph they
  draw, $\mathbf{A} = \sum_{(i,j) \in E}^{} \mathbf{E}_{i,j}$
  (a coefficient counts parallel edges).
- *The sum merges edge multisets.* Two graphs on one vertex set add entry by entry, $\mathbf{A} + \mathbf{B}$. An edge
  with the point $-1$ cancels its twin, so the sum is, in effect, the free abelian group on edges.
- *The product is a step.* $(\mathbf{A}\mathbf{B})_{i,j} = \sum_{l}^{} \mathbf{A}_{i,l}\,\mathbf{B}_{l,j}$ is one arrow
  $i \Rightarrow j$ for each walk that takes an edge of $\mathbf{A}$ and then an edge of $\mathbf{B}$. The coefficient
  counts them, with the middle vertex forgotten. Edges that do not meet compose to nothing: a walk that reaches a
  vertex with no next edge has no continuation, and the zero absorbs a product on either side.
- *A branched arrow is a biclique.* A rel is bilinear in its ends, so `{a,b}=>{c,d}` is the four edges from
  $\{a, b\}$ to $\{c, d\}$ (the rank-one
  block $(\mathbf{e}_{a} + \mathbf{e}_{b})(\mathbf{e}_{c} + \mathbf{e}_{d})^{\top}$
  of the adjacency matrix). Composition is bilinear in the middle, so it distributes over the branches, and two blocks
  that meet at a hub compose to the block between their outer ends.
- *The unity and the converse.* The unity `id()=>id()` is the graph with a loop at every vertex, $\mathbf{I}$; the
  converse reverses every edge, the transpose $\mathbf{A}^{\top}$.
- *Split and merge.* `-<` expands a factored relation into its edges (an edge list), and `>-[=>]` folds a bag of edges
  into a record keyed by tail (an adjacency list). The fold is rec's own sum, so adjacency lists folded at each place
  merge into the whole graph's.

```mtron_pre
({a,b}=>{c,d})-<
({a,b}=>c) * (c=>{d,e})
(a=>b).mult((c=>d)).count()
{(a=>b),(a=>c),(b=>c)}>-[=>]
{(a=>b),(a=>c),(b=>c)}>-[#=>_]
```

These answer the biclique's four edges and the block from $\{a, b\}$ to $\{d, e\}$ through the hub $c$ (written as the
two factored arrows `{a,b}=>d` and `{a,b}=>e`). They also answer `0` (since $b \neq c$, no next edge continues the
walk). The adjacency list is `[a=>{b,c},b=>c]`, and the in-adjacency is `[a=>b,{a,b}=>c]` (one entry per head, with its
tails gathered in the key).

## From walks to matrices

Forgetting a walk's interior and keeping only its first and last vertex maps the walk algebra onto the matrix algebra:

$$
\varphi(i \Rightarrow l_{1} \Rightarrow \cdots \Rightarrow j) = \mathbf{E}_{i,j} \qquad
\varphi(R + S) = \varphi(R) + \varphi(S) \qquad
\varphi(R \cdot S) = \varphi(R)\,\varphi(S)
$$

where $\mathbf{E}_{i,j}$ (the entry filter of [[8]](#references)) is the matrix
unit: $\mathbf{E}_{i,l}\,\mathbf{E}_{l,j}
= \mathbf{E}_{i,j}$ and $\mathbf{E}_{i,l}\,\mathbf{E}_{l',j} = \mathbf{0}$ for $l \neq l'$. A walk extends exactly when
its last vertex is the next entry's key.

| type                  | sum                | product       | zero      | one            | the join vertex    |
|-----------------------|--------------------|---------------|-----------|----------------|--------------------|
| `uri::T`              | branch, `/a/{b,d}` | concatenation | `<noobj>` | `<>`           | is the path        |
| `rec::T`              | entry merge        | walk join     | `[=>]`    | `[id()=>id()]` | kept               |
| `rel::T`, in a stream | bag                | composition   | `zero()`  | `id()=>id()`   | forgotten, counted |

[To be written: $\varphi$ as the homomorphism from rec::T's walks to the rel bags.]

```tikzd fig=fig-08 alt="One graph and its two projections. Above, the graph g on a slab in perspective: a points to b, c and d, b to c and d, and c to a and d. Projected one entry per tail, it is the adjacency list [a=>{b,c,d},b=>{c,d},c=>{a,d}], a rec::T; projected one rel per edge, it is the edge list {a=>b, a=>c, a=>d, b=>c, b=>d, c=>a, c=>d}, a rel{*}::T. Between them, -<.as(rel::T) expands the rec into the bag, and >-[=>] factors the bag back into the rec. a's out-edges are drawn in the accent: one entry of the rec, three rels of the bag."
% one graph, flat 3D: g = [a=>b,a=>c,a=>d,b=>c,b=>d,c=>a,c=>d] on a slab, projected into its adjacency list (a rec,
% one entry per tail) and its edge list (a bag of rels, one per edge); -<.as(rel::T) expands the rec into the bag and
% >-[=>] factors the bag back into the rec. a's out-edges take the accent: one entry of the rec, three rels of the bag
\begin{equation*}
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[
        face/.style={draw, thin, line join=round},
        disc/.style={draw, thick, fill, fill opacity=0.12},
        vlabel/.style={font=\small\ttfamily},
        edge/.style={thin, ->, >=stealth},
        star/.style={line width=1.3pt, ->, >=stealth, color=lanecolor},
        beam/.style={dashed, thin, opacity=0.45},
        panel/.style={draw, rounded corners=3pt, thick},
        heading/.style={font=\small, anchor=west},
        code/.style={font=\small\ttfamily, anchor=west, inner sep=1pt},
        map/.style={thick, ->, >=stealth},
        note/.style={font=\small}
    ]
% ---- the slab: the front and right sides, then the top the graph lies on ----
        \draw[face, fill, fill opacity=0.22] (3.55,4.25) -- (9.95,4.25) -- (9.95,3.95) -- (3.55,3.95) -- cycle;
        \draw[face, fill, fill opacity=0.14] (9.95,4.25) -- (12.02,7.01) -- (12.02,6.71) -- (9.95,3.95) -- cycle;
        \begin{scope}[shift={(3.55,4.25)}, x={(1cm,0cm)}, y={(0.45cm,0.6cm)}]
            \draw[face, fill, fill opacity=0.06] (0,0) -- (6.4,0) -- (6.4,4.6) -- (0,4.6) -- cycle;
% the vertices, discs lying in the plane
            \draw[disc] (0.9,0.85) circle[radius=0.42];
            \node[vlabel] at (0.9,0.85) {b};
            \draw[disc] (5.5,0.85) circle[radius=0.42];
            \node[vlabel] at (5.5,0.85) {d};
            \draw[disc] (3.2,4) circle[radius=0.42];
            \node[vlabel] at (3.2,4) {c};
            \draw[disc, color=lanecolor] (3.2,1.9) circle[radius=0.42];
            \node[vlabel, text=lanecolor] at (3.2,1.9) {a};
% the edges, rim to rim in the plane: a's three out-edges, then the triangle b, c, d around it
            \draw[star] (2.75,1.7) -- (1.35,1.05); % a=>b
            \draw[star] (3.65,1.7) -- (5.05,1.05); % a=>d
            \draw[edge] (1.39,0.85) -- (5.01,0.85); % b=>d
            \draw[edge] (1.19,1.25) -- (2.91,3.6); % b=>c
            \draw[edge] (3.49,3.6) -- (5.21,1.25); % c=>d
            \draw[star] (3.38,2.35) .. controls (3.64,2.75) and (3.64,3.15) .. (3.38,3.55); % a=>c
            \draw[edge] (3.02,3.55) .. controls (2.76,3.15) and (2.76,2.75) .. (3.02,2.35); % c=>a
        \end{scope}
        \node[note, anchor=south] at (8.82,7.13) {the graph \texttt{g}};
% ---- the projections: the whole graph falls on each panel, gathered by tail on one and edge by edge on the other ----
        \draw[beam] (3.55,3.95) -- (0,2.55);
        \draw[beam] (9.95,3.95) -- (4.9,2.55);
        \draw[beam] (3.55,3.95) -- (10.7,2.55);
        \draw[beam] (9.95,3.95) -- (15.6,2.55);
        \node[note, anchor=south] at (2.45,2.67) {one entry per tail};
        \node[note, anchor=south] at (12.7,2.67) {one rel per edge};
% ---- the rec: one entry per tail, the adjacency list ----
        \draw[panel] (0,0) rectangle (4.9,2.55);
        \node[heading] at (0.2,2.17) {adjacency list, \texttt{rec::T}};
        \node[code] at (0.4,1.45) {[\textcolor{lanecolor}{a=>\char123b,c,d\char125},};
        \node[code] at (0.4,0.95) {\phantom{[}b=>\char123c,d\char125,};
        \node[code] at (0.4,0.45) {\phantom{[}c=>\char123a,d\char125]};
% ---- the bag: one rel per edge, the edge list ----
        \draw[panel] (10.7,0) rectangle (15.6,2.55);
        \node[heading] at (10.9,2.17) {edge list, \texttt{rel\char123*\char125::T}};
        \node[code] at (11.1,1.45) {\char123\textcolor{lanecolor}{a=>b, a=>c, a=>d},};
        \node[code] at (11.1,0.95) {\phantom{\char123}b=>c, b=>d,};
        \node[code] at (11.1,0.45) {\phantom{\char123}c=>a, c=>d\char125};
% ---- the maps between them ----
        \draw[map] (5.15,1.5) -- node[above, font=\small\ttfamily] {-<.as(rel::T)} node[below, note] {expand}
            (10.45,1.5);
        \draw[map] (10.45,0.55) -- node[above, note] {factor} node[below, font=\small\ttfamily] {>-[=>]}
            (5.15,0.55);
    \end{tikzpicture}
\end{equation*}
```

# Core Traversals

[To be written: a rundown of what the three algebras express on one machine, before any distribution.]

## An edge list is an adjacency list

A rec gathers entries that share a key (the rec's sum is a merge), so an edge list written as a rec is its adjacency
list. The same edges as a bag of rels are the matrix, and the barrier `?rel{*}<=rel{*}` writes the whole bag at one
address:

```mtron_pre
[a=>b,a=>c,a=>d,b=>c,b=>d,c=>a,c=>d]@g
{a=>b,a=>c,a=>d,b=>c,b=>d,c=>a,c=>d}.to?rel{*}<=rel{*}(k)
```

Folding the bag into a record makes the sentence an equation. Folded by tail, the bag `k` is the record `g`; folded by
head, it is the graph's in-adjacency (one entry per head, with its tails gathered in the key). The fold by tail builds
the rows of $\mathbf{A}$, which are the unit a row partition places (*A graph partitioned by its rows*):

```mtron_pre
*k>-[=>]
*k>-[#=>_]
```

## Powers are walks of a length

```mtron_pre
*g * *g
*g.{1}mult(*g)
*k * *k
```

$\mathbf{A}^{(2)}$ appears three ways: the rec keeps every walk of length two, and the bag keeps only
$\mathbf{A}^{(2)}_{i,j}$, as a coefficient. A span after a read binds to the address, so a stored graph is powered by a
span on the product's instruction: `.{1}mult(*g)` multiplies by $\mathbf{A}$ once more, and $\mathbf{A}^{(t)}$ is
`*g.{t-1}mult(*g)`.

## A traversal is a vector

A one-row matrix is a traversal's frontier, the energy vector $\pi$ of [[8]](#references), and a step is
$\pi^{(t)} = \pi^{(t-1)}\,\mathbf{A}$:

```mtron_pre
[s=>a] * *g
(s=>a) * *k
{{2}(s=>a),{3}(s=>b)} * *k
```

The coefficients are weights: $\pi_{a} = 2$ and $\pi_{b} = 3$ put $(\pi\mathbf{A})_{c} = 5$ at $c$ (and $5$ at $d$ as
well).

[To be written: closure `{+}` and range sums `{0,n}`; this graph is cyclic ($a \to c \to a$), so its closure does not
terminate and a breadth-first search needs a bound or a visited set.]

## Transpose and degree

The converse is the transpose $\mathbf{A}^{\top}$, and `conv()` takes it from a read (of the rec and of the bag alike):

```mtron_pre
*g.conv()
*k.conv()
*g==[_=>count()]
*g.conv()==[_=>count()]
*k.count()
*g.plus(*g.conv())
```

The out-degree of $i$ is the row sum $\sum_{j}^{} \mathbf{A}_{i,j}$, the in-degree of $j$ is the column sum
$\sum_{i}^{} \mathbf{A}_{i,j}$, and $|E|$ is the bag's count. The sum $\mathbf{A} + \mathbf{A}^{\top}$ is the graph
without direction, with the coefficient $\{2\}$ where an edge runs both ways (here $a \to c$ and $c \to a$).

[To be written: $|V|$ as the keys of $\mathbf{A} + \mathbf{A}^{\top}$ (an isolated vertex has none) and $v^{\pm}$ of
[[8]](#references); bfs.]

## Multi-relational graphs

A label is a slice of its own, and a path pattern is a word in the slices [[4]](#references), [[8]](#references). In the
modern graph, consider what marko's friends created:

```mtron_pre
[marko=>{vadas,josh}]@knows
[marko=>lop,josh=>{ripple,lop},peter=>lop]@created
*knows * *created
{marko=>vadas,marko=>josh} * {marko=>lop,josh=>ripple,josh=>lop,peter=>lop}
```

$\mathcal{A}^{\texttt{knows}} \cdot \mathcal{A}^{\texttt{created}}$: the rec keeps josh, the friend each walk passed
through, and the bag keeps only the endpoints (and the count of walks).

**A multi-relational graph is a three-way tensor, and an abstract path is a program.** In the path algebra of
[[8]](#references), a graph with $m$ labels is $\mathcal{A} \in \{0,1\}^{n \times n \times m}$. It has one adjacency slice
$\mathcal{A}^{k}$ per label. An abstract path maps the tensor to a single-relational path matrix,
$\sigma : \{0,1\}^{n \times n \times m} \rightarrow \mathbb{R}_{+}^{n \times n}$. An inverse label is a transpose,
$\mathcal{A}^{\texttt{createdBy}} = {\mathcal{A}^{\texttt{created}}}^{\top}$ (`*created.conv()`). Coauthorship in
[[8]](#references) is $\mathbf{Z} = \mathcal{A}^{\texttt{authored}} \cdot
{\mathcal{A}^{\texttt{authored}}}^{\top} \circ n(\mathbf{I})$; its counterpart in the modern graph is co-creation,
$\mathcal{A}^{\texttt{created}} \cdot {\mathcal{A}^{\texttt{created}}}^{\top} \circ n(\mathbf{I})$: who made what
someone made, without themselves.

```mtron_pre
*created.conv()
*created.mult(*created.conv())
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
traverser at $v$ is a one-row matrix, the arrow $s \Rightarrow v$ from wherever it started, and each step multiplies
it. The step `out` multiplies by a slice, `in` by that slice's transpose, and `both` by their sum. The `E` steps keep
the arrows instead of their ends. The edges out of $v$ are $v$'s row (the diagonal at $v$ times the slice,
$\mathbf{E}_{v,v}\,\mathcal{A}^{\ell}$), and the edges into $v$ are its column ($\mathcal{A}^{\ell}\,\mathbf{E}_{v,v}$).
The step `path` is the walk itself, which the rec algebra keeps and $\varphi$ forgets.

| motif      | pointer chasing the graph at `g:`       | matrix                                                                        | matrix operations over recs and rels                    |
|------------|-----------------------------------------|-------------------------------------------------------------------------------|---------------------------------------------------------|
| `out(ℓ)`   | `*g:V/1.out(knows)`                     | $\pi\,\mathcal{A}^{\ell}$                                                     | `(s=>marko) * *knowsR`                                  |
| `in(ℓ)`    | `*g:V/4.in(knows)`                      | $\pi\,{\mathcal{A}^{\ell}}^{\top}$                                            | `(s=>josh).mult(*knowsR.conv())`                        |
| `both(ℓ)`  | `*g:V/4.both(knows)`                    | $\pi\,(\mathcal{A}^{\ell} + {\mathcal{A}^{\ell}}^{\top})$                     | `[s=>josh].mult(*knows.plus(*knows.conv()))`            |
| `outE(ℓ)`  | `*g:V/1.outE(knows)`                    | $\mathbf{E}_{v,v}\,\mathcal{A}^{\ell}$                                        | `(marko=>marko) * *knowsR`                              |
| `inE(ℓ)`   | `*g:V/4.inE(knows)`                     | $\mathcal{A}^{\ell}\,\mathbf{E}_{v,v}$                                        | `*knowsR * (josh=>josh)`                                |
| `bothE(ℓ)` | `*g:V/4.bothE(knows)`                   | $\mathbf{E}_{v,v}\,\mathcal{A}^{\ell} + \mathcal{A}^{\ell}\,\mathbf{E}_{v,v}$ | `start((josh=>josh) * *knowsR, *knowsR * (josh=>josh))` |
| `path()`   | `*g:V/1.out(knows).out(created).path()` | the walk, which $\varphi$ forgets                                             | `[s=>marko] * *knows * *created`                        |

The graph at `g:` is TinkerPop's modern graph (vertex 1 is marko, and vertex 4 is josh), and each motif below appears
in both forms:

```mtron_pre
[HIDDEN]import(/m/db/grph)
[HIDDEN]grphspace::[pattern => g:#, q => [incrq::[=>],subq::[=>]], schema => !*/m/db/grph/schema/modern, /
  config => [dataset => <org.apache.tinkerpop.gremlin.LoadGraphWith.GraphData.MODERN>, /
             <gremlin.graph> => <org.apache.tinkerpop.gremlin.tinkergraph.structure.TinkerGraph>], /
  route => [g: => <>]]@<~::mem/space/grph/g>
[NO_OUTPUT]{marko=>vadas,marko=>josh}.to?rel{*}<=rel{*}(knowsR)
[NO_OUTPUT]{marko=>lop,josh=>ripple,josh=>lop,peter=>lop}.to?rel{*}<=rel{*}(createdR)
*g:V/1.out(knows)>>name
(s=>marko) * *knowsR
*g:V/4.in(knows)>>name
(s=>josh).mult(*knowsR.conv())
*g:V/4.both(knows)>>name
[s=>josh].mult(*knows.plus(*knows.conv()))
*g:V/1.outE(knows)
(marko=>marko) * *knowsR
*g:V/4.inE(knows)
*knowsR * (josh=>josh)
*g:V/4.bothE(knows)
start((josh=>josh) * *knowsR, *knowsR * (josh=>josh))
*g:V/1.out(knows).out(created).path()
[s=>marko] * *knows * *created
```

The order of the steps is the order of the factors, and the product doesn't commute. The software marko created knows
no one, so $\mathcal{A}^{\texttt{created}}\,\mathcal{A}^{\texttt{knows}} \neq
\mathcal{A}^{\texttt{knows}}\,\mathcal{A}^{\texttt{created}}$:

```mtron_pre
*g:V/1.out(knows).out(created)>>name
*g:V/1.out(created).out(knows)>>name
(s=>marko) * *createdR * *knowsR
```

[To be written: `path()` over `g:` answers the walk's last vertices, not the walk, while path tracking's design is
open; the rec algebra keeps the walk already. An edge over `g:` is a record with its properties (its weight) and its
own address, `g:E/8`, where an arrow is its two ends.]

## Walks or counts: Pascal's triangle

Two walks leave $a$ for $d$, one through $b$ and one through $c$, so $\mathbf{A}^{(2)}_{a,d} = 2$. The bag says $2$,
while the rec says which two walks they are:

```mtron_pre
{a=>b,a=>c,b=>d,c=>d} * {a=>b,a=>c,b=>d,c=>d}
[a=>b,a=>c,b=>d,c=>d] * [a=>b,a=>c,b=>d,c=>d]
```

A vertex that either stays or steps, $\mathbf{P} = \sum_{j} \mathbf{E}_{j,j} + \mathbf{E}_{j,j+1}$, counts binomially:

$$
\mathbf{E}_{0,0}\,\mathbf{P}^{(t)} = \sum_{j=0}^{t} \binom{t}{j}\,\mathbf{E}_{0,j}
$$

```mtron_pre
{0=>0,0=>1,1=>1,1=>2,2=>2,2=>3}.to?rel{*}<=rel{*}(p)
(0=>0) * *p * *p * *p
[0=>{0,1},1=>{1,2},2=>{2,3}]@pr
[0=>0] * *pr * *pr * *pr
```

The bag computes a row of Pascal's triangle; the rec enumerates the $2^{t}$ walks whose count under $\varphi$ is that
row.

## A traversal and its plan

[To be written: one complex traversal over the labels, and its plan with `.explain()>>format`.]

# Distributed Traversals

A graph split across places multiplies in three ways, one for each way to put the unity between its factors. Let each
place $p$ own the vertices $V_{p}$, and write $\Delta_{p} = \sum_{i \in V_{p}} \mathbf{E}_{i,i}$ for its part of the
diagonal. The parts sum to the unity and multiply as projections:

$$
\sum_{p} \Delta_{p} = \mathbf{I} \qquad \Delta_{p}\,\Delta_{p} = \Delta_{p} \qquad \Delta_{p}\,\Delta_{q} = \mathbf{0}
\;\; (p \neq q).
$$

Here $\Delta_{p}\mathbf{A}$ is $p$'s rows of $\mathbf{A}$ (the row filter $\mathbf{R}_{V_{p}} \circ \mathbf{A}$ of
[[8]](#references)), and $\mathbf{A}\Delta_{p}$ is its columns. Putting the unity between the factors of
$\mathbf{A}\,\mathbf{A}$ splits the product three ways:

$$
\mathbf{A}\,\mathbf{A}
= \sum_{p} (\Delta_{p}\mathbf{A})\,\mathbf{A}
= \sum_{p} \mathbf{A}\,(\Delta_{p}\mathbf{A})
= \sum_{p} (\mathbf{A}\Delta_{p})\,(\Delta_{p}\mathbf{A}).
$$

The first split is right distributivity, the second left, and the third is both together with $\Delta_{p}\Delta_{p} =
\Delta_{p}$. Each split is a placement: what a place needs, what it computes, and where its result lands.

| split                                            | place $p$ needs                           | place $p$ computes             | its result lands     | what moves                    |
|--------------------------------------------------|-------------------------------------------|--------------------------------|----------------------|-------------------------------|
| $(\Delta_{p}\mathbf{A})\,\mathbf{A}$             | its rows, and all of $\mathbf{A}$         | its rows of $\mathbf{A}^{(2)}$ | where its rows are   | $\mathbf{A}$, once            |
| $\mathbf{A}\,(\Delta_{p}\mathbf{A})$             | all of $\mathbf{A}$, and its rows         | the walks through its vertices | by the middle vertex | $\mathbf{A}$, and each result |
| $(\mathbf{A}\Delta_{p})\,(\Delta_{p}\mathbf{A})$ | the edges into its vertices, and its rows | the walks through its vertices | by the middle vertex | every edge, every step        |

The sections below run each one on two places.

## Two places

`harvest` (an instruction from Dr. Stynx's boot file
[`drstynx.boot.mtron`](../skills/drstynx/assets/drstynx.boot.mtron)) spawns a sibling JVM on this machine for each
integer it is given. It boots each one from the file it is handed, and dials it as a `ws_client` peer.

```mtron_pre
[MAXOUTPUT 5] harvest?rec<=int{*}(uri{?}::T){ /
  spawn?uri<=int(<//localhost:${_ + 1111}/${_}>,<//${_}>,*0). /
    -<[host=>_].as(ws_client::T).barrier()>>host.>-[,].as(rec::T)}@harvest
{0,1}.harvest(<boot/space/grph/peer.boot.mtron>)
```

Home dials both places, but neither place dials the other, and a read never dials. Each place harvests both peers (they
are already up), so it dials them and names them in its prefix table, itself included. Then `//0` and `//1` name the
same machines at every place. A computation that reads by address assumes that every place it reaches can reach every
address it reads:

```mtron_pre
{0,1}.move(//0).harvest()
{0,1}.move(//1).harvest()
```

## A graph partitioned by its rows

Each place holds the rows of the vertices it owns. Which place owns a vertex is the graph's placement, stored in the
route of the space that holds it. A route maps a prefix to a new prefix at each place. Every data set below `/data` is
placed by `hash(<//{0,1}/data/+>)`, which sends a row to the one new prefix its key hashes to. Thus `/data/g/marko` is
written at `//1/data/g/marko`, with the data set's `+` carried into the new prefix. Every place boots the same
memspace, and home mounts it too; its route for `/data/a` is a copy at every place, used below:

```mtron_pre
memspace::[pattern=>/data/#,route=>[/data/+=>hash(<//{0,1}/data/+>),/data/a=><//{0,1}/data/a>]]@~::mem/space/data
```

The graph is written once, at home, and each place receives its share (the rows whose keys hash to it), replacing the
part it held. A route decides where a value is kept, never what it is. A read of the graph is the sum of the reads of
its parts under the rec's own sum, $\mathrm{from}(g) = \mathrm{from}(p_{0}\,g) + \mathrm{from}(p_{1}\,g)$
[[2]](./ring-theoretic-distributed-computing.md), so the read answers the graph as it was written. A place's part is
read at its address:

```mtron_pre
[marko=>lop,marko=>josh,marko=>vadas,josh=>lop,josh=>ripple,peter=>lop]@modern
*modern.to(/data/g)
*/data/g
*//0/data/g
*//1/data/g
```

The hash places a key by its name, so marko's row is at place 1 and josh's and peter's rows are at place 0. lop, vadas,
and ripple have no out-edges, so they have no rows. Thus $\mathbf{A} = \Delta_{0}\mathbf{A} + \Delta_{1}\mathbf{A}$. The
blocks multiply as they are read. The square $\mathbf{A}^{(2)} = (\Delta_{0}\mathbf{A} + \Delta_{1}\mathbf{A})^{2}$ has
four terms, and in the modern graph only one is not zero, $(\Delta_{1}\mathbf{A})(\Delta_{0}\mathbf{A})$ (marko's walks
through josh). In the other order the product is zero, as software points to no one. A product of two blocks runs where
its left factor lives and reads the right one by its address, so the first product runs at place 1:

```mtron_pre
*//1/data/g * *//0/data/g
*//0/data/g * *//1/data/g
*//1/data/g.mult(*//0/data/g).explain()>>format
```

A block times the whole graph is that place's rows of the square. Place 0's rows end at software, so its rows of the
square are the empty rec (the zero of the rec's sum):

```mtron_pre
*//0/data/g * */data/g
```

The three placements below split the whole product, each keeping the blocks where they are.

## Rows stay where they are: $(\Delta_{p}\mathbf{A})\,\mathbf{A}$

The product is associative, so a place's rows of the next power are its rows of this one multiplied by the whole graph:

$$
\Delta_{p}\,\mathbf{A}^{(t+1)} = (\Delta_{p}\,\mathbf{A}^{(t)})\,\mathbf{A}
\qquad\qquad
\mathbf{A}^{(t+1)} = \sum_{p} (\Delta_{p}\,\mathbf{A}^{(t)})\,\mathbf{A}.
$$

The plain product of the graph is this placement, and no branch or partition is written. Naming the graph by its read,
`g -> |!*/data/g`, binds `g` to an auto-reference, which reads `/data/g` wherever `g` is read. The product is then
written as the core traversals wrote it, `*g * *g`, and the planner reads the alias as the address it names. The
graph's read is the sum of its parts. The planner therefore sends each place a program that multiplies the part it
holds by the whole graph. The program reads its part marked placed, `?hop=0`, so the place serves it from its own store.
A read of the whole would count each walk once per place. It reads the whole graph by its address, as `pure_from` of
the parts aligned against this machine's prefix table. The read then means the same at every place (the place's own
part included). Each place answers its rows of the square, and the rows join at home into one rec. That rec is the
square the product answers when the graph is kept whole, so no sum is written:

```tikzd fig=fig-02 alt="figure 2"
% rows stay where they are: each place multiplies its rows by the whole graph, reading the other place's rows by
% address (pure_from); home sends the code and sums the rows of the square. What moves takes the site's --mred
\begin{equation*}
    \definecolor{lanecolor}{RGB}{122,37,24}%
    \begin{tikzpicture}[
        place/.style={draw, rounded corners=2pt, thick, font=\small\ttfamily, inner sep=1.5pt},
        held/.style={font=\scriptsize\ttfamily, align=center},
        data/.style={very thick, ->, >=stealth, color=lanecolor},
        code/.style={thin, ->, >=stealth, dashed},
        label/.style={font=\scriptsize, align=center, fill=white, fill opacity=0, text opacity=1},
        note/.style={font=\small}
    ]
        \node[place] (home) at (4, 2.6) {local};
        \node[place] (p0) at (0, 0) {//0};
        \node[place] (p1) at (8, 0) {//1};
        \draw[code] (home) to[out=60, in=120, looseness=7] node[label, above] {code, $t=4$} (home);
        \node[held] at (0, -0.95) {$\Delta_{0}\mathbf{A}$\\josh$\Rightarrow$\{lop,ripple\}\\peter$\Rightarrow$lop};
        \node[held] at (8, -0.8) {$\Delta_{1}\mathbf{A}$\\marko$\Rightarrow$\{lop,josh,vadas\}};
        \node[held] at (4, 4.5) {$\mathbf{A}^{(2)} = \sum_{p}(\Delta_{p}\mathbf{A})\,\mathbf{A}$};
        \draw[code] (home) to[bend left=12] node[label, right, pos=0.45] {code, $t=1$} (p0);
        \draw[code] (home) to[bend right=12] node[label, left, pos=0.45] {code, $t=1$} (p1);
        \draw[data] (p0) to[bend left=24] node[label, left, pos=0.5] {$t=3$: $(\Delta_{0}\mathbf{A})\mathbf{A}$} (home);
        \draw[data] (p1) to[bend right=24] node[label, right, pos=0.5] {$t=3$: $(\Delta_{1}\mathbf{A})\mathbf{A}$} (home);
        \draw[data] (p1) to[bend left=10] node[label, below] {$t=2$: $\Delta_{1}\mathbf{A}$, by address} (p0);
        \draw[data] (p0) to[bend left=10] node[label, above] {$t=2$: $\Delta_{0}\mathbf{A}$, by address} (p1);
    \end{tikzpicture}
\end{equation*}
```

```mtron_pre
g -> |!*/data/g
*g * *g
*g * *g.explain()>>format
```

A step that does not distribute over that join (a `count` of the set, or a filter on it as a whole) reads the set at
home, folded. There it answers what the set answers when kept whole: `*g.count()` is 1, the graph being one rec, not
one per place.

The law holds at every $t$, so a power can be computed a step at a time and left where its rows are. The modern graph
runs out of walks at the third step, $\mathbf{A}^{(3)} = \mathbf{0}$. Give ripple an edge back to marko, and the walks
loop, so every power of
$\mathbf{C} = \mathbf{A} + \mathbf{e}_{\texttt{ripple}}\,\mathbf{e}_{\texttt{marko}}^{\top}$ has walks. Written below
`/data`, its rows go to their places as the graph's did:

```mtron_pre
*modern + [ripple=>marko].to(looped)
*looped.to(/data/c)
*//0/data/c
*//1/data/c
```

A step that ends with `;` answers nothing, so the planner ships it whole (its write and its end included). Each place
multiplies its rows of $\mathbf{C}^{(t)}$ by $\mathbf{C}$ and writes them below `/data`. The hash places a row by its
key's name, alike in every data set, so the route keeps each row of $\mathbf{C}^{(t+1)}$ at the place that computed
it. Home starts each step, and no walk comes home:

```mtron_pre
*/data/c * */data/c.to(/data/c2);
*//0/data/c2
*//1/data/c2
*/data/c2 * */data/c.to(/data/c3);
*/data/c3 * */data/c.to(/data/c4);
*//0/data/c4
*//1/data/c4
*/data/c4
*looped * *looped * *looped * *looped
```

The places' rows of $\mathbf{C}^{(4)}$ sum to the power home computes from `looped` (the same graph as a value).

Each step reads $\mathbf{C}$ where it lives, so an iterated power reads its right factor again at every step. Copy
the right factor to every place once instead, and every step after that is local. A copy at every place is a
placement, as the hash is, and it is stated in the route. A route whose value is an address that names places,
`/data/a => <//{0,1}/data/a>`, keeps the whole data set below its prefix at each place it names. A write reaches every
copy, and a read is served by one (the reader's own when it is a place). The sum of the copies would count each walk
once per place. Written once at home, $\mathbf{A}$ is at both places, and a read of it is one copy:

```mtron_pre
*modern.to(/data/a)
*<//0/data/a?hop=0>
*<//1/data/a?hop=0>
*/data/a
```

With $\mathbf{A}$ copied, the plain product is the placement again. Each place multiplies its rows by its own copy,
and the rows of $\mathbf{A}^{(t)}$ are where the rows of $\mathbf{A}$ are, at every $t$. The planner reads the route,
and a read of a copy at every place names no place, so each lane reads `/data/a` where it runs:

```tikzd fig=fig-03 alt="figure 3"
% rows stay, the copy: home moves the whole graph to every place once, and each step after is local, each place
% keeping its rows of every power. What moves takes the site's --mred
\begin{equation*}
    \definecolor{lanecolor}{RGB}{122,37,24}%
    \begin{tikzpicture}[
        place/.style={draw, rounded corners=2pt, thick, font=\small\ttfamily, inner sep=1.5pt},
        held/.style={font=\scriptsize\ttfamily, align=center},
        data/.style={very thick, ->, >=stealth, color=lanecolor},
        code/.style={thin, ->, >=stealth, dashed},
        label/.style={font=\scriptsize, align=center, fill=white, fill opacity=0, text opacity=1},
        note/.style={font=\small}
    ]
        \node[place] (home) at (4, 2.6) {local};
        \node[place] (p0) at (0, 0) {//0};
        \node[place] (p1) at (8, 0) {//1};
        \draw[code] (home) to[out=60, in=120, looseness=7] node[label, above] {code, $t=1$} (home);
        \draw[code] (home) to[bend left=22] node[label, right, pos=0.6] {code, $t=1, 2, \ldots$} (p0);
        \draw[code] (home) to[bend right=22] node[label, left, pos=0.6] {code, $t=1, 2, \ldots$} (p1);
        \node[held] at (0, -0.95) {$\Delta_{0}\mathbf{A}$\\josh$\Rightarrow$\{lop,ripple\}\\peter$\Rightarrow$lop};
        \node[held] at (8, -0.8) {$\Delta_{1}\mathbf{A}$\\marko$\Rightarrow$\{lop,josh,vadas\}};
        \node[held] at (0, -1.75) {$\mathbf{A}$, then $\Delta_{0}\mathbf{A}^{(t+1)} = (\Delta_{0}\mathbf{A}^{(t)})\,\mathbf{A}$};
        \node[held] at (8, -1.6) {$\mathbf{A}$, then $\Delta_{1}\mathbf{A}^{(t+1)} = (\Delta_{1}\mathbf{A}^{(t)})\,\mathbf{A}$};
        \draw[data] (home) -- node[label, above left] {$t=1$: $\mathbf{A}$, once} (p0);
        \draw[data] (home) -- node[label, above right] {$t=1$: $\mathbf{A}$, once} (p1);
        \node[note] at (4, -0.1) {no step crosses the wire};
    \end{tikzpicture}
\end{equation*}
```

```mtron_pre
*/data/g * */data/a.explain()>>format
*/data/g * */data/a.to(/data/g2);
*//1/data/g2
*/data/g2
*modern * *modern
```

marko's walks through josh land at place 1, which owns marko's row; place 0's rows have no walks of length two. A
third step can multiply by any slice, and through the transpose it walks back along an edge.
The product $\mathbf{A}\,\mathbf{A}\,\mathbf{A}^{\top}$ asks who made what marko's friends made, and
$\Delta_{p}(\mathbf{A}\,\mathbf{A}\,\mathbf{A}^{\top}) = (\Delta_{p}\mathbf{A}^{(2)})\,\mathbf{A}^{\top}$. The
transpose is the converse of the copy of $\mathbf{A}$ each place holds. It is taken in the product's argument where the
step runs, so the step stays local:

```mtron_pre
*/data/g2.mult(*/data/a.conv()).to(/data/g3);
*//1/data/g3
*/data/g3
*modern.mult(*modern).mult(*modern.conv())
```

Each copy costs $|E|$ at every place, once, and no later step ships $\mathbf{A}$.

## Walks through a place: $\mathbf{A}\,(\Delta_{p}\mathbf{A})$

Left distributivity splits the other factor. Each place composes the whole graph with its own rows, which gives the
walks whose middle vertex it owns. The whole graph is one rec, `*g.sum()`, and multiplying it by the graph's read is
this placement, again with no branch written. The planner copies the rec to every place that holds a part of the right
factor. Each place joins it with the rows it owns, and home adds the places' walks,
$\mathbf{A}(\Delta_{0}\mathbf{A} + \Delta_{1}\mathbf{A}) = \mathbf{A}\Delta_{0}\mathbf{A} + \mathbf{A}\Delta_{1}\mathbf{A}$:

```tikzd fig=fig-04 alt="figure 4"
% walks through a place: the rows come home as the whole graph, the graph is copied to every place, each place joins
% it with the rows it owns, and the walks through its vertices come home to be summed (or stay, under ;)
\begin{equation*}
    \definecolor{lanecolor}{RGB}{122,37,24}%
    \begin{tikzpicture}[
        place/.style={draw, rounded corners=2pt, thick, font=\small\ttfamily, inner sep=1.5pt},
        held/.style={font=\scriptsize\ttfamily, align=center},
        data/.style={very thick, ->, >=stealth, color=lanecolor},
        code/.style={thin, ->, >=stealth, dashed},
        label/.style={font=\scriptsize, align=center, fill=white, fill opacity=0, text opacity=1},
        note/.style={font=\small}
    ]
        \node[place] (home) at (4, 2.6) {local};
        \node[place] (p0) at (0, 0) {//0};
        \node[place] (p1) at (8, 0) {//1};
        \draw[code] (home) to[out=60, in=120, looseness=7] node[label, above] {code, $t=2, 5$} (home);
        \draw[code] (home) to[bend left=22] node[label, right, pos=0.6] {code, $t=3$} (p0);
        \draw[code] (home) to[bend right=22] node[label, left, pos=0.6] {code, $t=3$} (p1);
        \node[held] at (0, -0.95) {$\Delta_{0}\mathbf{A}$\\josh$\Rightarrow$\{lop,ripple\}\\peter$\Rightarrow$lop};
        \node[held] at (8, -0.8) {$\Delta_{1}\mathbf{A}$\\marko$\Rightarrow$\{lop,josh,vadas\}};
        \node[held] at (4, 4.5) {$\mathbf{A}\,\mathbf{A} = \sum_{p}\mathbf{A}\,(\Delta_{p}\mathbf{A})$};
        \draw[data] (p0) to[bend left=22] node[label, left, pos=0.5] {$t=1$: $\Delta_{0}\mathbf{A}$\\$t=4$: $\mathbf{A}\Delta_{0}\mathbf{A}$} (home);
        \draw[data] (p1) to[bend right=22] node[label, right, pos=0.5] {$t=1$: $\Delta_{1}\mathbf{A}$\\$t=4$: $\mathbf{A}\Delta_{1}\mathbf{A}$} (home);
        \draw[data] (home) to[bend left=8] node[label, right, pos=0.45] {$t=3$: $\mathbf{A}$} (p0);
        \draw[data] (home) to[bend right=8] node[label, left, pos=0.45] {$t=3$: $\mathbf{A}$} (p1);
    \end{tikzpicture}
\end{equation*}
```

```mtron_pre
*g.sum() * *g
*g.sum() * *g.explain()>>format
```

Capped with `;` (`end()`), the product answers nothing, so nothing comes home; each place keeps the walks it answers.

```mtron_pre
*g.sum() * *g.to(/n/m2);
*//0/n/m2
*//1/n/m2
```

The walks now land at place 0, which owns josh (the vertex they pass through); no walk passes through marko, so place 1
has none. The whole graph is needed on the left. A place that composes only the other place's rows with its own
computes the cross terms, $(\Delta_{1}\mathbf{A})(\Delta_{0}\mathbf{A})$
and $(\Delta_{0}\mathbf{A})(\Delta_{1}\mathbf{A})$. It misses the walks that stay on one place,
$(\Delta_{0}\mathbf{A})(\Delta_{0}\mathbf{A})$ and
$(\Delta_{1}\mathbf{A})(\Delta_{1}\mathbf{A})$, which are zero in the modern graph and not in general.

The walks land by their middle vertex, not their first, so they are not where a next step needs them.
$\mathbf{A}^{(3)} = \mathbf{A}^{(2)}\mathbf{A}$ wants each walk at the place that owns its last vertex, and
$\mathbf{A}\,\mathbf{A}^{(2)}$ at the place that owns its first. The row split never moves its results; this split moves
them at every step.

## Home as the shuffle: $(\mathbf{A}\Delta_{p})\,(\Delta_{p}\mathbf{A})$

The third split sends each edge $i \Rightarrow l$ to the place that owns $l$, which composes it with its own rows. The
edges are a stream, each a walk of length one written as a rec, `[i=>l]` (a frontier of the traversal vector of
[[8]](#references)), kept at home:

```tikzd fig=fig-05 alt="figure 5"
% home as the shuffle: home sends each edge to the place that owns its tail, the edges into a place's vertices, and
% each place answers the walks through them: every edge crosses the wire twice
\begin{equation*}
    \definecolor{lanecolor}{RGB}{122,37,24}%
    \begin{tikzpicture}[
        place/.style={draw, rounded corners=2pt, thick, font=\small\ttfamily, inner sep=1.5pt},
        held/.style={font=\scriptsize\ttfamily, align=center},
        data/.style={very thick, ->, >=stealth, color=lanecolor},
        code/.style={thin, ->, >=stealth, dashed},
        label/.style={font=\scriptsize, align=center, fill=white, fill opacity=0, text opacity=1},
        note/.style={font=\small}
    ]
        \node[place] (home) at (4, 2.6) {local};
        \node[place] (p0) at (0, 0) {//0};
        \node[place] (p1) at (8, 0) {//1};
        \draw[code] (home) to[out=60, in=120, looseness=7] node[label, above] {code, $t=1, 4$} (home);
        \draw[code] (home) to[bend left=22] node[label, right, pos=0.6] {code, $t=2$} (p0);
        \draw[code] (home) to[bend right=22] node[label, left, pos=0.6] {code, $t=2$} (p1);
        \node[held] at (0, -0.95) {$\Delta_{0}\mathbf{A}$\\josh$\Rightarrow$\{lop,ripple\}\\peter$\Rightarrow$lop};
        \node[held] at (8, -0.8) {$\Delta_{1}\mathbf{A}$\\marko$\Rightarrow$\{lop,josh,vadas\}};
        \node[held] at (4, 4.5) {the edges $\{[i \Rightarrow l]\}$};
        \draw[data] (home) to[bend left=8] node[label, right, pos=0.45] {$t=2$: $\mathbf{A}\Delta_{0}$} (p0);
        \draw[data] (home) to[bend right=8] node[label, left, pos=0.45] {$t=2$: $\mathbf{A}\Delta_{1}$} (p1);
        \draw[data] (p0) to[bend left=22] node[label, left, pos=0.5] {$t=3$: $(\mathbf{A}\Delta_{0})(\Delta_{0}\mathbf{A})$} (home);
        \draw[data] (p1) to[bend right=22] node[label, right, pos=0.5] {$t=3$: $(\mathbf{A}\Delta_{1})(\Delta_{1}\mathbf{A})$} (home);
    \end{tikzpicture}
\end{equation*}
```

```mtron_pre
[MAXOUTPUT 5]{[marko=>lop],[marko=>vadas],[marko=>josh],[josh=>ripple],[josh=>lop],[peter=>lop]}.to?rec{*}<=rec{*}(m)
*m * *g.sum()
*m * *g.sum().explain()>>format
```

A stream times the graph's read is this placement, and no partition is written. The planner routes each edge by its
head, `rshift()`, through the route's own call. That call places the head where it places the head's row, just as
`hash` places a uri by its name. Each place joins the edges it is sent with the rows it owns, so an edge answers there
what it answers at home. An edge whose head has no row (here every edge into software) joins nothing where it lands. Home keys
every edge and receives every lane's answer, so home is the shuffle at every step. Every edge crosses the wire twice:
out to the place that owns its head, and back as walks.

## The shuffle between places

Capped with `;`, a step's walks stay at the places that answer them, and the next step starts where they are. A walk is
extended at its last vertex, so the place that extends it is the owner of its end. A route, in contrast, places a walk
by its start. The converse exchanges the two. A rec's span $\{-1\}$ reverses each of its walks and keys it by the
vertex it ends at, so a walk with several ends becomes one walk per end:

```mtron_pre
[marko=>{josh=>lop,josh=>ripple}]{-1}
```

The product reverses with it:

$$
(\mathbf{W}\mathbf{A})^{\top} = \mathbf{A}^{\top}\,\mathbf{W}^{\top}
= \sum_{p} (\Delta_{p}\mathbf{A})^{\top}\,(\Delta_{p}\mathbf{W}^{\top}).
$$

This is the third split once more, with each term at the place that holds both of its factors.
$(\Delta_{p}\mathbf{A})^{\top}$ is the converse of $p$'s own rows, and $\Delta_{p}\mathbf{W}^{\top}$ is the reversed
walks that end at $p$'s vertices. Each place joins the two and sends the longer walks to the places that own their new
ends, place to place. Home starts each step and reads the end.

```tikzd fig=fig-06 alt="figure 6"
% the shuffle between places: each place sends the walks it extends, reversed and keyed by their last vertex, into its
% own part of that vertex's owner's inbox, and home only starts a step and reads the end
\begin{equation*}
    \definecolor{lanecolor}{RGB}{122,37,24}%
    \begin{tikzpicture}[
        place/.style={draw, rounded corners=2pt, thick, font=\small\ttfamily, inner sep=1.5pt},
        held/.style={font=\scriptsize\ttfamily, align=center},
        data/.style={very thick, ->, >=stealth, color=lanecolor},
        code/.style={thin, ->, >=stealth, dashed},
        label/.style={font=\scriptsize, align=center, fill=white, fill opacity=0, text opacity=1},
        note/.style={font=\small}
    ]
        \node[place] (home) at (4, 2.6) {local};
        \node[place] (p0) at (0, 0) {//0};
        \node[place] (p1) at (8, 0) {//1};
        \draw[code] (home) to[out=60, in=120, looseness=7] node[label, above] {code, $t=3$} (home);
        \node[held] at (0, -0.95) {$\Delta_{0}\mathbf{A}$\\josh$\Rightarrow$\{lop,ripple\}\\peter$\Rightarrow$lop};
        \node[held] at (8, -0.8) {$\Delta_{1}\mathbf{A}$\\marko$\Rightarrow$\{lop,josh,vadas\}};
        \draw[code] (home) to[bend left=12] node[label, right, pos=0.45] {code, $t=1$} (p0);
        \draw[code] (home) to[bend right=12] node[label, left, pos=0.45] {code, $t=1$} (p1);
        \draw[data, dashed] (p0) to[bend left=10] node[label, above] {$t=2$: walks ending at //1's vertices} (p1);
        \draw[data, dashed] (p1) to[bend left=10] node[label, below] {$t=2$: walks ending at //0's vertices} (p0);
        \draw[data] (p0) to[bend left=24] node[label, left, pos=0.5] {$t=3$: the end} (home);
        \draw[data] (p1) to[bend right=24] node[label, right, pos=0.5] {$t=3$: the end} (home);
    \end{tikzpicture}
\end{equation*}
```

A step is one stage of two steps, as in message passing. A place drains its inbox (the walks the other places sent it)
and sends what it computes into the inboxes of the places that own the new ends. Each walk is written below its new end
and the vertex that sent it, the vertex whose row extended it. A sender vertex is extended only at the place that owns
it, so no two places write one address. The walks two places send to one end land side by side under it. Read back, a
step's inbox is its reversed walks, $\mathbf{W}^{\top}$, keyed by their ends and then by their senders.

In mtron, the inboxes are the space below `/i`, with a walk at `/i/<step>/<end>/<sender>` placed by its end (`/i/+`).
Every place boots the same memspace, and home mounts it too. A rec written at an address that ends in `/` is laid out
below it, a merge. Each key is written at its own address, and what the rec does not name is kept. A write at the
address itself, by contrast, replaces it. Home writes the walks of $\mathbf{C}$ (the looping graph of the powers above),
reversed, into the first inbox. A step is then the plain product of the rows' converse with the inbox, and no branch is
written. The converse keys each of a place's rows by its tail (a vertex the place owns), and the inbox is hashed over
the same places. The planner therefore runs each place's converse against its own part of the inbox. Capped with `;`,
each place writes the longer walks into the next inbox, below their new ends, and no walk comes home:

```mtron_pre
memspace::[pattern=>/i/#,route=>[/i/+=>hash(<//{0,1}/i/+>)]]@~::mem/space/i
*/data/c.conv().to(</i/w1/>)
*/data/c.conv() * */i/w1.explain()>>format
*/data/c.conv() * */i/w1.to(</i/w2/>);
*//0/i/w2
*//1/i/w2
*/i/w2.conv()
*looped * *looped
```

Read and reversed back, the inbox is $\mathbf{C}^{(2)}$, the square home computes from `looped`. The shuffle is the
third split without home in the middle. A walk crosses the wire once per step, from the place that extends it to the
place that owns its new end. Home sends each step its code and reads the end.

The address is, in effect, the protocol. A walk travels in no envelope, and no routing, matching, or mailbox system is
bolted on beside the language. Each part of a walk's address is matched by what a place already has: a name in its
prefix table, a space's pattern, a route's hash, its own store. That is the fURI machinery every read and every write in
metatron goes through, so a walk finds its place by pure uri reference. Figure 7 takes apart the address of one walk
from the run above, the walk that `//0` writes into marko's inbox at step `w2` as marko's place reads it. `//1` is the
place (a name every place's prefix table holds), `/i` is the space whose pattern covers the path (the inbox), and `w2`
is the step (an inbox per step). Then `marko` is the end (which the route hashes to the place that owns marko's row),
and `ripple` is the sender (the vertex whose row extended the walk, which only its own place, `//0`, writes below).
Finally, `?hop=0` is the placed mark (which the place serves from its own store, keeping what hashes to it). The value
is the walk itself, reversed: what is left of it past its sender.

```tikzd fig=fig-07 alt="figure 7"
% a uri's parts on a place: the walk //0 sends into marko's inbox at step 2, its address read part by part, and what of
% the place each part latches on to: the place's name in the prefix table, the space whose pattern covers the path, the
% inbox of the step, the route's hash of the end, which names the place that owns the end's row, the route's hash of the
% sender, which names the one place that writes the sender's key below the end, and the placed mark, which the place
% serves from its own store
\begin{equation*}
    \definecolor{lanecolor}{RGB}{122,37,24}%
    \begin{tikzpicture}[
        box/.style={draw, rounded corners=3pt, thick},
        part/.style={draw, rounded corners=2pt, font=\scriptsize\ttfamily, align=left, inner sep=3pt, anchor=north west},
        slot/.style={draw, font=\scriptsize\ttfamily, align=left, inner sep=2.5pt, anchor=north west},
        stepname/.style={font=\scriptsize\ttfamily, anchor=south west},
        cell/.style={draw, font=\small\ttfamily, inner sep=3pt, minimum height=6mm, minimum width=1.55cm, anchor=west},
        role/.style={font=\scriptsize, align=center, anchor=north},
        head/.style={font=\scriptsize, align=left, anchor=north west},
        latch/.style={thick, ->, >=stealth, color=lanecolor}
    ]
        % the place //1 and what it exposes
        \draw[box] (0, 2.9) rectangle (16.4, 7.3);
        \node[font=\small\ttfamily, anchor=north west] at (0.15, 7.25) {//1};
        \node[font=\scriptsize, anchor=north east] at (16.25, 7.22) {a place, and what it exposes};
        \node[part, text width=3.35cm] (names) at (0.25, 6.6) {names\\//0 $\Rightarrow$ ws://localhost:1111\\//1 $\Rightarrow$ ws://localhost:1112};
        \draw[rounded corners=2pt] (3.85, 3.2) rectangle (8.6, 6.6);
        \node[head] at (3.9, 6.57) {\texttt{/i/\#}, the inbox:\\a step's walks, by end, sender};
        \draw (4.0, 3.35) rectangle (5.45, 5.75);
        \node[stepname] (w1) at (4.05, 3.38) {w1};
        \node[slot, text width=1.2cm] at (4.07, 5.67) {marko $\Rightarrow$\\ripple};
        \draw (5.6, 3.35) rectangle (8.45, 5.75);
        \node[stepname] (w2) at (5.65, 3.38) {w2};
        \node[slot, text width=2.55cm] (sender) at (5.67, 5.67) {marko\\ripple $\Rightarrow$ josh};
        \node[part, text width=3.6cm] (data) at (8.85, 6.6) {/data/\#, its rows\\c/marko $\Rightarrow$ \{lop,josh,vadas\}};
        \node[part, text width=3.6cm] (routes) at (8.85, 5.45) {routes\\/data/+ $\Rightarrow$ hash(<//\{0,1\}>)\\/i/+ $\quad\;\;\Rightarrow$ hash(<//\{0,1\}>)\\hash(marko) = //1,\\\ \ the end's place\\hash(ripple) = //0,\\\ \ its only writer};
        \node[part, text width=3.2cm] (share) at (12.95, 6.6) {?hop=0, its share\\read from its own store,\\keeping what hashes here};
        % the walk's address, read part by part
        \draw[box] (1.2, 0) rectangle (15.4, 1.95);
        \node[font=\scriptsize, anchor=south west] at (1.3, 0.08) {the walk //0 writes into marko's inbox at step w2: its address, part by part, and its value};
        \node[cell] (c1) at (2.0, 1.35) {//1};
        \node[cell] (c2) at (c1.east) {/i};
        \node[cell] (c3) at (c2.east) {/w2};
        \node[cell] (c4) at (c3.east) {/marko};
        \node[cell] (c5) at (c4.east) {/ripple};
        \node[cell] (c6) at (c5.east) {?hop=0};
        \node[font=\small, anchor=west] (to) at ([xshift=4pt]c6.east) {$\Rightarrow$};
        \node[cell, minimum width=0pt] (v) at ([xshift=4pt]to.east) {josh};
        \node[role] at (c1.south) {place};
        \node[role] at (c2.south) {space};
        \node[role] at (c3.south) {step};
        \node[role] at (c4.south) {end};
        \node[role] at (c5.south) {sender};
        \node[role] at (c6.south) {placed};
        \node[role] at (v.south) {the walk, reversed};
        % each part latches on to the place
        \draw[latch] (c1.north) to[out=90, in=-90] (names.south);
        \draw[latch] (c2.north) to[out=90, in=-90] (4.33, 3.2);
        \draw[latch] (c3.north) to[out=90, in=-90] (w2.south);
        \draw[latch] (c4.north) to[out=75, in=-90] ([xshift=-1.4cm]routes.south);
        \draw[latch] (c5.north) to[out=80, in=-90] ([xshift=-0.4cm]routes.south);
        \draw[latch] (c6.north) to[out=70, in=-90] (share.south);
    \end{tikzpicture}
\end{equation*}
```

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

and each split above holds of the bags as it holds of the walks. A place answers one arrow per pair of ends, counted
(rather than one walk per path), so walks that meet are summed where they meet, before they cross the wire. The product
$\mathbf{A}\,\mathbf{A}\,\mathbf{A}^{\top}$ walks from marko to josh twice, through lop and through ripple. marko's
place therefore answers one arrow counted twice, $\{2\}(\texttt{marko} \Rightarrow \texttt{josh})$. The arrow crosses
the wire with its count, and with the tag of the trip that asked for it on its last end.

The bag is placed as the graph was. Written below `/data`, each arrow is kept at the place its tail hashes to, as each
row was kept at the place its key hashes to. The plain product is the row split once more, with no branch written: each
place multiplies its own arrows by the bag and the bag's converse, read by their address:

```mtron_pre
[NO_OUTPUT]{marko=>lop,marko=>josh,marko=>vadas,josh=>lop,josh=>ripple,peter=>lop}.to?rel{*}<=rel{*}(modernR)
[NO_OUTPUT]*modernR.to?rel{*}<=rel{*}(/data/k)
*//0/data/k
*//1/data/k
*/data/k.mult(*/data/k).mult(*/data/k.conv())
*/data/k.mult(*/data/k).mult(*/data/k.conv()).explain()>>format
*modernR.mult(*modernR).mult(*modernR.conv())
```

Place 1 answers marko's row of the count matrix, with the arrow to josh counted twice, and place 0's rows have no walks
of length three. The rows are the counts home computes from the whole bag.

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
