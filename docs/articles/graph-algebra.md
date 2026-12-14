---
name: Graph Algebra
description: An algebraic approach to modern graph computing. A review of binary graph theory, labeled binary graph theory, tensor theory and how they relate and can be leveraged by graph database systems.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend]

# Algebraic Theories

[To be written: what an algebraic theory is. A signature of operations and constants, laws as equations over
variables, and the models that interpret the signature and satisfy every law. In metatron a theory is data, a
theory::T under /m/theory.]

```mtron_pre
*/m/theory
```

## The Theory Hierarchy

[To be written: one theory refines another by adding roles and laws. Figure 1 shows the refinement hierarchy of the
theories in metatron today, and the expression after it reads the same hierarchy from the machine as a sum of arrows.]

```tikzd fig=fig-01 alt="The refinement hierarchy of the theories in metatron, read left to right. theory is refined by magma, near_ring, rig, graph, poset, lattice, boolean, action and monoid_action. magma is refined by monoid and semilattice, monoid by group and commutative_monoid, and group by commutative_group. rig is refined by ring and tensor, and ring by field. graph is refined by binary_graph, and binary_graph by labeled_binary_graph and boolean_graph. lattice is refined by bounded_lattice."
\begin{equation*}
% The refinement hierarchy of the theories under /m/theory. An arrow runs from a theory to a theory that refines it
% (the refinement's tid => its vid, as the query after the figure reads them); siblings share one rail. Names drop the
% _theory suffix. The theories the article studies take the accent (#d65c5c, legible in either ink).
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[x=1cm, y=-0.6cm, font=\small\ttfamily,
        th/.style={anchor=west, inner sep=2pt},
        focus/.style={th, text=lanecolor},
        edge/.style={->, >=stealth, shorten >=1pt}
    ]
        % the rails between the columns
        \coordinate (s1) at (1.5, 0);
        \coordinate (s2) at (4.7, 0);
        \coordinate (s3) at (8.25, 0);
        \coordinate (s4) at (12.45, 0);
        % the theories, one column per refinement depth
        \node[th] (theory) at (0, 6.625) {theory};
        \node[th] (magma) at (2, 1.25) {magma};
        \node[th] (near) at (2, 3) {near\_ring};
        \node[th] (rig) at (2, 4.5) {rig};
        \node[focus] (graph) at (2, 6.5) {graph};
        \node[th] (poset) at (2, 8) {poset};
        \node[th] (lattice) at (2, 9) {lattice};
        \node[th] (boolean) at (2, 10) {boolean};
        \node[th] (action) at (2, 11) {action};
        \node[th] (maction) at (2, 12) {monoid\_action};
        \node[th] (monoid) at (5.2, 0.5) {monoid};
        \node[th] (semi) at (5.2, 2) {semilattice};
        \node[th] (ring) at (5.2, 4) {ring};
        \node[focus] (tensor) at (5.2, 5) {tensor};
        \node[focus] (binary) at (5.2, 6.5) {binary\_graph};
        \node[th] (blattice) at (5.2, 9) {bounded\_lattice};
        \node[th] (group) at (8.75, 0) {group};
        \node[th] (cmonoid) at (8.75, 1) {commutative\_monoid};
        \node[th] (field) at (8.75, 4) {field};
        \node[focus] (labeled) at (8.75, 6) {labeled\_binary\_graph};
        \node[th] (bgraph) at (8.75, 7) {boolean\_graph};
        \node[th] (cgroup) at (12.9, 0) {commutative\_group};
        % refinement: from a theory to each theory that refines it
        \foreach \dn in {magma, near, rig, graph, poset, lattice, boolean, action, maction}
            \draw[edge] (theory.east) -- (theory.east -| s1) |- (\dn.west);
        \foreach \up/\dn in {magma/monoid, magma/semi, rig/ring, rig/tensor, graph/binary, lattice/blattice}
            \draw[edge] (\up.east) -- (\up.east -| s2) |- (\dn.west);
        \foreach \up/\dn in {monoid/group, monoid/cmonoid, ring/field, binary/labeled, binary/bgraph}
            \draw[edge] (\up.east) -- (\up.east -| s3) |- (\dn.west);
        \draw[edge] (group.east) -- (group.east -| s4) |- (cgroup.west);
        % how to read it
        \node[anchor=west, font=\small\rmfamily] at (8.75, 10) {\texttt{a} $\rightarrow$ \texttt{b}: \texttt{b} refines \texttt{a}};
        \node[anchor=west, font=\small\rmfamily] at (8.75, 11) {each node \texttt{n} is the type \texttt{/m/theory/n\_theory}};
        \node[anchor=west, font=\small\rmfamily, text=lanecolor] at (8.75, 12) {the theories this article studies};
    \end{tikzpicture}
\end{equation*}
```

```mtron_pre
*/m/theory/+.-<[tid().name() => vid().name()].sum()
```

## A Simple Theory

[To be written: monoid_theory. The roles op and id, the laws monoidic and unit, each stated as a rule in mtron, and the
rewrite op(id) => id().]

```mtron_pre
*monoid_theory
```

## Refinement

[To be written: group_theory refines monoid_theory, its type is monoid_theory::T. It adds the role inv and the law
inverse, and its rewrites cancel an element against its inverse.]

```mtron_pre
*group_theory
```

## Combination

[To be written: rig_theory combines an additive commutative monoid and a multiplicative monoid, with multiplication
distributing over addition on both sides and zero absorbing, 0 · a = a · 0 = 0. ring_theory refines rig_theory and turns the additive monoid into an additive
group: its add_group component is a commutative_group_theory over the ring's add and zero.]

```mtron_pre
*rig_theory
```

```mtron_pre
*ring_theory
```

## The Integers

[To be written: ring theory in terms of the integers. int::T declares at ?decq each theory it models and what plays
each role. Then the distributive laws at work, read left to right: 3 + 4 * 2 is (3 + 4) · 2. Then one declaration
against its theory: verify checks int's additive monoid, plus with 0, under every assignment of the rules' variables
from the samples. Then that check by hand for one assignment: bind the variables and the roles, and evaluate each rule.]

```mtron_pre
*int?decq
```

```mtron_pre
2 * (3 + 4)
2 * 3 + (2 * 4)
3 + 4 * 2
```

**NOTE**: metatron always associates left to right. Any other grouping of operations is done in the arguments of an
instruction. As such, `(2 * 3) + (2 * 4)` is not a valid expression because `(2 * 3)`, while appearing to be an
argument, has no instruction, while `+ (2 * 4)` is valid as `+` is `plus(2 * 4)`.

```mtron_pre
*int?decq>>theory/add_monoid
```

```mtron_pre
*monoid_theory
```

```mtron_pre
*int?decq>>theory/add_monoid.verify(carriers=>[int::T],samples=>[[1,2,3,4]])
```

```mtron_pre
$a -> 2
$b -> 3
$c -> 4
$op -> |plus?int<=int(int::T)
$id -> 0
```

```mtron_pre
*$a.$op(*$id).eq(*$a)
*$id.$op(*$a).eq(*$a)
*$a.$op(*$b).$op(*$c).eq(*$a.$op(*$b.$op(*$c)))
```

## From Integers to Relations

[To be written: the same theories over rel::T.]

```mtron_pre
*rel?decq
```

# Graph Theories

[To be written.]

```mtron_pre
*graph_theory
```

```mtron_pre
*binary_graph_theory
```

```mtron_pre
*labeled_binary_graph_theory
```
