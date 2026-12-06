That closes the loop neatly—`isa?uri{?}<=uri(uri::T)` turns an fURI pattern directly into a filter ($u \mapsto u \text{
if } u \le v, \text{ else } \emptyset$), just like types in *Span and Point Coefficient Algebra*.

Here is the complete, unified draft with all of your live `mtron>` outputs integrated across every section, zero
`[TODO]`s remaining, and matching the structure and voice of your companion papers:

---

```markdown
---
name: The Ring of Functional URIs
description: A functional URI is a term of a non-commutative *-ring—concatenating in series, branching and factoring in parallel, carrying signed multiplicities, reversing under an involution, and ordering patterns by subsumption.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

**DRAFT**: This article is currently being developed.

# Introduction

A classical Uniform Resource Identifier (URI) is an isolated string. It names one location, supports no arithmetic,
and shares no structure with its neighbors: two paths `a/b/c` and `a/d/c` are simply two distinct strings, even
though they differ only in their middle segment. In [metatron](https://metatron.phaseshift.studio), the address space
itself is algebraic. The underlying data structure—the *functional URI*, or **fURI**—is exposed in `mtron` as the
type `uri::T`, just as a host string is wrapped by `str::T`.

In *Span and Point Coefficient Algebra* [[2]](./span-and-point-coefficient-algebra.md), code composition was already
seen to inhabit a URI space, compiling into relative addresses (`@<0>`, `@<1>`) and anticipating *"code as paths
that sum like branched uris."* In *Ring-Theoretic Distributed Computing* [[3]](./ring-theoretic-distributed-computing.md),
an addressed read distributes directly over a sum of locations because *"the uri algebra's sum is the stream's,"*
$\mathrm{from}(p_1 + \cdots + p_k) = \mathrm{from}(p_1) + \cdots + \mathrm{from}(p_k)$. This article formalizes that
URI algebra directly.

A `uri::T` is not a passive label; it is an element of a ring $\langle\mathcal{C}\mathcal{U}, +, \cdot\rangle$:

* **Multiplication ($\cdot$)** is path concatenation (`/`):
  `a/b/c * a/d/c` evaluates to `a/b/c/a/d/c`.
* **Addition ($+$)** is parallel branching, factored by shared prefixes and suffixes:
  `a/b/c + a/d/c` evaluates to `<a/{b,d}/c>`.
* **Zero and One:** The empty object `<noobj>` is the additive identity $0$, and the empty path `<>` is the
  multiplicative identity $1$.
* **Additive inverses (Point coefficients):** Paths carry signed multiplicities that add, multiply, and cancel:
  `a/b/c{2} + a/b/c{-2}` evaluates to `<noobj>`.
* **Converse (${}^{\smile}$):** Path order reverses under an involution (`conv()`), making the structure a $*$-ring
  aligned with `multi_graph_theory`.
* **Wildcards and Subsumption ($\le$):** Point (`+`) and span (`#`) wildcards turn fURIs into pattern filters under
  `?` (`isa?uri{?}<=uri(uri::T)`), while `@` anchors an fURI walk to mutate space in place.

Regular expressions and classical path algebras form *semirings* (or *rigs*) because they lack additive inverses.
By pairing path structure with a coefficient ring $\mathcal{C}$, the fURI forms a complete ring—isomorphic to formal
weighted sums over a free monoid of path segments, factored into canonical series-parallel directed multigraphs.

# The fURI Ring

In `mtron`, angle brackets `< >` are URI quoting, analogous to `" "` for strings. Bare path expressions such as
`a/b/c` parse directly as `uri::T` values, while quoted forms such as `<>`, `<noobj>`, and `<a/{b,d}/c>` delimit
empty, zero, and branched fURIs explicitly.

Every data type in `mtron` may declare the algebraic theories it satisfies. Inspecting `uri::T` via `?decq` shows
that it declares a full `ring_theory`, along with its underlying additive group (`inv => neg`), additive commutative
monoid, and multiplicative monoid:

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
            id=><>]]]
