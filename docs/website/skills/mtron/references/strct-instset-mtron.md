---
name: strct instruction set
description: |
  Ten experiments with branching, point and span coefficients, Hadamard application, weighted point plots, matrices and factored fURIs.
---

# Structure Instruction Set

How much of a computation's history can be recovered from its answer?

Each experiment starts with a seed $X_0$ and a small program $K$, the **kernel**. A branch adds alternatives.
Composition multiplies instructions. A span of $n$ repeats the kernel $n$ times.

$$
K=f_1+\cdots+f_k,\qquad X_n=X_0K^n.
$$

In mtron, `{n}` before a branch gives its **span**. A **point** coefficient on an answer records how many
histories reached it in these experiments. An interval such as `{0,3}` also emits the seed and the intermediate
answers. Select an experiment to inspect its kernel and terminal output.

<laboratory>

<experiment id="pascal">

## Pascal's triangle

**Kernel.** $K(x)=\{x,x+1\}$. At each step the walker rests or moves one unit to the right.

<div hidden data-thumbnail="==&gt;histo_str::&quot;&quot;&quot;&#10;   252│                 █&#10;      │              ▅  █  ▅&#10;      │              █  █  █&#10;      │              █  █  █&#10;      │           ▆  █  █  █  ▆&#10;      │           █  █  █  █  █&#10;      │        ▃  █  █  █  █  █  ▃&#10;      │  ▁  ▃  █  █  █  █  █  █  █  ▃  ▁&#10;      └─────────────────────────────────&#10;         0  1  2  3  4  5  6  7  8  9 10&#10;   &quot;&quot;&quot;"></div>

```mtron
mtron> import(/m/strct,strct)
...
mtron> 0.{10}{id(),plus(1)}
==>0
==>{10}1
==>{45}2
==>{120}3
==>{210}4
==>{252}5
==>{210}6
==>{120}7
==>{45}8
==>{10}9
==>10
mtron> 0.{10}{id(),plus(1)}.as?<=int{*}(histo_str::T)
==>histo_str::"""
   252│                 █
      │              ▅  █  ▅
      │              █  █  █
      │              █  █  █
      │           ▆  █  █  █  ▆
      │           █  █  █  █  █
      │        ▃  █  █  █  █  █  ▃
      │  ▁  ▃  █  █  █  █  █  █  █  ▃  ▁
      └─────────────────────────────────
         0  1  2  3  4  5  6  7  8  9 10
   """
mtron> 0.{10}{id(),plus(1)}.count()
==>1024
mtron> 0.{10}{id(),plus(1)}.dedup().count()
==>11
```
There are $2^{10}=1024$ walks and eleven destinations. The point coefficient of 5 is 252.
Choosing which five of the ten steps went to the right specifies a walk completely.

The conversion `as?histo_str<=int{*}(histo_str::T)` gathers the stream into a single drawing.
Each observed integer labels one bar. Its height represents the sum of its point coefficients,
which must be exact and nonnegative. The largest frequency labels the vertical axis. Even a single
walk at either extreme leaves a mark.

**Experiment.** Replace `{10}` with `{0,10}`. The count now includes walks of every length from zero through ten.
What does the point coefficient of 5 count?

</experiment>

<experiment id="binary" plot="binary">

## A binary diary

**Kernel.** $K(x)=\{2x,2x+1\}$. Doubling the position makes room for one more binary digit.

<div hidden data-thumbnail="==&gt;0&#10;==&gt;1&#10;==&gt;2&#10;==&gt;3&#10;==&gt;4&#10;==&gt;5&#10;==&gt;6&#10;==&gt;7"></div>

```mtron
mtron> 0.{3}{mult(2),mult(2).plus(1)}
==>0
==>1
==>2
==>3
==>4
==>5
==>6
==>7
mtron> 0.{10}{id(),plus(1)}.?=5
==>{252}5
mtron> 0.{10}{mult(2),mult(2).plus(1)}.?=5
==>5
mtron> 0.{10}{mult(2),mult(2).plus(1)}.dedup().count()
==>1024
```
The same destination now has a single history. With the span fixed at ten, the ten decisions can be
read directly from the binary representation of 5, padded on the left with zeros.

