---
name: Functional URI Types
description: A functional URI (fURI) gives the classic URI a ring-theoretic interpretation. Functional URIs can be added, subtracted, and multiplied, and multiplication distributes over addition. This algebra supports a type system that can express products, coproducts, cardinalities, optionals, generics, containers, and type variables. It also supports open-world and closed-world semantics and both structural and nominal refinement hierarchies.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend]

# Introduction

What is a type? First, what is a *thing*? A thing is something we can refer to -- point at. Draw a circle on a
sheet of paper and put your finger on it. What are you pointing at? The pencil line? The patch of
paper it encloses? The circle itself? Your finger can stay right where it is while your answer changes.

To pick one thing out of everything, we need a boundary. Sometimes we can trace it with a pencil.
Sometimes it takes a definition. A type gives that boundary a definition precise enough that we can
ask of something else, *does this other thing belong here too?*

Let's try it in mtron. What type is `5`?

```mtron
mtron> 5.type()
==>int::T
```
An `int`. That means `5` _is a_ `int::T`.

```mtron
mtron> 5.isa(int::T)
==>5
```
The short hand (syntax sugar) for the above expression is `5?int::T`. And if we point at three integers together, what
type is `{1,2,3}`?

```mtron_pre5.ty
{1,2,3}.type()
```

The answer is `int{3}::T`. So we ought to be able to take those same three integers, test them against
`int{3}::T`, and get all three back. Try it.

```mtron
mtron> {1,2,3}.?int{3}::T
```
Nothing comes through for the latter. Keep that result in mind. To explain it, we need two pieces of information. The
first is in the type of the stream. The second is in the signature of the instruction doing the testing.

# Base types

Everything in metatron is an *obj*, including a type. An obj is a triple

$$
(\mathrm{tid},\ \mathrm{vid},\ d) \in \mathrm{fURI} \times \mathrm{fURI} \times D.
$$

The first fURI is the type identifier (`tid`), the second is the value identifier (`vid`), and $d$ is
the underlying data structure. Take `int::1`. Its full spelling is `/m/int::1`. The `/m/int` names
the type, and the data structure holding the value is a `java.lang.Long`. Follow an mtron integer
down far enough and you reach the Java virtual machine and, eventually, the processor.

Now take the same URI, `/m/int`, and write `/m/int::T`. That's a type reference. What do we find
when we read the type at `/m/int`?

```mtron
mtron> *int
==>int::T
```
We get `int::T`. Where's the mtron predicate that decides whether something is an integer?
For a *base type*, the JVM supplies the realization. The type obj has no predicate, and its
`tid` equals its `vid`. For `int::T`, both are `/m/int`.

Try constructing `int::5` and the console prints `5`. Try `int::'5'`.

<div hidden class="expected-failure-2"></div>

```mtron
mtron> int::'5'
==>fail::[error at line 1, col 1: '5' [string] is not a int::T
   	while parsing: int::'5']
```
Putting `int::` in front of a value asks that the value satisfy the type.
The quotes make a difference. That difference is what separates an integer from a string containing a single character
that has the same shape as the character used to denote the integer 5. Two things can look alike and not be the same
thing. In fact, if there are two things, then they must be different things else it would only be one thing. How can
"two things" that are the same coexist? Isn't that simply called the existence of the thing (no co- needed)? Hold that
question for now as it will be put to the test when discussing type coefficients.

# Type predicates

What if we want an integer that is at least zero? We already have a name for that type. Read it
the same way we read `int`.

```mtron
mtron> *nat
==>int::T[/m/inst/is(/m/inst/gte(0))]@/m/math/nat
```
This time we get `int::T[/m/inst/is(/m/inst/gte(0))]@nat`. Read it from left to right.
Start with an integer. Keep it if it is greater than or equal to zero. The resulting type is named
`/m/math/nat`, abbreviated `nat` here. All three parts of the type obj are visible: its `tid`
is `/m/int`, its `vid` is `/m/math/nat`, and its data structure holds the predicate `is(gte(0))`.

