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

```mtron_pre
{p=>q,q=>r,r=>p}.{0,2}mult({p=>q,q=>r,r=>p})
{p=>p,p=>q,q=>p}.{5}mult({p=>p,p=>q,q=>p})
<{l,r}>{0,1}.-<.-<[_ => _ * <{l,r}>].sum?rec<=rec{*}()
[0=>1].{3}plus(-<[>>.count() => >>.count()+1])
[p=>q].{0,3}plus(-<[_ => >>]).sum?rec<=rec{*}()
```

```tikzd fig=fig-01 alt="The powers of the 3-cycle C on p, q and r. C is the cycle, C squared the cycle reversed, and C cubed a loop at each vertex. Their sum is every arrow among p, q and r, loops included: the complete relation J."
\begin{equation*}
% THE POWERS OF A CYCLE FILL THE COMPLETE RELATION. The 3-cycle C, its square and its cube, each a sum of arrows, and
% their sum, every arrow among p, q and r: C + C^2 + C^3 = J, what {p=>q,q=>r,r=>p}.{0,2}mult({p=>q,q=>r,r=>p}) answers.
% The sum takes the accent.
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[x=1cm, y=1cm,
        v/.style={font=\small\ttfamily, inner sep=1.5pt},
        arr/.style={->, >=stealth, shorten >=1pt, shorten <=1pt},
        whole/.style={arr, color=lanecolor},
        lbl/.style={font=\small},
        sign/.style={font=\small}
    ]
        % C
        \node[v] (p1) at (0, 1.1) {p};
        \node[v] (q1) at (1, -0.6) {q};
        \node[v] (r1) at (-1, -0.6) {r};
        \draw[arr] (p1) -- (q1);
        \draw[arr] (q1) -- (r1);
        \draw[arr] (r1) -- (p1);
        \node[lbl] at (0, -1.5) {$C$};
        \node[sign] at (2.1, 0.2) {$+$};
        % C^2
        \node[v] (p2) at (4.2, 1.1) {p};
        \node[v] (q2) at (5.2, -0.6) {q};
        \node[v] (r2) at (3.2, -0.6) {r};
        \draw[arr] (p2) -- (r2);
        \draw[arr] (r2) -- (q2);
        \draw[arr] (q2) -- (p2);
        \node[lbl] at (4.2, -1.5) {$C^{2}$};
        \node[sign] at (6.3, 0.2) {$+$};
        % C^3
        \node[v] (p3) at (8.4, 1.1) {p};
        \node[v] (q3) at (9.4, -0.6) {q};
        \node[v] (r3) at (7.4, -0.6) {r};
        \draw[arr] (p3) to[loop above, looseness=8] (p3);
        \draw[arr] (q3) to[loop right, looseness=8] (q3);
        \draw[arr] (r3) to[loop left, looseness=8] (r3);
        \node[lbl] at (8.4, -1.5) {$C^{3}$};
        \node[sign] at (10.6, 0.2) {$=$};
        % the sum
        \node[v] (p4) at (12.9, 1.1) {p};
        \node[v] (q4) at (13.9, -0.6) {q};
        \node[v] (r4) at (11.9, -0.6) {r};
        \draw[whole] (p4) to[bend left=14] (q4);
        \draw[whole] (q4) to[bend left=14] (r4);
        \draw[whole] (r4) to[bend left=14] (p4);
        \draw[whole] (p4) to[bend left=14] (r4);
        \draw[whole] (r4) to[bend left=14] (q4);
        \draw[whole] (q4) to[bend left=14] (p4);
        \draw[whole] (p4) to[loop above, looseness=8] (p4);
        \draw[whole] (q4) to[loop right, looseness=8] (q4);
        \draw[whole] (r4) to[loop left, looseness=8] (r4);
        \node[lbl] at (12.9, -1.5) {$C + C^{2} + C^{3} = J$};
    \end{tikzpicture}
\end{equation*}
```

[To be written: a rec multiplies by the walk join, which keeps the middle, so the powers of a rec are the trie of its
walks, $[p \Rightarrow q, q \Rightarrow r] \cdot [p \Rightarrow q, q \Rightarrow r] = [p \Rightarrow q \Rightarrow r]$,
and a stream of rels multiplies by composition, which keeps the ends and counts the walks between them.]

```mtron_pre
[p=>q,q=>r] * [p=>q,q=>r]
[p=>p,p=>q,q=>p].{3}mult([p=>p,p=>q,q=>p])
```

# Span and Point

