---
name: The Poly Bracket
description: How a bracket in a type reference specifies a bound on declarations, a path through a relation, the slots of a list, or the fibers of a record.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend]

# Introduction

The language mtron controls the metatron virtual machine. Its fundamental construct, the `obj`,
expresses both what the machine operates on and how it operates. Every `obj` is a function
from `obj` to `obj` and has the form

$$
\mathrm{obj} = (\mathrm{tid}, j, \mathrm{vid}) \in U \times J \times U.
$$

Here $U$ is the set of [functional URIs](functional-uri.html) (fURIs). The first fURI,
`tid`, identifies the type. The last, `vid`, identifies the value when it has an address.
The set $J$ comprises the objects of the language implementing the virtual machine.
The representation $j \in J$ connects the abstract machine to the physical processor that executes its instructions.

<aside class="margin-footnote">

Even the number $1$ has a specification for how it comes into existence.

```mtron_pre
<1>?int<=#{?}(){1}
10.<1>?int<=#{?}(){1}
```

The first `1` names the instruction. The last `1` is its body. Between them,
`int<=#{?}` declares an integer result for zero or one incoming obj of any
type. The empty parentheses declare that the instruction takes no arguments.

Two details account for the two results. The domain coefficient `{?}` allows
the first expression to start with nothing. The constant body allows the
second to start with $10$ and still yield $1$.

</aside>

This article concerns the **poly bracket** of the `tid`. Its interpretation depends on
a distinction between two kinds of `obj`.

| Kind | Structure | Examples |
|---|---|---|
| **mono** | A single value with no constituent objs | `int`, `str`, `bool`, `bytes`, `uri`, `real` |
| **poly** | A collection of objs | `rel`, `lst`, `rec` |

A poly is a polynomial whose type defines addition (`+`) and multiplication (`*`).
In mtron, `tid()` exposes the poly bracket of an ordered pair.

```mtron_pre
lst[int,str]::[1,'a'].tid()
```

In `/m/lst[/m/int,/m/str]`, each factor of the product $IS$ specifies one slot.

## Reading a polynomial

A polynomial is a sum of monomials. Each monomial is a coefficient times an ordered
product of atoms. Distributivity relates the expanded and factored forms.

$$
P = ABB + ABC + ACB + ACC = A(B+C)^2.
$$

The factored form makes two independent choices. The expanded form lists all four
outcomes. The terms $ABC$ and $ACB$ remain distinct whenever order matters.

| Notation | mtron bracket entry or sequence | Interpretation |
|---|---|---|
| $A$ | `A` | One atom |
| $AB$ | `A,B` | $A$ followed by $B$ |
| $A+B$ | `{A,B}` | A choice of $A$ or $B$ |
| $A+BC$ | `{A,B;C}` | A choice of $A$ or the sequence $BC$ |
| $2A$ | `{2}A` | A point of two at one position |
| $A^3$ | `A{3}` | A span of three positions |
| $A(B+C)^2$ | `A,{B,C}{2}` | Two choices in succession after $A$ |

A bounded span allows each repetition count in its interval. The zeroth power
$A^0=1$ consumes no position.

$$
A^{\{m,n\}} = \sum_{k=m}^{n} A^k,
\qquad A^{\{0,2\}} = 1+A+A^2.
$$

This is all the machinery needed to describe the paths, slots, and fibers below.
The type reference determines what each atom denotes.

| Type reference | Expression | Interpretation |
|---|---|---|
| `type[int]` | $D \preceq I$ | A declaration refining `int`, including `int` itself |
| `rel[int,str{2},bool]` | $IS^2B$ | A path with two successive string vertices |
| `lst[int,str{2},bool]` | $IS^2B$ | A row beginning with an integer, two strings, and a Boolean |
| `rec[{left,right}{2}]` | $(l+r)^2$ | Fibers reached by two choices of `left` or `right` |

# Type Poly Bracket

Let $D \preceq A$ denote refinement, including equality. The bracket in `type[A]` bounds
the set of allowed declarations to $\{D \mid D \preceq A\}$.

In mtron, `1` has type `int::T`. The declaration `int::T` itself has type `type[int]::T`.
A refinement restricted to positive integers satisfies the same bound.

```mtron_pre
1.type()
int::T.type()
int::T[?>0]@positive
positive::T.isa(type[int]::T).vid()
```

# Rel Poly Bracket

