---
name: A Span and Point Coefficient Algebra for Stream Rings
description: An algebra concerning functions and objects where a point has magnitude and a span has a linear extension in space.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend]

# Introduction

Stream Ring Theory [[1]](./stream-ring-theory.md) gave every function a
coefficient. A term $ca$ of the stream ring
$\langle\mathcal{C}\mathcal{F}, +, \cdot \rangle$ pairs a coefficient
$c \in \mathcal{C}$ with a function $a \in \mathcal{F}$, and the coefficient
floats: $ca = a \cdot c$. This is called the *point* coefficient and it denotes the magnitude of the function. Stream
ring theory finds practical application in its realization in the mtron programming language (the language
of [metatron](https://metatron.phaseshift.studio)). In mtron the *point* coefficient is written after its corresponding
instruction, `plus{3}(1)` and denotes three parallel evaluations of the `+1`.

The position in front of the instruction holds a second coefficient, the *span*: `{3}plus(1)` is semantically equivalent
to `plus(1).plus(1).plus(1)`, three steps laid one after
another. The two coefficients form a compression of the two ring operations of stream ring theory: branch ($+$) and
compose ($\cdot$). For a natural number $n \in \mathbb{N}$, the point counts additions, $na = a + \cdots + a$, and the
span counts multiplications, $a^n = a \cdot \cdots \cdot a$. A point can be understood as the _mass_ at a single
memory address. The span is the _extent_ along a sequential series of addresses.

Stream ring theory holds the bridge between them: the third equality of
Theorem 6: $(ca)^n = c^n a^n$. A run of the pointed term exponentiates its point.

**Live proof.** Two steps of `plus{3}(34)` from `1`: the value climbs to `69`,
and the point squares to `9`. Thus, $(3a)^2$ and

```mtron_pre
1.plus{3}(34).plus{3}(34)
```

In _branch normal form_, the point expanded, $3a = a + a + a$, so $(3a)^2 = (a + a + a)^2$:

```mtron_pre
1.{2}{plus(34),plus(34),plus(34)}
```

Finally, in both compose and branch normal form, the sum of the $3^2$ words $a \cdot a$:

```mtron_pre
1.{plus(34).plus(34), /
   plus(34).plus(34), /
   plus(34).plus(34), /
   plus(34).plus(34), /
   plus(34).plus(34), /
   plus(34).plus(34), /
   plus(34).plus(34), /
   plus(34).plus(34), /
   plus(34).plus(34)}
```

Written on one instruction, the two coefficients are its two extents: `{2}plus{3}(34)` is three lanes of the run
`plus(34).plus(34)`, $3a^2$, its point taken once, as `map{3}` takes it once for the run it maps:

```mtron_pre
1.{2}plus{3}(34)
1.plus(34).plus{3}(34)
1.map{3}(plus(34).plus(34))
```

The purpose of this article is to prove that the laws of each coefficient alone and of the two together,
can be derived solely from the stream ring axioms of [1] as well as to demonstrate practical, utilitarian
consequences of the interplay of these two coefficients with respect to data compression,
process compression, co-located vs. distributed data structures, implications for compiler rewrite engines, and their
role in mechanical induction.

## Two Coefficients

```tikzd fig=fig-01 alt="figure 1"
\begin{equation*}
% coefficient positions: the span (S, mred) is the run of the description, the point (P, a dark
% green) the copies at one address. a type or instruction writes {span}x{point}; a value writes
% {point}value{span}. ink is white because the article page is dark (render-tikz.py --ink white).
\colorlet{spanC}{mred}%
\definecolor{pointC}{RGB}{38,107,51}%
\begin{tikzpicture}[
  token/.style={font=\large, inner sep=2pt},
  lab/.style={font=\bfseries\small},
  capt/.style={font=\footnotesize, text=white},
  arrow/.style={thick, ->, >=stealth, shorten <=1pt, shorten >=1pt}
]
% ---- type: {span}int{point}::T
\node[token, text=spanC] (c1) at (0.00,0.90) {$\{2\}$};
\node[token, anchor=west] (b1) at ([xshift=-2.5pt]c1.east) {\texttt{int}};
\node[token, text=pointC, anchor=west] (c2) at ([xshift=-2.5pt]b1.east) {$\{3\}$};
\node[token, anchor=west] (d1) at ([xshift=-2.5pt]c2.east) {\texttt{::T}};
% ---- value: {point}1{span}
\node[token, text=pointC] (c3) at (4.40,0.90) {$\{2\}$};
\node[token, anchor=west] (b2) at (c3.east) {1};
\node[token, text=spanC, anchor=west] (c4) at (b2.east) {$\{3\}$};
% ---- inst (a type): {span}plus{point}(int::T)
\node[token, text=spanC] (c5) at (7.30,0.90) {$\{2\}$};
\node[token, anchor=west] (b3) at ([xshift=-2.5pt]c5.east) {\texttt{plus}};
\node[token, text=pointC, anchor=west] (c6) at ([xshift=-2.5pt]b3.east) {$\{3\}$};
\node[token, anchor=west] (d3) at ([xshift=-2.5pt]c6.east) {\texttt{(int::T)}};
% ---- what each expression is
\node[capt] at ([yshift=-0.42cm]b1.south) {type};
\node[capt] at ([yshift=-0.42cm]b2.south) {value};
\node[capt] at ([yshift=-0.42cm]b3.south) {inst (a type)};
% ---- the labels above each coefficient, and the arrows down to it
\node[lab, text=spanC]  (s1) at ([yshift=0.55cm]c1.north) {S};
\node[lab, text=pointC] (p1) at ([yshift=0.55cm]c2.north) {P};
\node[lab, text=pointC] (p2) at ([yshift=0.55cm]c3.north) {P};
\node[lab, text=spanC]  (s2) at ([yshift=0.55cm]c4.north) {S};
\node[lab, text=spanC]  (s3) at ([yshift=0.55cm]c5.north) {S};
\node[lab, text=pointC] (p3) at ([yshift=0.55cm]c6.north) {P};
\draw[arrow, spanC]  (s1) -- (c1);
\draw[arrow, pointC] (p1) -- (c2);
\draw[arrow, pointC] (p2) -- (c3);
\draw[arrow, spanC]  (s2) -- (c4);
\draw[arrow, spanC]  (s3) -- (c5);
\draw[arrow, pointC] (p3) -- (c6);
% ---- the legend
\node[lab, text=spanC]  at (-0.45,-1.15) {S};
\node[capt, anchor=west] at (-0.10,-1.15) {the span: a run of the description};
\node[lab, text=pointC] at (-0.45,-1.55) {P};
\node[capt, anchor=west] at (-0.10,-1.55) {the point: copies at one address};
\end{tikzpicture}
\end{equation*}
```

The objects, coefficients and functions are those of [1]: $x, y, z \in X$ are
objects, $c, d, e \in \mathcal{C}$ are coefficients of a ring with unity, and
$a, b, f \in \mathcal{F}$ are stream functions. The function ring has the zero
$0 (x) = \emptyset$ and the unity $1 (x) = x$, and a stream is written
$\langle x, y, z \rangle$, with $\langle x \rangle a$ the stream $a$ outputs on
$x$. The proofs below cite the stream ring axioms of [1] by name: the *apply*, *split*, *merge* and *bulk*
axioms, $\langle 0x \rangle = \langle\rangle$, and
the stream multiplication $ca \cdot db = (c \cdot d)(a \cdot b)$.

::: **Definition 1** (Point). The *point* of a term
$ca \in \mathcal{C}\mathcal{F}$ is its coefficient $c \in \mathcal{C}$. In mtron
it is written after the instruction, `a{c}`. If $n \in \mathbb{N}$, then by the
stream ring's addition
$$
\begin{equation*}
na = \underbrace{1a + \cdots + 1a}_{n}.
\end{equation*}
$$
:::

::: **Definition 2** (Span). The *span* of a term is the exponent
$n \in \mathbb{N}$ of its run, where
$$
\begin{equation*}
a^0 = 1 \quad \text{and} \quad a^{n+1} = a^n \cdot a.
\end{equation*}
$$
In mtron it is written before the instruction, `{n}a`, and stays on it: `{3}a` is
one instruction whose run `a.a.a` is walked when it applies, never written out
into the code, and `{0}a` is $a^0 = 1$, the identity `id()`. A term with both
coefficients, `{n}a{c}`, is $c$ lanes of its run, $c\,a^n$: the point is parallel and the span serial, so the
point is taken once by the run, and `{0}a{c}` is `id{c}()`.
:::

An mtron chain is read as a stream ring expression:

| mtron         | stream ring           |
|---------------|-----------------------|
| `x.a`         | $\langle x \rangle a$ |
| `a.b`         | $a \cdot b$           |
| `branch(a,b)` | $a + b$               |
| `id()`        | $1$                   |
| `noobj`       | $0$                   |
| `{c}x`        | $cx$                  |
| `a{c}`        | $ca$                  |
| `{n}a`        | $a^n$                 |
| `{n}a{c}`     | $c\,a^n$              |
| `{-n}a`       | $(a^{\smile})^n$      |

Where a coefficient is written depends on what it is written on:

| written on      | prefix                                    | postfix                               |
|-----------------|-------------------------------------------|---------------------------------------|
| an instruction  | span: `{n}a` is $a^n$                     | point: `a{c}` is $ca$                 |
| a type          | span: `{n}T` is $T^n = T$, with $T^0 = 1$ | point: `T{c}` is $c$ copies of `T`    |
| a value         | point: `{c}x` is $cx$                     | span: `x{n}` lays `x` along $n$ slots |
| a bracket entry | point: `{c}T` is $c$ objects at one slot  | span: `T{n}` is $n$ slots of `T`      |

The point is the _mass_ at an address, copies compressed to one point; the span is the _extent_ along a
sequence of points. $+$ is 0-dimensional, $\cdot$ 1-dimensional: the point iterates $+$, the span $\cdot$.

In mtron, extension is composition over uri addresses: `plus(1).plus(2)` compiles to `plus(1)@<0>.plus(2)@<1>`,
_relative uri addresses_ in the _variable stack_. Composition is not application. A span lays one instruction along
sequential addresses, compressed as `{3}plus(1)@<0>`, walked on application (Theorem 10).

**A span extends an object along its own axis.** An instruction's axis is code, so its span is composition in a chain,
as an argument, or as a lst entry: `[{2}plus(1)]` is one slot. A value has no own axis and takes its holder's:
`[3{4}]` is `[3,3,3,3]`; alone, it stays curled. A type is both: as a filter, span is power; as a value, span lays
the container's slots. `[plus(1)]{2}` lays an instruction on the lst, the lst's own power:
`[plus(1),plus(1)]`. Code reaches a lst's axis by a cast, `as(lst::T)`, never by its container.

```mtron_pre
[{2}plus(1)]
1-<[{2}plus(1)]
1-<[{2}plus(1),{3}mult(2)]
1-<[plus(1)]{2}
[plus(1).plus(1)]==[as(lst::T)]>-
```

**Caution:** The notation $\langle x \rangle$ is a stream in math notation;
`<0>` and `<1>` are uris in code notation.

### The Point Coefficient

::: **Theorem 1** (Points add across a branch). If $a \in \mathcal{F}$
and $c,d \in \mathcal{C}$, then $ca + da = (c+d)a$.
:::

::: *Proof.* If $a (x) = y$, then
$$
\begin{equation*}
\begin{array}{lclll}
ca + da &=& (c+d)a && \\
\langle x \rangle (ca + da) &=& \langle x \rangle (c+d)a && [\text{apply $1x$}] \\ (\langle x \rangle ca) + (\langle x \rangle da) &=& \langle (c+d)y \rangle && [\text{split, apply axioms}] \\
\langle cy \rangle + \langle dy \rangle &=& \langle (c+d)y \rangle && [\text{apply axiom}] \\
\langle cy, dy \rangle &=& \langle (c+d)y \rangle && [\text{merge axiom}] \\
\langle (c+d)y \rangle &=& \langle (c+d)y \rangle && [\text{bulk axiom}].
\end{array}
\end{equation*}
$$
◻
:::

::: **Theorem 2** (Points multiply along a chain). If
$a,b \in \mathcal{F}$ and $c,d \in \mathcal{C}$, then
$ca \cdot db = (c \cdot d)(a \cdot b)$.
:::

::: *Proof.* If $a (x) = y$ and $b (y) = z$, then
$$
\begin{equation*}
\begin{array}{lclll}
ca \cdot db &=& (c \cdot d)ab && \\
\langle x \rangle ca \cdot db &=& \langle x \rangle (c \cdot d)ab && [\text{apply $1x$}] \\
\langle cy \rangle db &=& \langle (c \cdot d)z \rangle && [\text{apply axiom}] \\
\langle (c \cdot d)z \rangle &=& \langle (c \cdot d)z \rangle && [\text{apply axiom}].
\end{array}
\end{equation*}
$$
◻
:::

::: **Theorem 3** (Points are central). If
$a,b \in \mathcal{F}\setminus \mathcal{F}_r$ and $c \in \mathcal{C}$, then
$ca \cdot b = a \cdot cb = (ab)c$.
:::

::: *Proof.*
$$
\begin{equation*}
\begin{array}{lclll}
ca \cdot b &=& ca \cdot 1b && [b = 1b] \\
&=& (c \cdot 1)(a \cdot b) && [\text{stream mult}] \\
&=& (1 \cdot c)(a \cdot b) && [\text{$1$ is unity in $\mathcal{C}$}] \\
&=& 1a \cdot cb && [\text{stream mult}] \\
&=& a \cdot cb && [a = 1a].
\end{array}
\end{equation*}
$$
The coefficient of $c(ab)$ floats to its end, $c(ab) = (ab)c$, by Theorem 6 of
[1]. A reducer $r \in \mathcal{F}_r$ is the exception: a coefficient does not
float past it (Theorem 17 of [1]). ◻
:::

**Live proof.**

```mtron_pre
5.branch(id{2}(),id{3}())
5.id{2}().id{3}()
5.id{3}().id{2}()
5.id{3}().plus(1)
5.plus{3}(1)
5.plus(1).id{3}()
```

::: **Theorem 4** (A zero point annihilates). If $a \in \mathcal{F}$,
then $0a = 0$.
:::

::: *Proof.* The zero of $\mathcal{C}\mathcal{F}$ is
$(0,0) \in \mathcal{C}\times \mathcal{F}$ [1]. If $a (x) = y$, then
$$
\begin{equation*}
\begin{array}{lclll}
0a &=& 0 && \\
\langle x \rangle 0a &=& \langle x \rangle 0 && [\text{apply $1x$}] \\
\langle (1 \cdot 0)y \rangle &=& \langle 0\emptyset \rangle && [\text{apply axiom}] \\
\langle\rangle &=& \langle\rangle && [\langle 0x \rangle = \langle 0\emptyset \rangle = \langle\rangle].
\end{array}
\end{equation*}
$$
◻
:::

So a zero point ends the chain it is written in: $0a \cdot b = 0 \cdot b = 0$,
since no object reaches $b$. A reducer $r \in \mathcal{F}_r$ still runs, on the
empty stream, by the reduce apply axiom of [1]:
$\langle x \rangle 0a \cdot r = \langle\rangle r = \langle r (\langle\rangle) \rangle$.
For `count()`, $r (\langle\rangle) = 0$.

**Live proof.** A zero point leaves nothing for the rest of the chain. A branch
adds it as it adds any point, and a reducer after it counts nothing.

```mtron_pre
5.id{0}()
5.plus{0}(1).plus(1)
5.branch(id{0}(),id())
5.id{0}().count()
```

### The Span Coefficient

::: **Theorem 5** (Spans add along a chain). If $a \in \mathcal{F}$ and
$m,n \in \mathbb{N}$, then $a^m \cdot a^n = a^{m+n}$.
:::

::: *Proof.* By induction on $n$.
$$
\begin{equation*}
\begin{array}{lclll}
a^m \cdot a^0 &=& a^m \cdot 1 = a^m && [\text{Definition 2}] \\
a^m \cdot a^{n+1} &=& a^m \cdot (a^n \cdot a) && [\text{Definition 2}] \\
&=& (a^m \cdot a^n) \cdot a && [\text{$\cdot$ is associative}] \\
&=& a^{m+n} \cdot a && [\text{induction}] \\
&=& a^{m+n+1} && [\text{Definition 2}].
\end{array}
\end{equation*}
$$
◻
:::

::: **Theorem 6** (Spans stay where they are written). In general,
$a^n \cdot b \neq a \cdot b^n$.
:::

::: *Proof.* A counterexample. If $a (x) = x + 1$ and $b (x) = 2x$, then
$$
\begin{equation*}
\langle 5 \rangle a^2 b = \langle 14 \rangle \neq \langle 24 \rangle = \langle 5 \rangle a b^2.
\end{equation*}
$$
A point floats (Theorem 3), but a span is an exponent on its own function, and
the monoid $\langle\mathcal{F}, \cdot \rangle$ is not commutative. ◻
:::

**Live proof.**

```mtron_pre
5.{2}plus(1).{3}plus(1)
5.{0}plus(1)
5.{2}plus(1).mult(2)
5.plus(1).{2}mult(2)
```

::: **Corollary 1** (Inductive generation). If $a (x) = x + 1$, then
$\langle 0 \rangle a^n = \langle n \rangle$.
:::

::: *Proof.* By induction on $n$:
$\langle 0 \rangle a^0 = \langle 0 \rangle 1 = \langle 0 \rangle$, and
$\langle 0 \rangle a^{n+1} = \langle 0 \rangle a^n \cdot a = \langle n \rangle a = \langle n + 1 \rangle$. ◻
:::

```mtron_pre
0.{5}plus(1)
```

::: **Corollary 2** (A constant's run is the constant). If
$k (x) = v$ for every object $x$, then $k \cdot k = k$, so $k^n = k$ for every
$n \geq 1$, and $k^0 = 1$.
:::

::: *Proof.*
$$
\begin{equation*}
\begin{array}{lclll}
\langle x \rangle k \cdot k &=& \langle v \rangle k && [k (x) = v] \\
&=& \langle v \rangle && [k (v) = v] \\
&=& \langle x \rangle k && [k (x) = v].
\end{array}
\end{equation*}
$$
Then $k^{n+1} = k^n \cdot k = k \cdot k = k$ by induction, and $k^0 = 1$ by
Definition 2. ◻
:::

**Live proof.** A dereference reads its address, never its input, so `*a` is
such a $k$. Read left to right and greedy, `{2}*a` is `{2}from(a)`, one
instruction whose run is `from(a).from(a)`.

```mtron_pre
a -> 7
{2}*a
*a.*a
```

A span on an object lays it out in space: $n$ copies of $x$ at the addresses
$0, 1, \ldots, n-1$, each copy keeping the point of $x$, so $(c)x$ along $n$
slots counts $c \cdot n$ objects. In mtron a value writes its span after it,
`x{n}`, and keeps it curled on its type: `2{3}` is one 2 that counts three, and
`{3}5{3}` counts nine and sums to 45. A space with an axis is what lays it out. A
lst is such an axis, `[3{4}]` being `[3,3,3,3]`, and so is an instruction's argument
list, a lst too: `5.branch(6{2})` is `5.branch(6,6)`.

```mtron_pre
2{3}
{2}2{3}
2{3}.count()
{3}5{3}.count()
{3}5{3}.sum()
[3{4}]
5.branch(6{2})
```

## The Algebra Relating Point and Span Coefficients

::: **Theorem 7** (The span exponentiates the point). If
$a \in \mathcal{F}$, $c \in \mathcal{C}$ and $n \in \mathbb{N}$, then
$(ca)^n = c^n a^n$.
:::

::: *Proof.* This is the third equality of Theorem 6 of [1]. By induction
on $n$:
$$
\begin{equation*}
\begin{array}{lclll} (ca)^0 &=& 1 = (1,1) = c^0 a^0 && [\text{Definition 2}] \\ (ca)^{n+1} &=& (ca)^n \cdot ca && [\text{Definition 2}] \\
&=& c^n a^n \cdot ca && [\text{induction}] \\
&=& (c^n \cdot c)(a^n \cdot a) && [\text{stream mult}] \\
&=& c^{n+1} a^{n+1} && [\text{Definition 2}].
\end{array}
\end{equation*}
$$
◻
:::

::: **Corollary 3** (Order matters). A point on a run is not a run of
the point: $a^n \cdot c1 = c\,a^n$, while $(ca)^n = c^n a^n$.
:::

::: *Proof.* $a^n \cdot c1 = (1 \cdot c)(a^n \cdot 1) = c\,a^n$ by stream
multiplication, and $(ca)^n = c^n a^n$ by Theorem 7. The two agree only where
$c^n = c$. ◻
:::

::: **Corollary 4** (Idempotents collapse). If $e \cdot e = e$, then
$(ce)^n = c^n e$ for every $n \geq 1$.
:::

::: *Proof.* $e^n = e$ for $n \geq 1$, by the induction of Corollary 2, so
$(ce)^n = c^n e^n = c^n e$ by Theorem 7. The unity is idempotent, so
$(c1)^n = c^n 1$. ◻
:::

::: **Corollary 5** ($0^0 = 1$). $(0a)^0 = 1$: a zero run of the
annihilator is the unity, not the zero.
:::

::: *Proof.* $t^0 = 1$ for every term $t$ by Definition 2, and $0a = 0$ is
a term (Theorem 4). ◻
:::

In a chain, only a zero point kills the expression: $(0a)^n = 0^n a^n$ is $0$ for $n \geq 1$ and $1$
for $n = 0$ (Theorem 7). A span range, a sum of such runs (Definition 3, below), is $0$ only if it holds no
zero-step run. In mtron, `{n}a{c}` is $c\,a^n$, the point on the run (Corollary 3), so `{0}a{c}` is `id{c}()` and
an instruction is `noobj` exactly when its point is zero. The same holds for a type used as a step, a filter:
`{0}int{3}::T` runs its filter no times and takes every object three times, while `int{0}::T` is `noobj`. In a branch, a
zero span is identity and a zero point is dead:
$\langle 5 \rangle (a^0 + b) = \langle 5 \rangle + \langle 5 \rangle b$ and
$\langle 5 \rangle (0a + b) = \langle 5 \rangle b$. The dead branch can be removed from the computation.

**Live proof.** The run of the pointed step exponentiates its point (Corollary 4), the point on the run does not
(Corollary 3), and only a zero point kills the expression, a zero span being identity.

```mtron_pre
5.id{3}().id{3}()
5.{2}id{3}()
5.{2}id().id{3}()
5.id{2}().id{2}().id{2}()
5.{3}id{2}()
5.{0}id{3}()
5.{0}id{0}()
5.plus{0}(1)
5.branch({0}plus(1),plus(2))
'a'.map({0}int{3}::T)
'a'.map(int{0}::T)
```

::: **Theorem 8** (A span does not distribute over a branch). If
$a,b \in \mathcal{F}$, then
$$
\begin{equation*} (a + b)^n = \sum_{w \in \{a,b\}^n} w,
\end{equation*}
$$
the sum of all $2^n$ words of length $n$ over $a$ and $b$. If $ab = ba$, then
$$
\begin{equation*} (a + b)^n = \sum_{k=0}^{n} \binom{n}{k} a^k b^{n-k},
\end{equation*}
$$
and each binomial coefficient is a point. In general,
$(a + b)^n \neq a^n + b^n$.
:::

::: *Proof.* By induction on $n$, expanding as [1] expands a multinomial:
$$
\begin{equation*}
\begin{array}{lclll} (a + b)^{n+1} &=& (a + b)^n \cdot (a + b) && [\text{Definition 2}] \\
&=& \sum_{w \in \{a,b\}^n} w \cdot (a + b) && [\text{induction}] \\
&=& \sum_{w \in \{a,b\}^n} (wa + wb) && [\text{$\cdot$ is left distributive}] \\
&=& \sum_{w \in \{a,b\}^{n+1}} w && [\text{$+$ is associative}].
\end{array}
\end{equation*}
$$
If $ab = ba$, then a word with $k$ copies of $a$ is $a^k b^{n-k}$, and there are
$\binom{n}{k}$ such words. Their unit points add to the point $\binom{n}{k}$ by
Theorem 1. ◻
:::

**Live proof.** If $a (x) = x + 1$, then the points of $(a + 1)^4$ are a row of
Pascal's triangle:
$\langle 0 \rangle (a + 1)^4 = \langle 4, (4)3, (6)2, (4)1, 0 \rangle$. If
$b (x) = 2x$, then $ab \neq ba$, and all four words of $(a + b)^2$ survive:
$\langle 5 \rangle (a + b)^2 = \langle 7, 12, 11, 20 \rangle$.

```mtron_pre
2.{2}branch(plus(1),id())
0.{4}branch(plus(1),id())
5.{2}branch(plus(1),mult(2))
```

::: **Theorem 9** (A shared prefix factors). If $b,c \in \mathcal{F}$
and $a \in \mathcal{F}_m \cup \mathcal{F}_f \cup \mathcal{F}_{fm}$ is pure,
then $a \cdot b + a \cdot c = a \cdot (b + c)$, and for $m \leq n$,
$$
\begin{equation*}
a^m \cdot b + a^n \cdot c = a^m \cdot (b + a^{n-m} \cdot c).
\end{equation*}
$$
:::

::: *Proof.* The first equality is the left distributivity of the function
ring [1]. The second follows from it and Theorem 5, as $a^n = a^m \cdot a^{n-m}$.
The prefix must be pure: on the right it runs once for both members, so an
effectful $a$, a write or a print, would change what the expression does. It
must also take one object at a time, a map, filter or flatmap: an mtron branch
feeds its members one object at a time, so a reducer heading both members
reads one object in each, but the whole stream once it is shared. (A
distribution rewrite may state `{*}` on the branch it emits, making the
shipment whole; that is the plan's optimization, not the instruction's
default.) A common
suffix factors the other way, $b \cdot a + c \cdot a = (b + c) \cdot a$, by
right distributivity, but never a reducer $r \in \mathcal{F}_r$: the reduce
near-ring is not right distributive [1]. ◻
:::

**Live proof.** Two parallel expressions are one expression branched where
their instructions differ. Runs of `plus(1)` under the spans 2 and 3 share the
shorter run; a shared suffix merges after the branch; a shared reducer does
not merge after it, and does not factor ahead of it. The `branch_factor` rewrite
of the `/m` instruction set applies both equalities as normal forms: runs of one
instruction under different exact spans share the shortest, so
`branch({2}plus(1).mult(3),{3}plus(1).mult(4))` rewrites to
`{2}plus(1).branch(mult(3),plus(1).mult(4))`.

```mtron_pre
1.branch({2}plus(1).mult(3),{3}plus(1).mult(4))
1.{2}plus(1).branch(mult(3),plus(1).mult(4))
1.branch(plus(1).mult(2).plus(5),plus(1).mult(3).plus(5))
1.plus(1).branch(mult(2),mult(3)).plus(5)
1.branch(plus(1).count(),plus(2).count())
1.branch(plus(1),plus(2)).count()
{1,2}.branch(count().plus(1),count().plus(2))
{1,2}.count().branch(plus(1),plus(2))
```

**NOTES**:
`{1,2}.branch(plus(1).count(),plus(2).count())` is `{4}1` in mtron, each member
counting one object, where the split axiom of [1] applied to the whole stream
gives $\langle 2,3 \rangle r + \langle 3,4 \rangle r$, which is `{2}2`. A
reducer member is where the two readings part: is the per-object branch the
intended $+$? The rewrites agree with the branch as it runs: `branch_factor`
shares only a map, filter or flatmap. A distribution rewrite may state `{*}` on
the branch it emits (the whole stream per member); the instruction's own
default stays per-object.

## Coefficient Ranges

A coefficient may be a range $[m,n]$ with $m \leq n$. A point range stands
before its function in math, $[m,n]b$, and after the instruction in mtron,
`b{m,n}`; a span range stands as its exponent in math, $a^{[m,n]}$, and before
the instruction in mtron, `{m,n}a`. In mtron a range is written `{m,n}`, and
`{?}` is $[0,1]$, `{+}` is $[1,\infty)$ and `{*}` is $[0,\infty)$.

::: **Definition 3** (Span range). If $m \leq n$, then
$$
\begin{equation*}
a^{[m,n]} = \sum_{k=m}^{n} a^k = a^m + a^{m+1} + \cdots + a^n.
\end{equation*}
$$
:::

The unrolls $a^k$ are independent terms, and each yields its own results. By
the split axiom,
$$
\begin{equation*}
\langle x \rangle a^{[m,n]} = \sum_{k=m}^{n} \langle x \rangle a^k,
\end{equation*}
$$
so paths of different lengths meet only in that sum, at the end of every path.
A range is no uncertainty over its unrolls: every unroll is taken, and the
multiplicities are not weights that sum to one. The zero-step unroll is the
unity, $a^0 = 1$, which passes its object on. Independent as terms, the unrolls
need not be computed apart: they share their prefixes, and Theorem 10 takes them
all in one walk.

::: **Corollary 6** (Each unroll carries its own power of the point).
If $c \in \mathcal{C}$ and $m \leq n$, then
$(ca)^{[m,n]} = \sum_{k=m}^{n} c^k a^k$.
:::

::: *Proof.* By Definition 3, $(ca)^{[m,n]} = \sum_{k=m}^{n} (ca)^k$, and
$(ca)^k = c^k a^k$ by Theorem 7. ◻
:::

In mtron, `{2,3}a` answers what the branch of its unrolls, `branch(a.a,a.a.a)`,
answers when `a` takes one object at a time, and `{?}a` what `branch(id(),a)`
answers. The sum is computed when the instruction applies and is never written
into the code (see *Evaluating a Span*). As the code keeps the span, code read
as a pattern still matches `{?}neg()` as a run of none or one `neg()`.

**Live proof.** If $a (x) = x + 1$, then
$\langle 1 \rangle a^{[2,3]} = \langle 1 \rangle (a^2 + a^3) = \langle 3, 4 \rangle$
and $\langle 1 \rangle a^{[0,1]} = \langle 1, 2 \rangle$. By Corollary 6,
$\langle 1 \rangle (3a)^{[2,3]} = \langle (9)3, (27)4 \rangle$, a range on the branch the point stands for, while
the point on the range is taken once by each of its runs, $\langle 1 \rangle 3a^{[2,3]} = \langle (3)3, (3)4
\rangle$, and a multiplicity on the input counts once:
$\langle (2)1 \rangle 3a^{[2,3]} = \langle (6)3, (6)4 \rangle$.

```mtron_pre
1.{2,3}plus(1)
1.branch(plus(1).plus(1),plus(1).plus(1).plus(1))
1.{?}plus(1)
1.{2,3}{plus(1),plus(1),plus(1)}
1.{2,3}plus{3}(1)
{2}1.{2,3}plus{3}(1)
```

::: **Definition** (Point range). If $m \leq n$, then $[m,n]b$ is $b$ with point
coefficient $k$ for one $k$ with $m \leq k \leq n$:
$$
[m,n]b \in \{kb : m \leq k \leq n\}.
$$
In mtron it is written after the instruction, `b{m,n}`. Thus $[0,1]b$ is $0b$ or
$1b$: the optional, or maybe, `{?}` case, with $b$ absent or present once.
Likewise `{+}` is a point coefficient $k \geq 1$, and `{*}` is $k \geq 0$.
:::

If $b (x) = x + 2$, then $\langle 1 \rangle\, [0,1]\, b = \langle ([0,1])3 \rangle$:
a $3$ held $0$ or $1$ times, absent when held $0$ times.

```mtron_pre
1.plus{?}(2)
```

On a value, a point range reads the same way: `{?}3` states that there may or may not
exist a `3`, and its type is `int{?}::T`. With `test?<=int{**}`, the domain is `int{**}`,
any signed mass from $-\infty$ to $+\infty$, so `test()` aggregates all the objects on its
left and tests the aggregate against `int{?}::T` at once. Thus `3` and `{?}3` pass, with
mass $1$ and mass $0$ or $1$, while `{2}3`, `{-1}3`, and `{-2}3` fail, with masses $2$,
$-1$, and $-2$. Without that domain, `test()` would pull one object at a time: `{2}3` would
pass twice, testing `3` and then `3` again, yielding `{2}true`.

```mtron_pre
3.test?<=int{**}(int{?}::T)
{?}3.test?<=int{**}(int{?}::T)
{2}3.test?<=int{**}(int{?}::T)
{-1}3.test?<=int{**}(int{?}::T)
{-2}3.test?<=int{**}(int{?}::T)
```

**Generation.** If $a (x) = x + 1$, then a range from zero counts. By
Definition 3 and Corollary 1,
$$
\begin{equation*}
\langle 0 \rangle a^{[0,n]} = \sum_{k=0}^{n} \langle 0 \rangle a^k = \sum_{k=0}^{n} \langle k \rangle = \langle 0, 1, \ldots, n \rangle.
\end{equation*}
$$
A point on the step weighs the natural $k$ by its power, by Corollary 6:
$$
\begin{equation*}
\langle 0 \rangle (2a)^{[0,n]} = \sum_{k=0}^{n} 2^k \langle k \rangle = \langle 0, (2)1, (4)2, \ldots, (2^n)n \rangle,
\end{equation*}
$$
a stream of $\sum_{k=0}^{n} 2^k = 2^{n+1} - 1$ objects. The weights count
paths: $2a = a + a$ by Definition 1, so $(2a)^k = (a + a)^k$ is the sum of the
$2^k$ words of length $k$ over two copies of $a$ (Theorem 8), and every one of
them lands on $k$.

**Live proof.** With $n = 6$: the naturals to six, then the same seven values
weighted $1, 2, 4, \ldots, 64$, which is $2^7 - 1 = 127$ objects.

```mtron_pre
0.{0,6}plus(1)
0.{0,6}plus{2}(1)
```

An open range is the Kleene star [3],
$a^{[0,\infty)} = a^* = 1 + a + a^2 + \cdots$. If $a (x) = x + 1$, then
$\langle 0 \rangle a^* = \langle 0, 1, 2, 3, \ldots \rangle$: every natural at
once, the bounded generations above being its prefixes. A span range is a
generator. In mtron it is `0.{*}plus(1)`, which is
`start(0).branch(id(),plus(1),plus(1).plus(1),...)`. An open range has no last
unroll, so it is taken as $a^* = 1 + a \cdot a^*$, its unrolls on demand, each
one step past the last (Theorem 10), and it ends only where a run leaves the
domain of $a$ (Corollary 8). `0.{*}plus(1)` never does.

The type of an open range cannot be determined by walking it:
`0.{*}plus(1).type()` runs for infinity, as the walk never ends. A bounded range
can be typed from its unrolls: `0.{1,3}plus(1)` answers `1`, `2`, `3`, and its
type is `int{3}::T`.

A range'd span is the independent branches of increasing span, taken one at a
time. Thus `0.{0,3}plus(1)` answers as
`0.branch(id(), plus(1), plus(1).plus(1), plus(1).plus(1).plus(1))` does, emitting
`0`, `1`, `2`, `3` one at a time. The open range `0.{*}plus(1)` is the same walk
without end, and a reader takes a prefix, the first few naturals, without walking
all of it.

Laziness, however, is a point concept, not a span one: a *lazy barrier* is a
barrier whose domain point coefficient pages the left-hand side instead of gathering
it all. An `inst()` with domain `int{2}` pages `{1,2,3,4,5,6}` into `[1,2]`,
`[3,4]`, `[5,6]`, and with domain `int{3}` into `[1,2,3]`, `[4,5,6]`. The body
`>-[,]` merges each page into a `lst::T`. The page
size is exact: a domain of `int{4}` on six objects should fail, and a domain of
`int{3}` on five should fail after the first page, with only two objects left, as
the left-hand side does not meet the domain's point requirement. A partial page
is a bug.

```mtron_pre
0.branch(id(), plus(1), plus(1).plus(1), plus(1).plus(1).plus(1))
0.{0,3}plus(1)
0.{1,3}plus(1)
0.{1,3}plus(1).type()
{1,2,3,4,5,6}.inst?lst<=int{2}(){ >-[,] }
{1,2,3,4,5,6}.inst?lst<=int{3}(){ >-[,] }
{1,2,3,4,5}.inst?lst<=int{1,3}(){ >-[,] }
{1,2,3,4,5}.inst?lst<=int{1,3}(){ >-[,] }.type()
{[1,2,3],[4,5,6]}.test?{**}(lst[int{3}]{2}::T)
```

`{1,2,3,4,5}.inst?lst<=int{1,3}(){ >-[,] }.type()` is `lst{2}::T` — two pages.
The same type can be written `lst[int{3}]{2}::T`, and `test?{**}` is the shorthand
that gives one coefficient, `{**}`, for both dom and rng:
`{[1,2,3],[4,5,6]}.test?{**}(lst[int{3}]{2}::T)` is `true`.

## Evaluating a Span

Definition 3 sums independent unrolls, and the plain way to compute the sum takes them one at a time: the unroll
$a^k$ applies $a$ to the input $k$ times, so $a^{[m,n]}$ costs $\sum_{k=m}^{n} k$ applications, and an exact span
written out as its compose chain $a \cdot \cdots \cdot a$ is a term $n$ functions long. The unrolls share their
prefixes, and a shared prefix factors. Factored all at once, the sum is Horner's rule.

::: **Theorem 10** (A span range is one walk). If $a \in \mathcal{F}$ is pure and $m \leq n$, then
$$
\begin{equation*}
a^{[m,n]} = a^m \cdot (1 + a \cdot (1 + a \cdot (\cdots (1 + a)))),
\end{equation*}
$$
with $n - m$ factors of $a$ after $a^m$. So if $\langle x_0 \rangle = \langle x \rangle$ and
$\langle x_{k+1} \rangle = \langle x_k \rangle a$, then
$\langle x \rangle a^{[m,n]} = \sum_{k=m}^{n} \langle x_k \rangle$: each unroll is one step past the last.
:::

::: *Proof.* A pure prefix factors on a stream whatever it does to the stream, by the split axiom: if
$\langle x \rangle a = \langle y \rangle$, then
$\langle x \rangle (a \cdot b + a \cdot c) = \langle y \rangle b + \langle y \rangle c = \langle y \rangle (b + c) = \langle x \rangle a \cdot (b + c)$.
So
$$
\begin{equation*}
\begin{array}{lclll}
a^{[m,n]} &=& \sum_{k=m}^{n} a^m \cdot a^{k-m} && [\text{Definition 3, Theorem 5}] \\
&=& a^m \cdot \sum_{j=0}^{n-m} a^j = a^m \cdot a^{[0,n-m]} && [\text{shared prefix}] \\
a^{[0,j]} &=& 1 + \sum_{i=1}^{j} a \cdot a^{i-1} = 1 + a \cdot a^{[0,j-1]} && [\text{Definition 3, Theorem 5, shared prefix}],
\end{array}
\end{equation*}
$$
and unfolding $a^{[0,j]}$ down to $a^{[0,0]} = 1$ nests the $n - m$ factors. ◻
:::

Purity is the one condition, as in Theorem 9: the factored prefix runs once for every unroll it heads. The other
condition of Theorem 9, that the prefix take one object at a time, does not arise. The sum of Definition 3 is the split
axiom applied to the whole stream $\langle x \rangle$, so a reducer heads its unrolls as any function does. It is
mtron's branch, feeding its members one object at a time, that is not this sum.

::: **Corollary 7** (The cost of a walk). A walk of $a^{[m,n]}$ applies $a$ $n$ times, where the unrolls taken one at a
time apply it $\sum_{k=m}^{n} k = \frac{(n-m+1)(m+n)}{2}$ times.
:::

::: *Proof.* Each $\langle x_k \rangle$ is one application past $\langle x_{k-1} \rangle$, for $k = 1, \ldots, n$, and
the unroll $a^k$ alone applies $a$ $k$ times. ◻
:::

::: **Corollary 8** (A walk halts where its run leaves the domain). Read $a$ as partial on its domain $D$, with
$\langle x \rangle a = \langle\rangle$ for $x \notin D$. If a run $\langle x_k \rangle$ holds no object of $D$, then
$\langle x_{k+1} \rangle = \langle\rangle$, and $\langle\rangle a^j = \langle\rangle$ for every $j$, so every later
unroll adds $0$: the walk halts there. A reducer is the exception, as its domain is the streams themselves: it runs on
the empty stream by the reduce apply axiom of [1], $\langle\rangle r = \langle r (\langle\rangle) \rangle$, and its walk
steps on.
:::

::: *Proof.* A function that is no reducer applies to a run object by object (the split axiom), each object outside
$D$ adding $\langle\rangle$, and it maps the empty stream to the empty stream. ◻
:::

**Live proof.** If $a (x) = x + 1$, then the unroll $a^k$ from $0$ holds $k$ (Corollary 1), which is also what it costs
taken alone: the thousand runs of $a^{[1,1000]}$ sum to the $\sum_{k=1}^{1000} k = 500{,}500$ applications of its
unrolls one at a time. The walk takes $1{,}000$.

```mtron_pre
0.{1,1000}plus(1).count()
0.{1,1000}plus(1).sum()
```

If $s$ sums a stream, then $\langle 1, 2, 3 \rangle s^{[0,1]} = \langle 1, 2, 3 \rangle + \langle 6 \rangle$, the split
over the whole stream, while a branch that feeds $s$ one object at a time sums each alone,
$\langle (2)1, (2)2, (2)3 \rangle$. If $c$ counts a stream, then
$\langle 1, 2, 3 \rangle c^{[1,2]} = \langle 3 \rangle + \langle 1 \rangle$. A step that takes one object at a time
walks object by
object: $\langle 1, 2 \rangle a^{[0,2]} = \langle 1, 2 \rangle + \langle 2, 3 \rangle + \langle 3, 4 \rangle$.

```mtron_pre
{1,2,3}.{0,1}sum()
{1,2,3}.branch(id(),sum())
{1,2,3}.{1,2}count()
{1,2}.{0,2}plus(1)
```

If $f$ reads the field $a$ of a record, then
$\langle [a \Rightarrow [a \Rightarrow 5]] \rangle f^{[0,5]} = \langle [a \Rightarrow [a \Rightarrow 5]], [a \Rightarrow 5], 5 \rangle$:
$5$ is no record, so the walk halts there, three runs short of five (Corollary 8). The open walk halts the same way at a
record without the field, and a count steps on from nothing:
$\langle\rangle c^{[1,2]} = \langle 0 \rangle + \langle 1 \rangle$.

```mtron_pre
[a=>[a=>5]].{0,5}>>(a)
[a=>[a=>[b=>5]]].{*}>>(a)
{1,2,3}.is(gt(5)).{1,2}count()
```

In mtron, `{n}a` and `{m,n}a` are each one instruction, and the processor walks it: the input, then each run one step
past the last, the runs from $m$ on kept, until the run $n$ or a run that leaves the domain of `a`. The point
coefficient on the domain, the right side of the `<=` token, denotes the lower and upper point boundary the
instruction requires of incoming objects before it can evaluate. For instance, `plus?int<=int(...)` returns a single
`int` for every incoming `int`. Similarly, `sum?int<=int{*}()` consumes every incoming `int` and returns a single
`int`. A step compiled for the type of its first run is resolved again for a run of another
type, as each copy of an unrolled chain was compiled against its own input: `1.{2}as(str::T)` casts an `int` to the
`str`
`'1'`, and its second run casts that `str`, which the cast compiled for an `int` never was.

```mtron_pre
1.{2}as(str::T)
1.as(str::T).as(str::T)
```

The walk replaced two naive evaluations of a span. The parser wrote an exact span out as its compose chain, so
`0.{10}plus(4)` compiled to eleven instructions, where it now compiles to two. A closed range recomputed every unroll
from its input, so `{1,1000}` took 500,500 steps, an effectful step ran once per unroll it headed rather than once per
step, and a range on a reducer that started at one ran the reducer one object at a time: `{1,2,3}.{1,2}count()`
answered $\langle (6)1 \rangle$. The compilation tables of the span and of the chain the parser used to write out:

```mtron_pre
0.{10}plus(4).explain()>>format
0.plus(4).plus(4).plus(4).plus(4).plus(4).plus(4).plus(4).plus(4).plus(4).plus(4).explain()>>format
```

A span is mtron's own `repeat` written as a coefficient. `repeat(code=>a,emit=>p,until=>q)` applies `a` to its object
again and again. Before each application it emits the object if `p` holds, and once `q` holds it stops and passes the
object on; `loop()` reads how many times `a` has applied. The emit predicate is the lower bound of the sum of
Definition 3, and the until predicate is its upper bound:

| span     | repeat                                                            | the sum                      |
|----------|-------------------------------------------------------------------|------------------------------|
| `{n}a`   | `repeat(code=>a,until=>loop().is(eq(n)))`                         | $a^n$                        |
| `{0,n}a` | `repeat(code=>a,emit=>true,until=>loop().is(eq(n)))`              | $1 + a + \cdots + a^n$       |
| `{m,n}a` | `repeat(code=>a,emit=>loop().is(gte(m)),until=>loop().is(eq(n)))` | $a^m + \cdots + a^n$         |
| `{m,}a`  | `repeat(code=>a,emit=>loop().is(gte(m)))`                         | $a^m + a^{m+1} + \cdots$     |
| `{*}a`   | `repeat(code=>a,emit=>true)`                                      | $a^* = 1 + a + a^2 + \cdots$ |

<aside class="margin-footnote">

In the fourth row, `loop()` counts every iteration. At what count should it stop?

The ability of a system to represent its own behavior does not entail the ability of that system to control its own behavior.

</aside>

The until predicate passes on the object it stops at, so `{n}a` needs no emit. An open span has no until: its repeat
ends where a run is empty, which is where the walk halts (Corollary 8). The walk is this repeat with its loop count kept
on the instruction rather than in a loop frame, and an engine that loops natively runs the same repeat: a span range on
a graph step is pushed down as the graph's own repeat.

```mtron_pre
0.{2,4}plus(1)
0.repeat(code=>plus(1),emit=>loop().is(gte(2)),until=>loop().is(eq(4)))
1.{4}mult(2)
1.repeat(code=>mult(2),until=>loop().is(eq(4)))
[a=>[a=>[b=>5]]].{*}>>(a)
[a=>[a=>[b=>5]]].repeat(code=>>>(a),emit=>true)
```

An engine that does not loop takes no span. A rewrite matches a pattern of single applications, and a spanned step is a
run: `{2}count()` is $c^2$, the count of a count, and a native count that took it for $c$ answered the count of the
rows.
So a spanned step stays in the plan and walks over the native answer, as the rewriter's own laws leave a run where it
is: the unit law drops the identity `plus(0)`, a single application, and leaves the run `{2}plus(0)` to the walk.

```mtron_pre
5.plus(0).explain()>>desc>>insts
5.{2}plus(0).explain()>>desc>>insts
5.{2}plus(0)
```

## Negative Spans: the Converse

A span counts the steps of a run, and a negative span counts them backward. The backward step is not an inverse that
cancels the forward one, as a function that sends two objects to one place cannot be undone. It is the function's
*converse*: the relation the function states, read from its other end [4].

Read a function as that relation, with multiplicities. If $a \in \mathcal{F}$, let $\mu_a (x,y)$ be the coefficient of
$y$ in $\langle x \rangle a$, so that $\langle x \rangle a = \sum_y \mu_a (x,y)\, y$, each output once by the bulk
axiom.
By the apply, split and bulk axioms, composition multiplies these relations as matrices,
$\mu_{a \cdot b} (x,z) = \sum_y \mu_a (x,y)\, \mu_b (y,z)$; by the split and merge axioms, a branch adds them,
$\mu_{a + b} = \mu_a + \mu_b$; and a point scales them, $\mu_{ca} = c\, \mu_a$.

::: **Definition 4** (Converse). The *converse* $a^{\smile}$ of $a \in \mathcal{F}$ is the relation of $a$ read from its
other end, $\mu_{a^{\smile}} (y,x) = \mu_a (x,y)$:
$$
\begin{equation*}
\langle y \rangle a^{\smile} = \sum_x \mu_a (x,y)\, x,
\end{equation*}
$$
every object that $a$ sends to $y$, as often as $a$ sends it there.
:::

The converse is a stream function only where each object has finitely many preimages. A constant has every object as a
preimage of its value, and a count every stream of its size, so neither converse can be listed.

::: **Definition 5** (Negative span). If $n \in \mathbb{N}$, then $a^{-n} = (a^{\smile})^n$, and a span range
$a^{[m,n]} = \sum_{k=m}^{n} a^k$ (Definition 3) may cross zero. In mtron a negative span is written `{-n}a`, and a range
`{-m,n}a`.
:::

::: **Theorem 11** (The converse is an involution). If $a,b \in \mathcal{F}$ and $c \in \mathcal{C}$, with
$\mathcal{C}$ commutative, then
$$
\begin{equation*} (a + b)^{\smile} = a^{\smile} + b^{\smile}, \quad (a \cdot b)^{\smile} = b^{\smile} \cdot a^{\smile}, \quad (ca)^{\smile} = c\, a^{\smile}, \quad (a^{\smile})^{\smile} = a, \quad 1^{\smile} = 1, \quad 0^{\smile} = 0.
\end{equation*}
$$
:::

::: *Proof.* Each equality is one of the relations read from its other end:
$$
\begin{equation*}
\begin{array}{lclll}
\mu_{(a + b)^{\smile}} (y,x) &=& \mu_a (x,y) + \mu_b (x,y) = \mu_{a^{\smile} + b^{\smile}} (y,x) && [\mu_{a+b} = \mu_a + \mu_b] \\
\mu_{(a \cdot b)^{\smile}} (z,x) &=& \sum_y \mu_a (x,y)\, \mu_b (y,z) && [\text{composition}] \\
&=& \sum_y \mu_{b^{\smile}} (z,y)\, \mu_{a^{\smile}} (y,x) = \mu_{b^{\smile} \cdot a^{\smile}} (z,x) && [\text{$\mathcal{C}$ commutes, Definition 4}] \\
\mu_{(ca)^{\smile}} (y,x) &=& c\, \mu_a (x,y) = \mu_{c\, a^{\smile}} (y,x) && [\mu_{ca} = c\, \mu_a].
\end{array}
\end{equation*}
$$
Read twice from the other end, a relation reads from its first end again, and $\mu_1 (x,y)$, which is $1$ where
$x = y$ and $0$ elsewhere, reads the same from both ends, as $\mu_0 = 0$ does. ◻
:::

So the stream ring with its converse is a ring with an involution, a $*$-ring. Over the complex numbers the involution
conjugates the coefficient as well, $(ca)^{\smile} = \bar{c}\, a^{\smile}$, and the converse of a quantum walk is its
adjoint: the conjugate transpose with which [1] inverts a wave. The adjoint of a unitary is its inverse.

Definition 4's $\mu$ is a matrix — rows are inputs, columns are outputs — and the converse is its transpose. Theorem
11's
first three equalities are then the three facts about transposes, $(A + B)^T = A^T + B^T$, $(AB)^T = B^T A^T$ and
$(cA)^T = c\, A^T$, and the fourth is transposing twice. A function on objects maps one object to one object; a relation
maps one object to many. metatron operates on streams, so a stream function takes a stream, an element of
$\mathcal{P}(A)$, to a stream, an element of $\mathcal{P}(B)$. Over a full stream evaluation it is therefore
many-to-many, and realizes a relation, not a function, per se. Reading the table backward, an output $y$ answers with
its fiber, every $x$ with $\mu_a(x,y) > 0$, as many objects as $a$ sends there. The converse is again a function on
objects exactly where each output has at most one preimage, and a relation wherever an output has more than one. It
needs no repair: the transpose has the same entries, read from the other end. A reciprocal has no such reading: a
number's table is a single entry, so the only way back is a division, and $0$ has no quotient, which is why a total
division has to add a nullity, $\bot$, while the converse needs none. Whether the converse is an inverse is therefore a
question about the table's fibers, and Corollary 9 answers it.

::: **Corollary 9** (A converse is no inverse). If $a$ is a bijection,
then $a \cdot a^{\smile} = a^{\smile} \cdot a = 1$,
and $a^{-1}$ is the inverse of $a$. In general $a \cdot a^{\smile} \neq 1$.
:::

::: *Proof.* If $a$ is a bijection, then $\mu_a (x,y)$ is $1$ where $y = a (x)$ and $0$ elsewhere, so
$\mu_{a \cdot a^{\smile}} (x,x') = \sum_y \mu_a (x,y)\, \mu_a (x',y)$ is $1$ where $a (x) = a (x')$, which is where
$x = x'$, as $a$ is injective. That is $\mu_1$, and the other order is the same with the bijection $a^{\smile}$. If
instead $a$ sends two objects to one, $a (x) = a (x') = y$ with $x \neq x'$, then
$\langle x \rangle a \cdot a^{\smile} = \langle y \rangle a^{\smile} = \langle x, x' \rangle \neq \langle x \rangle$. ◻
:::

The forward run and the backward run cancel only at a bijection, where the converse is the inverse. In a graph, `out()`
read backward is `in()`, and `out().in()` reaches the siblings of a vertex, not the vertex alone.

::: **Theorem 12** (Signed spans add when their signs agree). If $a \in \mathcal{F}$ and $m,n \in \mathbb{Z}$ with
$mn \geq 0$, then $a^m \cdot a^n = a^{m+n}$.
:::

::: *Proof.* If $m,n \geq 0$, this is Theorem 5. If $m,n \leq 0$, then
$a^m \cdot a^n = (a^{\smile})^{-m} \cdot (a^{\smile})^{-n} = (a^{\smile})^{-m-n} = a^{m+n}$ by Definition 5 and Theorem
5
for $a^{\smile}$. If $m > 0 > n$, the law holds for a bijection and fails in general, as $a \cdot a^{-1} \neq a^0$
(Corollary 9). ◻
:::

::: **Theorem 13** (A negative span keeps the power of the point). If $a \in \mathcal{F}$, $c \in \mathcal{C}$, with
$\mathcal{C}$ commutative, and $n \in \mathbb{N}$, then $(ca)^{-n} = c^n a^{-n}$.
:::

::: *Proof.*
$$
\begin{equation*}
\begin{array}{lclll} (ca)^{-n} &=& ((ca)^{\smile})^n && [\text{Definition 5}] \\
&=& (c\, a^{\smile})^n && [\text{Theorem 11}] \\
&=& c^n (a^{\smile})^n = c^n a^{-n} && [\text{Theorem 7, Definition 5}].
\end{array}
\end{equation*}
$$
◻
:::

The point does not invert: a run backward follows as many paths as the run forward, so Theorem 7 holds for every
integer span, with the point to the power $|n|$.

::: **Corollary 10** (A range across zero walks both ways). If $m,n \in \mathbb{N}$, then
$a^{[-m,n]} = (a^{\smile})^{[1,m]} + a^{[0,n]}$: from its input, the walk of Theorem 10 runs backward through
$a^{\smile}$ and forward through $a$.
:::

::: *Proof.* Definition 3, with the sum split at zero, and Definition 5. ◻
:::

::: **Theorem 14** (A filter is its own converse). If $f \in \mathcal{F}$ is a filter,
$\langle x \rangle f \in \{\langle x \rangle, \langle\rangle\}$, then $f^{\smile} = f$.
:::

::: *Proof.* $\mu_f (x,y) = 0$ wherever $y \neq x$, and a relation that holds only where $x = y$ reads the same from
both
ends. ◻
:::

Each coefficient carries its own sign. A negative point is the additive inverse: $a + (-1)a = (1 - 1)a = 0$ by
Theorems 1 and 4, so copies of opposite sign cancel. A negative span is the converse, which reverses and cancels only at
a bijection. The point's sign belongs to $+$ and the span's to $\cdot$, as the coefficients themselves do.

**Live proof.** If $a (x) = x + 2$, then $a^{\smile} (x) = x - 2$, a bijection's converse being its inverse, so
$\langle 4 \rangle a^{-1} = \langle 2 \rangle$, and if $b (x) = x + 1$, then $\langle 5 \rangle b^{-1} \cdot b =
\langle 5 \rangle$ (Corollary 9). Runs of one sign add, $b^{-1} \cdot b^{-1} = b^{-2}$ (Theorem 12). Negation is its own
converse, and a real doubling's converse is a halving.

```mtron_pre
4.{-1}plus(2)
5.{-1}plus(1).{1}plus(1)
5.{-2}plus(1)
5.{-1}plus(1).{-1}plus(1)
5.{-1}neg()
5.0.{-1}mult(2.0)
5.0.{-1}mult(2.0).mult(2.0)
```

A range across zero walks both ways (Corollary 10): $\langle 5 \rangle b^{[-1,1]} = \langle 4, 5, 6 \rangle$ and
$\langle 0 \rangle b^{[-3,3]} = \langle -3, \ldots, 3 \rangle$. In a graph, `{-1,1}out()` is `in()`, `id()` and `out()`
at once.

```mtron_pre
5.{-1,1}plus(1)
0.{-3,3}plus(1)
```

A negative point cancels and a negative span reverses: $3 + (-1)3 = 0$, and
$\langle 5 \rangle (b + (-1)b) = \langle 6, (-1)6 \rangle = \langle\rangle$,
while $\langle 5 \rangle b^{-1} = \langle 4 \rangle$.

```mtron_pre
{3,{-1}3}.count()
5.branch(plus(1),plus{-1}(1)).count()
5.{-1}plus(1)
```

A negative span keeps the point as a positive one does: `{-n}a{c}` is $c$ lanes of the backward run, $c\,a^{-n}$,
so `5.{-1}plus{3}(1)` is `{3}4` and `5.{-2}plus{3}(1)` is `{3}3`, as `5.{2}plus{3}(1)` is `{3}7`. The run of the
pointed term backward, Theorem 13's $(ca)^{-n} = c^n a^{-n}$, is the converse step pointed at each step.

```mtron_pre
5.{2}plus{3}(1)
5.{-1}plus{3}(1)
5.{-2}plus{3}(1)
5.minus{3}(1).minus{3}(1)
```

In mtron, an instruction declares its converse in its `?decq` claim, as the contract it runs backward:
`plus?int<=int(int)` names `minus?int<=int(int)`, and `neg` names itself. The walk of Theorem 10 splits a span at zero
and runs a negative length as that many steps of the converse. An instruction that declares none has no backward run to
compute, and that part of its span stays as code on its input, `start(x).{-n}inst`: in limbo, unable to reach a normal
form. With no declared converse there is no declared algorithm for the backward step, so the negative part remains
curled up and unrealized. Integer `mult` declares none, as division truncates, and the converse of a count cannot be
listed. A claim's *inverse* is another thing: a retraction in the standard sense, which cancels in one order,
$f \cdot g = 1$, while a converse cancels in neither order except at a bijection (Corollary 9). A value is a constant
(Corollary 2), whose converse relates its value to every object. A value therefore takes no negative span as a final
value: `3{-1}` cannot be expressed. Mid-computation, however, a negative span can still be operated on: juxtaposed with
`3{1}`, a `3{-1}` merges with it to `0`, the identity of the carrier set of `int`, so the negative span may resolve
itself out of the computation and the final result need not carry a negative span. A type used as a step is a filter,
and so its own converse (Theorem 14): a filter answers itself backward by form, so a negative span of it is the filter,
and the point rides along (Theorem 11).

```mtron_pre
5.{-1}is(gt(3))
1.{-2}isa(int::T)
1.{-2}isa{3}(int::T)
```

<aside class="deep-dive">

### Wheel Theory, Side by Side

A *wheel* [[5]](#references) is what a ring becomes when division is made total, and it answers a question a negative
span answers too: what is a function composed with its own backward direction? A ring says the identity, and only for a
unit. A wheel gives every element a reciprocal `/`, keeps $/(/x) = x$ and $/(xy) = /x/y$, and admits that the product
need not be the identity: $x \cdot /x = 1 + 0x/x$, with a point at nullity that absorbs every sum, $\bot = 0/0$ and
$\bot + x = \bot$. Its fractions keep the pairs a localization discards, so $0$ is a denominator like any other. Written
as $f \cdot f^{-1}$, the product is the identity in a ring, the identity plus a defect in a wheel, and here the objects
a step does not tell apart: the identity where $f$ is one-to-one, and its fiber where it is not. Set the coefficient's
law beside the function's, and the theories line up:

| wheel                                               | stream ring with the converse                                                     | the relation                                                                                  |
|-----------------------------------------------------|-----------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------|
| $/(/x) = x$                                         | $(a^{\smile})^{\smile} = a$                                                       | shared: the backward step is a reflection                                                     |
| $/(xy) = /x/y$                                      | $(a \cdot b)^{\smile} = b^{\smile} \cdot a^{\smile}$                              | shared, order reversed: $\cdot$ does not commute (Theorem 6)                                  |
| $c \mapsto /c$ is multiplicative, not additive      | $\smile$ is both (Theorem 11)                                                     | differs: a reciprocal moves values, a transpose moves relations                               |
| $(x+y)z + 0z = xz + yz$                             | $a \cdot b + a \cdot c = a \cdot (b + c)$ for pure $a$ (Theorem 9)                | differs in repair: a defect term there, a restriction here                                    |
| $x - x = 0x^2$                                      | $a \cdot a^{\smile} \neq 1$ in general (Corollary 9)                              | shared thesis: a reflection is no group inverse                                               |
| $\{x : 0x = 0\}$ is a commutative ring              | $\{a : a \cdot a^{\smile} = 1\}$ is the injections: one way, $a$ then its converse, each $x$ comes back alone; with $a^{\smile} \cdot a = 1$ too, the bijections | shared: the defect-free part, where the reflection is an inverse the other way as well |
| $\bot = 0/0$, $\bot + x = \bot$                     | limbo, `start(x).{-n}inst`                                                        | shared intent: reify the missing witness; different device: a value vs. a blocked computation |
| $/0 = \bot$ is forced, $0 \cdot 0 = 0$              | $0^{\smile} = 0$, and $0a = 0$ (Theorem 4)                                        | differs: the stream's zero is a true zero, so no defect term $0z$ arises                      |
| $x^m \cdot (/x)^n$ does not reduce to $x^{m-n}$     | $a^m \cdot a^n = a^{m+n}$ only when $mn \geq 0$ (Theorem 12)                      | shared: a reflection does not make a group                                                    |
| a coefficient's reciprocal is total: $c \mapsto /c$ | $(ca)^{-n} = c^n a^{-n}$ (Theorem 13)                                             | differs: the lanes are kept and the point is exponentiated, never inverted                    |

**The product, on functions.** Apply $a \cdot a^{\smile}$ to $x$: $a$ sends $x$ to $a (x)$, and $a^{\smile}$ sends that
back to everything $a$ sent there, so the answer is $x$'s fiber — $x$ alone where $a$ is one-to-one, and $x$ with its
siblings where $a$ collapses two objects into one.

```tikzd fig=fig-02 alt="figure 2"
\begin{equation*}
% two function tables: the solid arrows are f, the bowed ones its converse, in mred.
% ink is white because the article page is dark (render-tikz.py --ink white).
\begin{tikzpicture}[
  fwd/.style={thick, ->, >=stealth},
  bwd/.style={thick, ->, >=stealth, color=mred, line width=1.1pt},
  head/.style={font=\small},
  note/.style={font=\footnotesize, align=center, text width=5.6cm}
]
% ---- (a) a bijection: the converse is the inverse
\node[head] at (0,2.0) {$x$};
\node[head] at (2.4,2.0) {$f(x)$};
\draw[thick] (-0.45,1.72) -- (2.85,1.72);
\node (a) at (0,1.15) {$a$};
\node (b) at (0,0.35) {$b$};
\node (c) at (0,-0.45) {$c$};
\node (d1) at (2.4,1.15) {$1$};
\node (d2) at (2.4,0.35) {$2$};
\node (d3) at (2.4,-0.45) {$3$};
\draw[fwd] (a) -- (d1);
\draw[fwd] (b) -- (d2);
\draw[fwd] (c) -- (d3);
\draw[bwd] (d1) to[bend left=28] (a);
\draw[bwd] (d2) to[bend left=28] (b);
\draw[bwd] (d3) to[bend left=28] (c);
\node[font=\scriptsize] at (1.2,1.34) {$f$};
\node[note] at (1.2,-1.5) {(a) a bijection: the same pairs read backward, so $f^{\smile}=f^{-1}$};
% ---- (b) two inputs, one output: the converse is a relation, not a function
\node[head] at (6.0,2.0) {$x$};
\node[head] at (8.4,2.0) {$f(x)$};
\draw[thick] (5.55,1.72) -- (8.85,1.72);
\node (a2) at (6.0,1.15) {$a$};
\node (b2) at (6.0,0.35) {$b$};
\node (c2) at (6.0,-0.45) {$c$};
\node (e1) at (8.4,0.75) {$1$};
\node (e3) at (8.4,-0.45) {$3$};
\draw[fwd] (a2) -- (e1);
\draw[fwd] (b2) -- (e1);
\draw[fwd] (c2) -- (e3);
\draw[bwd] (e1) to[bend right=20] (a2);
\draw[bwd] (e1) to[bend left=20] (b2);
\draw[bwd] (e3) to[bend left=25] (c2);
\node[note] at (7.2,-1.5) {(b) two inputs, one output:\\ $1^{-1}=\{a,b\}$ is a relation, not a function};
\end{tikzpicture}
\end{equation*}
```

Panel (a) is the one-to-one case: read backward, the table gives one object per image again, so the converse is a
function and is the inverse. Panel (b) is the collapse, where $1$ answers $\{a, b\}$ — one object to two, which no
function may do and a relation may. The graph sentence above is panel (b) on a graph: `out().in()` reaches a vertex's
siblings, never the vertex alone. The other order starts from $y$: $a^{\smile} \cdot a$ answers $y$ as many times as
objects reach it, and nothing where none does, so each $y$ carries the point of its in-degree. Both orders give the
identity exactly on the bijections, which is the part of the composition monoid a wheel carves out as its ring part
$\{x : 0x = 0\}$. The point needs no wheel: it is a count of lanes, and counts add and cancel. The span does, because
the integer powers of a step are a group only where the step is invertible (Theorem 12).

A shift's converse is its inverse in both orders, a lane count cancels like a signed number, and a backward run keeps
the lanes it had (Theorem 13):

```mtron_pre
4.{-1}plus(2).plus(2)
4.plus(2).{-1}plus(2)
7.branch(plus{-4}(3),plus{4}(3)).count()
7.{-2}plus(4)
7.{-2}plus{5}(4)
```

**What each keeps of the failure.** A wheel's defect is a number, and $\bot$ absorbs it, so the failure itself is lost.
The converse's defect is the objects: the fiber, $k$ objects, whose count reads back as the point $k$. That is the
difference between inverting a value and reversing a function. A number has no table to transpose, so its only backward
reading is a reciprocal, and $0$ has none — hence a nullity that swallows what it touches. A function's table can be
transposed exactly, with the same entries, so its backward reading never needs a bottom: whether the converse is again a
function is a question of whether each output has at most one preimage. A reciprocal is not even linear —
$/(1+1)$ is $1/2$ in the wheel of fractions where $/1 + /1$ is $2$ — and a transpose is linear.

**The one hole a wheel names.** Nullity, which a wheel needs exactly where the backward reading is no total function.
$0$ has no reciprocal, and the function counterparts are the steps whose converse cannot even be listed: a constant,
every object being a preimage of its value, and a `count`, every stream of its size. mtron does not answer with a
number; it leaves the span as code on its input. The milder case is a converse that exists as a relation but is no
function on the instruction's type, and integer `mult` is it, since the only candidate converse, division, truncates:

```mtron_pre
7.{-1}mult(3)
```

Real `mult` declares its converse — halving stays a real, `5.0.{-1}mult(2.0)` is `2.5` — where integer `mult` declares
none, so `7.{-1}mult(3)` is `start(7).{-1}mult?int<=int(3)`: the contract named, the step untaken, and `run` answers
itself. A wheel would give this the bottom $\bot$; mtron gives it a step it cannot take. The two holes are then the same
kind: $0$ has no reciprocal at all, and integer `mult`'s converse is no function on the integers, so neither is closed
by
declaring one more contract. The hole that *was* a declaration — a filter, whose converse Theorem 14 gives for free — is
closed: `is()`, `isa()`, and every type used as a step answer themselves backward (the NOTES below).

**The reciprocal the article declined.** A wheel's `/` on the coefficient would invert the lane count: three lanes read
backward would be a third of a lane. A function's converse does no such thing: it keeps the same pairs, read from the
other end, and Theorem 13 keeps the lanes and raises the point to $|n|$. The wheel is the converse read where there is
no table to transpose: the same involution and the same failing law, differing in what each keeps of the failure — a
nullity there, the objects here.

<small>*The authors would like to thank [Ryan Wisnesky](https://wisnesky.net/) for bringing wheel theory to our
attention.*</small>

</aside>

**NOTES**:

- Every filter answers its own converse by form (Theorem 14): `5.{-1}is(gt(3))` is `5.is(gt(3))`, `1.{-2}isa(int::T)`
  is `1`, and a type used as a step is its own converse. What stays in limbo is where the converse is no function on
  the type: integer `mult`'s truncating division, and a `count`, whose preimages cannot be listed.
- A lst read as a word has its reversal for its converse (Claim 21 of
  ring-theoretic-distributed-structures.md): a span after the brackets is the lst's power, so `[1,2,3]{-1}` is
  `[3,2,1]`, and `pow(-1)` is the same span at run time. The lst's `reverse()` retired with it.
- On a rel, mtron's `conv()` swaps the ends, so `(1=>2).conv()` is `2=>1`. The arrow $x \Rightarrow y$ is the
  matrix with a $1$ at row $x$ and column $y$ [2], so the swap is its transpose, the converse
  $(x \Rightarrow y)^{\smile} = y \Rightarrow x$. Its additive inverse is the point, `(1=>2).neg()` is `{-1}(1=>2)`.
- A lst under test reads a point as mass at its index and unrolls a span along the lst's indices. The point at
  index 0 must be a single `int`, mass `{1}`: `[{-1}3,4]` fails `lst[int]`, and so would `[{10}3,4]` — the
  negative is no consequence, only that it is not `{1}`. A span unrolls instead: `[3{3},'3']` is `[3,3,3,'3']`, so
  `lst[int{+},str]` accepts it, where `lst[int{+}]` fails on `'3'`, not on the span.

## Point and Span Coefficients in Type Systems

A type is an object too, and it answers the two coefficients its own way. The point counts copies of the object the
type describes; the span counts repetitions of the type's own description. Off an axis — a step, a branch — the type is
a predicate and repetition collapses; on an axis — a lst, an argument list, a bracket — the type is a token and
repetition extends.

**Off an axis, a type is a filter.** A type used as a step passes objects of that type and nothing else:
$\langle x \rangle T = \langle x \rangle$ for a `T`, and $0$ otherwise. A filter is idempotent, $T \cdot T = T$, so a
span of a type is a power of an idempotent: `{4}int::T` is four `int::T`s, which is `int::T`. A point is a sum,
$cT = T + \cdots + T$, and makes copies: `{2}int{3}::T` is `int{3}::T` — three checks of an object's mass, not nine —
and `{0}int{3}::T` is `id{3}()`. The same rule types a term: `{n}a{c}` carries $c$ in its own type, while a run of $n$
pointed steps carries Theorem 7's $c^n$ — `type()` reads a term's point, `cc()` the coefficient of that type — so
`5.{2}plus{3}(1).type()` is `int{3}::T`, while two pointed steps are nine. The compiler types a span by its runs, never
by its span times its point: `{3}5{3}` is nine copies as a value, but `0.{10}plus(4)` is typed one `int`, not ten.

```mtron_pre
5.{2}plus{3}(1).type().cc()
5.plus{3}(1).plus{3}(1).type().cc()
5.plus(1).id{3}().type().cc()
```

**On an axis, a span extends.** A lst, an argument list and a bracket are axes: they hold entries, and there `{n}`
counts entries. The power is concatenation, whose unit is `[]`, and that monoid is free, so nothing collapses:
`lst[int{4}]` is four `int`s in four slots, runs add (`lst[int{2},int,int]` is `lst[int{4}]`), and the point is the
mass at one slot — `lst[{4}int]` is one slot holding four ints. The same holds for objects in a bracket:
`[{4}int::T]` is four `int::T` slots, so `1-<[{4}int::T]` is `[1,1,1,1]`, where `[int{4}::T]` is one slot of mass four
and `1-<[int{4}::T]` is `[{4}1]`. An instruction is no token: on an axis its span is still its power, so
`1-<[{2}plus(1),{3}mult(2)]` maps one object over two instructions, `[3,8]`, and `1-<[plus(1)]{2}` lays `plus(1)` along
two slots by the lst's span. `?` is `isa`, whose operand is an argument list, so `1?{4}int::T` is
`1.isa(int::T,int::T,int::T,int::T)`, which `isa` reads as one check. And the point does not spread into the container:
`[3{4}]` is laid out as `[3,3,3,3]`, which `lst[int{2},int,int]` accepts, while `[{4}3]` — four copies at one slot — is
not.

```mtron_pre
1.branch({2}int{3}::T,str::T)
'a'.branch({0}int{3}::T,bool::T)
1-<[{4}int::T]
1-<[int{4}::T]
1-<[{2}plus(1),{3}mult(2)]
1-<[plus(1)]{2}
1?{4}int::T
[3{4}].?lst[int{2},int,int]::T
[{4}3].?lst[int{2},int,int]::T
[{4}3].?lst[{4}int]::T
```

**The type of a range.** The same term is a function in one place and a type in another. As a function the type is a
filter and its point is a branch: `int{2}::T` is `int::T + int::T`, so `1.map(int{2}::T)` answers `{2}1`. Inside `isa`
the same term is a requirement — the mass the object must have: `int{2}::T` reads "an object that has been summed," so
`1.isa(int{2}::T)` drops the 1 where `1.isa(int::T)` keeps it, and `int{2,5}::T` accepts masses two through
five.

```mtron_pre
1.map(int{2}::T)
1.isa(int{2}::T)
1.isa(int::T)
{1,2}.isa?int{*}<=int{*}(int{2}::T)
{1,2,3}.isa?int{*}<=int{*}(int{2}::T)
{1,2,3}.isa?int{*}<=int{*}(int{2,5}::T)
{1,2,3,4}.isa?int{*}<=int{*}(int{2,5}::T)
{1,2,3}.isa?int{*}<=int{*}(int{1,5}::T)
```

`isa` reads one object at a time unless a barrier, `{*}` on the dom, says the stream is one object:
`{1,2}.isa?int{*}<=int{*}(int{2}::T)` tests the stream's mass, so the dom coefficient is what a type measures — a stream
of
one type's members carries its total, `{1,2,3}.type()` being `int{3}::T`, and point ranges add, `plus{?}` twice
answering
`int{0,2}::T`. A span range is that count run by run, each run taking its point once: `{m,n}a{c}` gives `c` per object,
and a closed range over a one-object step carries $c\,(n - m + 1)$ — `1.{2,3}plus{3}(1).type()` is `int{6}::T`,
`1.{2,3}plus{2,3}(1).type()` is `int{4,6}::T`. The span never raises the point — its exponent is the run's — and an
open range has no last unroll to sum: the generator's case.

## Conclusion

**NOTES**:

- Two coefficients, one per ring operation: the point iterates $+$, the span
  iterates $\cdot$, and stream ring theory's Theorem 6, $(ca)^n = c^n a^n$,
  binds them.
- Every law here is pinned in metatron's `AlgebraTester` on nine carriers
  and proved live in this article.
- The rewriter applies two of them as normal forms: like terms sum their points (`branch_collapse`), and shared prefixes
  factor (`branch_factor`). The processor applies the second to every span: its walk is the factored form of its
  unrolls (Theorem 10).
- A zero point annihilates, while a zero span is the unity (Corollary 5): `{0}a` is `id()`. A span is a `repeat` whose
  emit is its lower bound and whose until is its upper, so an engine that loops runs it, and no rewrite takes a run for
  a single application.
- Each coefficient has its own sign. A negative point is the additive inverse, which cancels; a negative span is the
  converse, which reverses and cancels only at a bijection (Corollary 9). With its converse the stream ring is a
  $*$-ring (Theorem 11), whose involution over the complex numbers is the adjoint that inverts a wave in [1].
- Where it leads: a span range as one walk of its unrolls, so `{*}` is a
  generator that halts where its runs leave the domain (Corollary 8); layouts
  in space once a vid can be branched; and code as paths that sum like branched
  uris.

# References

1. Rodriguez, M.A., "[Stream Ring Theory](./stream-ring-theory.md)," S/V Red Herring's Ship's Log: Chronicles in the Sea
   of Cortez, pages 10–40, Mulegé, Baja California Sur, México, February 2019.
2. Rodriguez, M.A., Stynx, D.R., "[Parametric Identities in Ring Theory](./parametric-identities-in-ring-theory.md)."
3. Kleene, S.C., "Representation of Events in Nerve Nets and Finite Automata,"
   Automata Studies, Princeton University Press, 1956.
4. Tarski, A., "On the Calculus of Relations," The Journal of Symbolic Logic, 6(3), pages 73–89, 1941.
5. Carlström, J., "Wheels – on division by zero," Mathematical Structures in Computer Science, 14(1), pages 143–184,
   2004.