# Convolution algebras: metatron's free products, evaluated in a theory

**Status:** design note, written 2026-12-27 on main `748cf2064` from a conversation between Marko and dr-stynx. Anything
marked *(observed)* was checked that day by a console run Marko showed, a test row or a code read at that commit.
Anything marked *(proposed)* is not built.
**Grew out of:** edges as relations (main `748cf2064`), Marko's console query in §1, and his questions in §2, §3, §5
and §6.
**See also:** `docs/design/categorical_theories.md` (multi-sorted theories in `?decq`),
`docs/articles/graph-traversal-rings.md` (adjacency as a ring), `docs/articles/span-and-point-coefficient-algebra.md`
(points), and the `mtrx` library, `lib/phaseshift/mtrx/`.

---

## 0. Thesis

The products metatron's polys define are free. They compose structure (pairs, words, paths, uri segments), count copies
with points, and never call the operations of the values they hold (Marko, 2026-12-19: "mult?rec<=rec() doesn't mean
mult() to the objs of rec"). Matrix multiplication over a semiring, and with it weighted graph algebra (shortest paths,
reachability, probabilities), is such a free product *evaluated* in a semiring, and a theory record supplies that
semiring by pointer.

The general construction is the **convolution algebra** S[C]:

```
(f · g)(z) = ⊕ over every z = x ∘ y of  f(x) ⊗ g(y)
```

C is how indices compose (the free product), and S is how values combine (the theory). Because every metatron obj
carries a point, every poly product is already the ℤ case, ℤ[C]. Augmenting a free product with a theory is a change of
coefficients: from ℤ on the points to S on the values.

---

## 1. Where it started: graph data as relations *(observed)*

Since `748cf2064`, an edge is its relation: its tail's id to its head's, typed by its label. Edge 7 of the modern graph
is `knows::(person::g:V/1=>person::g:V/2)` at `g:E/7`. Its properties are below it, at `g:E/7/prop`
(`knows/prop::[weight=>0.5]`), and an edge's `>>` reads them there (Marko, 2026-12-28): `*g:V/1.outE(knows)>>weight`
returns `{0.5,1.0}`.

So relation algebra applies to graph data as read:

```
mtron> *g:knows * *g:created.==(*_>>name => *_>>name)
==>'marko'=>'ripple'
==>'marko'=>'lop'
```

- `*g:knows` and `*g:created` read the labels' relations, one per edge.
- `*` composes them: a `knows` head meets a `created` tail. This is the two-hop adjacency, A_knows · A_created.
- `==` is `select` (`mInstSet.java:3479`). On a relation, with a relation of code as its argument, it maps each pair's
  two ends: `*_` dereferences a vertex id to its record, and `>>name` takes the name.

The join runs among ids, and only the final `*_` reaches the property records. That is the uri graph coupled to an obj
graph of Marko's ruling (2026-12-27: "vertices and edges are uris that when resolved yield their property recs").

Marko (2026-12-27): "And now we can do tensor "slice" operations on the graph data itself without any data
transformations."

---

## 2. How the query compiles *(observed)*

The explain Marko ran (trimmed):

```
mtron> *g:knows * *g:created.explain()>>format
    op       dom      rng        args                                         f    desc      c_dom  c_rng  c_out
    gremlin  #{?}::T  rel{*}::T  [g:knows,                                    <j>  standard  {?}    {*}    {*}
                                  "g.E().hasLabel('knows').project(...)"]
    mult     #::T     #::T       [gremlin?rel{*}<=(g:created,                 <?>  mapper    {1}    {1}    {*}
                                    "g.E().hasLabel('created').project(...)"){<j>}]

    knows·created = gremlin(g:knows,"g.E().hasLabel('knows').project('tail','head','tailRoute','headRoute')
                    .by(outV().id()).by(inV().id()).by(outV().values('!route').fold()).by(inV().values('!route').fold())")
                    ·gremlin(g:created, ...)
```