```text
0 0 0 0 0 0 0 1 0 1
```

**Experiment.** Change both multipliers to 3. Which ternary digit is absent from every destination?

</experiment>

<experiment id="plane">

## A walk in the plane

**Kernel.** $K(x,y)=\{(x,y),(x+1,y),(x,y+1)\}$. The walker rests, moves east or moves north.
Hadamard application (`==`) applies the instruction in each slot to the corresponding coordinate.

<div hidden data-thumbnail="==&gt;pnt_str::&quot;&quot;&quot;&#10;   ○&#10;   &#10;   &#10;   &#10;   &#10;   &#10;   &#10;   ●             ●&#10;   &#10;   &#10;   &#10;   &#10;   &#10;   &#10;   ○             ●             ○&#10;   &quot;&quot;&quot;"></div>

```mtron
mtron> import(/m/strct,strct)
...
mtron> [0,0].{2}{id(),==[+1,_],==[_,+1]}
==>[0,0]
==>{2}[1,0]
==>{2}[0,1]
==>[2,0]
==>{2}[1,1]
==>[0,2]
mtron> [0,0].{2}{id(),==[+1,_],==[_,+1]}.as?<=lst{*}(pnt_str::T)
==>pnt_str::"""
   ○
   
   
   
   
   
   
   ●             ●
   
   
   
   
   
   
   ○             ●             ○
   """
```
East followed by north and north followed by east meet at `[1,1]`. The point coefficient of the pair
records both orders. The nine histories occupy six positions. A hollow circle marks one history
and a solid disk marks two in this plot.

The conversion gathers finite integer or real pairs onto a common grid with north at the top.
Each cell sums the exact nonnegative point coefficients that land there. The heaviest cell sets
the scale for the marks `· ∘ ○ ◉ ●`.

**Experiment.** Add a fourth alternative, `==[+1,+1]`. How many two-step walks now reach `[1,1]`?

</experiment>

<experiment id="triangle">

## The Sierpiński triangle

**Kernel.** $K(x,y)=\{(2x,2y),(2x+1,2y),(2x,2y+1)\}$. Each step appends a binary digit to both
coordinates. At most one of the two digits can be 1.

<div hidden data-thumbnail="==&gt;pnt_str::&quot;&quot;&quot;&#10;   ●&#10;   ● ●&#10;   ●   ●&#10;   ● ● ● ●&#10;   ●       ●&#10;   ● ●     ● ●&#10;   ●   ●   ●   ●&#10;   ● ● ● ● ● ● ● ●&#10;   ●               ●&#10;   ● ●             ● ●&#10;   ●   ●           ●   ●&#10;   ● ● ● ●         ● ● ● ●&#10;   ●       ●       ●       ●&#10;   ● ●     ● ●     ● ●     ● ●&#10;   ●   ●   ●   ●   ●   ●   ●   ●&#10;   ● ● ● ● ● ● ● ● ● ● ● ● ● ● ● ●&#10;   &quot;&quot;&quot;"></div>

```mtron
mtron> import(/m/strct,strct)
...
mtron> [0,0].{4}{==[* 2,* 2],
                 ==[mult(2).plus(1),* 2],
                 ==[* 2,mult(2).plus(1)]}.
           to?<=lst{*}(points);
mtron> *points.as(pnt_str::T)
==>pnt_str::"""
   ●
   ● ●
   ●   ●
   ● ● ● ●
   ●       ●
   ● ●     ● ●
   ●   ●   ●   ●
   ● ● ● ● ● ● ● ●
   ●               ●
   ● ●             ● ●
   ●   ●           ●   ●
   ● ● ● ●         ● ● ● ●
   ●       ●       ●       ●
   ● ●     ● ●     ● ●     ● ●
   ●   ●   ●   ●   ●   ●   ●   ●
   ● ● ● ● ● ● ● ● ● ● ● ● ● ● ● ●
   """
mtron> *points.dedup().count()
==>81
```
After two steps, the two walks that met at `[1,1]` end at `[2,1]` and `[1,2]`. At depth four,
all 81 histories have distinct endpoints. Each disk marks a pair with no shared 1 bit.