A chained relation nests to the right. In `a=>(b=>c)`, the second component
of the outer relation is itself a relation. The bracket `rel[A,B,C]` lists
the types of the three vertices in traversal order.

```tikzd fig=fig-01 alt="From A through B, the path follows either C or D then E before continuing through F to G." width="72%"
\begin{equation*}
\begin{tikzpicture}[x=1cm,y=1cm,
  vertex/.style={circle,draw=linkcolor,line width=.8pt,minimum size=7.5mm,inner sep=0pt},
  edge/.style={->,>=stealth,draw=linkcolor,line width=.85pt}]
  \node[vertex] (A) at (0,0) {$A$};
  \node[vertex] (B) at (1.65,0) {$B$};
  \node[vertex] (C) at (4,1) {$C$};
  \node[vertex] (D) at (3.2,-1) {$D$};
  \node[vertex] (E) at (4.8,-1) {$E$};
  \node[vertex] (F) at (6.35,0) {$F$};
  \node[vertex] (G) at (8,0) {$G$};
  \draw[edge] (A) -- (B);
  \draw[edge] (B) to[out=45,in=180] (C);
  \draw[edge] (C) to[out=0,in=135] (F);
  \draw[edge] (B) to[out=-45,in=180] (D);
  \draw[edge] (D) -- (E);
  \draw[edge] (E) to[out=0,in=-135] (F);
  \draw[edge] (F) -- (G);
\end{tikzpicture}
\end{equation*}
```