Each factor is one Gremlin projection of edge ends: the tail id, the head id and any `!route` pointer. Gremlin never
joins. The join is mtron's `mult`.

### 2.1 What drives it

Marko (2026-12-27): "what is driving this compilation -- is it purely the mathematics?"

The *meaning* is. Relation composition and `select` are general relation operations with no graph code in them: the
same pairs in two memory relations would compose to the same result. The *plan* is not. Two hand-written rewrites
produce it, and the mathematics only guarantees that they are sound:

1. The schema says which labels are edges: `rel[person,person]::T@knows` and the `E` sum in `/tp3/modern`
   (`grphSpace.isEdgeCollection`, `grphSpace.java:528`). No data is read.
2. `edge_arrows` (`grphInstSet.edgeArrows`, `grphInstSet.java:566`) matches the structure of the code: a read of edges
   that `mult`, `plus` or `conv()` takes. It appends the split `-<(outV().vid() => inV().vid())`. It is sound because a
   label's relation is the sum of its edges' tail⇒head pairs.
3. `gremlin_pushdown` (`grphInstSet.fuseGremlinRuns`, `grphInstSet.java:503`) matches a read of edges followed by that
   split, and compiles the two into one projection, inside `mult`'s argument too. The Gremlin text is Java: `slice()`
   (`grphInstSet.java:720`) and the step table `GREMLIN_STEPS` (`grphInstSet.java:397`), the `!route` folds for pointer
   vertices included.

The explain's other columns come from declarations. `rel{*}` is the slice's declared range. `mult` is unbound in the
explained plan (`<?>`, `#::T`); whether the resolver binds it afterward was not checked. The equation line is
`Equation.of` (`Equation.java:68`): a read is written by its address's name, `mult` as `·`, and an instruction with no
symbol by its name. It renders the code and the plan by the same rules, so it states the identity the rewrite claims.

### 2.2 Two consequences

1. **Types.** `edge_arrows` dates from 2026-12-24, when an edge was a record and the split was what made the algebra
   work. With edges as relations it only fetches faster, and it drops the label and the end types: it returns
   `g:V/1=>g:V/5`, where the relations read directly would compose to `person::g:V/1=>software::g:V/5`. A query that
   keeps the ids gets fewer types pushed down than step by step.
2. **Cost** *(from a code read, not measured)*. `mult` is a mapper (`c_dom {1}`): it takes one `knows` pair at a time,
   and its argument is computed again for each one. The processor computes a fixed argument once only for an
   instruction that takes the whole stream (`Processor.java:355`), and `Inst.Helper.isClosed` (`Inst.java:1082`) counts
   only an argument whose first step is `start`, `map` or `from`, never a Gremlin projection. On the modern graph the
   `created` projection runs twice. On the Grateful Dead graph, `*gd:followedBy * *gd:followedBy` would run the
   7,047-edge projection 7,047 times. Two fixes *(proposed)*:
   - compute a mapper's fixed argument once per run, in the processor, which fixes every product of reads;
   - push the whole product down as one traversal, as the benchmark's Gremlin side writes it
     (`g.V().out('knows').out('created')`, selecting each path's tail and head), repeated paths kept as multiplicity.

### 2.3 What a purely mathematical compilation would need *(proposed)*

grph would declare its fetches as equations with a cost ("a read of edge label l = this projection"), and the rewriter
would choose among declared identities by cost. grph would then supply facts instead of matching code structures.

---

## 3. The matrix products metatron already has *(observed)*

Marko (2026-12-27): "do we need a matrix multiply instruction for and rec/rel?" For neither one.

### 3.1 rel: `*` is the matrix product over ℤ

Read a stream of relations as a sparse integer matrix whose entry A[i,j] is the point on `i=>j`: `{2}(a=>b)` is
A[a,b] = 2. Composition (`mInsts.java:1677`) joins on the middle and multiplies points (`count = p·p'·c·c'`,
`Rel.java:279`), and bulking adds the parallel results: Σⱼ A[i,j]·B[j,k].

| matrix | rel |
|---|---|
| A + B | `plus` |
| A · B | `mult`, `*` |
| Aᵀ | `conv()` |
| −A | `neg` |
| Aⁿ, A* | `{n}mult(g)`, `{*}mult(g)` (written `·gⁿ` and `·g*` by `Equation`) |
| A ⊙ B | `hmult`, `=o=` (Hadamard) |

rel declares the ring of composition (`mTypes.java:639`) and, after Marko's 2026-12-17 ruling, a polynomial theory
(`mTypes.java:647`): a stream of relations is a polynomial whose monomials are single pairs, which `split` expands and
`merge` factors back.

### 3.2 rec: `*` keeps the path

`[a=>b]·[b=>c]` is `[a=>(b=>c)]` (`mInsts.java:2495`): rec's join keeps the middle instead of summing it away (Marko,
2026-12-19: "enforce the same carrier set over operations. Thus, nested rec::T throughout"). rel's product is rec's with
the middle forgotten. rec keeps the path and rel counts it, as Gremlin's `path()` and `count()` do.

