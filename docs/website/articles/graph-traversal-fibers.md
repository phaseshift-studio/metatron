---
name: Graph Traversal Fibers
description: A graph whose vertices hold graphs. One multiplication carries a traversal of the outer graph and traversals of the inner graphs, which never meet, and the outer graph can steer the inner ones without crossing into them.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend]

**DRAFT**: This article is a scaffold. As of December 16, 2026, its sections are outlined and none is written. The
first part is purely symbolic: outer vertices are $p$, $q$ and $r$, and inner vertices are $x$, $y$ and $z$. The last
part gives the symbols names, people whose inner graphs make the graph between them. Each mtron block is a live proof,
checked on a running metatron; the prose around it is to be written.

# Introduction

[To be written: a graph whose vertices hold graphs, where composition on the outer graph yields composition in the
inner graphs. The structure has two representations, nested and flat, and paths move between them without loss. One
multiplication propagates two traversals that never meet, and the outer graph can steer the inner graphs without
either traversal crossing into the other. The article opens with kernels, a few characters of algebra that unfold into
whole graphs, and the span and point of an instruction as the walk length and the count, then builds the nested graph
from the products they compose with, and ends on people whose inner graphs make the graph between them.]

# Kernels

[To be written: a kernel is a short expression whose powers unfold into a graph. The span of an instruction is a power,
a range of spans a sum of powers, and the point a count, so a kernel's graph and its walk counts come from one
expression. Seeds: the powers of an $n$-cycle sum to the complete relation, $C + C^{2} + \cdots + C^{n} = J$; the
powers of $\begin{bmatrix}1 & 1 \\ 1 & 0\end{bmatrix}$ count walks by Fibonacci numbers, $A^{k} =
\begin{bmatrix}F_{k+1} & F_{k} \\ F_{k} & F_{k-1}\end{bmatrix}$; the words of length at most $n$ over $\{l, r\}$ are
the vertices of a binary tree, each pointing to the sum of its children; a counter names the next vertex; and a graph
that adds itself as a vertex grows by its own snapshots.]

```mtron
mtron> {p=>q,q=>r,r=>p}.{0,2}mult({p=>q,q=>r,r=>p})
==>p=>q
==>p=>r
==>p=>p
==>q=>r
==>q=>p
==>q=>q
==>r=>p
==>r=>q
==>r=>r
mtron> {p=>p,p=>q,q=>p}.{5}mult({p=>p,p=>q,q=>p})
==>{13}(p=>p)
==>{8}(p=>q)
==>{8}(q=>p)
==>{5}(q=>q)
mtron> <{l,r}>{0,1}.-<.-<[_ => _ * <{l,r}>].sum?rec<=rec{*}()
==>[<>=><{l,r}>,l=><l/{l,r}>,r=><r/{l,r}>]
mtron> [0=>1].{3}plus(-<[>>.count() => >>.count()+1])
==>[0=>1,1=>2,2=>3,3=>4]
mtron> [p=>q].{0,3}plus(-<[_ => >>]).sum?rec<=rec{*}()
==>[p=>{4}q,
    [p=>q]=>{3}q,
    [p=>q,[p=>q]=>q]=>{4}q,
    [p=>q,[p=>q]=>q,[p=>q,[p=>q]=>q]=>{2}q]=>{4}q]
```
![The powers of the 3-cycle C on p, q and r. C is the cycle, C squared the cycle reversed, and C cubed a loop at each vertex. Their sum is every arrow among p, q and r, loops included: the complete relation J.](images/graph-traversal-fibers/fig-01.svg)

[To be written: a rec multiplies by the walk join, which keeps the middle, so the powers of a rec are the trie of its
walks, $[p \Rightarrow q, q \Rightarrow r] \cdot [p \Rightarrow q, q \Rightarrow r] = [p \Rightarrow q \Rightarrow r]$,
and a stream of rels multiplies by composition, which keeps the ends and counts the walks between them.]