```

This mirrors how numeric types separate rings from rigs in `/m/theory/`: `int` declares `ring_theory` (with `neg` as
its additive inverse), whereas `nat`—constrained by `is(gte(0))`—declares only `rig_theory`:

```mtron
mtron> *int?decq
==>decs::[obj=>int::T,
          theory=>[
           ring=>ring_theory::[
            add=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,
            mul=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,
            zero=>0,
            one=>1],
           add_group=>group_theory::[
            op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,
            id=>0,
            inv=>!*</m/inst/neg?rng=/m/int&dom=/m/int>],
           add_monoid=>monoid_theory::[
            op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,
            id=>0],
           mul_monoid=>monoid_theory::[
            op=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,
            id=>1],
           poset=>poset_theory::[order=>id()]]]
mtron> *nat?decq
==>decs::[obj=>int::T[/m/inst/is(/m/inst/gte(0))]@/m/math/nat,
          theory=>[
           rig=>rig_theory::[
            add=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,
            mul=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,
            zero=>0,
            one=>1],
           add_monoid=>monoid_theory::[
            op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,
            id=>0],
           mul_monoid=>monoid_theory::[
            op=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,
            id=>1],
           poset=>poset_theory::[order=>id()]]]
```

## Axioms and Elementary Identities

Let $\Sigma$ be a set of atomic URI segments, and let $\langle\mathcal{C}, +, \cdot\rangle$ be a commutative ring
with unity (by default, $\mathbb{Z}$).

::: **Definition 1** (Path Monoid). Let $\mathcal{U} = \Sigma^*$ be the free monoid of finite segment sequences
$s_1 / s_2 / \cdots / s_k$ under concatenation $\cdot$, with the empty sequence $\langle\rangle$ (`<>`) as the
multiplicative identity $1$.
:::

::: **Definition 2** (The fURI Ring). The *fURI ring* $\langle\mathcal{C}\mathcal{U}, +, \cdot\rangle$ is the free
$\mathcal{C}$-algebra over $\mathcal{U}$—the set of finite formal sums $\sum_{i} c_i u_i$ with $c_i \in \mathcal{C}$
and $u_i \in \mathcal{U}$, modulo the identification of like paths $c u + d u = (c + d)u$ and $0 u = 0$, and with
bilinear multiplication $(c u) \cdot (d v) = (c \cdot d)(u \cdot v)$. The additive
identity $0 \in \mathcal{C}\mathcal{U}$
is $\langle\text{noobj}\rangle$ (`<noobj>`), and the multiplicative identity $1 \in \mathcal{C}\mathcal{U}$ is
$1\langle\rangle$ (`<>`).
:::

In `mtron`, multiplication is written `*` between `uri::T` values and `/` within a literal path, while addition is
written `+` between values and `{u, v}` inside a quoted fURI.

::: **Theorem 1** (Identities and Annihilation). For every $u \in \mathcal{C}\mathcal{U}$,
$$
u + 0 = 0 + u = u, \qquad u \cdot 1 = 1 \cdot u = u, \qquad u \cdot 0 = 0 \cdot u = 0.
$$
In addition, adding the unity $1 = \langle\rangle$ to a path $u$ introduces an empty-path branch alongside $u$:
$u + 1 = \langle\{, u\}\rangle$.
:::

::: *Proof.* The identity and annihilation laws follow directly from Definition 2 as the formal sum ring over a monoid:
for $u = \sum_i c_i u_i$, $u \cdot 0 = \sum_i c_i u_i \cdot 0 = 0$,
and $u \cdot 1 = \sum_i (c_i \cdot 1)(u_i \cdot \langle\rangle) = u$.
For $u + 1$, the empty path $\langle\rangle$ is distinct from any non-empty path $u_i$, so neither term collapses into
the other; in `mtron`'s braced branch notation, the empty path appears as the empty slot `,` inside `<{,u}>`. ◻
:::

::: **Theorem 2** (Multiplication is Non-Commutative). In general, $u \cdot v \neq v \cdot u$ for
$u, v \in \mathcal{C}\mathcal{U}$.
:::

::: *Proof.* $\mathcal{U} = \Sigma^*$ is the free monoid on $\Sigma$: for distinct segments $b \neq d$,
$(a/b/c) \cdot (a/d/c) = a/b/c/a/d/c \neq a/d/c/a/b/c = (a/d/c) \cdot (a/b/c)$. ◻
:::

**Live proof.**

```mtron
mtron> a/b/c * a/d/c
==>a/b/c/a/d/c
mtron> a/b/c + <noobj>
==>a/b/c
mtron> a/b/c * <noobj>
==><noobj>
mtron> a/b/c + <>
==><{,a/b/c}>
mtron> a/b/c * <>
==>a/b/c
```

## Distributivity and Trie Factoring

In a formal sum of paths, distributivity plays a dual role: **expansion** turns a factored expression into an explicit
sum of paths, while **factoring** compresses a sum of paths into a directed acyclic graph (a prefix/suffix trie).

::: **Theorem 3** (Left and Right Distributivity). For all $u, v, w \in \mathcal{C}\mathcal{U}$,
$$
u \cdot (v + w) = u \cdot v + u \cdot w \qquad \text{and} \qquad (u + v) \cdot w = u \cdot w + v \cdot w.
$$
:::

::: *Proof.* By bilinear extension of concatenation on $\mathcal{U}$:
$$
\left(\sum_i c_i u_i\right) \cdot \left(\sum_j d_j v_j + \sum_k e_k w_k\right)
= \sum_{i,j} (c_i d_j)(u_i \cdot v_j) + \sum_{i,k} (c_i e_k)(u_i \cdot w_k),
$$
and symmetrically on the right. ◻
:::

Applying Theorem 3 in reverse factors common prefixes on the left and common suffixes on the right:
$$
a/b/c + a/d/c = a \cdot (b + d) \cdot c = \langle a/\{b, d\}/c \rangle.
$$
This is the exact URI-space counterpart of `branch_factor` in the instruction
ring [[2]](./span-and-point-coefficient-algebra.md).
Where `a.b.c + a.d.c` factors into `a.branch(b, d).c` in the stream ring, `a/b/c + a/d/c` factors into `<a/{b,d}/c>`
in the fURI ring. Notice that this compression is **lossless**: `<a/{b,d}/c>` expands uniquely back to the sum
$a/b/c + a/d/c$.

**Live proof.** Adding two paths shares both the common prefix `a` and the common suffix `c`, producing the same
factored fURI as explicit left and right multiplication:

```mtron
mtron> a/b/c + a/d/c
==><a/{b,d}/c>
mtron> a * <{b,d}> * c
==><a/{b,d}/c>
mtron> a * <{b,d}/c>
==><a/{b,d}/c>
mtron> <a/{b,d}> * c
==><a/{b,d}/c>
```

# Point and Span Coefficients on fURIs

As established in [[2]](./span-and-point-coefficient-algebra.md), the two ring operations induce two coefficients:
a **point** iterates addition ($+$), and a **span** iterates multiplication ($\cdot$). Both appear on `uri::T`.

## Point Coefficients: Mass, Multiplication, and Cancellation

When a coefficient sits on the right of a path inside an fURI value, such as `a/b/c{2}`, it acts as a **point
coefficient**—the multiplicity (mass) of that path in $\mathcal{C}\mathcal{U}$:

$$
c u = \underbrace{u + u + \cdots + u}_{c \text{ times}} \qquad (c \in \mathbb{N}),
$$

extended to any $c \in \mathcal{C}$ in the coefficient ring.

::: **Theorem 4** (Point Addition, Multiplication, and Annihilation on fURIs). For all $u, v \in \mathcal{U}$ and
$c, d \in \mathcal{C}$,
$$
c u + d u = (c + d)u, \qquad (c u) \cdot (d v) = (c \cdot d)(u \cdot v), \qquad c u + (-c)u = 0 = \langle\text{noobj}\rangle.
$$
:::

::: *Proof.* Direct from Definition 2: like path terms combine by adding their coefficients in $\mathcal{C}$;
multiplying pointed paths multiplies both the paths in $\mathcal{U}$ and their point coefficients in $\mathcal{C}$;
and $c + (-c) = 0$ in $\mathcal{C}$ yields $0 u = 0 = \langle\text{noobj}\rangle$. ◻
:::

This is where the fURI ring departs from a semiring of regular languages. In a semiring, $u + u = u$ (idempotent) or
$u + u = 2u$ with no negatives, so paths can only accumulate. In $\langle\mathcal{C}\mathcal{U}, +, \cdot\rangle$,
paths carry signed mass, negate via `neg()`, scale under `*`, and annihilate completely.

**Live proof.**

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

## Span Coefficients: Path Extent

Just as a span on a stream function `a` iterates composition ($a^n = a \cdot \cdots \cdot a$), a span on the
multiplication step `mult(b)` in the fURI ring iterates path concatenation:
$$
u \cdot v^n = u / \underbrace{v / \cdots / v}_{n},
\qquad \text{and} \qquad
u \cdot v^{[m,n]} = \sum_{k=m}^{n} u \cdot v^k.
$$
By Theorem 10 of [[2]](./span-and-point-coefficient-algebra.md), a span range `u.{m,n}mult(v)` evaluates in one
Horner walk—each unroll one concatenation step past the last.

**Live proof.**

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

# The Converse and `multi_graph_theory`

Inspecting `/m/theory/multi_graph_theory` reveals the abstract structure that a branched fURI instantiates:

```mtron
mtron> *multi_graph_theory
==>rig_theory::T[?[add=>inst::T,
                   mul=>inst::T,
                   zero=><#>::T,
                   one=><#>::T,
                   converse=>inst::T,
                   {?}law=>[
                    monoidic,
                    unit,
                    commutative,
                    involution,
                    left_distributive,
                    right_distributive,
                    anti_distributive]]]@/m/theory/multi_graph_theory
