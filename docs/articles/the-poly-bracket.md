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

This article concerns the **poly bracket** of the `tid`. Its interpretation depends on
a distinction between two kinds of `obj`.

| Kind | Structure | Examples |
|---|---|---|
| **mono** | A single value with no constituent objs | `int`, `str`, `bool`, `bytes` |
| **poly** | A collection of objs | `rel`, `lst`, `rec` |

A poly is a polynomial whose type defines addition (`+`) and multiplication (`*`).
The poly bracket specifies how to interpret its monomials. In mtron, `tid()` exposes
the bracket of an ordered pair.

```mtron_pre
lst[int,str]::[1,'a'].tid()
```

In `/m/lst[/m/int,/m/str]`, the bracket assigns a type to each slot. The same notation
also bounds type declarations, describes paths, and selects record fibers.

| Type reference | Interpretation |
|---|---|
| `type[int]` | Declarations that refine `int`, including `int` itself |
| `rel[int,str{2},bool]` | A path with two successive string vertices |
| `lst[int,str{2},bool]` | A row with two successive string slots |
| `rec[{left,right}{2}]` | Fibers reached by two choices of `left` or `right` |

# Type Poly Bracket

Let $D \preceq A$ denote refinement, including equality. The bracket in `type[A]` bounds
the collection of admissible declarations to $\{D \mid D \preceq A\}$.

In mtron, `1` has type `int::T`. The declaration `int::T` itself has type `type[int]::T`.
A refinement restricted to positive integers satisfies the same bound.

```mtron_pre
1.type()
int::T.type()
int::T[?>0]@positive
positive::T.isa(type[int]::T).vid()
```

# Rel Poly Bracket

A relation bracket lists the vertices of a right-nested path. Compare
$1 \to \{a,b\} \to \mathrm{true}$ with $1 \to a \to b \to \mathrm{true}$.

In mtron, the point `{2}str` places two strings at one vertex. The span `str{2}` places
one string at each of two successive vertices.

```mtron_pre
rel[int,{2}str,bool]::(1=>({'a','b'}=>true))
rel[int,str{2},bool]::(1=>('a'=>('b'=>true)))
```

# Lst Poly Bracket

A pair, a triple, and a list of arbitrary length differ in the constraints on their slots.
In mtron, all three have the same list operations. Only the bracket changes.

| Structure | Admissible values | mtron type |
|---|---|---|
| Homogeneous list | $A^*$ | `lst[A{*}]::T` |
| Ordered pair | $A \times B$ | `lst[A,B]::T` |
| Ordered triple | $A \times B \times C$ | `lst[A,B,C]::T` |
| Triple with two slots of the same type | $A \times B^2$ | `lst[A,B{2}]::T` |

In mtron, the span `str{2}` repeats the slot specification. The two strings may differ.
The last triple supplies a Boolean where the second string is required.

```mtron_pre
lst[int,str]::[1,'a']
lst[int,str,str]::[1,'a','b']
lst[int,str{2}]::[1,'a','b']
[ERROR] lst[int,str{2}]::[1,'a',false]
```

## Variable arguments

A span counts consecutive slots. A lower bound of zero makes the entire run optional.
A fixed slot may follow a variable run, and several runs may occur in succession.

| Number of arguments | List bracket | Instruction signature |
|---|---|---|
| Zero or more | `lst[A{*}]` | `example(A{*}::T)` |
| One or more | `lst[A{+}]` | `example(A{+}::T)` |
| Zero or one | `lst[A{?}]` | `example(A{?}::T)` |
| Three through five | `lst[A{3,5}]` | `example(A{3,5}::T)` |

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
If each measurement is an integer or a real, the admissible rows form $U(I+R)^+$.
The choice is made independently at each position.

```mtron_pre
lst[uri,{int,real}{+}]::[temperature,19.2,20,21.3,18]
```

Moving the span inside the choice changes what repeats. In $(I+R)^2$, each of two
slots admits either type. In $I+R^2$, the choice is between one integer and two reals.

$$
(I+R)^2 = II + IR + RI + RR \qquad\ne\qquad I + RR.
$$

The word $RI$ belongs only to the left side, and $I$ belongs only to the right.
In mtron, exchanging the brackets on these two lists produces two type errors.

```mtron_pre
lst[{int,real}{2}]::[4.5,3]
lst[{int,real{2}}]::[3]
[ERROR] lst[{int,real}{2}]::[3]
[ERROR] lst[{int,real{2}}]::[4.5,3]
```

## Open and closed lists

The polynomial describes the slots consumed by the bracket. Under open-world semantics,
a bounded final entry leaves the remaining slots unconstrained. Thus $I+RR$ admits
any list beginning with an integer or with two reals.

The delimiter `]` closes the specification. The delimiter `|]` also closes the list.
Thus `lst[int,str|]` abbreviates `lst[int,str,{0}#{*}]`. Every remaining slot must hold zero values.

```mtron_pre
lst[int,str|]::[1,'a']
[ERROR] lst[int,str|]::[1,'a',true]
lst[|]::[,]
```

The integer in `[1,5.5]` satisfies the first alternative, but the trailing real
violates the cap.

```mtron_pre
lst[{int,real{2}}]::[1,5.5]
[ERROR] lst[{int,real{2}}|]::[1,5.5]
lst[{int,real{2}}|]::[1]
lst[{int,real{2}}|]::[1.2,3.4]
```

A bound can also distinguish two related formats. An RGB color occupies three integer
slots. An optional real slot supplies the opacity of an RGBA color.

```mtron_pre
lst[int{3},real{?}|]::[255,128,0]
lst[int{3},real{?}|]::[255,128,0,0.5]
```

## Point and span

Three integers can occupy three successive slots or share a single slot.
For a nonnegative integer point $p$ and span $s$, the bracket `lst[{p}int{s}]`
specifies $s$ slots with multiplicity $p$ at each. The bracket consumes $s$ slots.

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
vec3 -> lst[real{3}]::T@vec3
mat3 -> lst[vec3{3}]::T@mat3
mat3::[[1.0,0.0,0.0],[0.0,1.0,0.0],[0.0,0.0,1.0]]
```

## A language of admissible words

With one value per slot, each list spells a word over an alphabet of types.
Concatenation records the order of slots, addition admits alternatives, and a span
specifies repetition. Distributing a bounded span gives

$$
A(B^0+B^1+B^2) = A + AB + ABB.
$$

In mtron, a closed bracket admits exactly these three words.

```mtron_pre
lst[int,str{0,2}|]::[1]
lst[int,str{0,2}|]::[1,'a']
lst[int,str{0,2}|]::[1,'a','b']
```

The same calculation determines which argument lists an instruction accepts.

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