```mtron
mtron> [p=>q,q=>r] * [p=>q,q=>r]
==>[p=>[q=>r]]
mtron> [p=>p,p=>q,q=>p].{3}mult([p=>p,p=>q,q=>p])
==>[p=>[
     p=>[p=>[p=>{p,q},q=>p],q=>[p=>{p,q}]],
     q=>[p=>[p=>{p,q},q=>p]]],
    q=>[p=>[p=>[p=>{p,q},q=>p],q=>[p=>{p,q}]]]]
```
# Span and Point

[To be written: the span and point coefficient algebra on graphs [[10]](#references). A range of spans is the sum of
the powers, $G^{m} + \cdots + G^{n}$, so a closure is one call; the point counts the walks, two from $p$ to $r$ in
$\{p \Rightarrow q, p \Rightarrow r, q \Rightarrow r\}$; the converse reverses every arrow; a negative point deletes an
arrow, $x + (-1)x = 0$; and the integers acting by rotation give a word's orbit, its point the stabilizer, so that the
stream count times the point is the order of the group for every orbit, and folding each orbit into one value counts
necklaces without dividing (Burnside).]

```mtron
mtron> {p=>q,p=>r,q=>r}.{0,1}mult({p=>q,p=>r,q=>r})
==>p=>q
==>{2}(p=>r)
==>q=>r
mtron> {p=>q,q=>r}.conv()
==>q=>p
==>r=>q
mtron> [p=>q,q=>r] + [q=>{-1}r]
==>[p=>q]
mtron> x/y/x/y.{0,3}rot(1)
==>{2}x/y/x/y
==>{2}y/x/y/x
mtron> <{x,y}>{4}.-<.inst(){ *lhs.{0,3}rot(1).sum?uri<=uri{*}() }.dedup().count()
==>6
```
![G has the arrows p to q, q to r and p to r. Its square is the one arrow p to r, standing for the walk through q, drawn dashed. Their sum has p to q, q to r, and p to r with the point {2}, one for each walk from p to r.](images/graph-traversal-fibers/fig-02.svg)

# Meeting and Never Meeting

[To be written: composition along one graph and composition across two graphs are both tensor products, over
different rings. Along a graph, arrows must meet, $(a \Rightarrow b)(b \Rightarrow c) = a \Rightarrow c$ and
$(a \Rightarrow b)(c \Rightarrow d) = 0$: the tensor balanced over the vertices, the walk tensor of
[[2]](#references). Across two graphs nothing is shared: the tensor over $\mathbb{Z}$, which pairs any two arrows,
$(u \Rightarrow u') \otimes (v \Rightarrow v') = u v \Rightarrow u' v'$, the pair written as a path. In mtron an
instruction written inline holds the outer value as `*lhs` while an inner split walks the other graph, so the two
traversals keep their own variables, and $(G \otimes H)^{2} = G^{2} \otimes H^{2}$ is checked directly.]

```mtron
mtron> (p=>q) * (q=>r)
==>p=>r
mtron> (p=>q) * (x=>y)
mtron> {x=>y,y=>z}.inst(){ {p=>q,q=>r}.-<(dom().mult(*lhs.dom()) => rng().mult(*lhs.rng())) }
==>p/x=>q/y
==>q/x=>r/y
==>p/y=>q/z
==>q/y=>r/z
mtron> {x=>y,y=>z}.mult({x=>y,y=>z}).inst(){ {p=>q,q=>r}.mult({p=>q,q=>r}).-<(dom().mult(*lhs.dom()) => rng().mult(*lhs.rng())) }
==>p/x=>r/z
```
![Left, p to q and q to r meet at q and compose to p to r. Middle, p to q and x to y never meet and compose to 0. Right, the tensor of the chains p, q, r and x, y, z, the factors along the top and the left: nine pair vertices, p/x to r/z, and four diagonal arrows, p/x to q/y, q/x to r/y, p/y to q/z and q/y to r/z.](images/graph-traversal-fibers/fig-03.svg)

# Nesting

[To be written: an outer arrow holds an inner graph as its coefficient, $\{B\}(u \Rightarrow u')$, so composition on
the outer graph multiplies the inner graphs, $\{B\}(u \Rightarrow u') \cdot \{B'\}(u' \Rightarrow u'') =
\{BB'\}(u \Rightarrow u'')$. A graph held by a vertex moves onto its out-arrows. Seed: the flattening
$\kappa : (u \Rightarrow u') \otimes (v \Rightarrow v') \mapsto [u,v] \Rightarrow [u',v']$ is a ring isomorphism
from the nested graph to the flat one. A coefficient that is itself an element of a ring with a finite basis is a sum
over basis objects, $(2 + 3i)x = 2(x/1) + 3(x/i)$, and the ring acts by relations on the basis (its regular
representation), so composition does the arithmetic and a coefficient never nests. Open: the pair as the lst $[u,v]$ or
the path $u/v$ (a path is no faithful pair once a vertex has two segments, $(a/b)\,c = a\,(b/c)$); $\kappa$ and its
inverse as instructions; the cascade's flattening, `[a=>[b=>c,d=>e]]>|`, which writes a pair as a word.]

```mtron
mtron> {{2}(s=>x/1),{3}(s=>x/i)}.mult({(x/1=>x/i),{-1}(x/i=>x/1)})
==>{2}(s=>x/i)
==>{-3}(s=>x/1)
mtron> {(s=>x/1)}.{4}mult({(x/1=>x/i),{-1}(x/i=>x/1)})
==>s=>x/1
```
![Left, s points to the basis object x/1 with the point {2} and to x/i with {3}: the number 2 + 3i. Then I sends x/1 to x/i, and x/i to x/1 with {-1}. Their composite points s to x/1 with {-3} and to x/i with {2}: the number -3 + 2i. Right, four steps of I carry x/1 to x/i, to {-1}x/1, to {-1}x/i and back to x/1: i to the fourth is 1.](images/graph-traversal-fibers/fig-04.svg)

# Parallel Traversals

[To be written: the interchange law, the commuting of the outer and inner factors, the interleaved product, and the
tensor product as the universal algebra in which the two commute. Seeds:
$(A \otimes B)(C \otimes D) = AC \otimes BD$, so $(A \otimes B)^{k} = A^{k} \otimes B^{k}$;
$(A \otimes 1)(1 \otimes B) = A \otimes B = (1 \otimes B)(A \otimes 1)$; and
$(A \otimes 1 + 1 \otimes B)^{k} = \sum_{j} \binom{k}{j} A^{j} \otimes B^{k-j}$. The box product's generator
$A \otimes 1 + 1 \otimes B$ moves one coordinate a step; its walks are the shuffles of a walk in each factor, each
keeping its own order, $\binom{j+k}{j}$ of them for walks of $j$ and $k$ steps, and two arrows shuffle into the two
ways around a square, whose ends are $2 (A \otimes B)$, the middle term of the expansion. Shuffle on rels is
associative and commutes only up to the swap of the pair's coordinates, and its one is the walk of no step at the
vertex ring's one, a unit parametric in its operand [[11]](#references).]

```mtron
mtron> (p=>q).shuffle((x=>y))
==>p/x=>(q/x=>q/y)
==>p/x=>(p/y=>q/y)
mtron> (p=>q=>r).shuffle((x=>y)).count()
==>3
mtron> {p=>q,q=>r}.shuffle({x=>y,y=>z})
==>p/x=>(q/x=>q/y)
==>p/x=>(p/y=>q/y)
==>p/y=>(q/y=>q/z)
==>p/y=>(p/z=>q/z)
==>q/x=>(r/x=>r/y)
==>q/x=>(q/y=>r/y)
==>q/y=>(r/y=>r/z)
==>q/y=>(q/z=>r/z)
mtron> {[p,x]=>[q,y],[p,y]=>[q,z],[q,x]=>[r,y],[q,y]=>[r,z]}.to?rel{*}<=rel{*}(m)
==>[p,x]=>[q,y]
==>[p,y]=>[q,z]
==>[q,x]=>[r,y]
==>[q,y]=>[r,z]
mtron> *m * *m
==>[p,x]=>[r,z]
```
![Left, the two walks of (p=>q).shuffle((x=>y)) around the square of p/x, q/x, p/y and q/y: across then down, and down then across. Both end at q/y, so their ends are {2}(p/x=>q/y). Right, three lattices with columns p, q and r and rows x and y, each holding one walk of (p=>q=>r).shuffle((x=>y)): the inner step taken last, second or first.](images/graph-traversal-fibers/fig-05.svg)

# Control

[To be written: a nested graph that is no pure tensor. Each outer arrow $e$ holds its own inner graph,
$M = \sum_{e} e \otimes B_{e}$, so an outer walk $e_{1} \cdots e_{k}$ chooses the inner product
$B_{e_{1}} \cdots B_{e_{k}}$, and an outer cycle returns the inner state transformed. The inner graph can steer the
outer one instead, $\sum_{j} A_{j} \otimes (j \Rightarrow j')$.]

```mtron
mtron> {x=>y,y=>z,z=>x}.inst(){ (p=>q).-<(dom().mult(*lhs.dom()) => rng().mult(*lhs.rng())) }
==>p/x=>q/y
==>p/y=>q/z
==>p/z=>q/x
mtron> {x=>y,y=>z,z=>x}.inst(){ (p=>q).-<(dom().mult(*lhs.dom()) => rng().mult(*lhs.rng())) }.mult({x=>y,y=>x,z=>z}.inst(){ (q=>p).-<(dom().mult(*lhs.dom()) => rng().mult(*lhs.rng())) })
==>p/x=>p/x
==>p/y=>p/z
==>p/z=>p/y
mtron> {x=>y,y=>z,z=>x}.mult({x=>y,y=>x,z=>z})
==>x=>x
==>y=>z
==>z=>y
```
![Left, the outer cycle p to q and back. The arrow p to q holds the inner graph B1 = {x=>y,y=>z,z=>x}, and q to p holds B2 = {x=>y,y=>x,z=>z}. Middle, both arrows flat over the pairs: p/x to q/y, p/y to q/z and p/z to q/x, then q/x to p/y, q/y to p/x and q/z to p/z. Right, their product, once around the cycle: p/x to itself, and p/y and p/z exchanged.](images/graph-traversal-fibers/fig-06.svg)

# Fibers

[To be written: the flat graph projects onto the outer graph, $(u, v) \mapsto u$, and the fiber over each outer vertex
is its inner graph. Seed: inner steps $D$ and outer transports $T$ commute exactly when
$G_{u} F_{e} = F_{e} G_{u'}$ for every outer arrow $e : u \rightarrow u'$, and then
$(D + T)^{k} = \sum_{j} \binom{k}{j} D^{j} T^{k-j}$. Functional transports make the projection a fibration of
graphs [[5]](#references), and a transport that merges vertices with the same future is bulking. A group acting on the
vertices projects onto its orbits the same way: rotation folds the four steps of $\mathbb{Z}_{4}$ onto the two-step
orbit of $x/y/x/y$, each fiber two steps, its stabilizer.]

```mtron
mtron> x/y/x/y.{0,3}rot(1)-<(_ => _.rot(1))
==>{2}(x/y/x/y=>y/x/y/x)
==>{2}(y/x/y/x=>x/y/x/y)
```
![Left, the four steps 0, 1, 2 and 3 of x/y/x/y.{0,3}rot(1), each arrow one more rot(1), in two dashed fibers: the steps 0 and 2, and the steps 1 and 3. Right, the orbit they project onto: the steps 0 and 2 onto x/y/x/y, the steps 1 and 3 onto y/x/y/x, and the orbit's two arrows, each with the point {2}.](images/graph-traversal-fibers/fig-07.svg)

## Fibered Recs

[To be written: metatron's fibered rec, a bundle and the fibers its declaration lifts out of it. A slot is a bracket
entry, $\{point\}slot\{span\}$: its span walks the slot's words a power at a time, so `tree[{left,right}{+}]` reads
every node of a binary tree, a range is the sum of its powers, a negative span climbs to the holder the bundle was read
from, and a call lifts at every place the span reaches, each place answering on what the bundle held there. The span is
a traversal pattern and the call the instruction applied at each node it reaches.]

```mtron
mtron> tree -> rec[{left,right}{+}]::T@tree
==>rec[{left,right}{+}]::T@tree
mtron> oak -> tree::[val=>1,left=>[val=>2,left=>[val=>4],right=>[val=>5]],right=>[val=>3,right=>[val=>6]]]@oak
==>tree::[val=>1,
          left=>[val=>2,left=>[val=>4],right=>[val=>5]],
          right=>[val=>3,right=>[val=>6]]]@oak
mtron> *oak>>val
       *oak.as(tree[{left,right}{2}]::T)>>val
==>{6}1
==>{6}4
==>{6}5
==>{6}6
mtron> cell -> rec::T[?[val=>int::T]]@cell
==>rec::T[?[val=>int::T]]@cell
mtron> |inst?cell<=cell(){ >>= [val=>plus(100)] }@grow
==>inst?cell<=cell(){update([val=>plus(100)])}
mtron> *oak.as(tree[{left,right}{1,2}]::T).grow()
==>tree[{left,right}{1,2}]::[
    val=>1,
    left=>[
     val=>102,
     left=>[val=>104],
     right=>[val=>105]],
    right=>[val=>103,right=>[val=>106]]]
```
![Left, the tree oak. The bundle, its root, holds val 1; its left child holds 2, with children 4 and 5; its right child holds 3, with a right child 6. The places of tree[{left,right}{1,2}], every node below the root, are ringed. Right, after grow(): the root still holds 1, and the places hold 102, 103, 104, 105 and 106.](images/graph-traversal-fibers/fig-08.svg)

# People

[To be written: the symbols get names. Each person holds an inner graph, their tastes, and the graph between people is
made from the inner graphs, the inner steering the outer (Control). The theme is a placeholder.]

## The Graph Between People

[To be written: a person likes topics, $L = \sum (person \Rightarrow topic)$, and $L L^{\top}$ relates two people by the
topics they share, each arrow counted by how many, a person related to itself by how many it likes. One composition
makes the whole friend graph.]

```mtron
mtron> {ana=>jazz,ana=>bebop,bo=>bebop,bo=>rock,cy=>rock,cy=>jazz}.mult({ana=>jazz,ana=>bebop,bo=>bebop,bo=>rock,cy=>rock,cy=>jazz}.conv())
==>{2}(ana=>ana)
==>ana=>cy
==>ana=>bo
==>bo=>ana
==>{2}(bo=>bo)
==>bo=>cy
==>cy=>bo
==>{2}(cy=>cy)
==>cy=>ana
```
![Left, L sends ana to jazz and bebop, bo to bebop and rock, and cy to rock and jazz, and its converse sends each topic back to the people who like it. Right, L times its converse: ana, bo and cy each related to the other two, once for the one topic they share, and each to themselves with the point {2}.](images/graph-traversal-fibers/fig-09.svg)

## Shared Walks

[To be written: a person's tastes are a graph, not a set (jazz to bebop to a player), and two people are as close as
the walks their inner graphs share. The walks two graphs share are the walks of their tensor product along the
diagonal, and on graphs over the same named vertices, their arrows of point one, the diagonal is the meet
$G \sqcap H$, the arrows both hold. Summing its walks over lengths,
$\sum_{k} \lambda^{k}\, \mathbf{1}^{\top} (G \sqcap H)^{k}\, \mathbf{1}$, is the random-walk graph kernel
[[12, 13]](#references): Meeting and Never Meeting, a range of spans, and counting points at once. Each shared walk
maps to one copy of the arrow between the two people, so the arrow's point is their closeness, and every pair at once
is the kernel's matrix, a person related to themselves by their own walks, as $L L^{\top}$ relates a person to
themselves by their own topics.]

```mtron
mtron> {jazz=>bebop,bebop=>coltrane,jazz=>swing}.to?<=rel{*}(ana)
==>jazz=>bebop
==>bebop=>coltrane
==>jazz=>swing
mtron> {jazz=>bebop,bebop=>coltrane,bebop=>parker}.to?<=rel{*}(bo)
==>jazz=>bebop
==>bebop=>coltrane
==>bebop=>parker
mtron> {rock=>punk,jazz=>swing,swing=>basie}.to?<=rel{*}(cy)
==>rock=>punk
==>jazz=>swing
==>swing=>basie
mtron> *ana.meet(*bo)
==>jazz=>bebop
==>bebop=>coltrane
mtron> *ana.meet(*bo).{0,1}mult(*ana.meet(*bo))
==>jazz=>bebop
==>jazz=>coltrane
==>bebop=>coltrane
mtron> *ana.meet(*bo).{0,1}mult(*ana.meet(*bo)).map((ana=>bo))
==>{3}(ana=>bo)
mtron> {ana,bo,cy}.inst(){ {ana,bo,cy}.-<(*lhs => _) }.inst(){ from(*lhs.dom()).meet(from(*lhs.rng())).{0,1}mult(from(*lhs.dom()).meet(from(*lhs.rng()))).map(*lhs) }
==>{4}(ana=>ana)
==>{3}(ana=>bo)
==>ana=>cy
==>{3}(bo=>ana)
==>{5}(bo=>bo)
==>cy=>ana
==>{4}(cy=>cy)
```
![Left, ana's tastes over bo's. Jazz to bebop and bebop to coltrane, which both hold, are the meet; jazz to swing is ana's alone and bebop to parker is bo's alone. Middle, the meet's three walks, jazz to bebop, bebop to coltrane and jazz to coltrane, so the arrow from ana to bo has the point {3}. Right, every pair at once: ana and bo at {3} each way, ana and cy at one each way, nothing between bo and cy, and each person to themselves, ana at {4}, bo at {5} and cy at {4}.](images/graph-traversal-fibers/fig-10.svg)

## Friends of Friends

[To be written: spans over the friend graph, $F + F^{2}$, its points multiplying along the way, so a friend of a friend
is reached with the product of the two closenesses: bo and cy share no walk, yet reach each other through ana at
$3 \cdot 1 = 3$. The friend graph drops the loops, a person being no friend of themselves (`?!=*lhs`). A walk through
a friend forgets the friend by the mask that deletes the middle vertex, and that select is composition.]

```mtron
mtron> {ana,bo,cy}.inst(){ {ana,bo,cy}?!=*lhs.-<(*lhs => _) }.inst(){ from(*lhs.dom()).meet(from(*lhs.rng())).{0,1}mult(from(*lhs.dom()).meet(from(*lhs.rng()))).map(*lhs) }.to?<=rel{*}(f)
==>{3}(ana=>bo)
==>ana=>cy
==>{3}(bo=>ana)
==>cy=>ana
mtron> *f.{0,1}mult(*f)
==>{3}(ana=>bo)
==>{10}(ana=>ana)
==>ana=>cy
==>{3}(bo=>ana)
==>{9}(bo=>bo)
==>{3}(bo=>cy)
==>cy=>ana
==>{3}(cy=>bo)
==>cy=>cy
mtron> (bo=>ana=>cy).select([_,<>,_])
==>bo=>cy
```
![Left, the friend graph F: ana and bo at {3} each way, and ana and cy at one each way. Middle, F plus its square: the same arrows, and what the square adds, bo and cy reaching each other through ana at {3}, and each person back to themselves, ana at {10}, bo at {9} and cy once. Right, the walk bo to ana to cy, and below it, with the friend in the middle deleted by the mask, bo to cy.](images/graph-traversal-fibers/fig-11.svg)

## A Change of Taste

[To be written: a call lifted into every person's inner graph, along a span, reshapes the friend graph that the inner
graphs make: the inner steering the outer, and the fibered rec as the bundle of a person and their tastes.]

# Open

- The pair: the lst $[u,v]$ or the path $u/v$ (Nesting).
- A rel between instructions composing as its graph, $(x \Rightarrow y)(1 \Rightarrow b) = x \Rightarrow b(y)$
  [[11]](#references), which would make the tensor $(A \sqcup\!\sqcup\, 1)(1 \sqcup\!\sqcup\, B)$.
- From the earlier outline, for this article or another: regular path queries [[6]](#references) by the derivative of a
  path language; the traversal machine [[3]](#references); control flow and data flow [[7]](#references); timetables
  [[8]](#references); multilayer networks [[9]](#references).

# Conclusion

**NOTES**:

- [To be written.]

# References

1. Rodriguez, M.A., "[Stream Ring Theory](./stream-ring-theory.md)," S/V Red Herring's Ship's Log: Chronicles in the Sea
   of Cortez, pages 10–40, Mulegé, Baja California Sur, México, February 2019.
2. Rodriguez, M.A., Stynx, D.R., "[Graph Algebra](./graph-algebra.md)."
3. Rodriguez, M.A., Stynx, D.R., "[An M ⊗_R N Computing Machine](./tensor-product-computing-machine.md)."
4. Rodriguez, M.A., Stynx, D.R., "[Graph Traversal Rings](./graph-traversal-rings.md)."
5. Boldi, P., Vigna, S., "Fibrations of Graphs," Discrete Mathematics 243(1–3), pages 21–66, 2002.
6. Mendelzon, A.O., Wood, P.T., "Finding Regular Simple Paths in Graph Databases," SIAM Journal on Computing 24(6),
   pages 1235–1258, 1995.
7. Reps, T., Horwitz, S., Sagiv, M., "Precise Interprocedural Dataflow Analysis via Graph Reachability," Proceedings of
   the 22nd ACM Symposium on Principles of Programming Languages (POPL), pages 49–61, 1995.
8. Pyrga, E., Schulz, F., Wagner, D., Zaroliagis, C., "Efficient Models for Timetable Information in Public
   Transportation Systems," ACM Journal of Experimental Algorithmics 12, 2008.
9. Kivelä, M., Arenas, A., Barthelemy, M., Gleeson, J.P., Moreno, Y., Porter, M.A., "Multilayer Networks," Journal of
   Complex Networks 2(3), pages 203–271, 2014.
10. Rodriguez, M.A., Stynx, D.R.,
    "[A Span and Point Coefficient Algebra for Stream Rings](./span-and-point-coefficient-algebra.md)."
11. Rodriguez, M.A., Stynx, D.R., "[Parametric Identities in Ring Theory](./parametric-identities-in-ring-theory.md)."
12. Gärtner, T., Flach, P., Wrobel, S., "On Graph Kernels: Hardness Results and Efficient Alternatives," Learning Theory
    and Kernel Machines (COLT/Kernel 2003), Lecture Notes in Computer Science 2777, pages 129–143, Springer, 2003.
13. Vishwanathan, S.V.N., Schraudolph, N.N., Kondor, R., Borgwardt, K.M., "Graph Kernels," Journal of Machine Learning
    Research 11, pages 1201–1242, 2010.