**Experiment.** Supply the missing pair of digits with `==[mult(2).plus(1),mult(2).plus(1)]`.
Predict the number of occupied positions in the square before running the count.

</experiment>

<experiment id="nested">

## Nested boxes

**Kernel.** $K(B)=2B$ for a box $B=[w,s,e,n]$ centered at the origin. Each application doubles the
distance from the origin to each edge. The interval emits four boxes, including the seed.

<div hidden data-thumbnail="==&gt;pipe_str::&quot;&quot;&quot;&#10;   ┌─────────────────────────────────┐&#10;   │                                 │&#10;   │      ┌───────────────────┐      │&#10;   │      │                   │      │&#10;   │      │    ┌──────────┐   │      │&#10;   │      │    │  ┌───┐   │   │      │&#10;   │      │    │  │   │   │   │      │&#10;   │      │    │  └───┘   │   │      │&#10;   │      │    └──────────┘   │      │&#10;   │      │                   │      │&#10;   │      └───────────────────┘      │&#10;   │                                 │&#10;   └─────────────────────────────────┘&#10;   &quot;&quot;&quot;"></div>

```mtron
mtron> import(/m/strct,strct)
...
mtron> [-1.0,-1.0,1.0,1.0].{0,3}==[* 2.0,* 2.0,* 2.0,* 2.0].
           as?<=lst{*}(pipe_str::T)
==>pipe_str::"""
   ┌─────────────────────────────────┐
   │                                 │
   │      ┌───────────────────┐      │
   │      │                   │      │
   │      │    ┌──────────┐   │      │
   │      │    │  ┌───┐   │   │      │
   │      │    │  │   │   │   │      │
   │      │    │  └───┘   │   │      │
   │      │    └──────────┘   │      │
   │      │                   │      │
   │      └───────────────────┘      │
   │                                 │
   └─────────────────────────────────┘
   """
```
The domain `lst{*}` gathers the boxes onto one grid. North is at the top. The drawing reserves gaps
between distinct edges where space permits, so distances are schematic.

**Experiment.** Replace the first two multipliers with `_`. Which corner remains fixed?

</experiment>

<experiment id="sliding">

## A sliding window

**Kernel.** $K(B)=B+(d,d,d,d)$ under coordinatewise addition. The two horizontal edges move north
by $d$ and the two vertical edges move east by $d$. The area remains constant.

<div hidden data-thumbnail="==&gt;pipe_str::&quot;&quot;&quot;&#10;                  ┌──────────────────┐&#10;                  │                  │&#10;             ┌────┼─────────────┐    │&#10;        ┌────┼────┼────────┐    │    │&#10;        │    │    │        │    │    │&#10;   ┌────┼────┼────┼───┐    │    │    │&#10;   │    │    │    │   │    │    │    │&#10;   │    │    │    └───┼────┼────┼────┘&#10;   │    │    │        │    │    │&#10;   │    │    └────────┼────┼────┘&#10;   │    └─────────────┼────┘&#10;   │                  │&#10;   └──────────────────┘&#10;   &quot;&quot;&quot;"></div>

```mtron
mtron> import(/m/strct,strct)
...
mtron> [-1.0,-1.0,1.0,1.0].{0,3}==[+ 0.5,+ 0.5,+ 0.5,+ 0.5].
           as?<=lst{*}(pipe_str::T)
==>pipe_str::"""
                  ┌──────────────────┐
                  │                  │
             ┌────┼─────────────┐    │
        ┌────┼────┼────────┐    │    │
        │    │    │        │    │    │
   ┌────┼────┼────┼───┐    │    │    │
   │    │    │    │   │    │    │    │
   │    │    │    └───┼────┼────┼────┘
   │    │    │        │    │    │
   │    │    └────────┼────┼────┘
   │    └─────────────┼────┘
   │                  │
   └──────────────────┘
   """
```
The intersections of successive windows appear as crossings in the drawing.
Placing the span inside the Hadamard application changes the structure of the answer.

