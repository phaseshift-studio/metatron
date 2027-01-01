---
name: The Poly Bracket
description: A sonar contact has a type, a route, a log entry, and addresses in a tree of receivers. Four readings of the same pair of brackets determine what can be said about each.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend]

**DRAFT** — An outline with executable examples.

# Introduction

**Intent.** A submarine hears a sound. Which receiver heard it? By what route did the report
reach the bridge? What went into the log? What qualifies as a contact identifier?

**Definition.** Let $B[p]$ denote a carrier $B$ equipped with a bracket $p$. Fix a contact
identifier $i=17$ and a confirmation flag $b=\mathrm{true}$.

| Bracket | Question | Observable |
|---|---|---|
| `type[int]` | Which declarations qualify? | Refinement |
| `rel[int,str{2},bool]` | Which stations relayed the report? | Vertices along a path |
| `lst[int,str{*},bool]` | How many station names fit between the two fields? | Slots in a row |
| `rec[{port,starboard}{2}]` | Which receivers heard the contact? | Values at depth two |

**Seed.** The carrier determines what counts as a position. **Open question.** Which changes
of carrier preserve those positions?

# Type Poly Bracket

**Intent.** Specify the declaration accepted by a receiver that assigns contact identifiers.

**Definition.** Write $D\preceq A$ when $D$ refines $A$, allowing equality.
The declarations bounded by $A$ form $\{D\mid D\preceq A\}$.

In mtron, the first two computations ask for the type of a number and the type of its
declaration. The last checks the bound on a declaration restricted to positive identifiers.

```mtron_pre
17.type()
int::T.type()
int::T[?>0]@contact_id
contact_id::T.isa(type[int]::T).vid()
```

**Seed.** Both the integer declaration and its refinement qualify. **Open question.**
How much of a bracket survives a second application of `type()`?

# Rel Poly Bracket

**Intent.** Distinguish two stations hearing a contact from one station relaying it to another.

**Definition.** For two station names $p$ and $q$, compare
$i\to\{p,q\}\to b$ with $i\to p\to q\to b$.
The first path has three positions. The second has four.

In mtron, moving the coefficient across `str` changes a point into a span. The two
reports below name exactly the same stations.

```mtron_pre
rel[int,{2}str,bool]::(17=>({'sonar','bridge'}=>true))
rel[int,str{2},bool]::(17=>('sonar'=>('bridge'=>true)))
```

**Seed.** A point counts occupants of a vertex. A span counts successive vertices.
**Open question.** When several stations can forward each report, how many distinct
histories reach the same vertex?

# Lst Poly Bracket

**Intent.** Keep the identifier first and the confirmation last, however many stations
appear in the log.

**Definition.** For an identifier set $I$, station alphabet $S$, and Boolean set $B$,
the rows form $\bigcup_{n\geq 0} I\times S^n\times B$.

In mtron, a variable-length run can occur in the middle of a list. The shortest report
and the two-station report satisfy the same declaration.

```mtron_pre
lst[int,str{*},bool]::[17,true]
lst[int,str{*},bool]::[17,'sonar','bridge',true]
```

**Seed.** A row of length $m$ contains $m-2$ station names.
**Open question.** What determines the boundary when two adjacent runs accept the same type?

# Rec Poly Bracket

**Intent.** Locate the receivers that reported contact 17 without mistaking a relay for a receiver.

**Definition.** Let $K=\{\mathrm{port},\mathrm{starboard}\}$. For a tree $t$, the addresses
at depth $d$ are the words $w\in K^d$ for which $t(w)$ exists.

In mtron, a projection reads the root's own fields as well as the selected fibers.
The bridge records a confirmation under `confirmed`. Only relays and receivers record
`heard`. The first projection includes the relays. The second reaches the receivers
at depth two. The last expression counts those that heard contact 17.

```mtron_pre
array_tree -> rec[{port,starboard}{+}]::T@array_tree
array_log -> array_tree::[confirmed=>true,                   /
  port=>[heard=>17,port=>[heard=>17],starboard=>[heard=>9]], /
  starboard=>[heard=>17,port=>[heard=>17]]]@array_log
*array_log>>heard
*array_log.as(array_tree[{port,starboard}{2}]::T)>>heard
*array_log.as(array_tree[{port,starboard}{2}]::T)>>heard.?=17.count()
```

<aside class="margin-footnote">

If the bridge also records `heard=>17`, the last count rises to three. The submarine
has acquired a receiver without installing any hardware.

</aside>

**Seed.** Four addresses are possible at depth two. Three exist. Two report the same
contact. **Open question.** How can a projection retain the addresses of those two receivers?

# Conclusion

**Intent.** Compare the route, the row, and the tree for a single report.

**Definition.** Call a conversion position-preserving when each source position corresponds
to exactly one target position in the same order, and conversely.

**Seed.** A chain with one occupant per vertex admits a position-preserving transcription
as a row. **Open question.** What must a log retain to reconstruct a branching report?

**NOTES**

The [type system reference](../skills/mtron/references/type-system-mtron.html) gives the
bracket syntax. [Span and Point Coefficient Algebra](span-and-point-coefficient-algebra.html)
develops the distinction between repetition at a position and repetition across positions.