### 3.3 Numeric matrices: `mtrx`

`lib/phaseshift/mtrx/mtrx.instset.mtron` types a matrix as a rec of rows of int cells (`mtrx:mtrx`) and declares
`/m/inst/mult` for it, in mtron: the cells multiply and the middle key is summed. The numeric product is a refined
type's contract, so rec's own `mult` stays free.

### 3.4 The gap: weights

Points are integers. An edge's weight (`weight=>0.4`) is data at its `prop`, not an entry of the relation's matrix, so
rel `*` can't compute PageRank with real weights or weighted shortest paths. `mtrx` cells are ints.

---

## 4. A product the algebra lacks: `tmult` *(proposed, not built)*

Marko's rulings (2026-12-16, in the Graph Traversal Fibers review):
- The tensor product of relations is named `tmult`, "tensor mult". `tensor` is taken by rec's path tensor,
  `tensor_theory`.
- Its sugar is `=*=` ("we use = to denote parallel operations"), listed ahead of `==` because the longest sugar wins.
- "don't code yet".

Nothing in the source, tests, boot files, libraries or docs defines it.

The meaning proposed then, not ruled on: `(u=>u') =*= (v=>v')` is `u/v=>u'/v'`, both coordinates moving at once, with the
points multiplying, as `tmult?rel{*}<=rel{*}(rel{*})`. The converse distributes over it without swapping its factors, so
it is no `tensor_theory`, and it commutes with `mult` only when the vertices have the same number of segments.

The nearest code is rel's `shuffle` (`mInsts.java:1734`), which pairs vertices with `Rel.Helper.pairVertex`
(`Rel.java:679`):

| product | one step moves | adjacency |
|---|---|---|
| Cartesian, `shuffle` | one coordinate: `u/v=>u'/v` or `u/v=>u/v'` | A⊗I + I⊗B |
| tensor (Kronecker), `tmult` | both: `u/v=>u'/v'` | A⊗B |
| strong | either one or both | the sum of the two |

---

## 5. Free algebras and their evaluation

Marko (2026-12-27): "Most of the poly type algebras are free algebras in that they only apply to their types and don't
propagate the respective mult, plus, etc. of the types they contain. That is, mult on a rec, doesn't trigger mult/plus
on real::T values contained therein. I'm wondering if there is a notion of a matrix mult that is a free algebra that
can be augmented to take an instruction (by pointer) to be applied to the inner values (e.g. real mult/plus)"

### 5.1 The universal property