```mtron
mtron> [-1.0,1.0].{0,3}==[+ 0.5,+ 0.5]
==>[-1.0,1.0]
==>[-0.5,1.5]
==>[0.0,2.0]
==>[0.5,2.5]
mtron> [-1.0,1.0]==[{0,3}plus(0.5),{0,3}plus(0.5)]
==>[{-1.0,-0.5,0.0,0.5},{1.0,1.5,2.0,2.5}]
```
The first expression yields four intervals. The second yields one list containing two streams of endpoints.
Only the first expression pairs the endpoints by time.

**Experiment.** Set the second and fourth slots of the window transformation to `_`. At what horizontal
step size do successive windows cease to overlap in area?

</experiment>

<experiment id="oak">

## An oak draws itself

**Kernel.** $K(v)=v/\mathrm{left}+v/\mathrm{right}$. A step follows either child. The oak supplies
both the starting point and the rule for finding the next generation.

```mtron
mtron> import(/m/strct,strct)
...
mtron> tree -> rec[{left,right}{+}]::T@tree
==>rec[{left,right}{+}]::T@/phaseshift/clstr/topo/tree
mtron> oak -> tree::[val=>1,
                     left=>[val=>2,
                            left=>[val=>4,
                                   left=>[val=>7,
                                          left=>[val=>11],
                                          right=>[val=>12]],
                                   right=>[val=>8]],
                            right=>[val=>5]],
                     right=>[val=>3,
                             right=>[val=>6,
                                     left=>[val=>9],
                                     right=>[val=>10]]]]@oak
==>tree::[val=>1,
          left=>[
           val=>2,
           left=>[
            val=>4,
            left=>[
             val=>7,
             left=>[val=>11],
             right=>[val=>12]],
            right=>[val=>8]],
           right=>[val=>5]],
          right=>[
           val=>3,
           right=>[val=>6,left=>[val=>9],right=>[val=>10]]]]@oak
mtron> *oak>>val
==>1
==>2
==>3
==>4
==>5
==>6
==>7
==>8
==>9
==>10
==>11
==>12
mtron> *oak.as(tree[{left,right}{2}]::T)>>val
==>1
==>4
==>5
==>6
```
The first projection visits all twelve values. The second reads the root's own value and the values
two steps away. Neither result says which parent holds 6.

<div hidden data-thumbnail="==&gt;pipe_str::&quot;&quot;&quot;&#10;   1&#10;   ├─► 2&#10;   │   ├─► 4&#10;   │   │   ├─► 7&#10;   │   │   │   ├─► 11&#10;   │   │   │   └─► 12&#10;   │   │   └─► 8&#10;   │   └─► 5&#10;   └─► 3&#10;       └─► 6&#10;           ├─► 9&#10;           └─► 10&#10;   &quot;&quot;&quot;"></div>

```mtron
mtron> |inst?adj_rec<=rec(){
         as(rec::T).{*}>>{left,right}.
           -<[>>val => >>{left,right}>>val].
           sum().as(adj_rec::T)}@branches
==>inst?adj_rec<=rec(){
     as(rec::T).{*}rshift({left,right}).split([rshift(val)=>rshift({left,right}).rshift(val)]).sum().
     as(adj_rec::T) }
mtron> *oak.branches()
==>adj_rec::[1=>{2,3},
             2=>{4,5},
             3=>6,
             4=>{7,8},
             6=>{9,10},
             7=>{11,12}]
mtron> *oak.branches().as(pipe_str::T)
==>pipe_str::"""
   1
   ├─► 2
   │   ├─► 4
   │   │   ├─► 7
   │   │   │   ├─► 11
   │   │   │   └─► 12
   │   │   └─► 8
   │   └─► 5
   └─► 3
       └─► 6
           ├─► 9
           └─► 10
   """
```
Casting to `rec::T` makes each projection local. The span `{*}` starts at the root and follows
children until none remain. At each step, `-<` pairs the parent's value with its children's values.
The sum collects these relations into an adjacency record. A leaf appears only as a destination.