```mtron
mtron> nat::1
==>nat::1
mtron> nat::0
==>nat::0
```
Both values satisfy the predicate, including zero. Try `nat::-1` and construction fails. The
JVM can represent $-1$ perfectly well as an integer. It is the predicate on `nat` that rules it out.

# Point coefficients

A stream is fundamental in metatron. Even the three integers we started with form an obj with a
type of its own. In `int{3}::T`, the `{3}` following `int` is the *point coefficient*. Here it
counts the integers in the stream. They can have three different values, as ours do.

Why call it a coefficient if it tells us how many? In stream ring theory, a natural-number point
counts summands: $3a = a + a + a$. On a type, that gives us a way to express cardinality in the
fURI itself. The same point on an instruction, as in `plus{3}(1)`, counts parallel evaluations.
The algebra behind both uses is developed
in [A Span and Point Coefficient Algebra for Stream Rings](./span-and-point-coefficient-algebra.md).

Suppose we only know the bounds. A *range coefficient* gives the least and greatest cardinalities
allowed. Some ranges occur often enough to have the same shorthand you'd recognize from a regular
expression.

| Type fURI        | Point coefficient | Allowed number of integers     |
|------------------|-------------------|--------------------------------|
| `/m/int`         | `{1}` (implicit)  | Exactly one                    |
| `/m/int{3}`      | `{3}`             | Exactly three                  |
| `/m/int{23,456}` | `{23,456}`        | From 23 through 456, inclusive |
| `/m/int{?}`      | `{0,1}`           | Zero or one                    |
| `/m/int{*}`      | `{0,}`            | Zero or more                   |
| `/m/int{+}`      | `{1,}`            | One or more                    |

So what is an optional integer? `int{?}::T`. One integer can come through, or the stream can be
empty (`noobj`, the zero of stream ring theory). The integer `0` still counts as one integer.

# Instruction signatures

Back to our three integers. First try the type check on just one obj at a time.

```mtron
mtron> 1.?int::T
==>1
mtron> "one".?int::T
```
The first expression returns `1`. The second emits nothing. The `?` is sugar for `isa()`, a filter.
A matching obj comes through as itself. We can read that behavior right off the instruction signature.

```text
isa?A{?}<=A(A{?}::T)
```

Start at `<=`. Immediately to its right is the domain, `A`, and to its left is the range, `A{?}`. And to fill the page
with more "this is just a that" information, realize that `A{?}<=A` is fURI sugar for the query parameters
`?rng=A{?}&dom=A`. The instruction de-sugard is:

```mtron
/m/inst/isa?rng=A{0,1}&dom=A&arg=[A{0,1}::T]
```

Fortunately, thanks in part to the mtron parser, it can be written using the more common functional notation previously
demonstrated.

The instruction's parentheses hold the type argument used for the test. Here `A` is a generic. A fully capitalized
URI, such as `A`, `B`, or `THING`, is a generic URI. For this example, take `A` to be `int`.
The domain's implicit point is one. Each application receives one integer and can emit zero or one.

*So if I send in three integers, each one gets tested?* Exactly. Watch what happens when we change
only the type argument.

```mtron
mtron> {1,2,3}.?int::T
==>1
==>2
==>3
mtron> {1,2,3}.?int{3}::T
```
The first test passes all three. The second asks whether `1` is three integers, then whether `2`
is three integers, then whether `3` is three integers. That accounts for the silence at the start
of the article.

*How do I ask about the three together?* Write out the signature. Keep the argument
`int{3}::T` and the range `int{*}` fixed. Change just the domain after `<=`.

```mtron
mtron> {1,2,3}.isa?int{*}<=int(int{3}::T)
mtron> {1,2,3}.isa?int{*}<=int{3}(int{3}::T)
==>1
==>2
==>3
mtron> {1,2,3}.isa?int{*}<=int{*}(int{3}::T)
==>1
==>2
==>3
```
The first line still emits nothing. Widening the range alone did nothing to change what `isa()`
received. The second line takes three integers together. This time the test sees `{1,2,3}`, and
all three come through. The third line also returns `{1,2,3}`. Its domain admits a stream of any
cardinality, while its argument still asks for exactly three. Our opening guess works once the
instruction gets to see the stream we meant to ask about.