A free algebra maps into any algebra of its kind in exactly one way that respects the operations, once its generators
are given values there. So the free product forgets nothing: it keeps every path and counts how many there are.
Interpreting it is a separate and unique evaluation: ⊗ along each path, ⊕ across the paths that share their ends. The
plain operation stays free, and the augmented one evaluates it. mtron already folds this way: `sum?rec<=rec{*}()`
evaluates a bag of recs with `plus`.

### 5.2 Matrix multiplication over a semiring

```
(A · B)[i,k] = ⊕ⱼ A[i,j] ⊗ B[j,k]
```

It takes a pair of instructions and their identities, not one instruction: ⊗ combines along a path, ⊕ combines the
paths that meet, and 0 stands for "no path". metatron already bundles exactly that, by pointer, as a type's rig
(semiring) record. `rig_theory` (`mInstSet.java:453`) is ⟨S, +, ·, 0, 1⟩ without additive inverses. `ring_theory` and
`field_theory` refine it, so any of the three serves. `real` declares its field and its ring (`mTypes.java:200`):

```
mtron> *real?decq>>theory/field
==>field_theory::[add=>!*</m/inst/plus?rng=/m/real&dom=/m/real>,
                  mul=>!*</m/inst/mult?rng=/m/real&dom=/m/real>,
                  zero=>0.0,
                  one=>1.0,
                  inv=>!*</m/inst/inv?rng=/m/real&dom=/m/real>]
```

One carrier admits several rigs, each with its own meaning. Only real's ring and bool's rig are declared today:

| rig | add | mul | zero | one | the product computes |
|---|---|---|---|---|---|
| real's ring *(observed)* | `plus` | `mult` | 0.0 | 1.0 | weighted sums over paths |
| tropical *(proposed)* | `min` | `plus` | +∞ | 0.0 | shortest paths |
| bottleneck *(proposed)* | `max` | `min` | −∞ | +∞ | widest paths |
| bool's rig *(observed, `mTypes.java:238`)* | `plus` (or) | `mult` (and) | false | true | reachability |
| the points | `+` | `·` | 0 | 1 | path counts (rel today) |

### 5.3 The weighting

Often a third pointer is needed: what weighs each edge. For a graph the weight isn't in the relation but at the edge's
`prop`, so the weighting is `>>weight`. For rel, the weight is the point and the rig is ℤ, which is why rel `mult`
is already a matrix product without an argument.

### 5.4 Values are not vertices

In a nested-rec matrix `[i=>[j=>0.5]]`, rec's join reads `0.5` as the path's next vertex, so a product would try to
match it against B's row keys. Weights have to ride on the edges. For graphs that is now the case: an edge is a
relation with an identity (`@g:E/7`), and a path of edges evaluates through `>>weight`.

*(observed, 2026-12-28)* Parallel edges stay apart while they are anchored: two `knows` edges from one tail to one
head are two relations at two addresses, values at different addresses are unequal, and each reads its own weight
below its own address. A detached copy loses that: `*` strips the address, so the two are one value counted twice
(`{2}knows::(..)`), and its `>>` reads no weight. *(proposed, not built)* Marko's identity ruling (2026-12-27:
two values that both carry an identity meet only when the identities are equal) is not in rel's join, which tests
values.

### 5.5 Points under evaluation

A point is ⊕ repeated: `{3}x` evaluates to x ⊕ x ⊕ x, which is 3x for real's `plus` and x for `min`. A negative point
needs an additive inverse, so a rig without one (the tropical rig) refuses it.

### 5.6 The homomorphism law

```
eval_S(x · y) = eval_S(x) ·_S eval_S(y)
```

Stated once, this law lets the rewriter evaluate during the product instead of building every path first. That is
GraphBLAS's `mxm`, which takes the semiring as an argument and never materializes the paths.

### 5.7 Closure

`{*}mult(g)` is the Kleene star. Over the tropical rig it is all-pairs shortest paths, over bool's rig the transitive
closure, and over the points the path count where that is finite. These are Carré's algebraic path problems.

---