```mtron
mtron> cell -> rec::T[?[val=>int::T]]@cell
==>rec::T[?[val=>int::T]]@cell
mtron> |inst?cell<=cell(){ >>= [val=>plus(100)] }@grow
==>inst?cell<=cell(){update([val=>plus(100)])}
mtron> *oak.as(tree[{left,right}{1,2}]::T).grow().branches().as(pipe_str::T)
==>pipe_str::"""
   1
   ├─► 102
   │   ├─► 104
   │   │   ├─► 7
   │   │   │   ├─► 11
   │   │   │   └─► 12
   │   │   └─► 8
   │   └─► 105
   └─► 103
       └─► 106
           ├─► 9
           └─► 10
   """
```
Only the first two generations below the root gain 100. The path from 1 to 12 now passes
through 102, 104 and 7. The span ends at 104, but the drawing continues to the leaves.

**Experiment.** Change the value of leaf 12 to 11. The drawing uses values as vertex identifiers.
What information disappears when two places in the oak share a name?

</experiment>

<experiment id="layers">

## Width, height, and depth

**Kernel.** Each span repeats a value along the axis available at its closing bracket.
Moving a bracket changes the shape of the result. Both expressions below contain 24 copies of 3.

```mtron
mtron> import(/m/strct,strct)
...
mtron> [[[3{4}]{2}]{3}]
==>[[[3,3,3,3,3,3,3,3],
     [3,3,3,3,3,3,3,3],
     [3,3,3,3,3,3,3,3]]]
mtron> [[[3{4}]]{2}]{3}
==>[[[3,3,3,3],[3,3,3,3]],
    [[3,3,3,3],[3,3,3,3]],
    [[3,3,3,3],[3,3,3,3]]]
```
In the first expression, the span of two extends a row of four to eight. In the second,
an extra enclosure makes the entire row the unit of repetition. The dimensions
(width, height, depth) change from $(8,3,1)$ to $(4,2,3)$.

<div hidden data-thumbnail="==&gt;mtrx_str::&quot;&quot;&quot;&#10;   │ 3 3 3 3 3 3 3 3 │&#10;   │ 3 3 3 3 3 3 3 3 │&#10;   │ 3 3 3 3 3 3 3 3 │&#10;   &quot;&quot;&quot;"></div>

```mtron
mtron> [[[3{4}]{2}]{3}]>>0.as?<=lst(mtrx_str::T)
==>mtrx_str::"""
   │ 3 3 3 3 3 3 3 3 │
   │ 3 3 3 3 3 3 3 3 │
   │ 3 3 3 3 3 3 3 3 │
   """
mtron> [[[3{4}]]{2}]{3} >=< as(mtrx_str::T)
==>[mtrx_str::"""
   │ 3 3 3 3 │
   │ 3 3 3 3 │
   """,
    mtrx_str::"""
   │ 3 3 3 3 │
   │ 3 3 3 3 │
   """,
    mtrx_str::"""
   │ 3 3 3 3 │
   │ 3 3 3 3 │
   """]
```
The conversion takes one rectangular list of rows and aligns each column to its widest entry.
One `>=<` applies the conversion to each layer. Three reach the integers.

```mtron
mtron> [[[3{4}]]{2}]{3} >=<>=<>=< +100
==>[[[103,103,103,103],[103,103,103,103]],
    [[103,103,103,103],[103,103,103,103]],
    [[103,103,103,103],[103,103,103,103]]]
```
**Experiment.** Replace `+100` with `({0,3}plus(100))`. What occupies each cell now?

</experiment>

<experiment id="depth">

## From depth to multiplicity

**Kernel.** $S(x)=[x,x]$. A split puts two copies of its input in a list.
A merge releases the two copies into a stream. For two identity branches,
`branch(_,_)` compresses the split and merge into one instruction.