```

A branched fURI *is* a series-parallel directed multigraph: segments label edges, concatenation composes walks in
series, branching merges walks in parallel, `<noobj>` is the empty graph, and `<>` is the zero-length walk. The
operation `multi_graph_theory` adds beyond a bare rig is **`converse`**, governed by two additional laws:
`involution` and `anti_distributive`.

::: **Definition 3** (fURI Converse). For a path $u = s_1 / s_2 / \cdots / s_k \in \mathcal{U}$, its *converse*
$u^{\smile}$ reverses the sequence of segments:
$$
(s_1 / s_2 / \cdots / s_k)^{\smile} = s_k / \cdots / s_2 / s_1,
\qquad \text{with} \qquad
\langle\rangle^{\smile} = \langle\rangle.
$$
On $\mathcal{C}\mathcal{U}$, the converse extends $\mathcal{C}$-linearly (or conjugate-linearly if $\mathcal{C}$ has
an involution):
$$
\left(\sum_i c_i u_i\right)^{\smile} = \sum_i c_i u_i^{\smile}.
$$
:::

::: **Theorem 5** (The fURI Ring is a $*$-Ring). Under `conv()`, the fURI ring satisfies all axioms of a $*$-ring
(matching `involution` and `anti_distributive` in `multi_graph_theory`): for all $u, v \in \mathcal{C}\mathcal{U}$
and $c \in \mathcal{C}$,
$$
(u + v)^{\smile} = u^{\smile} + v^{\smile}, \quad (u \cdot v)^{\smile} = v^{\smile} \cdot u^{\smile}, \quad (c u)^{\smile} = c\, u^{\smile}, \quad (u^{\smile})^{\smile} = u, \quad
1^{\smile} = 1, \quad
0^{\smile} = 0.
$$
:::

::: *Proof.* By Definition 3 on generators $u = s_1 / \cdots / s_m$ and $v = t_1 / \cdots / t_n$,
$$
(u \cdot v)^{\smile} = (s_1 / \cdots / s_m / t_1 / \cdots / t_n)^{\smile}
= (t_n / \cdots / t_1) / (s_m / \cdots / s_1) = v^{\smile} \cdot u^{\smile},
$$
and $(u^{\smile})^{\smile} = (s_m / \cdots / s_1)^{\smile} = u$. Extending by $\mathcal{C}$-linearity preserves
addition, zero, and scalar multiples; $\langle\rangle^{\smile} = \langle\rangle$ gives $1^{\smile} = 1$. ◻
:::

Notice the contrast with general stream functions in [[2]](./span-and-point-coefficient-algebra.md). For an arbitrary
function $a \in \mathcal{F}$, the converse $a^{\smile}$ may fail to be executable as a function if an output has
infinitely many preimages (e.g., `count()` or a constant). On a finite `uri::T`, however, every path is an explicit
finite sequence of segments, so `conv()` is **total** and always computes cleanly—reversing an entire diamond fURI
`<a/{b,d}/c>` into `<c/{b,d}/a>`.

**Live proof.** Because `conv()` is an involution, walking ten unrolls `{0,9}` of `conv()` from `<a/b/c>` alternates
between `a/b/c` (even steps $0, 2, 4, 6, 8$) and `c/b/a` (odd steps $1, 3, 5, 7, 9$), bulking into `{5}a/b/c` and
`{5}c/b/a`. On the diamond `<a/{b,d}/c>`, `conv()` reverses the outer concatenation while preserving the inner branch:

```mtron
mtron> <a/b/c>.{0,9}conv()
==>{5}a/b/c
==>{5}c/b/a
mtron> <a/{b,d}/c>.conv()
==><c/{b,d}/a>
```

# Wildcards, Subsumption, and Anchored Walks

An fURI is not merely a symbolic polynomial; it is an address into space. Evaluating a URI against a space bridges
the fURI ring $\langle\mathcal{C}\mathcal{U}, +, \cdot\rangle$ and the stream ring
$\langle\mathcal{C}\mathcal{F}, +, \cdot\rangle$ [[1]](./stream-ring-theory.md).

## Wildcards: Point (`+`) and Span (`#`)