The diagram is a **two-terminal series-parallel graph**. The paths $B \to C \to F$
and $B \to D \to E \to F$ share their terminals in parallel. The edges
$A \to B$ and $F \to G$ extend the network in series. See
[Cosme-López and Pous (2017, §1)](https://doi.org/10.4230/LIPIcs.MFCS.2017.76).

Distributivity preserves the paths through the graph. Expanding the product
repeats the labels $AB$ and $FG$ in each word. The words alone cannot establish
whether the paths share those vertices.

$$
AB(C+DE)FG = ABCFG + ABDEFG.
$$

```mtron_pre
rel[A,B,C,F,G]::(a=>(b=>(c=>(f=>g))))
rel[A,B,D,E,F,G]::(a=>(b=>(d=>(e=>(f=>g)))))
```

The factored bracket describes both paths. Inside a branch, a comma separates
alternatives and a semicolon joins successive vertices of one alternative.
Thus `{C,D;E}` consumes one vertex on the upper path and two on the lower.

<aside class="margin-footnote">

An expression can nest even when its stream is flat. An `Objs` cannot contain
another `Objs` as an element. Thus `{1,{2,3}}` yields the same stream as
`{1,2,3}`. In `{C,D;E}`, the order of $D$ and $E$ survives because $DE$
is a single monomial in the sum $C+DE$.

</aside>

```mtron_pre
rel[A,B,{C,D;E},F,G]::(a=>(b=>(c=>(f=>g))))
rel[A,B,{C,D;E},F,G]::(a=>(b=>(d=>(e=>(f=>g)))))
```

## Two paths through six mono types

The two paths of `rel[int,str,{bool;bytes,uri},real]::T` together visit all six
mono types. Both begin with station `7` and the measurement name `'temperature'`.
The first reaches the reading `19.2` through a Boolean and a byte sequence.
The second reaches it through a single URI.

```mtron_pre
rel[int,str,{bool;bytes,uri},real]::(7=>('temperature'=>(true=>(0x1cf5=>19.2))))
rel[int,str,{bool;bytes,uri},real]::(7=>('temperature'=>(sensor/7=>19.2)))
```

In `0x1cf5`, each pair of hexadecimal digits encodes one byte. The two bytes
`1c` and `f5` occupy one vertex. Once the path reaches `true`,
skipping that vertex leaves the product `bool;bytes` incomplete.

```mtron_pre
[ERROR] rel[int,str,{bool;bytes,uri},real]::(7=>('temperature'=>(true=>19.2)))
```

## Point and span

Compare
$1 \to \{a,b\} \to \mathrm{true}$ with $1 \to a \to b \to \mathrm{true}$.

In mtron, the point `{2}str` places two strings at one vertex. The span `str{2}` places
one string at each of two successive vertices.

```mtron_pre
rel[int,{2}str,bool]::(1=>({'a','b'}=>true))
rel[int,str{2},bool]::(1=>('a'=>('b'=>true)))
```

## Path topology

A chain records one path. Its type describes a family of paths. Fix station
`7` and reading `19.2` as endpoints. Each intermediate URI identifies a relay.
An optional relay gives a direct path and a detour, $A(1+B)C=AC+ABC$.

```mtron_pre
rel[int,uri{?},real]::(7=>19.2)
rel[int,uri{?},real]::(7=>(a=>19.2))
```

| Bracket | Intermediate vertices | Path structure |
|---|---|---|
| `rel[A,B{3},C]` | Exactly three | A chain |
| `rel[A,B{?},C]` | Zero or one | A bypass |
| `rel[A,B{3,6},C]` | Three through six | Four possible exits |
| `rel[A,{B,D}{3},C]` | Three independent choices | Three layers, eight type sequences |
| `rel[A,B{*},C]` | Zero or more | A repeatable step with a bypass |
| `rel[A,B{+},C]` | One or more | A repeatable step with a required first visit |

For `B{3,6}`, the first three visits are mandatory. Each subsequent visit
offers another exit to $C$. Subscripts distinguish positions of the same type.

```tikzd fig=fig-02 alt="A path through six relays with exits to C after the third, fourth, fifth and sixth relays." width="82%"
\begin{equation*}
\begin{tikzpicture}[x=1.3cm,y=1cm,scale=1.6,transform shape,
  vertex/.style={circle,draw=linkcolor,line width=.8pt,minimum size=7.5mm,inner sep=0pt},
  edge/.style={->,>=stealth,draw=linkcolor,line width=.85pt}]
  \node[vertex] (A) at (0,0) {$A$};
  \foreach \i in {1,...,6} {
    \node[vertex] (B\i) at (\i,0) {$B_{\i}$};
  }
  \node[vertex] (C) at (7,0) {$C$};
  \draw[edge] (A) -- (B1);
  \foreach \i/\j in {1/2,2/3,3/4,4/5,5/6} {
    \draw[edge] (B\i) -- (B\j);
  }
  \draw[edge] (B3) to[out=65,in=110] (C);
  \draw[edge] (B4) to[out=55,in=130] (C);
  \draw[edge] (B5) to[out=40,in=150] (C);
  \draw[edge] (B6) -- (C);
\end{tikzpicture}
\end{equation*}
```

```mtron_pre
rel[int,uri{3,6},real]::(7=>(a=>(b=>(c=>19.2))))
rel[int,uri{3,6},real]::(7=>(a=>(b=>(c=>(d=>(e=>(f=>19.2)))))))
[ERROR] rel[int,uri{3,6},real]::(7=>(a=>(b=>19.2)))
[HIDDEN][ERROR] rel[int,uri{3,6},real]::(7=>(a=>(b=>(c=>(d=>(e=>(f=>(g=>19.2))))))))
```

A finite directed acyclic graph bounds the length of every path. An unbounded
span requires either an infinite unfolding or a cycle in a finite representation.
Each individual relation remains finite. A direct path with no intermediate vertices
distinguishes `{*}` from `{+}`.

```mtron_pre
rel[int,uri{*},real]::(7=>19.2)
[ERROR] rel[int,uri{+},real]::(7=>19.2)
rel[int,uri{+},real]::(7=>(a=>19.2))
```

A repeated choice varies the path without changing its length. With three
positions and two distinct labels per position, $(B+D)^3$ yields eight words.
For example, the middle vertex below is a string between two URIs.

```mtron_pre
rel[int,{uri,str}{3},real]::(7=>(a=>('b'=>(c=>19.2))))
```

## Constructing a path

Let $\Delta_b(x)=b\Rightarrow x$. A path with $k$ visits to $b$ is
$\Delta_a(\Delta_b^k(c))$. The bracket specifies the vertices from left to
right. Construction begins at the rightmost vertex.

In mtron, the span on `split()` generates the four paths in the preceding
diagram. The same span on `uri` checks the number of intermediate vertices.

```mtron_pre
c.{3,6}split((b=>_)).split((a=>_))
c.{3,6}split((b=>_)).split((a=>_)).as(rel[uri,uri{3,6},uri]::T)
```

<aside class="margin-footnote">

The terminal vertex of the path is the initial value of the computation
that constructs it. In `split((b=>_))`, the inner parentheses make the
relation a single argument. Its range receives the path constructed so far.

</aside>

## Three forms of one polynomial

Let $A,B,C$ denote the labels of the vertices. The four paths have three
useful representations.

$$
\begin{aligned}
P &= AB^3C+AB^4C+AB^5C+AB^6C\\
  &= AB^3(C+BC+B^2C+B^3C)\\
  &= AB^3(C+B(C+B(C+BC))).
\end{aligned}
$$

The expanded form contains $18$ occurrences of $B$. Factoring the common
prefix reduces this to $9$. Horner's form uses $6$, one per relay position
in the diagram. Each remaining sum offers an exit to $C$.

In mtron, `>-` (`merge()`) groups relations by their common domain.
The grouping continues inside the range, producing Horner's form.

```mtron_pre
c.{3,6}split((b=>_)).split((a=>_)).>-
```

### Exposing a sum

A split acts at the outer relation. To expose a sum one level deeper,
reassociate, distribute, then reverse the reassociation.

$$
a\Rightarrow(b\Rightarrow(c+d))
\ \longmapsto\ (a\Rightarrow b)\Rightarrow(c+d)
\ \longmapsto\ \sum_{x\in\{c,d\}}a\Rightarrow(b\Rightarrow x).
$$

In mtron, the negative span runs the converse of `reassoc()`.

```mtron_pre
(a=>(b=>{c,d})).-<
(a=>(b=>{c,d})).reassoc()
(a=>(b=>{c,d})).reassoc().-<.{-1}reassoc()
```

The common prefix $AB^3$ puts the four-way choice three rotations away.
The first expression below records the factored relation. The second
recovers all four paths.

```mtron_pre
routes -> (a=>(b=>(b=>(b=>{c,(b=>c),(b=>(b=>c)),(b=>(b=>(b=>c)))}))))
*routes.{3}reassoc().-<.{-3}reassoc()
```

### Recursive paths

After the mandatory prefix, let $R_n$ describe the suffix with at most
$n$ additional relays. Each step either terminates at $C$ or visits $B$
and reduces the remaining allowance by one.

$$
R_0=C,\qquad R_{n+1}=C+BR_n,\qquad P=AB^3R_3.
$$

With no upper bound, the same choice gives $R=C+BR$. Its least solution
under inclusion of finite paths is

$$
R=\bigcup_{n\geq 0} B^n C=B^*C.
$$

Every finite path exits after some $n$ visits. Conversely, $n$ continuations
followed by one exit construct exactly $B^nC$. This is the family of suffixes
in `rel[A,B{*},C]::T`.

## Composition of relations

The product of two paths as words concatenates their labels. The product of
two relations joins on a common value. For single edges between values,

$$
(a\Rightarrow b)\cdot(b\Rightarrow c)=a\Rightarrow c.
$$

The intermediate value disappears from the result, so its type disappears
from the bracket. In mtron, the integer and Boolean survive the join.
A different string at the second domain yields no match.

```mtron_pre
rel[int,str]::(1=>'a') * rel[str,bool]::('a'=>true)
(rel[int,str]::(1=>'a')).mult((rel[str,bool]::('b'=>true))).count()
```

### Retaining the join

To retain the intermediate vertex, duplicate the domain of the second
edge into its range before multiplication. Define
$\delta(b\Rightarrow c)=b\Rightarrow(b\Rightarrow c)$. Then

$$
(a\Rightarrow b)\cdot\delta(b\Rightarrow c)
= a\Rightarrow(b\Rightarrow c).
$$

In mtron, `dom()` supplies the domain and `_` supplies the entire edge.
The final `as()` checks the three-vertex path.

```mtron_pre
('a'=>true).split((dom()=>_))
(1=>'a').mult(('a'=>true).split((dom()=>_))).as(rel[int,str,bool]::T)
```

Two paths can connect the same endpoints through distinct intermediate
vertices. Ordinary composition counts both matches. To identify each
match, first split the right relation into individual edges, then apply
$\delta$ to each.

```mtron_pre
(a=>{b,c}) * (b=>d)
(a=>{b,c}) * ({b,c}=>d)
(a=>{b,c}).mult(({b,c}=>d).-<.split((dom()=>_)))
```

The point $2$ on $a\Rightarrow d$ counts the two paths.
The nested relations identify the two intermediate vertices, $b$ and $c$.

# Lst Poly Bracket

Order matters. The first bracket below specifies $IS$ and the second specifies $SI$.
The same two types occur in both products, yet only the first matches the list.

```mtron_pre
lst[int,str|]::[1,'a']
[ERROR] lst[str,int|]::[1,'a']
```

A pair, a triple, and a list of arbitrary length differ in the constraints on their slots.
All three share the same list operations. The closing bar in a pair or triple fixes its length.

| Structure | Allowed values | mtron type |
|---|---|---|
| Homogeneous list | $A^*$ | `lst[A{*}]::T` |
| Ordered pair | $A \times B$ | `lst[A,B|]::T` |
| Ordered triple | $A \times B \times C$ | `lst[A,B,C|]::T` |
| Triple with two slots of the same type | $A \times B^2$ | `lst[A,B{2}|]::T` |

In mtron, the span `str{2}` repeats the slot specification. The two strings may differ.
The last triple supplies a Boolean where the second string is required.

```mtron_pre
lst[int,str,str|]::[1,'a','b']
lst[int,str{2}|]::[1,'a','b']
[ERROR] lst[int,str{2}|]::[1,'a',false]
```

## Variable arguments

A span counts consecutive slots. A lower bound of zero makes the entire run optional.
A fixed slot may follow a variable run, and several runs may occur in succession.

| Number of arguments | List bracket | Instruction signature |
|---|---|---|
| Zero or more | `lst[A{*}]` | `example(A{*}::T)` |
| One or more | `lst[A{+}]` | `example(A{+}::T)` |
| Zero or one | `lst[A{?}|]` | `example(A{?}::T)` |
| Three through five | `lst[A{3,5}|]` | `example(A{3,5}::T)` |

In mtron, a Boolean terminates the run of strings in the first two rows. In the third,
each change of type marks the start of another run.

```mtron_pre
lst[int,str{*},bool]::[1,true]
lst[int,str{*},bool]::[1,'a','b',true]
lst[int{+},str{+},bool{+}]::[1,2,'a','b',true,false]
```

The first row supplies one value per run. The next two rows differ only in the lower
bound on strings. The last row permits zero Booleans, but the trailing integer
cannot rejoin the initial run after a string has intervened.

```mtron_pre
lst[int{+},str{+},bool{+}]::[1,'a',false]
[ERROR] lst[int{+},str{+},bool{+}]::[1,false,true]
lst[int{+},str{*},bool{+}]::[1,false,true]
[ERROR] lst[int{+},str{+},bool{*}]::[1,'a',7]
```

Two optional slots describe four prefixes, $\epsilon + A + B + AB$, where $\epsilon$ is
the empty list. A single Boolean can thus occupy the second slot of the specification
while remaining the first element of the list.

```mtron_pre
lst[int{?},bool{?}]::[true]
```

## Choice and repetition

An observation consists of a URI followed by one or more measurements.
If each measurement is an integer or a real, the valid rows form $U(I+R)^+$.
The choice is made independently at each position.

```mtron_pre
lst[uri,{int,real}{+}]::[temperature,19.2,20,21.3,18]
```

Moving the span inside the choice changes what repeats. In $(I+R)^2$, each of two
slots allows either type. In $I+R^2$, the choice is between one integer and two reals.

$$
(I+R)^2 = II + IR + RI + RR \qquad\ne\qquad I + RR.
$$

Each path through a diagram gives one word. In the corresponding fURI, a branch
expresses a choice and `/` separates successive slots. The first diagram has four
paths through two choices. The second has two paths of different lengths.

```mtron_pre
[NO_OUTPUT] import(/m/strct,strct)
<{int,real}/{int,real}>.as(pipe_str::T)
<{int,real/real}>.as(pipe_str::T)
```

The word $RI$ belongs only to the left side, and $I$ belongs only to the right.
In mtron, exchanging the brackets on these two lists produces two type errors.

```mtron_pre
lst[{int,real}{2}]::[4.5,3]
lst[{int,real{2}}]::[3]
[ERROR] lst[{int,real}{2}]::[3]
[ERROR] lst[{int,real{2}}]::[4.5,3]
```

A span on a branch repeats a whole choice. In $(IS+RB)^2$, each pair consists
of an integer and a string or a real and a Boolean. The second list breaks
the first pair by placing a Boolean after the integer.

```mtron_pre
lst[{int;str,real;bool}{2}|]::[1,'a',2.5,true]
[ERROR] lst[{int;str,real;bool}{2}|]::[1,true,2.5,'a']
```

## Open and closed lists

The polynomial describes the slots consumed by the bracket. Under open-world semantics,
a bounded final entry leaves the remaining slots unconstrained. Thus $I+RR$ matches
any list beginning with an integer or with two reals.

The delimiter `]` closes the specification. The delimiter `|]` also closes the list.
Thus `lst[int,str|]` abbreviates `lst[int,str,{0}#{*}]`. Every remaining slot must hold zero values.

```mtron_pre
lst[int,str|]::[1,'a']
[ERROR] lst[int,str|]::[1,'a',true]
lst[|]::[,]
```

### What may follow a match?

Let $\Sigma$ be the alphabet of slot types, $\epsilon$ the empty word, and
$\mathcal L(P)$ the words consumed by a pattern $P$. With one value per slot,
the following rules define $\mathcal L$ by structural induction.

$$
\begin{aligned}
\mathcal L(1) &= \{\epsilon\}, & \mathcal L(A) &= \{A\}, \\
\mathcal L(P+Q) &= \mathcal L(P)\cup\mathcal L(Q), &
\mathcal L(PQ) &= \mathcal L(P)\mathcal L(Q).
\end{aligned}
$$

A span $P^{\{m,n\}}$ expands to the sum of the powers $P^m$ through $P^n$.

**Proposition.** For a pattern $P$ with a bounded final entry, the two closing
delimiters specify the following languages.

$$
\begin{aligned}
\text{closed} \quad \mathtt{lst[P|]} &\quad \mathcal L(P), \\
\text{open} \quad \mathtt{lst[P]} &\quad \mathcal L(P)\Sigma^*.
\end{aligned}
$$

**Proof.** Write $w=uv$, where $u$ is consumed by $P$ and $v$ remains.
The empty pattern consumes $\epsilon$ and an atom consumes its single letter.
A choice consumes a word of either summand. A product first consumes a word of
the left factor, then a word of the right factor from the remainder.
Thus, by induction, the possible prefixes $u$ are precisely the prefixes of $w$
in $\mathcal L(P)$. The open bracket accepts any remainder $v\in\Sigma^*$.
The cap `{0}#{*}` requires zero values at every remaining position, so only
$v=\epsilon$ qualifies. $\square$

For $P=I+RR$, the word $IR$ splits as $I$ followed by $R$. Hence
$IR\in\mathcal L(P)\Sigma^*$ and $IR\notin\mathcal L(P)$.

```mtron_pre
lst[{int,real{2}}]::[1,5.5]
[ERROR] lst[{int,real{2}}|]::[1,5.5]
lst[{int,real{2}}|]::[1]
lst[{int,real{2}}|]::[1.2,3.4]
```

An unbounded final span already claims the remainder. For example, `lst[int{*}]`
requires every slot to hold an integer.

```mtron_pre
lst[int{*}]::[1,2]
[ERROR] lst[int{*}]::[1,'a']
```

A bound can also distinguish two related formats. An RGB color occupies three integer
slots. An optional real slot supplies the opacity of an RGBA color.

```mtron_pre
lst[int{3},real{?}|]::[255,128,0]
lst[int{3},real{?}|]::[255,128,0,0.5]
```

## Point and span

Three integers can occupy three successive slots or share a single slot.
For positive integers $p$ and $s$, the bracket `lst[{p}int{s}]` consumes $s$ slots
with multiplicity $p$ at each.

```mtron_pre
lst[int{3}]::[1,2,3]
lst[{3}int]::[{1,2,3}]
lst[{3}int{3}]::[{1,2,3},{4,5,6},{7,8,9}]
```

The last list has three slots. Exchanging two integers within a slot preserves its
collection of values. Exchanging two slots changes the list.

## Nested lists

An ordered row preserves the position of each entry. Naming the row type makes it
available as a slot type in a second bracket. A $3 \times 3$ matrix then consists of
three ordered rows of three reals each.

```mtron_pre
vec3 -> lst[real{3}|]::T@vec3
mat3 -> lst[vec3{3}|]::T@mat3
mat3::[[1.0,0.0,0.0],[0.0,1.0,0.0],[0.0,0.0,1.0]]
```

Three binary splits produce a nested list with eight leaves. Each merge removes
one layer and doubles the point coefficient of the remaining subtree. In each
row, the left column counts leaves per subtree and the right counts copies.

```mtron_pre
1.{3}split([_,_]).{0,3}merge().                          /
  group([_=>map('🦆').sum?str<=str{*}()]).-<.            /
  split([dom().{3}merge().map('🐓').                     /
           sum?str<=str{*}({8}'　'.sum()).               /
           select('.{8}$').>>0,                          /
         ' │ ',rng()]).                                  /
  (row=>lst::T){*row>>0.plus(*row>>1).plus(*row>>2)}
```

The product of the two counts is invariant, $8 \cdot 1=4 \cdot 2=2 \cdot 4=1 \cdot 8$.

## A language of lists

With one value per slot, each list yields a word over an alphabet of types.
Concatenation records the order of slots, addition allows alternatives, and a span
specifies repetition. Distributing a bounded span gives

$$
A(B^0+B^1+B^2) = A + AB + ABB.
$$

In mtron, a closed bracket allows exactly these three words.

```mtron_pre
lst[int,str{0,2}|]::[1]
lst[int,str{0,2}|]::[1,'a']
lst[int,str{0,2}|]::[1,'a','b']
```

## Counting type sequences

How many distinct type sequences can an observation have? Suppose a URI precedes
one to four measurements, each an integer or a real. A Boolean flag may follow.

```mtron_pre
lst[uri,{int,real}{1,4},bool{?}|]::[temperature,19.2,20,true]
```

Each sequence occurs exactly once in the expansion. Replacing each atom by $1$
therefore counts the sequences without enumerating them.

$$
\begin{aligned}
P &= U\left(\sum_{k=1}^{4}(I+R)^k\right)(1+B) \\
P(1,1,1,1) &= (2+4+8+16)\cdot 2 = 60.
\end{aligned}
$$

The bracket allows **60 type sequences**. Each sequence can describe many lists of values.

<aside class="margin-footnote">

Evaluation at $1$ counts derivations. If two alternatives yield the same word,
that word contributes twice. Here the number of measurements and the presence
of the flag can both be recovered from the word.

</aside>

## Pascal's Triangle

The bracket `lst[{int,real}{4}|]` allows $2^4=16$ ordered type sequences.
How many contain exactly two reals?

$$
IIRR,\quad IRIR,\quad IRRI,\quad RIIR,\quad RIRI,\quad RRII.
$$

Counting reals erases order. Assign $I \mapsto 1$ and $R \mapsto x$. Each of the
six words becomes $x^2$, and their sum supplies the middle coefficient.

$$
(I+R)^4 \longmapsto (1+x)^4 = 1+4x+6x^2+4x^3+x^4.
$$

Starting with the empty list, each branch appends either the integer `1` or
the real `2.5`. Four repetitions produce one list for each word of $(I+R)^4$.
The bracket checks each list. Within each list, `>>` exposes the slots and
`count()` counts the reals.

```mtron_pre
[,].{4}{mult([1]),mult([2.5])}.    /
  as(lst[{int,real}{4}|]::T).      /
  map(>>.?real{+}::T.count()).order()
[HIDDEN][ERROR] [,].{4}{mult([1]),mult([2.5])}.    /
  take(1).as(lst[{int,real}{3}|]::T).      /
  map(>>.?real{+}::T.count()).order()
```

The ordered list has five slots. In `{6}2`, the value counts reals in a word
and the point counts words with that value. The span on the branch determines
the row of Pascal's Triangle. The points of the result give its coefficients.

# Rec Poly Bracket

A record bracket selects fibers by key. With $l=\mathrm{left}$ and $r=\mathrm{right}$,
the paths at depth two are

$$
(l+r)^2 = ll + lr + rl + rr.
$$

In mtron, `{left,right}{+}` follows one or more keys. Replacing `{+}` with `{2}` exposes
only the fibers at depth two. The root's own fields remain accessible in either case.

```mtron_pre
tree -> rec[{left,right}{+}]::T@tree
oak -> tree::[left=>[val=>2,left=>[val=>4],right=>[val=>5]], /
              right=>[val=>3,right=>[val=>6]]]@oak
*oak>>val
*oak.as(tree[{left,right}{2}]::T)>>val
```

Three of the four paths exist. The missing path $rl$ contributes no value.

# Conclusion

The same span counts vertices in a relation, slots in a list, and successive key selections
in a record. In `type[A]`, the bracket specifies which declarations qualify.

**NOTES**

[Type system reference](../skills/mtron/references/type-system-mtron.html) ·
[Span and Point Coefficient Algebra](span-and-point-coefficient-algebra.html)