```mtron
mtron> import(/m/strct,strct)
...
mtron> 1.split([_,_])
==>[1,1]
mtron> 1.split([_,_]).merge()
==>{2}1
mtron> 1.branch(_,_)
==>{2}1
```
**Two triangles.** The span `{0,5}` exposes every stage of construction,
beginning with the seed. Each row doubles the number of leaves. At depth five,
32 copies of `1` occupy distinct positions.

```mtron
mtron> 1.{0,5}split([_,_])
==>1
==>[1,1]
==>[[1,1],[1,1]]
==>[[[1,1],[1,1]],[[1,1],[1,1]]]
==>[[[[1,1],[1,1]],[[1,1],[1,1]]],
    [[[1,1],[1,1]],[[1,1],[1,1]]]]
==>[[
     [[[1,1],[1,1]],[[1,1],[1,1]]],
     [[[1,1],[1,1]],[[1,1],[1,1]]]],
    [
     [[[1,1],[1,1]],[[1,1],[1,1]]],
     [[[1,1],[1,1]],[[1,1],[1,1]]]]]
```
Moving the interval span from `split()` to `merge()` turns the triangle upside
down. The first row now contains the entire tree. Each successive row loses
one layer of brackets.

```mtron
mtron> 1.{5}split([_,_]).{0,5}merge()
==>[[
     [[[1,1],[1,1]],[[1,1],[1,1]]],
     [[[1,1],[1,1]],[[1,1],[1,1]]]],
    [
     [[[1,1],[1,1]],[[1,1],[1,1]]],
     [[[1,1],[1,1]],[[1,1],[1,1]]]]]
==>{2}[[[[1,1],[1,1]],[[1,1],[1,1]]],
       [[[1,1],[1,1]],[[1,1],[1,1]]]]
==>{4}[[[1,1],[1,1]],[[1,1],[1,1]]]
==>{8}[[1,1],[1,1]]
==>{16}[1,1]
==>{32}1
```
**Leaves and copies.** Grouping by subtree puts one copy in the key and its
multiplicity in the value. Merging the key down to its leaves gives the first
count in each pair. The second counts copies of that subtree.

```mtron
mtron> 1.{5}split([_,_]).{0,5}merge().
         group([_=>count()]).-<.
         split([dom().{5}merge().count(),rng()])
==>[32,1]
==>[16,2]
==>[8,4]
==>[4,8]
==>[2,16]
==>[1,32]
```
The same computation draws the two triangles. Replace each count with
a sum of strings. Each leaf contributes one block on the left and each
copy contributes one on the right. The last 32 characters of the padded
left bar align the rows at the divider.

<div hidden data-thumbnail="==&gt;&#39;████████████████████████████████ │ █&#39;&#10;==&gt;&#39;                ████████████████ │ ██&#39;&#10;==&gt;&#39;                        ████████ │ ████&#39;&#10;==&gt;&#39;                            ████ │ ████████&#39;&#10;==&gt;&#39;                              ██ │ ████████████████&#39;&#10;==&gt;&#39;                               █ │ ████████████████████████████████&#39;"></div>

```mtron
mtron> 1.{5}split([_,_]).{0,5}merge().
         group([_=>map('█').sum?str<=str{*}()]).-<.
         split([dom().{5}merge().map('█').
                  sum?str<=str{*}({32}' '.sum()).
                  select('.{32}$').>>0,
                ' │ ',rng()]).
         (row=>lst::T){*row>>0.plus(*row>>1).plus(*row>>2)}
==>'████████████████████████████████ │ █'
==>'                ████████████████ │ ██'
==>'                        ████████ │ ████'
==>'                            ████ │ ████████'
==>'                              ██ │ ████████████████'
==>'                               █ │ ████████████████████████████████'
```
After two merges, the single printed subtree has eight leaves. Its point
coefficient is four. The product is still $4 \cdot 8=32$. At every stage,
the point coefficient $p$ and the remaining depth $d$ satisfy $p \cdot 2^d=32$.