Just as `mtron` uses point and span coefficients on functions and values, path navigation adopts two wildcards
inspired by MQTT: `+` and `#`. Each corresponds directly to one of the two coefficient
axes [[2]](./span-and-point-coefficient-algebra.md):

* **`+` (point):** matches a single segment level—expanding into the parallel sum of all immediate children at that
  position in space. For example, if `x/y` holds `[a=>1, b=>2]`, then `x/y/+` resolves to the sum `x/y/a + x/y/b`.
* **`#` (span `*`):** matches a Kleene span along the path monoid—extending zero or more segments deep from its
  position in the URI.

Where `+` branches across a single level of width, `#` extends along the depth of composition. Both expand an
underspecified fURI into a concrete sum of paths in $\mathcal{C}\mathcal{U}$, preserving the additive structure of
the ring: resolving a sum of paths maps URI addition directly to stream addition,
$\mathrm{from}(u + v) = \mathrm{from}(u) + \mathrm{from}(v)$ and $\mathrm{from}(\langle\text{noobj}\rangle) = 0$.

## Subsumption as a Pattern Filter

Interpreting a non-negative pattern fURI $u$ as the set of concrete ground paths $\mathcal{L}(u) \subseteq \Sigma^*$
it matches yields a natural **subsumption order**:

::: **Definition 4** (fURI Subsumption). For pattern fURIs $u$ and $v$, $v$ *subsumes* $u$ (written $u \le v$) when
every ground path matched by $u$ is also matched by $v$:
$$
u \le v \quad \Longleftrightarrow \quad \mathcal{L}(u) \subseteq \mathcal{L}(v).
$$
:::