[To be written: the span and point coefficient algebra on graphs [[10]](#references). A range of spans is the sum of
the powers, $G^{m} + \cdots + G^{n}$, so a closure is one call; the point counts the walks, two from $p$ to $r$ in
$\{p \Rightarrow q, p \Rightarrow r, q \Rightarrow r\}$; the converse reverses every arrow; a negative point deletes an
arrow, $x + (-1)x = 0$; and the integers acting by rotation give a word's orbit, its point the stabilizer, so that the
stream count times the point is the order of the group for every orbit, and folding each orbit into one value counts
necklaces without dividing (Burnside).]

```mtron_pre
{p=>q,p=>r,q=>r}.{0,1}mult({p=>q,p=>r,q=>r})
{p=>q,q=>r}.conv()
[p=>q,q=>r] + [q=>{-1}r]
x/y/x/y.{0,3}rot(1)
<{x,y}>{4}.-<.inst(){ *lhs.{0,3}rot(1).sum?uri<=uri{*}() }.dedup().count()
```

```tikzd fig=fig-02 alt="G has the arrows p to q, q to r and p to r. Its square is the one arrow p to r, standing for the walk through q, drawn dashed. Their sum has p to q, q to r, and p to r with the point {2}, one for each walk from p to r."
\begin{equation*}
% THE POINT COUNTS THE WALKS. G = {p=>q, p=>r, q=>r}; its square is the one arrow p => r, the walk through q (dashed);
% their sum is what {p=>q,p=>r,q=>r}.{0,1}mult({p=>q,p=>r,q=>r}) answers, {p=>q,{2}(p=>r),q=>r}: the span {0,1} sums
% the two powers, and the point {2} counts the two walks from p to r. The sum takes the accent.
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[x=1cm, y=1cm,
        v/.style={font=\small\ttfamily, inner sep=1.5pt},
        arr/.style={->, >=stealth, shorten >=1pt, shorten <=1pt},
        walk/.style={arr, densely dashed},
        whole/.style={arr, color=lanecolor},
        coef/.style={font=\small\ttfamily, inner sep=1pt},
        lbl/.style={font=\small},
        sign/.style={font=\small}
    ]
        % G
        \node[v] (p1) at (0, 0) {p};
        \node[v] (q1) at (1.8, 1.3) {q};
        \node[v] (r1) at (3.6, 0) {r};
        \draw[arr] (p1) -- (q1);
        \draw[arr] (q1) -- (r1);
        \draw[arr] (p1) -- (r1);
        \node[lbl] at (1.8, -1.0) {$G$};
        \node[sign] at (4.8, 0.45) {$+$};
        % G^2: the walk through q composes to one arrow
        \node[v] (p2) at (6, 0) {p};
        \node[v] (q2) at (7.8, 1.3) {q};
        \node[v] (r2) at (9.6, 0) {r};
        \draw[walk] (p2) -- (q2);
        \draw[walk] (q2) -- (r2);
        \draw[arr] (p2) -- (r2);
        \node[lbl] at (7.8, -1.0) {$G^{2}$};
        \node[sign] at (10.8, 0.45) {$=$};
        % G + G^2
        \node[v] (p3) at (12, 0) {p};
        \node[v] (q3) at (13.8, 1.3) {q};
        \node[v] (r3) at (15.6, 0) {r};
        \draw[whole] (p3) -- (q3);
        \draw[whole] (q3) -- (r3);
        \draw[whole] (p3) -- node[coef, below, text=lanecolor] {\char123 2\char125} (r3);
        \node[lbl] at (13.8, -1.0) {$G + G^{2}$};
    \end{tikzpicture}
\end{equation*}
```

# Meeting and Never Meeting

[To be written: composition along one graph and composition across two graphs are both tensor products, over
different rings. Along a graph, arrows must meet, $(a \Rightarrow b)(b \Rightarrow c) = a \Rightarrow c$ and
$(a \Rightarrow b)(c \Rightarrow d) = 0$: the tensor balanced over the vertices, the walk tensor of
[[2]](#references). Across two graphs nothing is shared: the tensor over $\mathbb{Z}$, which pairs any two arrows,
$(u \Rightarrow u') \otimes (v \Rightarrow v') = u v \Rightarrow u' v'$, the pair written as a path. In mtron an
instruction written inline holds the outer value as `*lhs` while an inner split walks the other graph, so the two
traversals keep their own variables, and $(G \otimes H)^{2} = G^{2} \otimes H^{2}$ is checked directly.]

```mtron_pre
(p=>q) * (q=>r)
(p=>q) * (x=>y)
{x=>y,y=>z}.inst(){ {p=>q,q=>r}.-<(dom().mult(*lhs.dom()) => rng().mult(*lhs.rng())) }
{x=>y,y=>z}.mult({x=>y,y=>z}).inst(){ {p=>q,q=>r}.mult({p=>q,q=>r}).-<(dom().mult(*lhs.dom()) => rng().mult(*lhs.rng())) }
```

```tikzd fig=fig-03 alt="Left, p to q and q to r meet at q and compose to p to r. Middle, p to q and x to y never meet and compose to 0. Right, the tensor of the chains p, q, r and x, y, z, the factors along the top and the left: nine pair vertices, p/x to r/z, and four diagonal arrows, p/x to q/y, q/x to r/y, p/y to q/z and q/y to r/z."
\begin{equation*}
% MEETING AND NEVER MEETING. Left, arrows that meet compose, (p => q)(q => r) = p => r, and arrows that never meet
% compose to nothing, (p => q)(x => y) = 0. Right, the tensor pairs any two arrows: the nine pairs of {p,q,r} and
% {x,y,z} are vertices, the factors run along the top and the left, and each arrow pair is one diagonal step,
% {p/x=>q/y,q/x=>r/y,p/y=>q/z,q/y=>r/z}, what the inst() tensor of the two graphs answers. Answers take the accent.
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[x=1cm, y=1cm,
        v/.style={font=\small\ttfamily, inner sep=1.5pt},
        arr/.style={->, >=stealth, shorten >=1pt, shorten <=1pt},
        whole/.style={arr, color=lanecolor},
        lbl/.style={font=\small},
        sign/.style={font=\small}
    ]
        % arrows that meet
        \node[v] (pa) at (0, 0.4) {p};
        \node[v] (qa) at (1.6, 0.4) {q};
        \node[v] (ra) at (3.2, 0.4) {r};
        \draw[arr] (pa) -- (qa);
        \draw[arr] (qa) -- (ra);
        \draw[whole] (pa) to[bend right=45] (ra);
        \node[lbl] at (1.6, -1.9) {$(p \Rightarrow q)(q \Rightarrow r) = p \Rightarrow r$};
        % arrows that never meet
        \node[v] (pb) at (5.3, 0.8) {p};
        \node[v] (qb) at (6.9, 0.8) {q};
        \node[v] (xb) at (5.3, -0.2) {x};
        \node[v] (yb) at (6.9, -0.2) {y};
        \draw[arr] (pb) -- (qb);
        \draw[arr] (xb) -- (yb);
        \node[lbl] at (6.1, -1.9) {$(p \Rightarrow q)(x \Rightarrow y) = 0$};
        % the factors along the top and the left
        \node[v] (pt) at (10.5, 1.9) {p};
        \node[v] (qt) at (12.55, 1.9) {q};
        \node[v] (rt) at (14.6, 1.9) {r};
        \draw[arr] (pt) -- (qt);
        \draw[arr] (qt) -- (rt);
        \node[v] (xl) at (9.0, 0.9) {x};
        \node[v] (yl) at (9.0, -0.1) {y};
        \node[v] (zl) at (9.0, -1.1) {z};
        \draw[arr] (xl) -- (yl);
        \draw[arr] (yl) -- (zl);
        % the pairs
        \node[v] (px) at (10.5, 0.9) {p/x};
        \node[v] (qx) at (12.55, 0.9) {q/x};
        \node[v] (rx) at (14.6, 0.9) {r/x};
        \node[v] (py) at (10.5, -0.1) {p/y};
        \node[v] (qy) at (12.55, -0.1) {q/y};
        \node[v] (ry) at (14.6, -0.1) {r/y};
        \node[v] (pz) at (10.5, -1.1) {p/z};
        \node[v] (qz) at (12.55, -1.1) {q/z};
        \node[v] (rz) at (14.6, -1.1) {r/z};
        \draw[whole] (px) -- (qy);
        \draw[whole] (qx) -- (ry);
        \draw[whole] (py) -- (qz);
        \draw[whole] (qy) -- (rz);
        \node[lbl] at (12.55, -1.9) {$\{p \Rightarrow q, q \Rightarrow r\} \otimes \{x \Rightarrow y, y \Rightarrow z\}$};
    \end{tikzpicture}
\end{equation*}
```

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

```mtron_pre
{{2}(s=>x/1),{3}(s=>x/i)}.mult({(x/1=>x/i),{-1}(x/i=>x/1)})
{(s=>x/1)}.{4}mult({(x/1=>x/i),{-1}(x/i=>x/1)})
```

```tikzd fig=fig-04 alt="Left, s points to the basis object x/1 with the point {2} and to x/i with {3}: the number 2 + 3i. Then I sends x/1 to x/i, and x/i to x/1 with {-1}. Their composite points s to x/1 with {-3} and to x/i with {2}: the number -3 + 2i. Right, four steps of I carry x/1 to x/i, to {-1}x/1, to {-1}x/i and back to x/1: i to the fourth is 1."
\begin{equation*}
% A RING ACTS BY A RELATION ON ITS BASIS. Left, 2 + 3i as arrows from s to the basis objects x/1 and x/i, points {2}
% and {3}, then I = {(x/1=>x/i),{-1}(x/i=>x/1)}, multiplication by i: composition multiplies the points along each
% walk, {2}{1} = {2} and {3}{-1} = {-3}, so {{2}(s=>x/1),{3}(s=>x/i)}.mult(I) is {{2}(s=>x/i),{-3}(s=>x/1)}, -3 + 2i.
% Right, four steps of I carry s => x/1 around the basis and its negatives back to itself, {(s=>x/1)}.{4}mult(I).
% Answers take the accent.
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[x=1cm, y=1cm,
        v/.style={font=\small\ttfamily, inner sep=1.5pt},
        arr/.style={->, >=stealth, shorten >=1pt, shorten <=1pt},
        whole/.style={arr, color=lanecolor},
        coef/.style={font=\small\ttfamily, inner sep=1pt},
        lbl/.style={font=\small},
        sign/.style={font=\small}
    ]
        % 2 + 3i, then I
        \node[v] (s) at (0, 0) {s};
        \node[v] (a1) at (2.4, 0.9) {x/1};
        \node[v] (ai) at (2.4, -0.9) {x/i};
        \node[v] (b1) at (4.8, 0.9) {x/1};
        \node[v] (bi) at (4.8, -0.9) {x/i};
        \draw[arr] (s) -- node[coef, above left] {\char123 2\char125} (a1);
        \draw[arr] (s) -- node[coef, below left] {\char123 3\char125} (ai);
        \draw[arr] (a1) -- (bi);
        \draw[arr] (ai) -- node[coef, pos=0.8, below right] {\char123 -1\char125} (b1);
        \node[lbl] at (1.2, -1.9) {$2 + 3i$};
        \node[lbl] at (3.6, -1.9) {$I$};
        \node[sign] at (5.9, 0) {$=$};
        % -3 + 2i
        \node[v] (t) at (6.9, 0) {s};
        \node[v] (c1) at (9.0, 0.9) {x/1};
        \node[v] (ci) at (9.0, -0.9) {x/i};
        \draw[whole] (t) -- node[coef, above left, text=lanecolor] {\char123 -3\char125} (c1);
        \draw[whole] (t) -- node[coef, below left, text=lanecolor] {\char123 2\char125} (ci);
        \node[lbl] at (7.95, -1.9) {$-3 + 2i$};
        % four steps of I
        \node[v] (k0) at (14.6, 0) {x/1};
        \node[v] (k1) at (13.2, 1.1) {x/i};
        \node[v] (k2) at (11.8, 0) {\char123 -1\char125x/1};
        \node[v] (k3) at (13.2, -1.1) {\char123 -1\char125x/i};
        \draw[whole] (k0) -- (k1);
        \draw[whole] (k1) -- (k2);
        \draw[whole] (k2) -- (k3);
        \draw[whole] (k3) -- (k0);
        \node[lbl] at (13.2, 0) {$I$};
        \node[lbl] at (13.2, -1.9) {$i^{4} = 1$};
    \end{tikzpicture}
\end{equation*}
```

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

```mtron_pre
(p=>q).shuffle((x=>y))
(p=>q=>r).shuffle((x=>y)).count()
{p=>q,q=>r}.shuffle({x=>y,y=>z})
{[p,x]=>[q,y],[p,y]=>[q,z],[q,x]=>[r,y],[q,y]=>[r,z]}.to?rel{*}<=rel{*}(m)
*m * *m
```

```tikzd fig=fig-05 alt="Left, the two walks of (p=>q).shuffle((x=>y)) around the square of p/x, q/x, p/y and q/y: across then down, and down then across. Both end at q/y, so their ends are {2}(p/x=>q/y). Right, three lattices with columns p, q and r and rows x and y, each holding one walk of (p=>q=>r).shuffle((x=>y)): the inner step taken last, second or first."
\begin{equation*}
% TWO WALKS SHUFFLE INTO THE WAYS AROUND A GRID. Left, (p=>q).shuffle((x=>y)): the outer step first, p/x => q/x => q/y,
% or the inner step first, p/x => p/y => q/y; both end at p/x => q/y, so the ends are {2}(p/x=>q/y), twice the tensor.
% Right, (p=>q=>r).shuffle((x=>y)): the three walks, the inner step taken last, second or first, one per lattice,
% binomial(3,1) = 3. The lattice off a walk is faint. Ends and walks take the accent.
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[x=1cm, y=1cm,
        v/.style={font=\small\ttfamily, inner sep=1.5pt},
        arr/.style={->, >=stealth, shorten >=1pt, shorten <=1pt},
        whole/.style={arr, color=lanecolor},
        coef/.style={font=\small\ttfamily, inner sep=1pt},
        faint/.style={opacity=0.4},
        dot/.style={circle, fill, inner sep=0pt, minimum size=3.4pt},
        lbl/.style={font=\small}
    ]
        % the square
        \node[v] (px) at (0, 0.8) {p/x};
        \node[v] (qx) at (2.8, 0.8) {q/x};
        \node[v] (py) at (0, -0.8) {p/y};
        \node[v] (qy) at (2.8, -0.8) {q/y};
        \draw[arr] (px) -- (qx);
        \draw[arr] (qx) -- (qy);
        \draw[arr] (px) -- (py);
        \draw[arr] (py) -- (qy);
        \draw[whole] (px) -- node[coef, pos=0.4, above right, text=lanecolor] {\char123 2\char125} (qy);
        \node[lbl] at (1.4, -1.9) {$(p \Rightarrow q) \sqcup\!\sqcup\, (x \Rightarrow y)$};
        % three lattices, one walk each
        \foreach \i/\ox in {0/5.4, 1/9.2, 2/13.0} {
            \foreach \c/\n in {0/p, 1/q, 2/r} {
                \node[v] at (\ox + 1.15*\c, 1.45) {\n};
                \node[dot] (g\i\c0) at (\ox + 1.15*\c, 0.8) {};
                \node[dot] (g\i\c1) at (\ox + 1.15*\c, -0.8) {};
            }
            \node[v] at (\ox - 0.55, 0.8) {x};
            \node[v] at (\ox - 0.55, -0.8) {y};
            \draw[faint] (\ox, 0.8) -- (\ox + 2.3, 0.8);
            \draw[faint] (\ox, -0.8) -- (\ox + 2.3, -0.8);
            \foreach \c in {0, 1, 2} {
                \draw[faint] (\ox + 1.15*\c, 0.8) -- (\ox + 1.15*\c, -0.8);
            }
        }
        % the inner step last
        \draw[whole] (g000) -- (g010);
        \draw[whole] (g010) -- (g020);
        \draw[whole] (g020) -- (g021);
        % the inner step second
        \draw[whole] (g100) -- (g110);
        \draw[whole] (g110) -- (g111);
        \draw[whole] (g111) -- (g121);
        % the inner step first
        \draw[whole] (g200) -- (g201);
        \draw[whole] (g201) -- (g211);
        \draw[whole] (g211) -- (g221);
        \node[lbl] at (10.35, -1.9) {$(p \Rightarrow q \Rightarrow r) \sqcup\!\sqcup\, (x \Rightarrow y)$, $\binom{3}{1} = 3$ walks};
    \end{tikzpicture}
\end{equation*}
```

# Control

[To be written: a nested graph that is no pure tensor. Each outer arrow $e$ holds its own inner graph,
$M = \sum_{e} e \otimes B_{e}$, so an outer walk $e_{1} \cdots e_{k}$ chooses the inner product
$B_{e_{1}} \cdots B_{e_{k}}$, and an outer cycle returns the inner state transformed. The inner graph can steer the
outer one instead, $\sum_{j} A_{j} \otimes (j \Rightarrow j')$.]

```mtron_pre
{x=>y,y=>z,z=>x}.inst(){ (p=>q).-<(dom().mult(*lhs.dom()) => rng().mult(*lhs.rng())) }
{x=>y,y=>z,z=>x}.inst(){ (p=>q).-<(dom().mult(*lhs.dom()) => rng().mult(*lhs.rng())) }.mult({x=>y,y=>x,z=>z}.inst(){ (q=>p).-<(dom().mult(*lhs.dom()) => rng().mult(*lhs.rng())) })
{x=>y,y=>z,z=>x}.mult({x=>y,y=>x,z=>z})
```

```tikzd fig=fig-06 alt="Left, the outer cycle p to q and back. The arrow p to q holds the inner graph B1 = {x=>y,y=>z,z=>x}, and q to p holds B2 = {x=>y,y=>x,z=>z}. Middle, both arrows flat over the pairs: p/x to q/y, p/y to q/z and p/z to q/x, then q/x to p/y, q/y to p/x and q/z to p/z. Right, their product, once around the cycle: p/x to itself, and p/y and p/z exchanged."
\begin{equation*}
% THE OUTER WALK PICKS THE INNER PRODUCT. Left, the outer cycle p => q => p, each arrow holding its own inner graph,
% B1 = {x=>y,y=>z,z=>x} on p => q and B2 = {x=>y,y=>x,z=>z} on q => p. Middle, the two arrows flat: (p => q) (x) B1
% and (q => p) (x) B2, what the inst() tensor builds for each. Right, their product, the walk once around the cycle,
% (p => p) (x) B1 B2 = {p/x=>p/x,p/y=>p/z,p/z=>p/y}: the cycle returns the inner state transformed. The answer takes
% the accent.
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[x=1cm, y=1cm,
        v/.style={font=\small\ttfamily, inner sep=1.5pt},
        arr/.style={->, >=stealth, shorten >=1pt, shorten <=1pt},
        whole/.style={arr, color=lanecolor},
        coef/.style={font=\small\ttfamily, inner sep=3pt},
        lbl/.style={font=\small},
        sign/.style={font=\small}
    ]
        % the outer cycle, each arrow holding its inner graph
        \node[v] (p) at (0, 0) {p};
        \node[v] (q) at (3.0, 0) {q};
        \draw[arr] (p) to[bend left=40] node[coef, above] {$B_{1} = {}$\char123 x=>y,y=>z,z=>x\char125} (q);
        \draw[arr] (q) to[bend left=40] node[coef, below] {$B_{2} = {}$\char123 x=>y,y=>x,z=>z\char125} (p);
        \node[lbl] at (1.5, -1.9) {$\sum_{e} e \otimes B_{e}$};
        % flat: p, then q, then p
        \foreach \c/\o/\ox in {a/p/5.5, b/q/8.5, c/p/11.5} {
            \node[v] (\c x) at (\ox, 1.1) {\o/x};
            \node[v] (\c y) at (\ox, 0) {\o/y};
            \node[v] (\c z) at (\ox, -1.1) {\o/z};
        }
        \draw[arr] (ax) -- (by);
        \draw[arr] (ay) -- (bz);
        \draw[arr] (az) -- (bx);
        \draw[arr] (bx) -- (cy);
        \draw[arr] (by) -- (cx);
        \draw[arr] (bz) -- (cz);
        \node[lbl] at (7.0, -1.9) {$(p \Rightarrow q) \otimes B_{1}$};
        \node[lbl] at (10.0, -1.9) {$(q \Rightarrow p) \otimes B_{2}$};
        \node[sign] at (12.6, 0) {$=$};
        % once around the cycle
        \node[v] (dx) at (13.7, 1.1) {p/x};
        \node[v] (dy) at (13.7, 0) {p/y};
        \node[v] (dz) at (13.7, -1.1) {p/z};
        \draw[whole] (dx) to[out=-20, in=20, looseness=6] (dx);
        \draw[whole] (dy) to[bend left=40] (dz);
        \draw[whole] (dz) to[bend left=40] (dy);
        \node[lbl] at (13.9, -1.9) {$(p \Rightarrow p) \otimes B_{1} B_{2}$};
    \end{tikzpicture}
\end{equation*}
```

# Fibers

[To be written: the flat graph projects onto the outer graph, $(u, v) \mapsto u$, and the fiber over each outer vertex
is its inner graph. Seed: inner steps $D$ and outer transports $T$ commute exactly when
$G_{u} F_{e} = F_{e} G_{u'}$ for every outer arrow $e : u \rightarrow u'$, and then
$(D + T)^{k} = \sum_{j} \binom{k}{j} D^{j} T^{k-j}$. Functional transports make the projection a fibration of
graphs [[5]](#references), and a transport that merges vertices with the same future is bulking. A group acting on the
vertices projects onto its orbits the same way: rotation folds the four steps of $\mathbb{Z}_{4}$ onto the two-step
orbit of $x/y/x/y$, each fiber two steps, its stabilizer.]

```mtron_pre
x/y/x/y.{0,3}rot(1)-<(_ => _.rot(1))
```

```tikzd fig=fig-07 alt="Left, the four steps 0, 1, 2 and 3 of x/y/x/y.{0,3}rot(1), each arrow one more rot(1), in two dashed fibers: the steps 0 and 2, and the steps 1 and 3. Right, the orbit they project onto: the steps 0 and 2 onto x/y/x/y, the steps 1 and 3 onto y/x/y/x, and the orbit's two arrows, each with the point {2}."
\begin{equation*}
% ROTATION FOLDS Z4 ONTO AN ORBIT. Left, the four steps k = 0..3 of x/y/x/y.{0,3}rot(1), each arrow one more rot(1):
% the steps 0 and 2 give x/y/x/y, the steps 1 and 3 give y/x/y/x, so the steps fall into two fibers (boxed), each of
% two steps, the stabilizer. Right, the orbit they project onto: -<(_ => _.rot(1)) sends each step's arrow to the orbit's
% arrow, four onto two, {{2}(x/y/x/y=>y/x/y/x),{2}(y/x/y/x=>x/y/x/y)}. The orbit takes the accent.
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[x=1cm, y=1cm,
        v/.style={font=\small\ttfamily, inner sep=1.5pt},
        k/.style={font=\small, inner sep=2pt},
        arr/.style={->, >=stealth, shorten >=1pt, shorten <=1pt},
        whole/.style={arr, color=lanecolor},
        coef/.style={font=\small\ttfamily, inner sep=2pt},
        fiber/.style={dashed, rounded corners=6pt},
        lbl/.style={font=\small}
    ]
        % the four steps
        \node[k] (k0) at (0, 0.9) {$0$};
        \node[k] (k2) at (5.2, 0.9) {$2$};
        \node[k] (k1) at (0, -0.9) {$1$};
        \node[k] (k3) at (5.2, -0.9) {$3$};
        \draw[arr] (k0) -- (k1);
        \draw[arr] (k1) -- (k2);
        \draw[arr] (k2) -- (k3);
        \draw[arr] (k3) -- (k0);
        \draw[fiber] (-0.6, 0.5) rectangle (5.8, 1.3);
        \draw[fiber] (-0.6, -1.3) rectangle (5.8, -0.5);
        \node[lbl] at (2.6, -2.0) {$\mathbb{Z}_{4}$, each arrow one $\mathtt{rot(1)}$};
        % the projection
        \draw[arr] (6.0, 0.9) -- (12.2, 0.9);
        \draw[arr] (6.0, -0.9) -- (12.2, -0.9);
        % the orbit
        \node[v] (w0) at (13.3, 0.9) {x/y/x/y};
        \node[v] (w1) at (13.3, -0.9) {y/x/y/x};
        \draw[whole] ([xshift=-4pt]w0.south) -- node[coef, left, text=lanecolor] {\char123 2\char125} ([xshift=-4pt]w1.north);
        \draw[whole] ([xshift=4pt]w1.north) -- node[coef, right, text=lanecolor] {\char123 2\char125} ([xshift=4pt]w0.south);
        \node[lbl] at (13.3, -2.0) {the orbit of $\mathtt{x/y/x/y}$};
    \end{tikzpicture}
\end{equation*}
```

## Fibered Recs

[To be written: metatron's fibered rec, a bundle and the fibers its declaration lifts out of it. A slot is a bracket
entry, $\{point\}slot\{span\}$: its span walks the slot's words a power at a time, so `tree[{left,right}{+}]` reads
every node of a binary tree, a range is the sum of its powers, a negative span climbs to the holder the bundle was read
from, and a call lifts at every place the span reaches, each place answering on what the bundle held there. The span is
a traversal pattern and the call the instruction applied at each node it reaches.]

```mtron_pre
tree -> rec[{left,right}{+}]::T@tree
oak -> tree::[val=>1,left=>[val=>2,left=>[val=>4],right=>[val=>5]],right=>[val=>3,right=>[val=>6]]]@oak
*oak>>val/
*oak.as(tree[{left,right}{2}]::T)>>val
cell -> rec::T[?[val=>int::T]]@cell
|inst?cell<=cell(){ >>= [val=>plus(100)] }@grow
*oak.as(tree[{left,right}{1,2}]::T).grow()
```

```tikzd fig=fig-08 alt="Left, the tree oak. The bundle, its root, holds val 1; its left child holds 2, with children 4 and 5; its right child holds 3, with a right child 6. The places of tree[{left,right}{1,2}], every node below the root, are ringed. Right, after grow(): the root still holds 1, and the places hold 102, 103, 104, 105 and 106."
\begin{equation*}
% A CALL LIFTS AT EVERY PLACE A SPAN REACHES. Left, oak read as tree[{left,right}{1,2}]: the span reaches the words of
% one and two steps over {left,right}, the places left, right, left/left, left/right and right/right (ringed), and not
% the root. Right, what *oak.as(tree[{left,right}{1,2}]::T).grow() answers: grow adds 100 to val at each place, on what
% the bundle held there, and the root, the bundle itself, keeps 1. The places take the accent.
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[x=1cm, y=1cm,
        nd/.style={circle, draw, font=\small\ttfamily, inner sep=1pt, minimum size=8.5mm},
        place/.style={nd, color=lanecolor},
        edge/.style={font=\small\ttfamily, inner sep=2pt},
        lbl/.style={font=\small},
        sign/.style={font=\small}
    ]
        % oak, the places ringed
        \node[nd] (a) at (3.4, 1.7) {1};
        \node[lbl, anchor=west] at ([xshift=4pt]a.east) {bundle};
        \node[place] (al) at (1.4, 0.3) {2};
        \node[place] (ar) at (5.4, 0.3) {3};
        \node[place] (all) at (0.3, -1.1) {4};
        \node[place] (alr) at (2.5, -1.1) {5};
        \node[place] (arr) at (6.5, -1.1) {6};
        \draw (a) -- node[edge, above left] {left} (al);
        \draw (a) -- node[edge, above right] {right} (ar);
        \draw (al) -- node[edge, left] {left} (all);
        \draw (al) -- node[edge, right] {right} (alr);
        \draw (ar) -- node[edge, right] {right} (arr);
        \node[lbl, font=\small\ttfamily] at (3.4, -2.2) {tree[\char123 left,right\char125\char123 1,2\char125]};
        % the call
        \draw[->, >=stealth] (7.3, 0.3) -- node[above, font=\small\ttfamily] {grow()} (8.5, 0.3);
        % the answer
        \node[nd] (b) at (12.0, 1.7) {1};
        \node[lbl, anchor=west] at ([xshift=4pt]b.east) {bundle};
        \node[place] (bl) at (10.0, 0.3) {102};
        \node[place] (br) at (14.0, 0.3) {103};
        \node[place] (bll) at (8.9, -1.1) {104};
        \node[place] (blr) at (11.1, -1.1) {105};
        \node[place] (brr) at (15.1, -1.1) {106};
        \draw (b) -- node[edge, above left] {left} (bl);
        \draw (b) -- node[edge, above right] {right} (br);
        \draw (bl) -- node[edge, left] {left} (bll);
        \draw (bl) -- node[edge, right] {right} (blr);
        \draw (br) -- node[edge, right] {right} (brr);
        \node[lbl] at (12.0, -2.2) {each place's $\mathtt{val}$ plus $100$};
    \end{tikzpicture}
\end{equation*}
```

# People

[To be written: the symbols get names. Each person holds an inner graph, their tastes, and the graph between people is
made from the inner graphs, the inner steering the outer (Control). The theme is a placeholder.]

## The Graph Between People

[To be written: a person likes topics, $L = \sum (person \Rightarrow topic)$, and $L L^{\top}$ relates two people by the
topics they share, each arrow counted by how many, a person related to itself by how many it likes. One composition
makes the whole friend graph.]

```mtron_pre
{ana=>jazz,ana=>bebop,bo=>bebop,bo=>rock,cy=>rock,cy=>jazz}.mult({ana=>jazz,ana=>bebop,bo=>bebop,bo=>rock,cy=>rock,cy=>jazz}.conv())
```

```tikzd fig=fig-09 alt="Left, L sends ana to jazz and bebop, bo to bebop and rock, and cy to rock and jazz, and its converse sends each topic back to the people who like it. Right, L times its converse: ana, bo and cy each related to the other two, once for the one topic they share, and each to themselves with the point {2}."
\begin{equation*}
% ONE COMPOSITION MAKES THE FRIEND GRAPH. Left, L = {ana=>jazz,ana=>bebop,bo=>bebop,bo=>rock,cy=>rock,cy=>jazz}, a
% person to each topic they like, then its converse, each topic back to the people who like it. Right, L L^T, what
% L.mult(L.conv()) answers: two people related by each topic they share (one each here), and each person related to
% themselves by the two topics they like, {2}(ana=>ana). The friend graph takes the accent.
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[x=1cm, y=1cm,
        v/.style={font=\small\ttfamily, inner sep=1.5pt},
        arr/.style={->, >=stealth, shorten >=1pt, shorten <=1pt},
        whole/.style={arr, color=lanecolor},
        coef/.style={font=\small\ttfamily, inner sep=2pt},
        lbl/.style={font=\small},
        sign/.style={font=\small}
    ]
        % people, topics, people
        \foreach \c/\ox in {a/0, c/7.2} {
            \node[v] (\c ana) at (\ox, 1.2) {ana};
            \node[v] (\c bo) at (\ox, 0) {bo};
            \node[v] (\c cy) at (\ox, -1.2) {cy};
        }
        \node[v] (jazz) at (3.6, 1.2) {jazz};
        \node[v] (bebop) at (3.6, 0) {bebop};
        \node[v] (rock) at (3.6, -1.2) {rock};
        \draw[arr] (aana) -- (jazz);
        \draw[arr] (aana) -- (bebop);
        \draw[arr] (abo) -- (bebop);
        \draw[arr] (abo) -- (rock);
        \draw[arr] (acy) -- (rock);
        \draw[arr] (acy) -- (jazz);
        \draw[arr] (jazz) -- (cana);
        \draw[arr] (jazz) -- (ccy);
        \draw[arr] (bebop) -- (cana);
        \draw[arr] (bebop) -- (cbo);
        \draw[arr] (rock) -- (cbo);
        \draw[arr] (rock) -- (ccy);
        \node[lbl] at (1.8, -2.2) {$L$};
        \node[lbl] at (5.4, -2.2) {$L^{\top}$};
        \node[sign] at (8.6, 0) {$=$};
        % the friend graph
        \node[v] (fana) at (12.4, 1.2) {ana};
        \node[v] (fbo) at (10.6, -1.2) {bo};
        \node[v] (fcy) at (14.2, -1.2) {cy};
        \draw[whole] (fana) to[bend left=12] (fcy);
        \draw[whole] (fcy) to[bend left=12] (fana);
        \draw[whole] (fana) to[bend left=12] (fbo);
        \draw[whole] (fbo) to[bend left=12] (fana);
        \draw[whole] (fbo) to[bend left=12] (fcy);
        \draw[whole] (fcy) to[bend left=12] (fbo);
        \draw[whole] (fana) to[loop above, looseness=8] node[coef, above, text=lanecolor] {\char123 2\char125} (fana);
        \draw[whole] (fbo) to[loop left, looseness=8] node[coef, left, text=lanecolor] {\char123 2\char125} (fbo);
        \draw[whole] (fcy) to[loop right, looseness=8] node[coef, right, text=lanecolor] {\char123 2\char125} (fcy);
        \node[lbl] at (12.4, -2.2) {$L L^{\top}$};
    \end{tikzpicture}
\end{equation*}
```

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

```mtron_pre
{jazz=>bebop,bebop=>coltrane,jazz=>swing}.to?<=rel{*}(ana)
{jazz=>bebop,bebop=>coltrane,bebop=>parker}.to?<=rel{*}(bo)
{rock=>punk,jazz=>swing,swing=>basie}.to?<=rel{*}(cy)
*ana.meet(*bo)
*ana.meet(*bo).{0,1}mult(*ana.meet(*bo))
*ana.meet(*bo).{0,1}mult(*ana.meet(*bo)).map((ana=>bo))
{ana,bo,cy}.inst(){ {ana,bo,cy}.-<(*lhs => _) }.inst(){ from(*lhs.dom()).meet(from(*lhs.rng())).{0,1}mult(from(*lhs.dom()).meet(from(*lhs.rng()))).map(*lhs) }
```

```tikzd fig=fig-10 alt="Left, ana's tastes over bo's. Jazz to bebop and bebop to coltrane, which both hold, are the meet; jazz to swing is ana's alone and bebop to parker is bo's alone. Middle, the meet's three walks, jazz to bebop, bebop to coltrane and jazz to coltrane, so the arrow from ana to bo has the point {3}. Right, every pair at once: ana and bo at {3} each way, ana and cy at one each way, nothing between bo and cy, and each person to themselves, ana at {4}, bo at {5} and cy at {4}."
\begin{equation*}
% TWO PEOPLE ARE AS CLOSE AS THE WALKS THEIR TASTES SHARE. Left, ana's tastes {jazz=>bebop,bebop=>coltrane,jazz=>swing}
% over bo's {jazz=>bebop,bebop=>coltrane,bebop=>parker}: the meet, the arrows both hold, takes the accent, and an arrow
% one of them holds alone is labeled by who holds it. Middle, the meet's walks, *ana.meet(*bo).{0,1}mult(...), three of
% them, so the arrow from ana to bo has point {3}. Right, every pair at once: the friend graph whose points are the
% shared walks, {4} and {5} and {4} each person's own, {3} ana and bo, 1 ana and cy, and nothing between bo and cy.
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[x=1cm, y=1cm,
        v/.style={font=\small\ttfamily, inner sep=1.5pt},
        arr/.style={->, >=stealth, shorten >=1pt, shorten <=1pt},
        whole/.style={arr, color=lanecolor},
        coef/.style={font=\small\ttfamily, inner sep=2pt},
        who/.style={font=\small\ttfamily, inner sep=2pt},
        lbl/.style={font=\small}
    ]
        % ana's tastes over bo's
        \node[v] (j1) at (0, 0) {jazz};
        \node[v] (b1) at (2.0, 0) {bebop};
        \node[v] (c1) at (4.1, 0) {coltrane};
        \node[v] (s1) at (1.0, 1.3) {swing};
        \node[v] (p1) at (3.1, -1.3) {parker};
        \draw[whole] (j1) -- (b1);
        \draw[whole] (b1) -- (c1);
        \draw[arr] (j1) -- node[who, above left] {ana} (s1);
        \draw[arr] (b1) -- node[who, below left] {bo} (p1);
        \node[lbl] at (2.0, -2.2) {$\mathtt{ana} \sqcap \mathtt{bo}$};
        % the meet's walks
        \node[v] (j2) at (6.0, 0) {jazz};
        \node[v] (b2) at (8.0, 0) {bebop};
        \node[v] (c2) at (10.1, 0) {coltrane};
        \draw[whole] (j2) -- (b2);
        \draw[whole] (b2) -- (c2);
        \draw[whole] (j2) to[bend right=35] (c2);
        \node[lbl] at (8.05, -2.2) {three walks, \texttt{\char123 3\char125(ana=>bo)}};
        % every pair
        \node[v] (fa) at (13.0, 1.2) {ana};
        \node[v] (fb) at (11.9, -1.0) {bo};
        \node[v] (fc) at (14.1, -1.0) {cy};
        \draw[whole] (fa) to[bend left=14] (fb);
        \draw[whole] (fb) to[bend left=14] (fa);
        \draw[whole] (fa) to[bend left=14] (fc);
        \draw[whole] (fc) to[bend left=14] (fa);
        \node[coef, text=lanecolor] at (11.7, 0.3) {\char123 3\char125};
        \draw[whole] (fa) to[loop above, looseness=8] node[coef, above, text=lanecolor] {\char123 4\char125} (fa);
        \draw[whole] (fb) to[loop left, looseness=8] node[coef, left, text=lanecolor] {\char123 5\char125} (fb);
        \draw[whole] (fc) to[loop right, looseness=8] node[coef, right, text=lanecolor] {\char123 4\char125} (fc);
        \node[lbl] at (13.0, -2.2) {every pair};
    \end{tikzpicture}
\end{equation*}
```

## Friends of Friends

[To be written: spans over the friend graph, $F + F^{2}$, its points multiplying along the way, so a friend of a friend
is reached with the product of the two closenesses: bo and cy share no walk, yet reach each other through ana at
$3 \cdot 1 = 3$. The friend graph drops the loops, a person being no friend of themselves (`?!=*lhs`). A walk through
a friend forgets the friend by the mask that deletes the middle vertex, and that select is composition.]

```mtron_pre
{ana,bo,cy}.inst(){ {ana,bo,cy}?!=*lhs.-<(*lhs => _) }.inst(){ from(*lhs.dom()).meet(from(*lhs.rng())).{0,1}mult(from(*lhs.dom()).meet(from(*lhs.rng()))).map(*lhs) }.to?<=rel{*}(f)
*f.{0,1}mult(*f)
(bo=>ana=>cy).select([_,<>,_])
```

```tikzd fig=fig-11 alt="Left, the friend graph F: ana and bo at {3} each way, and ana and cy at one each way. Middle, F plus its square: the same arrows, and what the square adds, bo and cy reaching each other through ana at {3}, and each person back to themselves, ana at {10}, bo at {9} and cy once. Right, the walk bo to ana to cy, and below it, with the friend in the middle deleted by the mask, bo to cy."
\begin{equation*}
% A FRIEND OF A FRIEND IS REACHED WITH THE PRODUCT OF THE CLOSENESSES. Left, the friend graph F without its loops,
% {{3}(ana=>bo),{3}(bo=>ana),ana=>cy,cy=>ana}. Middle, *f.{0,1}mult(*f), F + F^2: F's arrows, and what F^2 adds in the
% accent, bo and cy reaching each other through ana at {3} = 3 times 1, and each person back to themselves, {10} ana
% (9 + 1), {9} bo, 1 cy. Right, one walk through a friend, bo => ana => cy, and the mask [_,<>,_] deleting the friend
% in the middle: bo => cy, the composition. Additions take the accent.
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[x=1cm, y=1cm,
        v/.style={font=\small\ttfamily, inner sep=1.5pt},
        arr/.style={->, >=stealth, shorten >=1pt, shorten <=1pt},
        whole/.style={arr, color=lanecolor},
        coef/.style={font=\small\ttfamily, inner sep=2pt},
        lbl/.style={font=\small}
    ]
        % F
        \node[v] (a1) at (1.3, 1.2) {ana};
        \node[v] (b1) at (0, -1.0) {bo};
        \node[v] (c1) at (2.6, -1.0) {cy};
        \draw[arr] (a1) to[bend left=14] (b1);
        \draw[arr] (b1) to[bend left=14] (a1);
        \draw[arr] (a1) to[bend left=14] (c1);
        \draw[arr] (c1) to[bend left=14] (a1);
        \node[coef] at (-0.2, 0.3) {\char123 3\char125};
        \node[lbl] at (1.3, -2.2) {$F$};
        % F + F^2
        \node[v] (a2) at (7.0, 1.2) {ana};
        \node[v] (b2) at (5.7, -1.0) {bo};
        \node[v] (c2) at (8.3, -1.0) {cy};
        \draw[arr] (a2) to[bend left=14] (b2);
        \draw[arr] (b2) to[bend left=14] (a2);
        \draw[arr] (a2) to[bend left=14] (c2);
        \draw[arr] (c2) to[bend left=14] (a2);
        \node[coef] at (5.5, 0.3) {\char123 3\char125};
        \draw[whole] (b2) to[bend left=14] (c2);
        \draw[whole] (c2) to[bend left=14] (b2);
        \node[coef, text=lanecolor] at (7.0, -1.55) {\char123 3\char125};
        \draw[whole] (a2) to[loop above, looseness=8] node[coef, above, text=lanecolor] {\char123 10\char125} (a2);
        \draw[whole] (b2) to[loop left, looseness=8] node[coef, left, text=lanecolor] {\char123 9\char125} (b2);
        \draw[whole] (c2) to[loop right, looseness=8] (c2);
        \node[lbl] at (7.0, -2.2) {$F + F^{2}$};
        % one walk through a friend, the friend deleted
        \node[v] (b3) at (11.3, 0.8) {bo};
        \node[v] (a3) at (13.0, 0.8) {ana};
        \node[v] (c3) at (14.7, 0.8) {cy};
        \draw[arr] (b3) -- (a3);
        \draw[arr] (a3) -- (c3);
        \node[v] (b4) at (11.3, -1.0) {bo};
        \node[v] (c4) at (14.7, -1.0) {cy};
        \draw[whole] (b4) -- (c4);
        \draw[arr, densely dashed] (13.0, 0.45) -- (13.0, -0.7);
        \node[lbl, font=\small\ttfamily] at (13.0, -2.2) {select([\char95,<>,\char95])};
    \end{tikzpicture}
\end{equation*}
```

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