**Purely structural arithmetic.** Let $\Delta$ denote `split([_,_])`,
$\nabla$ denote `merge()`, and $I$ denote `id()`. Composition reads from left to right.

```mtron
mtron> 1.{5}split([_,_]).{5}merge()
==>{32}1
mtron> 1.{5}branch(_,_)
==>{32}1
```
$$
\underbrace{\Delta^n}_{\text{construct the tree}}
\underbrace{\nabla^n}_{\text{collapse the tree}}
=
\underbrace{(\Delta\nabla)^n}_{\text{collapse at each step}}
= 2^n I.
$$

Each split creates two identical subtrees. Merging the pair doubles the
multiplicity of either one, so $\Delta\nabla=2I$. Removing the innermost
pair of operators from $\Delta^n\nabla^n$ leaves $2\Delta^{n-1}\nabla^{n-1}$.
Repeating this step gives $2^n I$.

The number of branches supplies the base, the span supplies the exponent,
and the point coefficient records the result. Even a string can carry it.

```mtron
mtron> 'leaf'.{5}branch(_,_)
==>{32}'leaf'
```
**Experiment.** Replace `[_,_]` with `[_,_,_]`. After two merges, what point
coefficient and depth account for the 243 leaves?

</experiment>

<experiment id="furi">

## One fURI, many paths

**Kernel.** $a(b(c+d)+e)z$. A sum offers a choice. A product connects the end of one
path to the beginning of the next. How many paths reach `z`?

<div hidden data-thumbnail="==&gt;pipe_str::&quot;&quot;&quot;&#10;                  ╭── c ──╮&#10;         ╭── b/ ──┤       ├──────╮&#10;         │        ╰── d ──╯      │&#10;   /a/ ──┤                       ├── /z&#10;         ╰── e ──────────────────╯&#10;   &quot;&quot;&quot;"></div>

```mtron
mtron> import(/m/strct,strct)
...
mtron> </a/{b/{c,d},e}/z>.as(pipe_str::T)
==>pipe_str::"""
                  ╭── c ──╮
         ╭── b/ ──┤       ├──────╮
         │        ╰── d ──╯      │
   /a/ ──┤                       ├── /z
         ╰── e ──────────────────╯
   """
mtron> </a/{b/{c,d},e}/z>-<
==>/a/b/c/z
==>/a/b/d/z
==>/a/e/z
```
The upper branch forks again. The lower branch goes straight through `e`. The drawing
keeps the shared prefix and suffix in place. The split (`-<`) lists the three paths separately.

```mtron
mtron> </a/{b/{c,d},e}/z>.deriv(/a/b).as(pipe_str::T)
==>pipe_str::"""
       ╭── c ──╮
   / ──┤       ├── /z
       ╰── d ──╯
   """
mtron> </a/{b/{c,d},e}/z>.conv().as(pipe_str::T)
==>pipe_str::"""
        ╭── c/b ──╮
   z/ ──┼── d/b ──┼── /a/
        ╰── e ────╯
   """
```
The derivative leaves the paths still available after `/a/b`. The converse reverses the
order of the data segments. The common exit through `z` becomes the common entrance.

```mtron
mtron> <//{1,2,3}::m1::{m2,m3}::/a/{b,c}/z>.as(pipe_str::T)
==>pipe_str::"""
        ╭── 1 ──╮            ╭── m2 ──╮           ╭── b ──╮
   // ──┼── 2 ──┼── ::m1:: ──┤        ├── ::/a/ ──┤       ├── /z
        ╰── 3 ──╯            ╰── m3 ──╯           ╰── c ──╯
   """
mtron> <//{1,2,3}::m1::{m2,m3}::/a/{b,c}/z>-<.count()
==>12
```
The same rule applies across locations. Three authorities, two choices of machine below
`m1` and two data paths give $3\times2\times2=12$ references. Drawing and splitting a
reference require no connection to any of the named machines.

**Experiment.** Replace `{b,c}` with `{b,{2}c}`. How many lanes appear in the drawing?
How many paths does `count()` report?

</experiment>

</laboratory>