This induces a specificity hierarchy from `<noobj>` ($\emptyset$) at the bottom to `#` ($\Sigma^*$) at the top:
$$
\langle\text{noobj}\rangle \;\le\; a/b/c \;\le\; \langle a/\{b,d\}/c\rangle \;\le\; a/+/c \;\le\; a/\# \;\le\; \#.
$$
On normalized pattern URIs (without signed multiplicities), $\le$ is reflexive, antisymmetric, and transitive—forming
a partial order (`poset_theory`) and, with path union and intersection, a bounded lattice. (Once signed point
coefficients enter, `<noobj>` is no longer bottom because `a/b/c{-1} < <noobj>`, which is why `uri::T` declares
`ring_theory` rather than a single fixed `poset`.)

In `mtron`, subsumption is tested directly with the `isa` filter `?` (`isa?uri{?}<=uri(uri::T)`). Just as a type
`int::T` acts as a filter $X \to X \cup \emptyset$ [[2]](./span-and-point-coefficient-algebra.md), a pattern fURI $v$
inside `?(v)` acts as a filter on `uri::T`: it emits $u$ unchanged when $u \le v$, and $\emptyset$ otherwise.

**Live proof.**

```mtron
mtron> a/b/c.?(a/b/c)
==>a/b/c
mtron> a/b/c.?(a/d/c)
mtron> a/b/c.?(a/+/c)
==>a/b/c
mtron> a/b/c.?(#)
==>a/b/c
mtron> a/b/c.?(d/#)
mtron> 
```

## Unanchored (`*`) vs. Anchored (`@`) Walks

