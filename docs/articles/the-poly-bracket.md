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

A list bracket assigns types to ordered slots. For integers $I$, strings $S$, and Booleans $B$,
the rows with exactly two string slots form $I \times S^2 \times B$. Allowing any number
of strings gives $\bigcup_{n\geq 0} I \times S^n \times B$.

In mtron, `str{*}` permits a variable-length run between two fixed slots.

```mtron_pre
lst[int,str{2},bool]::[1,'a','b',true]
lst[int,str{*},bool]::[1,true]
lst[int,str{*},bool]::[1,'a','b',true]
```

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
