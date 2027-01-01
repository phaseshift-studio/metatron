---
name: kernels
description: |
  Six experiments with branching, point and span coefficients, Hadamard application and pipe_str drawings.
---

# Complexity from Simple Recursive Kernels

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

<experiment id="pascal" plot="counts">

## Pascal's triangle

**Kernel.** $K(x)=\{x,x+1\}$. At each step the walker rests or moves one unit to the right.

<div hidden data-thumbnail="==&gt;0&#10;==&gt;{10}1&#10;==&gt;{45}2&#10;==&gt;{120}3&#10;==&gt;{210}4&#10;==&gt;{252}5&#10;==&gt;{210}6&#10;==&gt;{120}7&#10;==&gt;{45}8&#10;==&gt;{10}9&#10;==&gt;10"></div>

```mtron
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
mtron> 0.{10}{id(),plus(1)}.count()
==>1024
mtron> 0.{10}{id(),plus(1)}.dedup().count()
==>11
```
There are $2^{10}=1024$ walks and eleven destinations. The point coefficient of 5 is 252.
Choosing which five of the ten steps went to the right specifies a walk completely.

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

<experiment id="plane" plot="points">

## A walk in the plane

**Kernel.** $K(x,y)=\{(x,y),(x+1,y),(x,y+1)\}$. The walker rests, moves east or moves north.
Hadamard application (`==`) applies the instruction in each slot to the corresponding coordinate.

<div hidden data-thumbnail="==&gt;[0,0]&#10;==&gt;{2}[1,0]&#10;==&gt;{2}[0,1]&#10;==&gt;[2,0]&#10;==&gt;{2}[1,1]&#10;==&gt;[0,2]"></div>

```mtron
mtron> [0,0].{2}{id(),==[+1,_],==[_,+1]}
==>[0,0]
==>{2}[1,0]
==>{2}[0,1]
==>[2,0]
==>{2}[1,1]
==>[0,2]
```
East followed by north and north followed by east meet at `[1,1]`. The point coefficient of the pair
records both orders. The nine histories occupy six positions.

**Experiment.** Add a fourth alternative, `==[+1,+1]`. How many two-step walks now reach `[1,1]`?

</experiment>

<experiment id="triangle" plot="points">

## The Sierpiński triangle

**Kernel.** $K(x,y)=\{(2x,2y),(2x+1,2y),(2x,2y+1)\}$. Each step appends a binary digit to both
coordinates. At most one of the two digits can be 1.

<div hidden data-thumbnail="==&gt;[0,0]&#10;==&gt;[1,0]&#10;==&gt;[0,1]&#10;==&gt;[2,0]&#10;==&gt;[3,0]&#10;==&gt;[2,1]&#10;==&gt;[0,2]&#10;==&gt;[1,2]&#10;==&gt;[0,3]&#10;==&gt;[4,0]&#10;==&gt;[5,0]&#10;==&gt;[4,1]&#10;==&gt;[6,0]&#10;==&gt;[7,0]&#10;==&gt;[6,1]&#10;==&gt;[4,2]&#10;==&gt;[5,2]&#10;==&gt;[4,3]&#10;==&gt;[0,4]&#10;==&gt;[1,4]&#10;==&gt;[0,5]&#10;==&gt;[2,4]&#10;==&gt;[3,4]&#10;==&gt;[2,5]&#10;==&gt;[0,6]&#10;==&gt;[1,6]&#10;==&gt;[0,7]"></div>

```mtron
mtron> [0,0].{3}{==[* 2,* 2],
                   ==[mult(2).plus(1),* 2],
                   ==[* 2,mult(2).plus(1)]}
==>[0,0]
==>[1,0]
==>[0,1]
==>[2,0]
==>[3,0]
==>[2,1]
==>[0,2]
==>[1,2]
==>[0,3]
==>[4,0]
==>[5,0]
==>[4,1]
==>[6,0]
==>[7,0]
==>[6,1]
==>[4,2]
==>[5,2]
==>[4,3]
==>[0,4]
==>[1,4]
==>[0,5]
==>[2,4]
==>[3,4]
==>[2,5]
==>[0,6]
==>[1,6]
==>[0,7]
mtron> [0,0].{4}{==[* 2,* 2],
                 ==[mult(2).plus(1),* 2],
                 ==[* 2,mult(2).plus(1)]}.dedup().count()
==>81
```
After two steps, the two walks that met at `[1,1]` end at `[2,1]` and `[1,2]`. The preview shows depth three. At depth four, the 81 distinct endpoints
form the following pattern, with the origin at the lower left. A disk marks a pair with no shared 1 bit.

```text
● · · · · · · · · · · · · · · ·
● ● · · · · · · · · · · · · · ·
● · ● · · · · · · · · · · · · ·
● ● ● ● · · · · · · · · · · · ·
● · · · ● · · · · · · · · · · ·
● ● · · ● ● · · · · · · · · · ·
● · ● · ● · ● · · · · · · · · ·
● ● ● ● ● ● ● ● · · · · · · · ·
● · · · · · · · ● · · · · · · ·
● ● · · · · · · ● ● · · · · · ·
● · ● · · · · · ● · ● · · · · ·
● ● ● ● · · · · ● ● ● ● · · · ·
● · · · ● · · · ● · · · ● · · ·
● ● · · ● ● · · ● ● · · ● ● · ·
● · ● · ● · ● · ● · ● · ● · ● ·
● ● ● ● ● ● ● ● ● ● ● ● ● ● ● ●
```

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

</laboratory>