Reading a URI into a stream takes two forms depending on whether the resolved address is discarded or carried with
the object:

* **Unanchored dereference (`*u`):** evaluates the fURI against space and emits the bare objects into the stream.
  Once read, the objects are detached from their locations; mutating them in the stream leaves space unchanged.
* **Anchored dereference (`@u`):** emits each object paired with its concrete resolved fURI as `v@u_i`. The address
  rides alongside the object as thread metadata [[1]](./stream-ring-theory.md).

As long as the downstream computation maintains a pure URI walk from the base URI, the anchor remains intact and
the resulting value writes back to the object at the end of the walk.

**Live proof.** Binding `x` to `[y=>[a=>1,b=>2]]`, an unanchored read `*x/y/+.plus(10)` emits `11` and `12` without
altering `x`. An anchored walk `@x/y/+.plus(10)` resolves `+` to the concrete addresses `x/y/a` and `x/y/b`, keeps
each object anchored as `11@x/y/a` and `12@x/y/b`, and updates the space at `x` in place:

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

## Address Space Meets Code Space and Distribution

The same mechanism governs both local VM execution and distributed placement:

* **Code space:** As noted in [[2]](./span-and-point-coefficient-algebra.md), compiled instructions live at relative
  URI addresses such as `plus(1)@<0>.plus(2)@<1>`, embedding function composition directly inside URI multiplication
  and branch factoring inside URI addition.
* **Distributed authorities:** As shown in [[3]](./ring-theoretic-distributed-computing.md), an address whose
  authority segment sums machines—such as `*//{0,1}/n/data` or `//+/p`—is already partitioned by the fURI ring's
  $+$. Because $\mathrm{from}(p_1 + \cdots + p_k) = \mathrm{from}(p_1) + \cdots + \mathrm{from}(p_k)$, `law_shard`
  ships each lane's code directly to the authority that owns that branch.

# Conclusion

**NOTES**:

- `fURI` is to `uri::T` as `String` is to `str::T`: the address space is an algebraic object, not an inert string.
- `uri::T` declares `ring_theory` (`zero = <noobj>`, `one = <>`, `inv = neg`) and shares the $*$-rig structure of
  `multi_graph_theory` (`involution`, `anti_distributive`, `left_distributive`, `right_distributive`).
- Left and right distributivity turn URI addition into lossless trie/DAG factoring (`a/b/c + a/d/c == <a/{b,d}/c>`),
  matching `branch_factor` in the instruction ring.
- Signed point coefficients (`a/b/c{2} + a/b/c{-2} == <noobj>`, `<a/b/c>.neg() == <a/b/c{-1}>`,
  `a/b{2} * a/c{2} == <a/b/a/c{4}>`)
  elevate the path rig to a full ring; spans over URI multiplication generate path extensions (`a.{0,4}mult(b)`); and
  `conv()` reverses paths as a total involution (`<a/{b,d}/c>.conv() == <c/{b,d}/a>`).
- Wildcards (`+` as point/depth-1, `#` as span/`*`) give fURIs a subsumption order testable as a filter via `?`
  (`a/b/c.?(a/+/c)`, `a/b/c.?(#)`), and `@` anchoring carries resolved fURIs across pure walks for in-place space
  mutation (`@x/y/+.plus(10)`).

# References

1. Rodriguez, M.A., "[Stream Ring Theory](./stream-ring-theory.md)," S/V Red Herring's Ship's Log: Chronicles in the Sea
   of Cortez, pages 10–40, Mulegé, Baja California Sur, México, February 2019.
2. Rodriguez, M.A., Stynx, D.R.,
   "[A Span and Point Coefficient Algebra for Stream Rings](./span-and-point-coefficient-algebra.md)."
3. Rodriguez, M.A., Stynx, D.R., "[Ring Theoretic Distributed Computing](./ring-theoretic-distributed-computing.md)."

```

---

### One Optional Addition to Consider

In *Subsumption as a Pattern Filter*, if you want to check how `?` behaves on **branched** fURIs (e.g., `a/b/c.?(<a/{b,d}/c>)` or `<a/{b,d}/c>.?(a/+/c)`), dropping that in would show distributivity and subsumption working together directly! Otherwise, the draft is cohesive, self-contained, and ready for any tweaks or diagram placeholders (`fig-01.svg`, etc.) you want to add.