## 6. The general theory: convolution algebras

Marko (2026-12-27): "Is there a general theory about autmenting free algebas such that we could create an instruction
that produces an instruction that turns a free-algebra operation into a nested/cascading type aware/algebraic theory
aware computation." His sketch:

```
*mtx_rec  *^(*real?decq>>theory/field)  *mtx_rec
```

"I'm multiplying two recs (which do matrix mult). But then I'm "augmenting" with `^` the `mult` instructionk and giving
it a theory to use for nested objs of type `real::T`. So now, `*` is no longer a free-algebra but one that multi-sorted
(able to work on multiple carrier sets)."

### 6.1 The construction

Given C, a category (or a monoid) of composable indices, and S, a semiring, the S-valued functions on C multiply by
convolution:

```
(f · g)(z) = ⊕ over every z = x ∘ y of  f(x) ⊗ g(y)
```

C supplies the free part: which indices compose, and into what. S supplies the theory: how the values combine.

| metatron's free product | C | S[C] |
|---|---|---|
| rel `*` | pairs: (i,j)∘(j,k) = (i,k) | matrices over S |
| lst `*` | words, by concatenation | noncommutative polynomials and power series (Schützenberger's weighted automata) |
| rec `*` | paths of a graph | path algebras |
| uri `*` | path segments, by concatenation | weighted tries |

Group algebras (C a group) and Rota's incidence algebras (C the intervals of a poset) are the same construction.

### 6.2 metatron is the ℤ case

Points are coefficients. `Rel.mult` multiplies them along a composition and bulking adds the parallel results, so rel
`*` is ℤ[pairs] today, and lst's word ring is ℤ⟨letters⟩. The augmentation is a change of coefficients: from the
built-in ℤ on the points to a declared S on the values (the leaves). The join itself (`member.test(pattern)`) stays
structural.

### 6.3 The same construction under other names

- **Monads.** Kleisli composition for the S-weighted collection monad is matrix multiplication over S. S = ℕ is bags
  (metatron's bulk), S = Bool is the powerset monad (plain relations), S = [0,1] is distributions (Markov chains), and
  S = min-plus is shortest paths. Beck's distributive law of bags over lists gives the free semiring: polynomials.
- **Enriched categories.** Lawvere's change of base: a metric space is a category enriched in ([0,∞], ≥, +), and its
  composition is the tropical product.

### 6.4 An instruction that produces an instruction

This is dictionary passing:
- A type class, `Semiring s => Matrix s -> Matrix s -> Matrix s`, takes the theory as an argument (Wadler and Blott).
- An ML functor, `MatMul (S : SEMIRING)`, returns a module specialized to it.
- GraphBLAS's `mxm` takes a semiring object.

`*real?decq>>theory/ring` is that dictionary, already reified, with its roles held by pointer. An instruction would find
a role by its address, as `Inst.Helper.converse` finds a converse (`TheoryHelper.roleAddress`, `Inst.java:883`).

### 6.5 Multi-sorted, nested and cascading

- **Two sorts.** The augmented `*` works on two sorts, the container and the scalar. It is a semialgebra over S: a
  heterogeneous algebra in Birkhoff and Lipson's sense, the "multi-sorted theory" rung of
  `docs/design/categorical_theories.md` §1.
- **Nesting.** For nested types, pass a map from sort to model instead of one model, such as
  `[real::T=>ring, int::T=>ring]`, and each leaf dispatches by its own sort.
- **Cascading.** Mat(S) is a rig whenever S is, so the producing instruction can also return the result's own theory
  record:
  - `add` is `+` over S, and `mul` is `*` over S;
  - `zero` is `[=>]`, and `one` is the identity matrix.

  An outer augmentation can take that record, which gives block matrices: matrices over Mat(S).

### 6.6 Which laws survive

- **Pointwise products** (`=o=`, Hadamard) keep every equation. Birkhoff: equational classes are closed under products.
  So `=o=` with a ring is a commutative ring whenever S's ring is commutative.
- **Convolution** (`*`) keeps associativity (when C composes associatively), distributivity and the units (when C has
  identities). It keeps commutativity only if both S and C commute, which matrices never do, and it never keeps
  inverses.

So `*` augmented with `field` reads only `add`, `mul`, `zero` and `one`. `inv` goes unused, and the result is a ring,
not a field: the emitted record declares `ring_theory`, and `AlgebraTool`'s `verify` can check it.

---

## 7. Proposal *(proposed, not built)*

1. Keep `mult` free, as ruled.
2. Add one augmentation instruction. It takes a rig record, or a map from sort to rig, by pointer, and a product, and it
   returns the product evaluated in that rig: an instruction. It reads `add`, `mul`, `zero` and `one` by role address.
3. Take an optional weighting, for values that are not the entries themselves (`>>weight`).
4. Emit the result's theory record (§6.5), so augmentations cascade.
5. Declare the homomorphism law (§5.6), so the rewriter can evaluate during the product.

**Notation.** `^` is taken: it is the swap sugar (`mInstSet.java:3492`, `x.^f(y)` is `y.f(x)`), so `*^(…)` reads as a
swap. An instruction query might fit instead, since theory roles are already instruction addresses with queries
(`/m/inst/plus?rng=/m/real&dom=/m/real`): the augmented product could be `mult` with a query that names its theory.
Whether a query value can hold a pointer is unchecked.

---

## 8. Open questions

1. The augmentation's name. Not `contract`, which already means an instruction's overload.
2. Is the theory passed explicitly, or read from the cell type's declaration, with `real`'s ring by default and a
   declared rig to override it?
3. Is the weighting a third argument, or part of the rig record?
4. The per-value argument of §2.2: fix it in the processor, or in grph?
5. `edge_arrows`' dropped types (§2.2): return the typed relations, or retire the split now that edges are relations?
6. `*g:E/7>>weight` returns nothing, because `*` removes the relation's address (the 2026-12-05 rule) and an edge's `>>`
   needs it. `*g:E/7/prop` works, and so do edges reached with `outE`, `inE` or `bothE`. Should an edge read with `*` keep its
   address, as a vertex's record stays bound to its vertex?
7. `tmult` (§4).
8. The graph half of the `@` anchoring fix: the values a graph traversal reaches are not yet anchored at their own
   addresses.

---

## References

- J. Beck, "Distributive laws," *Seminar on Triples and Categorical Homology Theory*, LNM 80, Springer, 1969.
- G. Birkhoff and J. D. Lipson, "Heterogeneous algebras," *Journal of Combinatorial Theory* 8, 1970.
- B. A. Carré, "An algebra for network routing problems," *IMA Journal of Applied Mathematics* 7, 1971.
- M. Gondran and M. Minoux, *Graphs, Dioids and Semirings: New Models and Algorithms*, Springer, 2008.
- J. Kepner and J. Gilbert (eds.), *Graph Algorithms in the Language of Linear Algebra*, SIAM, 2011; and the GraphBLAS
  C API specification.
- F. W. Lawvere, "Metric spaces, generalized logic, and closed categories," *Rendiconti del Seminario Matematico e
  Fisico di Milano* 43, 1973.
- M. Mohri, "Semiring frameworks and algorithms for shortest-distance problems," *Journal of Automata, Languages and
  Combinatorics* 7, 2002.
- G.-C. Rota, "On the foundations of combinatorial theory I: theory of Möbius functions," *Zeitschrift für
  Wahrscheinlichkeitstheorie und verwandte Gebiete* 2, 1964.
- M. P. Schützenberger, "On the definition of a family of automata," *Information and Control* 4, 1961.
- P. Wadler and S. Blott, "How to make ad-hoc polymorphism less ad hoc," POPL, 1989.
