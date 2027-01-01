---
name: cat-instset
description: |
  The category graph at `/m/math/cat`: every type is an **object** (a vertex) and every inst is a **morphism**
  (an edge). Lift a type with `.as(object::T)` to read the morphisms incident to it (`morphed_to` out-edges,
  `morphed_from` in-edges); lift an inst with `.as(morphism::T)` to read its endpoints (`src` dom, `trgt` rng)
  and its whole-graph analysis (`family`, `contested`, `orbit`, `position`, `inverse`, `combiner`).
  TRIGGER: When reading a type's incident morphisms or a morphism's endpoints, when reasoning about a morphism's
  siblings / inverse / connected component, when classifying an edge's coefficient shape (`form`), set-theoretic
  class (`class`), or declared process laws (`law`), when wiring the algebraic theories (`ring` / `field` /
  `rig` / `group` / `monoid` / `boolean` / `lattice`), when adding a law-driven rewrite — the category *is*
  the rewrite table — or when lifting code itself into the graph (`path::T` for value code with rewrite edges,
  `abstraction::T` for its pointwise type-level image) to navigate, prune, or plan rewrites, and `place::T` for the
  location coordinate: where a chunk of code runs, how a peer is reached (the `from`/`to`/`eval` inst-f swap), and
  the liveness lattice (`admissible` / `serves` / `shardTargets`) that gates distribution.
---

# the category graph (`/m/math/cat`)

`/m/math/cat` realizes types and insts as a **category**: types are the objects (the vertices), insts are the
morphisms (the edges), and an inst's dom/rng are its source and target endpoints.

```mtron
mtron> import(/m/math/cat,cat)
...
```
The category is not part of the default boot profile: the import above is what mounts `/m/math/cat` and binds the
`cat:` alias, and none of the lifts below resolves on a machine that has not imported it.

The lift is a type constructor. An _object_ is constructed from a type and a _morphism_ from an inst. This structure is
called the **cat-graph**.

<!-- figure source: assets/tikz/cat-lift.tex — white ink on transparent (the site theme is dark); edit there, re-render with the tikz MCP server, drop the PNG in assets/ -->
<img src="../assets/cat-lift.png" alt="the lift: a type is a vertex, an inst is an edge" width="40%" style="float:right; margin:0 0 0.9em 1.5em"/>

A **vertex** is a type lifted to `object::T`; an **edge** is an inst lifted to `morphism::T`. Every morphism is
classified on four axes — `form` (its n-tid coefficient shape), `class` (its set-theoretic class), `position` (its
place in the graph), and `law` (the algebraic laws it obeys) — and every object carries the structural theories it
models. Those same declarations are what the rewriter stage consumes (see *the declared rewrites*).

A law is either **structural**, declared at an object, or **process**, declared at a morphism. Both kinds of
declaration are consumed by the later lifts: when `code::T` is modeled as a vertex on a graph of rewrite edges, the
rules a vertex may take are read from exactly these declarations (see *the declared rewrites* and *the third lift*).

## the first lift — types as objects (`object::T`)

```mtron
mtron> int::T.as(object::T)
==>object[int]::[obj=>int::T,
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
                  right_monoid_action=>right_monoid_action_theory::[
                   action=>!*</m/inst/plus?rng=/m/int&dom=/m/int&args=[/m/int]>,
                   monoid=>add_monoid],
                  poset=>poset_theory::[order=>id()]],
                 morphed_to=>!λ(){<j>},
                 morphed_from=>!λ(){<j>}]
```
### the object fields

| field          | what it is                                                                |
|----------------|---------------------------------------------------------------------------|
| `obj`          | the type this object wraps (the vertex itself)                            |
| `morphed_to`   | the morphisms **sourced from** this object (the outgoing edges)           |
| `morphed_from` | the morphisms **targeted at** this object (the incoming edges)            |
| `law`          | the structural theories this object models (see *the algebraic theories*) |

```mtron
mtron> int::T.as(object::T).morphed_to()
==>morphism::[name=>test,
              form=>mapper,
              src=>!λint(){<j>},
              trgt=>!λbool(){<j>},
              analysis=>!λ(){<j>},
              obj=>test?bool<=int(#{*}::T){<j>},
              law=>[pure]]
==>morphism::[name=>zero,
              form=>mapper,
              class=>[endo],
              src=>!λint(){<j>},
              trgt=>!λint(){<j>},
              analysis=>!λ(){<j>},
              obj=>zero?int<=int(){<j>},
              law=>[unit,absorbing,idempotent,pure]]
==>morphism::[name=>one,
              form=>mapper,
              class=>[endo],
              src=>!λint(){<j>},
              trgt=>!λint(){<j>},
   ...
```
### the algebraic theories

An object can model several algebraic structures. `object::T>>theory` is a rec keyed by the name given to each
instance at declaration, a `theory_form::T`: a theory with several op roles is keyed by its own name (`ring`), and a
theory with one `op` role by the instruction family that op binds, `add_` for `plus` and `mul_` for `mult`
(`add_group`, `mul_monoid`). A second structure over the same sum is keyed by its operation's family and its
theory's name: uri's shuffle product (the interleavings of two uris' data, not the planner's shuffle between
places) is a second ring beside `mult`'s, `shuffle_ring`, and a commutative monoid, `shuffle_commutative_monoid`, and
each is judged in its own block. The Hadamard product of lsts, rels, uris and recs, `hmult` (`=o=`), is keyed by the
product's name instead: `hadamard_ring` beside lst's word ring, rel's composition ring, uri's path ring and rec's
walk join ring, and
`hadamard_commutative_monoid`. A theory refines no other, so a carrier declares
each structure it models, and a `?decq` declaration keyed by anything else is refused. Each role holds a `!*` (`auto_from`) pointer to the *live* operation rather than a copy:
the graph holds the references, and a role dereferences transparently on `>>` (`...>>theory>>ring>>add` yields the
inst). The first example above is the `int` case in full: its theory rec declares a `ring` and the three constituent
group/monoid instances. `theory::T` is the nominal super-type grouping them. The theories are `/m`'s own types
(`/m/theory`), which the core types and every instruction set's types declare their algebras over. A theory's law
battery (`law`) and its rewrite rules (`rewrite`) are its own data, stated in its type beside its roles under keys no
instance carries: the roles are its fields, the rules what to do with them. The category renders them:

| type                 | roles (fields)                     | what it asserts                                                                                                                                                                                  |
|----------------------|------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `ring_theory`        | `add`, `mul`, `zero`, `one`        | $\langle R, +, \cdot, 0, 1 \rangle$: $+$ an abelian group, $\cdot$ a monoid, distributive on both sides: $a \cdot (b + c) = a \cdot b + a \cdot c$ and $(a + b) \cdot c = a \cdot c + b \cdot c$ |
| `field_theory`       | `add`, `mul`, `zero`, `one`, `inv` | $\langle F, +, \cdot, 0, 1, {}^{-1} \rangle$: a commutative ring where every non-$0$ element has a multiplicative inverse, $x \cdot x^{-1} = 1$                                                  |
| `rig_theory`         | `add`, `mul`, `zero`, `one`        | $\langle S, +, \cdot, 0, 1 \rangle$: a commutative additive monoid and a multiplicative monoid, $\cdot$ distributive over $+$, $0$ absorbing ($0 \cdot a = a \cdot 0 = 0$), additive inverses not required                                                                 |
| `group_theory`       | `op`, `id`, `inv`                  | $\langle G, \cdot, 1, {}^{-1} \rangle$: $g \cdot g^{-1} = g^{-1} \cdot g = 1$                                                                                                                    |
| `monoid_theory`      | `op`, `id`                         | $\langle M, \cdot, 1 \rangle$: $m \cdot 1 = 1 \cdot m = m$ and $(m \cdot n) \cdot p = m \cdot (n \cdot p)$                                                                                       |
| `commutative_group_theory` | `op`, `id`, `inv` | Refines `group_theory` by adding the law $a \cdot b = b \cdot a$. |
| `commutative_monoid_theory` | `op`, `id`                         | $\langle M, \cdot, 1 \rangle$: a monoid whose operation commutes, $m \cdot n = n \cdot m$ (rec's `add_commutative_monoid`) |
| `boolean_theory`     | `or`, `and`, `not`, `zero`, `one`  | $\langle B, \lor, \land, \lnot, 0, 1 \rangle$: a complemented distributive lattice, $b \lor \lnot b = 1$ and $b \land \lnot b = 0$                                                               |
| `lattice_theory`     | `meet`, `join`, `bottom`?, `top`?  | $\langle L, \sqcap, \sqcup \rangle$: every pair of elements has a meet and a join; $\bot$ (the join's identity) and $\top$ (the meet's) when the carrier has them: bool both, rec only $\bot$ (the empty rec), uri neither (a point may be negative, and none is greatest; its meet and join bound each walk's point, a pattern's walks read through `+` and `#`) |
| `bounded_lattice_theory` | `meet`, `join`, `bottom`, `top` | Refines `lattice_theory`. The general lattice checks both absorption identities. Each supplied bound gives a semilattice instance, with `meet/top` or `join/bottom` bound to `op/id`. Both are required in the bounded refinement. |
| `semilattice_theory` | `op`, optional `id` | An associative, commutative, idempotent magma. A supplied identity also realizes a monoid. |
| `near_ring_theory`   | `add`, `mul`, `zero`               | $\langle N, +, \cdot, 0 \rangle$: $+$ a group, $\cdot$ a semigroup, one-sided distributivity, no multiplicative $1$                                                                              |
| `poset_theory` | `leq`, `geq`, `order` | Bind a binary partial-order predicate in either direction. With both, $a \leq b \iff b \geq a$. A unary `order` projection supplies a comparator key. |
| `graph_theory` | `adjV`, `incE`, `incV` | Two sorts, vertices and edges, every edge joining two vertices in no stated direction, a loop its one vertex twice: `adjV` returns a vertex's adjacent vertices, `incE` its incident edges and `incV` an edge's incident vertices. `incE` and `incV` are converses, counting multiplicity, so a loop is incident twice. A vertex's adjacent vertices are its incident edges' incident vertices, the vertex itself once less for each incident edge. Each step returns elements of its sort. Verification takes a vertex carrier and an edge carrier, each with its own sample list. |
| `directed_graph_theory` | the graph roles plus `outE`, `inE`, `outV`, `inV`, `out`, and `in` | Refines `graph_theory`. Every edge has one tail and one head. The root's steps are the sums of their two directions, as bags: `incE` is `outE` + `inE`, `incV` is `outV` + `inV`, and `adjV` is `out` + `in`. `outE` and `outV`, and `inE` and `inV`, are converses. `out` composes `outE` then `inV`, and `in` composes `inE` then `outV`. |
| `directed_labeled_graph_theory` | the directed graph roles plus `label` | Refines `directed_graph_theory`. Each edge has exactly one label, of a third sort. Every step takes zero or more labels, none meaning every edge: an edge step keeps the edges that carry one of them, an edge's end steps return its ends only when it carries one, and `out`, `in`, and `adjV` follow the matching edges. Verification takes a label carrier and its samples as well. |
| `boolean_graph_theory` | the directed graph roles | Refines `directed_graph_theory`. Each ordered pair of vertices has at most one edge. |
| `tensor_theory` | `add`, `mul`, `zero`, `one`, `converse` | refines `rig_theory`: walks that keep the vertices they compose, $[a \Rightarrow b] \cdot [b \Rightarrow c] = [a \Rightarrow b \Rightarrow c]$, where a relation's product keeps only a walk's ends, under the laws of an involutive rig: its converse is an involution, $T^{\top\top} = T$, that reverses a product, $(S \cdot T)^{\top} = T^{\top} \cdot S^{\top}$. rec declares it under `tensor` |
| `polynomial_theory` | `add`, `mul`, `zero`, `one`, `expand`, `factor` | refines `ring_theory`: a ring whose summands are orthogonal. Its laws beyond the ring's are `injective`, $\mathrm{factor}(\mathrm{expand}(p)) = p$, and `orthogonal`, a monomial its own one summand and the summands of $p + q$ those of $p$ and of $q$, like terms adding, each in its own carrier and judged by the theory's own rules. `expand` is the `split` instruction (`-<`), which multiplies a polynomial out into its monomials, and `factor`, its inverse, is the `merge` instruction (`>-`), which gathers them into one polynomial, common factors pulled out (`{<x/a>,<x/b>}>-` is `<x/{a,b}>`) and like terms added. uri declares it (`<x/{a,b}>-<` is `{<x/a>,<x/b>}`), rel over `rel{*}` (a rel into its arrows, collected into rel's sum, one rel per head) and rec (a rec into recs of one arrow) |
| `action_theory` | `action`, `add`, `zero`, `one` | two-sorted, $\langle X, S, \cdot, +, 0, 1 \rangle$: scalars $S$, a monoid with a sum of its own, acting on $X$ by additive maps (a semimodule), $x \cdot 1 = x$, $(x \cdot s) \cdot t = x \cdot (st)$, $(x + y) \cdot s = x \cdot s + y \cdot s$, $x \cdot (s + t) = x \cdot s + x \cdot t$ and $0 \cdot s = 0$. uri declares it under `action`: its masks act on its data (`a/b/c ==[_,<>,_]` is `a/c`), `+` its sum, `<noobj>` its zero and `[{*}_]` the one |
| `right_monoid_action_theory` | `action`, `monoid` | A monoid $(S,\circ,1)$ acts on a set $X$ with $x\cdot 1=x$ and $(x\cdot s)\cdot t=x\cdot(s\circ t)$. The named scalar monoid supplies `op` and `id`. The declaration at `*/m/inst/skip?decq.>>theory/right_monoid_action` describes forward skips on ordered streams under the `add_monoid` of natural numbers. No addition on $X$ is required. |
| `monoid_action_theory` | `action`, `add`, `zero`, `one`, `monoid` | two-sorted, $\langle X, S, \cdot, +, \circ, 0, 1 \rangle$ with no sum of scalars: a monoid $(S, \circ, 1)$ acting on $X$ by additive maps, $x \cdot 1 = x$, $(x \cdot s) \cdot t = x \cdot (s \circ t)$, $(x + y) \cdot s = x \cdot s + y \cdot s$ and $0 \cdot s = 0$. The `monoid` role names the acting monoid by its form, and $\circ$ is that monoid's `op`, read from the scalars' own algebra. uri declares rotation under `monoid_action_a`: the integers rotate its data through their `add_monoid` (`<a/b/c>.rot(1)` is `<c/a/b>`), `+` its sum, `<noobj>` its zero, and its one the identity function `id()`, a role of the carrier: the identity shift, `0`, is the named monoid's own `id`, and the unit law reads $x \cdot 0 = \mathrm{id}(x)$ |

A type that declares nothing has the algebra on its path. Its `?decq` returns the first declaration on its path to the
root, the path instruction admission traverses (`time → real`, and past a predicate as admission passes one),
unchanged, so its `obj` names the type that declared it: `*/m/math/time?decq` returns real's, `obj=>real::T`. A type
that declares some facets reads each other facet from the first declaration on its path that states it, its `obj`
naming the type whose algebra it carries: `*/m/math/time/second?decq` is its own `scale` beside real's `theory`, with
`obj=>real::T`. Declaring a theory of its own is how a type says its algebra differs (nat declares a `rig` over int's
operations), and it replaces the inherited one; writing an inherited declaration back stores nothing.

A one-off type, one a frame binds by a relative name (`real::T@grams`), has its parent's algebra as well: `order()`,
the law rewrites and `~::compiler/process/typer/audit(T)` read it through the same walk. Its own `?decq` is not that read: a frame
answers a relative name with its binding, so `*grams?decq` is `grams` itself. An algebra worth declaring is declared at
a stable, absolute address. (An unnamed refinement is named by its tid, so `int::T[?>0]` reads int's declaration as int
does.)

## the second lift — insts as morphisms (`morphism::T`)

```mtron
mtron> |plus?int<=int(int::T).as(morphism::T)
==>morphism[plus?rng=int&dom=int&args=[/m/int]]::[
    name=>plus,
    form=>mapper,
    class=>[endo],
    src=>!λint(){<j>},
    trgt=>!λint(){<j>},
    analysis=>!λ(){<j>},
    obj=>plus?int<=int(int::T),
    law=>[
     commutative,
     right_distributive,
     action,
     pure,
     injective]]
```
The `|` in that expression is a `block` inst; it keeps the instruction from being evaluated, so that the raw inst is
lifted rather than its result.

### the morphism fields

| field        | what it is                                                                                               |
|--------------|----------------------------------------------------------------------------------------------------------|
| `name`       | the operation's name                                                                                     |
| `obj`        | the inst this morphism wraps (the edge itself)                                                           |
| `form`       | the n-tid coefficient shape — see *the form axis*                                                        |
| `class`      | the set-theoretic class (`endo`, `iso`, `auto`, `mono`, `epi`, `section`, `retraction`)                  |
| `src`        | the source object (the morphism's dom)                                                                   |
| `trgt`       | the target object (the morphism's rng)                                                                   |
| `derivation` | the declared defining equation, `lhs ↦ rhs`, when the operation is derived (see *the declared rewrites*) |
| `law`        | the declared **process** laws the morphism obeys (see *the process laws*)                                |
| `analysis`   | a lazy sub-block of whole-graph stats — see *the analysis sub-block*                                     |

### the form axis

`form` is the morphism's n-tid coefficient shape — the `(dom_c, rng_c)` pair in regex notation:

| form         | what it is                                                                              |
|--------------|-----------------------------------------------------------------------------------------|
| `initial`    | maps nothing to objs (`dom_c = 0`)                                                      |
| `terminal`   | maps objs to nothing (`rng_c = 0`)                                                      |
| `mapper`     | one-to-one obj transformation (`dom_c = 1, rng_c = ±1`: `neg` is `{-1}<={1}`)           |
| `filter`     | conditionally passes or drops an obj (`dom_c = 1, rng_c = {0,1}`)                       |
| `flatmapper` | one-to-many obj transformation (`dom_c = 1, rng_c > 1`)                                 |
| `scatter`    | maps an obj to objs (`rng_c = {0,}`)                                                    |
| `gather`     | maps objs to objs (`dom_c = {0,}`)                                                      |
| `reducer`    | gathers objs into a single output (`rng_c = 1`)                                         |
| `fork`       | splits objs across parallel streams                                                     |
| `join`       | merges parallel streams into a single stream                                            |
| `catcher`    | intercepts a `fail` obj for recovery                                                    |
| `typer`      | retypes the obj's type/identity, not its value (`as`, `::`, `type()`, `vid()`, `tid()`) |
| `standard`   | an instruction with no well-defined classification                                      |

Two forms collapse onto the stream-ring's function subrings for the rewrite algebra: `scatter` is the linearized
one-to-many (`flatmapper`) and `join` is the many-to-many merge (`gather`). On that projection, a coefficient floats
through `mapper` / `filter` / `flatmapper` — the `floatable` run — and is anchored by `reducer` / `gather` — the
`blocked` cut (see *the process laws*).

`typer` is **declared for a whole operation, not derived**: `as?dom=A&rng=B` is shaped like any mapper, but the
operation's subject is the object's type/identity rather than its value, so it is opaque to a wrapper's
`{self} ∪ components` fan-out and lies outside the `F` projection — a coefficient neither floats through it nor is
anchored by it. The membership is declared where the operations are registered (`InstBuilder.declareForm` beside
`as`, `type()`, `vid()` and `tid()`), staged with an instruction's other declaration facets, and drained to
`?lawq` beside them. A contract may state its own form, too: one operation can take another form on another carrier,
so `plus` is a `mapper` on an int or a rec and a `gather` on a rel, whose sum is its bag of rels, so it sums its stream
whole and, like any `gather`, anchors the run rather than floating in it.

### the dual incidence

`src`/`trgt` and `morphed_to`/`morphed_from` are the same relation seen from opposite sides:

| from       | dom side (out) | rng side (in)  |
|------------|----------------|----------------|
| an object  | `morphed_to`   | `morphed_from` |
| a morphism | `src`          | `trgt`         |

`morphed_to(A)` is $\{ f \mid \mathrm{src} (f) = A \}$; `morphed_from(A)` is $\{ f \mid \mathrm{trgt} (f) = A \}$.
Composing them round-trips — from an object to its edges and back, or from an edge to its endpoints and back.

### the analysis sub-block

`analysis` is one lazy `auto()` — evaluated with `>>analysis`. Inside it, each stat is itself lazy:

| field       | what it is                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                        |
|-------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `family`    | the same-name siblings: $\{ g \mid \mathrm{op}(g) = \mathrm{op}(f) \}$ — every registration of the same operator                                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| `contested` | the witness edges behind the `ambiguous` / `incomparable` labels — the competing siblings                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         |
| `orbit`     | the connected component of the source object in the reversible core — all objects reached by edges that exist in both directions                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| `position`  | the edge's place among its siblings (a subset of the six kinds below)                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             |
| `inverse`   | the opposing edge $f^{-1}$ with $f \cdot f^{-1} = 1$ — computed, never declared wherever the carrier's algebra states it: an `involution` is its own inverse, and a **group** `(op, id, inv)` makes `op`'s inverse the instruction *defined* as `op` applied to its inverted argument (`div ≡ mult ∘ inv`, so real's `mult`/`div` pair follows from its `mul_group`). A carrier whose algebra states none falls back to the declaration — int's `mult`→`div`, a truncating one-way retraction (int models a `mul_monoid`, no group), and int's `div` then has no inverse at all |
| `combiner`  | the edge a reducer's partials recombine through, $(a \uplus b) \cdot r = (a \cdot r \uplus b \cdot r) \cdot \mathrm{combiner}(r)$ — computed, never declared: a fold declaring `monoidic` + `commutative` is its own, a fold defined by its `derivation` names the fold that defines it (`count` ↦ `sum`, `order` ↦ `kmerge`); a keyed fold (`group`) recombines pointwise through a chain — `sum`, then a per-key fold — that no single edge names, so it has none here                                                                                                          |

### the six edge kinds

`position` classifies an edge against the rest of the graph into up to six labels:

<!-- figure source: assets/tikz/cat-positions.tex (same recipe) -->
<img src="../assets/cat-positions.png" alt="the six position kinds: duplicate, ambiguous, incomparable, coupling, isochain, retract" width="100%" style="margin:0.3em 0 0 0"/>

| kind           | the relation to the graph                                                               |
|----------------|-----------------------------------------------------------------------------------------|
| `duplicate`    | another morphism of the same family maps the same dom to the same rng                   |
| `ambiguous`    | contested by an incomparable sibling that *overlaps* it — dispatch has no winner        |
| `incomparable` | contested by an incomparable, *disjoint* sibling — dispatch stays total                 |
| `coupling`     | an edge in the opposite direction links the same two objects — a candidate inverse pair |
| `isochain`     | endpoints linked by a chain of couplings — one orbit of the reversible core             |
| `retract`      | mutually reachable and round-trip idempotent — a subobject retraction                   |

`orbit` is the transitive closure of `coupling` — the connected component of the *reversible core* (the subgraph of
edges that exist in both directions). It is a reachability class, coarser than isomorphism (which needs the round trip
to be idempotent → `retract`) and finer than raw incidence.

### the class axis

`class` classifies a morphism set-theoretically — as self-mapping, invertible, or split. Only the sound implications
are computed; proper (non-split) mono/epi classification requires composition, which is not yet registered:

| class        | what it asserts                                                                                                                                           |
|--------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------|
| `endo`       | self-mapping — $\mathrm{dom}(f) = \mathrm{rng}(f)$                                                                                                        |
| `auto`       | an invertible endomorphism — `endo` and `iso`                                                                                                             |
| `iso`        | invertible — the **computed** inverse is the edge itself (an `involution`), so `class` reads `analysis.inverse` rather than testing the law a second time |
| `mono`       | left-cancellable — $f \cdot g = f \cdot h \Rightarrow g = h$ (here: a split monomorphism)                                                                 |
| `epi`        | right-cancellable — $g \cdot f = h \cdot f \Rightarrow g = h$ (here: a split epimorphism)                                                                 |
| `section`    | split mono — $f$ has a left inverse                                                                                                                       |
| `retraction` | split epi — $f$ has a right inverse                                                                                                                       |

### the process laws

The morphism's `law` field is a set of **process** law labels served from the instruction's `?decq` declaration (the
declared
process laws):

```mtron
mtron> |plus?int<=int(int::T).as(morphism::T)>>law
==>[commutative,
    right_distributive,
    action,
    pure,
    injective]
```
| law                       | what it asserts                                                                                                                                                                                                                                                                                                                                                                          |
|---------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `commutative`             | $a \cdot b = b \cdot a$                                                                                                                                                                                                                                                                                                                                                                  |
| `left_distributive`       | $a \cdot (b + c) = a \cdot b + a \cdot c$                                                                                                                                                                                                                                                                                                                                                |
| `right_distributive`      | $(a + b) \cdot c = a \cdot c + b \cdot c$                                                                                                                                                                                                                                                                                                                                                |
| `semi_right_distributive` | $(a + b) \cdot c = (a \cdot c + b \cdot c) \cdot c$ — the reducer's distributivity: the two branches reduce to one object, so the law carries the re-application (Thm 19), which is what makes a shard sound rather than merely partitioned; a reducer does **not** obey `right_distributive` (Lemma 1 — $\langle\mathcal{F}_r, +, \cdot\rangle$ is a near-ring, left distributive only) |
| `anti_distributive`       | the converse reverses a product — $(a \cdot b)^{\top} = b^{\top} \cdot a^{\top}$, with the converse the graph theory declares beside the product                                                                                                                                                                                                                                         |
| `modular`                 | the Dedekind law — $(a \cdot b) \wedge c = ((a \wedge c \cdot b^{\top}) \cdot b) \wedge c$; checked at $c = a \cdot b$, the semijoin: a composite is its left factor cut to the steps that reach the right one. A binary graph's law: rec's walks keep their middles and fail it                                                                                                         |
| `monoidic`                | an associative binary op with an identity                                                                                                                                                                                                                                                                                                                                                |
| `magmadic`                | a bare binary op — a magma, as `monoidic` is a monoid — no identity demanded                                                                                                                                                                                                                                                                                                             |
| `unit`                    | an identity element — $e \cdot x = x \cdot e = x$                                                                                                                                                                                                                                                                                                                                        |
| `absorbing`               | an annihilator — $a \cdot x = a$ for every $x$                                                                                                                                                                                                                                                                                                                                           |
| `action`                  | a monoid/group acting on a carrier — $f(gh)x = f(g)f(h)x$                                                                                                                                                                                                                                                                                                                                |
| `inverse`                 | the inverse element — $a \cdot a^{-1} = a^{-1} \cdot a = e$, a group operation's law                                                                                                                                                                                                                                                                                                     |
| `involution`              | self-inverse — $f(f(x)) = x$ (period two): an instruction's own law                                                                                                                                                                                                                                                                                                                      |
| `idempotent`              | $f(f(x)) = f(x)$                                                                                                                                                                                                                                                                                                                                                                         |
| `injective`               | with fixed arguments, equal outputs imply equal inputs: polynomial_theory's `factor` undoes its `expand`                                                                                                                                                                                                                                                                                 |
| `orthogonal`              | the summands are orthogonal — $\pi_j(\iota_k(x)) = \delta_{jk}\,x$: a monomial is its own one summand, and the summands of a sum are its parts' summands                                                                                                                                                                                                                                 |
| `floatable`               | the coefficient commutes through the stream ring's parallel/serial structure                                                                                                                                                                                                                                                                                                             |
| `blocked`                 | cannot float past a barrier — a reduce anchors the coefficient                                                                                                                                                                                                                                                                                                                           |
| `pure`                    | reads and writes no state outside the stream: no read of the machine it runs in (`from()`, a uri's `>>`), no write, no print, no spawn (never inferred)                                                                                                                                                                                                                                  |
| `nomadic`                 | changes the current machine (`move`, `push`, `pop`, `cut`): the rest of the chain is compiled where it lands, never here                                                                                                                                                                                                                                                                 |
| `partial`                 | pass-through-or-drop $\{0,1\}$ — the optional (maybe) lift of a value                                                                                                                                                                                                                                                                                                                    |
| `poset`                   | the carrier is partially ordered — these insts are its comparisons                                                                                                                                                                                                                                                                                                                       |
| `align`                   | an operand of the carrier is taken into the lhs's type as the call binds it: the lhs has precedence on the type, a refinement is relabeled and a unit converted into the lhs's unit; `eq` and `neq` compare an operand apart from the lhs as written, an order relation is false and an operation fails. Read where Java builds the instruction                                          |

## the declared rewrites — laws as rules

Everything above is also the rewriter's input. A rule fires only when the operand's `?decq` **declares** the law that
the rule consumes: the type's own declaration, or, when it declares nothing, the first declaration on its path. The
category is the rewrite table: an algebra registered on a type licenses the rules of that type and of every type below
it that declares nothing, and a type that models no such structure is left unchanged.

The declared laws split into two rewrite directions, and both were already **latent in the stream-ring algebra**
([Stream Ring Theory](../../../articles/stream-ring-theory.html)). **Time** — the *optimization* direction — rewrites
code *in place*: the local laws below ($\mathrm{op} (\mathrm{id}) \leadsto \varepsilon$, $f \cdot f \leadsto
\varepsilon$, $f \cdot f \leadsto f$, absorption, derivation contraction) shorten a chain without moving it. **Space**
— the *location* direction — moves code *across places*: that is Theorem 19's semi-right distributivity, which
`law_shard` realizes — worked out below in the third lift, where the fold is actually partitioned.

<!-- figure source: assets/tikz/cat-rewrites.tex (same recipe) -->
<img src="../assets/cat-rewrites.png" alt="declarations funnel through ?decq into the rewrite families" width="100%" style="margin:0.3em 0 0 0"/>

| rewrite                  | reads                                                                                       | rule                                                                                                                                                                                                                                                |
|--------------------------|---------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `theory_unit_removal`    | every monoid instance of the operand's type (`monoid_theory`'s rule; `/m`'s rewrite)        | $\mathrm{op}(\mathrm{id}) \leadsto \varepsilon$                                                                                                                                                                                                     |
| `law_involution` (/m)    | $\mathrm{law} \ni \mathrm{involution}$, or the declared `inv` role                          | $f \cdot f \leadsto \varepsilon$                                                                                                                                                                                                                    |
| `law_idempotent` (/m)    | $\mathrm{law} \ni \mathrm{idempotent}$                                                      | $f \cdot f \leadsto f$                                                                                                                                                                                                                              |
| `law_absorbing` (/m)     | $\mathrm{law} \ni \mathrm{absorbing}$                                                       | $\{+\}\# \cdot f \leadsto f$, a run of one or more instructions before $f$ (a spanned element): each a pure $g$ handing $f$ one obj per obj, a mapper of the carrier, a filter too when $f$'s dom is non-strict, any $g$ when $f$ answers noobj; never the seed |
| `law_monoidic` (/m)      | $\mathrm{law} \ni \mathrm{monoidic}$ + the `reducer`/`join` form                            | $f \cdot f \leadsto f$                                                                                                                                                                                                                              |
| `law_poset` (/m)         | $\mathrm{law} \ni \mathrm{poset}$ + the comparison orders one bound past the other         | $\mathrm{is}(\mathrm{gt}(a)) \cdot \mathrm{is}(\mathrm{gt}(b)) \leadsto \mathrm{is}(\mathrm{gt}(\max(a, b)))$, $\min$ for `lt` — filters only: a bare `gt` answers a bool                                                                           |
| `inverse_cancellation` (/m) | every group instance of the operand's type (`group_theory`'s rules), gated by `analysis.inverse` | $f(a) \cdot f^{-1}(a) \leadsto \varepsilon$                                                                                                                                                                                                         |
| `map_nest` (/m)          | nothing: a plain rule, whatever the inner mapping maps                                     | $\mathrm{map}(\mathrm{map}(f)) \leadsto \mathrm{map}(f)$                                                                         |
| `form_map_unwrap` (/m)   | `form = mapper` declared by the operation `map` wraps                                       | $\mathrm{map}(f) \leadsto f$                                                                                                                                                                                                                        |
| `derivation_contraction` (/m) | the `derivation` of the contract the carrier dispatches to                                  | $\mathrm{plus} \cdot \mathrm{neg} \leadsto \mathrm{minus}$, $\mathrm{mult} \cdot \mathrm{inv} \leadsto \mathrm{div}$                                                                                                                                |
| `branch_collapse` (/m)   | the additive op of the code ring's theory (`branch`)                                        | $\mathrm{S}(x, \ldots, x) \leadsto \mathrm{S}(x\{n\})$ — equal terms collapse, summing the coefficients                                                                                                                                             |
| `branch_inline` (/m)     | the additive op of the code ring's theory, with a single member that is one lane running here: a lane keyed to another place, a member that changes machines (a move, cut, push or pop to another machine anywhere in it; a stay, to `<~>`, inlines), a positional `?split` and a designator key (`<peer>`, `<#>`) stay branches | $a \cdot \mathrm{S}(b) \cdot c \leadsto a \cdot b \cdot c$, $\mathrm{S}_{\{c\}}(b) \leadsto b\{c\}$, $\mathrm{S}(x) \leadsto \mathrm{map}(x)$                                                                                                       |
| `map_float` (/m)         | a value or a type argument whose point is exact                                             | $\mathrm{map}(x\{c\}) \leadsto \mathrm{map}\{c\}(x)$ — the point floats off the argument, so `branch(int::T,int::T)` compiles to `map{2}(int::T)`                                                                        |
| `law_shard` (/m)         | `form = reducer` with a `combiner` declaring `monoidic`, `commutative` + a connected peer   | the seed partitions, each peer folds its shard, and the master recombines the partials through the `combiner` (Thm 19) — `sum`, `prod`, `count`, `order`, rec `sum` (distributed rec merging), and a keyed `group` pointwise (see *the deep merge*); no run starts past a statement's `explain()` or `profile()`, and a run before them stops there |
| `law_bsp` (/m)           | a whole-frontier `repeat?<=A{*}` whose code is pure and floatable, + a connected peer       | each pass deals the frontier over the connected peers and merges home (entry N's superstep); a repeat past its statement's `explain()` or `profile()` stays home                                                                                    |

**Most declared laws carry no rule.** Six of them back a rule directly — `involution`, `idempotent`, `absorbing`,
`monoidic`, `poset`, and `nomadic` (/m/mach's `nomadic_extract`, which cuts a chain at its first machine change) —
and `floatable` and `blocked` do not drive a rule of their own but constrain where a
distribution plan may anchor (its spans). `pure` constrains every rule that moves, drops or replicates code: only a
declared-pure instruction is swallowed by `law_absorbing`, replicated into `law_shard`'s floatable run, or dealt by `law_bsp`, and an
instruction that does not declare it is effectful (`to`, `print`, `side` stay where they are). The remaining labels
are classification predicates, recorded for the
rewriter's guards and for reasoning, with no rewrite of their own: `commutative`, `unit`, `magmadic`, `partial`,
`left_distributive`, `right_distributive`, `anti_distributive`,
`modular`, `action`, `injective`, `orthogonal`.
`commutative` is the cleanest case: a canonical form for a commutative operand would be a no-op where it is legal — a
stream (`{3,1,2}` already equals `{1,2,3}`) — while for an `lst` it would be unsound, its order being
semantic. The law stays declared (it is what licenses the inverse-pair search) without a rewrite.

The first two generalize a *monoid's* unit and a *group's* inverse to every declared structure. The unit law is a
rule stated once, in the theory's role names, in `monoid_theory::T` itself beside its roles and its law battery:
`rewrite => [op(id) => ε]`. Every instance keyed by a monoid form binds the roles, so $x + 0$, $x \cdot 1$,
$x + \texttt{''}$ (str), $x \cdot \langle\rangle$ (uri) and $x \cdot .$ (machine) all drop. Composition is
adjacency in a chain, so code's `mul_monoid` binds $\mathrm{id}$ alone: the identity *operation* drops out. A theory
refines no other, so the rule reaches only monoid instances, and code's `add_monoid` (whose `branch` takes lanes) binds
none yet. The theories are `/m`'s, so `theory_unit_removal` is `/m`'s rewrite and runs on the base path too, with or
without the category. The group states its inverse rules the same way, on both sides and over a named operand:
`op(a)·op(inv(a)) ⇝ ε` and `op(inv(a))·op(a) ⇝ ε`. The compound `op(inv(a))` binds the instruction *defined* that
way, so int's `add_group` gives `plus(a)·minus(a)` and `minus(a)·plus(a)` (`minus ≡ plus∘neg`), and real's
`mul_group` gives `mult·div` and `div·mult` (`div ≡ mult∘inv`); `inverse_cancellation` fires only where the chain's
carrier derives that inverse. It is `/m`'s rewrite too, and so is `derivation_contraction`, whose rules are the
derivations instructions declare beside themselves: both are data already, so both run on the base path.

The process laws' rules are `/m`'s too, one rewrite per rule (Marko, 2026-11-10), so each can be added to or
removed from the machine's rewrite pool on its own, and `path::T` draws one edge per rule. A rule is switched off by
its shadow, `inactive()`: the identity on code under the rule's own tid, listed in the pool in the rule's place, and
`active()` answers the rule back. The pool is `~::instset/rewrite`, and a rule is written there by name, in the
machine's own level: `*~::instset/rewrite/law_absorbing.inactive().to(~::instset/rewrite/law_absorbing)` switches it
off for that machine, and writing back `.active()`, or `-> noobj`, switches it on. The shadow is written with `to`, the
obj flowing in: an argument that is an instruction is code, and a block (`-> |inst`) hands over a literal instruction,
not the value an expression computes. A rewrite's declared
argument *is* its rules, a value rather than a type, so it resolves with its rules bound and no type resolution takes
place, and its body is where they hold: the gate it applies them under is written beside them, not picked by a key. A
law's rule is stated in the name `op`, the instruction that claims the law: `law_involution` carries
`[op.op => ε]`, and `law_idempotent` and `law_monoidic` both carry `[op.op => op]`, told apart by the law whose
claimants bind `op` and by the gate that reads it. Every claimant binds `op` to
its own term (`neg`, `ucase`, `sum`, …), and each rule fires where the operation claims its law at the chain's
carrier. The involution law holds for every operation declared `involution` — `neg`, `inv`, `not`, `reverse`,
`conjugate` — not only the additive group's. A *form*'s rule is stated over a named hole, and its gate asks that the hole
range over that form: `form_map_unwrap` carries `[map(#::T@f) => #::T@f]` and unwraps a mapping where the operation `map`
wraps declares the mapper form (a form is declared per operation). `map` hands each obj to its argument one at a time, so a mapper
(`map(neg)` is `neg`) unwraps and a stream's fold does not: `{1,2,3}.map(sum())` sums each element alone, where
`{1,2,3}.sum()` is 6. A *plain* rule is stated in the instructions themselves, so it applies as it stands, with no `op`
to bind and no law to gate it. `else_after_count` carries `[count().else(#::T) => count()]` and drops the dead `else`
after a total `count`, and `map_nest` carries `[map(map(#::T@f)) => map(#::T@f)]` and drops a map of a map, whatever it
maps. It runs just before `form_map_unwrap`, and the two are separate rules: `map`'s own form is no mapper, so the unwrap
never takes a nested mapping on its own. `range_skip_take` carries `[range(int::T@i,int::T@n) => skip(#::T@i).take(#::T@n)]`
and turns a window into a skip and a take: range's offset is skip's count and its length is take's. A change may also
compute an argument: in `update`, which applies a rule as the rewrites do, a `${…}` template is evaluated with the names
the run bound, so `update([plus(int::T@a).plus(int::T@b)=>plus(${*a.plus(*b)})])` folds two additions into one. The poset law's rewrite, `law_poset`, is stated over the bound each rule keeps:
`[is(op(#::T@a)).is(op(#::T@b)) => is(op(#::T@b)), …]`. Its gate evaluates the comparison, so the bound
kept is the one the comparison orders past the other ($\max$ under `gt`, $\min$ under `lt`), with no comparison
named in the rule. The pair is also stated the other way round, and for `filter`.

The absorbing law's rewrite, `law_absorbing`, is stated over a *run*, not a pair: `[{+}#{*}<=#{*}({*}#::T).op => op]`. Its
first element is an instruction with a **span**, `{span}inst{point}`, read as a type's span is read over a lst's slots:
`{+}#({*}#::T)` is one or more instructions of any name and arguments, laid over the chain as a lst type's entries are
laid over its indices. A rewrite tries the longest run first and shortens it where the gate refuses it. The run never
holds the seed, and each instruction in it must be declared `pure`, map the carrier to itself, and hand the op one obj
per obj: a mapper, a filter too when the op's dom is non-strict, anything pure when the op answers noobj. So
`5.plus(1).zero().plus(2).zero()` is `5.zero()` in one pass, `{1,2,3}.is(gt(1)).zero()` keeps its filter (`{2}0`), and
`5.plus(1).side(plus(1)).plus(2).zero()` loses only the `plus(2)` after the effectful `side`. A scaled instruction is
no term of any rule, so `5.plus(3).zero{2}()` stays as written.

```mtron
mtron> 5.plus(0)
==>5
mtron> 5.id()
==>5
mtron> 5.neg().neg()
==>5
mtron> "ab".reverse().reverse()
==>'ab'
```
The process laws act on the chain, each gated by the operand type's declaration:

```mtron
mtron> "ab".ucase().ucase()
==>'AB'
mtron> 2.zero().zero()
==>0
mtron> {1,2,3}.sum().sum()
==>6
mtron> 5.plus(3).zero()
==>0
mtron> {1,2,3,4,5}.is(gt(1)).is(gt(3))
==>4
==>5
```
The two *relational* declarations — the opposing edge and the defining equation — underlie the final two rules:

```mtron
mtron> 5.plus(3).minus(3)
==>5
mtron> 6.plus(3.neg())
==>3
mtron> 6.0.mult(2.0.inv())
==>3.0
mtron> {1,2,3,4}.inst(_,+1,+2){ map(*0).plus(*1).plus(*2) }
==>6
==>9
==>12
==>15
```
**A worked compression.** One expression, four of the rules above firing, and the whole chain collapses from eight
operations to two. `explain()>>format` prints the *compiled* code — the op, its dom/rng, its arg and its coefficient
shape per line — so that every rewrite applied is visible:

```mtron
mtron> 6.plus(0).mult(1).neg().neg().plus(3.neg()).mult(2).div(2)
==>3
mtron> 6.plus(0).mult(1).neg().neg().plus(3.neg()).mult(2).div(2).explain()>>format
==>"""
    op     dom          rng     args  f    desc     c_dom  c_rng  c_out 
    start  noobj{0}::T  int::T  [6]   <j>  initial  {0}    {1}    {1}   
    minus  int::T       int::T  [3]   <j>  mapper   {1}    {1}    {1}   
    mult   int::T       int::T  [2]   <j>  mapper   {1}    {1}    {1}   
    div    int::T       int::T  [2]   <j>  mapper   {1}    {1}    {1}   
   """
```
Only two instructions remain in the explain table: the seed and the one operation that survives. The other
instructions were rewritten away:

* `plus(0)` and `mult(1)` are int's monoid units (`theory_unit_removal`),
* `neg().neg()` cancels: neg, the additive group's inverse, is an involution (`law_involution`),
* `plus(3.neg())` folds to `minus(3)` (`derivation_contraction`), and
* `mult(2).div(2)` is a declared inverse pair (`inverse_cancellation`).

**Direction.** Every rule above either removes or preserves chain length, so a rule set that is only ever applied in
that direction settles under any `rewriter::T` that iterates the rewrite stage to a fixpoint — the bundled
`fixpoint_rewriter` (`fixpoint_rewriter::[max=>N]`, bounded iterations) is one such stage, not the only one. The dual of
`derivation_contraction`, `derivation_expansion`
($\mathrm{minus} \leadsto \mathrm{plus} \cdot \mathrm{neg}$), is deliberately **not** registered: it trades the
length back, so the pair would alternate forever and no stage could settle. Lowering to a target that lacks the
derived operation is a policy, not a law.

### the deep merge — the rec monoid a keyed fold recombines through

`+` on recs is a **deep merge**, and `sum` is its fold: $\mathrm{sum} (\{r_1, \ldots, r_n\}) = r_1 + \cdots + r_n$.
The keys union, and a key on both sides merges its two values by their kind:

| the two values            | their merge                           | so                                                            |
|---------------------------|---------------------------------------|---------------------------------------------------------------|
| recs                      | $r(k) + s(k)$ — recurse, key by key   | a nested rec merges at every depth                            |
| anything else, `lst`s too | $x \uplus y$ — appended into a stream | equal values bulk, $5 \uplus 5 = \{2\}5$; a `lst` stays whole |

A `lst` is an **atom** of the merge: two colliding `lst`s make a stream of `lst`s, $[1,2,3] \uplus [2,3]$, never their
concatenation — the union is commutative, so its fold is defined over a stream. An **empty sub-rec** holds no walk,
so the merge stores none, at any depth or in a stream, whether copies cancelled it or it arrived empty:
`[a=>[b=>1]] - [a=>[b=>1]]` and `[a=>[=>]] + [b=>1]` both drop `a`. Dropping only what cancelled would make the
merge's answer depend on its bracketing. Rec `sum` declares `monoidic` and `commutative`, so `law_shard` distributes
a rec merge as it distributes a sum of ints: each peer merges its share of the recs and the master merges the
partial recs. Concatenating `lst` values is said by
the expression, with a select's `*`, the lst's product: $[1,2,3] \cdot [2,3]$ is `[a=>[1,2,3]]==[a=>_ * [2,3]]`.

A coefficient is a **multiplicity**, read the way every access reads it — the outer $c$ multiplied into what it holds,
$\{c\}[k \Rightarrow v] = [k \Rightarrow \{c\}v]$, all the way down to the merge's atoms, where $\{c\}v$ is $v$'s
multiplicity in the stream (a `lst`'s too). A bulked rec therefore merges as the copies it stands for,
$\{c\}r = r + \cdots + r$ ($c$ times), and a fold over a stream answers what it answers over the copies.

A weekend of dog walks makes the rules concrete. Each day files one report: dog ⇒ kilometres per trail, plus the
places visited.

```mtron
mtron> /usr/walk/sat -> [mama=>[km=>[ridge=>12,lake=>5],visited=>[arroyo]],puppy=>[km=>[ridge=>12]],chelsea=>[km=>[lake=>5]]]
==>[mama=>[
     km=>[ridge=>12,lake=>5],
     visited=>[arroyo]],
    puppy=>[km=>[ridge=>12]],
    chelsea=>[km=>[lake=>5]]]
mtron> /usr/walk/sun -> [mama=>[km=>[ridge=>9],visited=>[acequia,mesa]],puppy=>[km=>[lake=>5]],chelsea=>[km=>[lake=>5]]]
==>[mama=>[km=>[ridge=>9],visited=>[acequia,mesa]],
    puppy=>[km=>[lake=>5]],
    chelsea=>[km=>[lake=>5]]]
mtron> */usr/walk/sat + */usr/walk/sun
==>[mama=>[
     km=>[ridge=>{12,9},lake=>5],
     visited=>{[arroyo],[acequia,mesa]}],
    puppy=>[km=>[ridge=>12,lake=>5]],
    chelsea=>[km=>[lake=>{2}5]]]
```
<!-- figure source: assets/tikz/cat-deep-merge.tex (same recipe) -->
<img src="../assets/cat-deep-merge.png" alt="the deep merge of two walk reports: framed keys merge key by key, colliding values append into a stream, colliding lsts stream whole" width="100%" style="margin:0.3em 0 0 0"/>

Every rule fires in that one merge:

* every dog is in both reports, so each dog's rec merges — and so does each `km` rec, one level down;
* `mama`'s `ridge` is in both: `12` and `9` append into the stream `{12,9}`, while `mama`'s `lake` is Saturday's alone
  and
  is kept;
* `puppy`'s two days share no trail, so the two `km` recs simply union;
* `chelsea` walked the same loop on both days — two equal values, which bulk to `{2}5`;
* `mama`'s `visited` values are `lst`s — atoms of the merge — so the two days' lists stream whole,
  `{[arroyo],[acequia,mesa]}`.

The merge keeps every partial; a **per-key fold** reduces them. `==` (`select`) applies a pattern rec key by key — `_`
matches every key and a nested pattern descends — so the weekend's totals are one select away: `sum` reads `{12,9}` as
$12 + 9$ and `{2}5` as $5 + 5$, while `visited=>_` keeps the stream of lists as it is.

```mtron
mtron> */usr/walk/sat.plus(*/usr/walk/sun)==[_=>[km=>[_=>sum()],visited=>_]]
==>[mama=>[
     km=>[ridge=>21,lake=>5],
     visited=>{[arroyo],[acequia,mesa]}],
    puppy=>[km=>[ridge=>12,lake=>5]],
    chelsea=>[km=>[lake=>10]]]
```
To join the lists rather than stream them, the expression says so — a select's `*` concatenates the slots, as a
lst's product is its concatenation (a lst's `+` branches two timelines instead):

```mtron
mtron> */usr/walk/sat==[mama=>[visited=>_ * [acequia,mesa]]]
==>[mama=>[visited=>[arroyo,acequia,mesa]]]
```
A stream of equal recs is one rec with a coefficient, and the merge reads it as the copies it stands for — the bulked
`sum` is the explicit `+`:

```mtron
mtron> {[puppy=>[km=>[ridge=>12]]],[puppy=>[km=>[ridge=>12]]]}
==>{2}[puppy=>[km=>[ridge=>12]]]
mtron> {[puppy=>[km=>[ridge=>12]]],[puppy=>[km=>[ridge=>12]]]}.sum()
==>[puppy=>[km=>[ridge=>{2}12]]]
mtron> [puppy=>[km=>[ridge=>12]]] + [puppy=>[km=>[ridge=>12]]]
==>[puppy=>[km=>[ridge=>{2}12]]]
```
**The keyed combiner.** This is how `law_shard` recombines a keyed fold. `group([k ⇒ h])` is a homomorphism from the
stream into the recs of $h$'s monoid, so its combiner is computed from $h$'s rather than declared,
$\mathrm{combiner} (\mathrm{group} ([k \Rightarrow h])) = \mathrm{sum} \cdot \mathrm{select} ([\_ \Rightarrow \mathrm{combiner} (h)])$:
the peers' partial recs deep-merge, and each key folds through $h$'s combiner — exactly the select above. `merge()`
bulks equal partials (two peers answering `[k=>1]` arrive as `{2}[k=>1]`), and the coefficient reading is what keeps
both counted. A `lst`-valued fold recombines the same way: an `order`'s sorted partials stream whole per key — a stream
of
runs, never their slots — and `kmerge` merges the runs.

## the third lift — code as a vertex (`path::T`, `abstraction::T`)

The first two lifts put types and insts *into* the graph; the third puts **code** in. A chain lifted to `path::T`
is a vertex whose out-edges are the rewrite rules that can move it — the rewrite graph, generated one dereference
at a time, never materialized whole. Its pointwise image under $\alpha$ is `abstraction::T`: the same chain with
every instruction replaced by its `morphism::T`, i.e. **value code below, type code above**.

<!-- figure source: assets/tikz/cat-third-lift.tex (same recipe) -->
<img src="../assets/cat-third-lift.png" alt="the third lift: value code below, abstraction above, joined by the lift α and the replay γ" width="100%" style="margin:0.3em 0 0 0"/>

### `path::T` — value code as a vertex

| field         | what it is                                                                                                                                                                        |
|---------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `obj`         | the chain itself (the value code)                                                                                                                                                 |
| `origin`      | (optional) where the code starts — the machine's own `place::T`, attached on lift when the machine answers; absent means not placeable (`bind` requires it)                       |
| `where`       | (optional) the realized placement — span → place, written by the pass that applied a distribution rule: `{[span=>at] => [place…]}` lists the places the shard actually shipped to |
| `peer`        | (reserved — declared in the type, not yet written by the distribution pass)                                                                                                       |
| `<rule name>` | one edge per **live** rewrite of the machine's pool — the edge holds the rule's `name` and its `result`, the vertex the rule reaches (`>>rule>>result`)                          |

Only live edges are materialized (see *liveness*): a vertex lists exactly the rules that move it, and a
**normal form prints as its own certificate** — `[path::[obj=>...]]`, no out-edges. A
traversal chain is a derivation witness: each step is labeled by the rule that justifies it (a composite 2-cell).
The `==` between segments is a structural `select` — each segment names the step, a lift or an edge's result, applied
to the previous segment's result, so a descent `[seed] == [lift] == [r₁] == [r₂]` reads as a chain of witnesses. The
three steps below are the same vertex after each application — the path shrinks as the rewrites fire:

```mtron
mtron> [start(5).plus(0).neg().neg()]==[as(cat:path::T)]
==>[path::[obj=>start(5).plus(0).neg().neg(),
           theory_unit_removal=>plan::[
            name=>theory_unit_removal,
            result=>!λ(#{*}::T){<j>}],
           law_involution=>plan::[
            name=>law_involution,
            result=>!λ(#{*}::T){<j>}]]]
mtron> [start(5).plus(0).neg().neg()]==[as(cat:path::T)]==[>>law_involution>>result]
==>[path::[obj=>start(5).plus(0),
           theory_unit_removal=>plan::[
            name=>theory_unit_removal,
            result=>!λ(#{*}::T){<j>}]]]
mtron> [start(5).plus(0).neg().neg()]==[as(cat:path::T)]==[>>law_involution>>result]==[>>theory_unit_removal>>result]
==>[path::[obj=>start(5)]]
```
**Liveness.** An edge is live iff its rule changes the code: the lift applies each rewrite of the machine's pool
(`*~::instset/rewrite`) once, and a rule that leaves the code as it is draws no edge. The edges are the pool, so a rule
switched off with `inactive()` draws none.

### `abstraction::T` — the α-word

| field   | description                                                                                                                                                                                                                                                                                                      |
|---------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `obj`   | the abstract word $\alpha(f_1 \cdots f_n) = \alpha(f_1) \cdots \alpha(f_n)$ — each instruction as its `morphism::T`: the surface a `plan::T`'s guard reads (its law/form/theory), the code and its descent staying anchored at `path::T.obj`                                                                     |
| `where` | (optional) the α **place-class word** — the places the code can be distributed TO (its dialed peers, never this machine itself; a machine the roster only knows is no reach) as a list of `place::T`; the surface a placement guard reads, the location twin of `obj`'s instruction word. Absent with no reach, and `law_shard` is then not a live morphism |

The lift to `abstraction::T` is **lossy by design**: it carries the pointwise α-image — one `morphism::T` per
instruction,
each already carrying `form`, `class`, `law`, and `analysis` — not a second concrete chain. Nor is it a vertex one
descends through: no traversal runs over the abstraction, because it is only the lookup surface from which a `plan::T`
derives its rewrite. The guard reads the laws/forms/theories off the word (`*…/obj/1/law`, `*…/obj/2/analysis/inverse`)
and computes its cut/span/where without consulting the code below; the descent ($\gamma$) runs only through
`path::T.obj`.

```mtron
mtron> [start(5).plus(0).neg().neg()]==[as(cat:path::T)]==[as(cat:abstraction::T)]
==>[abstraction::[obj=>[
                   morphism[start?args=[/m/int]]::[
                    name=>start,
                    form=>initial,
                    src=>!λ#(){<j>},
                    trgt=>!λ#(){<j>},
                    analysis=>!λ(){<j>},
                    obj=>start(5)],
                   morphism[plus?rng=int&dom=int&args=[/m/int]]::[
                    name=>plus,
                    form=>mapper,
                    class=>[endo],
                    src=>!λint(){<j>},
                    trgt=>!λint(){<j>},
                    analysis=>!λ(){<j>},
                    obj=>plus(0),
                    law=>[
                     commutative,
                     right_distributive,
                     action,
                     pure,
                     injective]],
                   morphism[neg?rng=int&dom=int&args]::[
                    name=>neg,
                    form=>mapper,
                    class=>[
                     endo,
                     iso,
                     auto,
                     section,
                     retraction,
                     mono,
                     epi],
                    src=>!λint(){<j>},
                    trgt=>!λint(){<j>},
                    analysis=>!λ(){<j>},
                    obj=>neg(),
                    law=>[involution,pure,injective]],
                   morphism[neg?rng=int&dom=int&args]::[
                    name=>neg,
   ...
```
### `plan::T` — a rewrite rule as a value

A **plan** is a rewrite rule lifted to a first-class value. `plan::T` is the morphism of the rewrite category
(`path → path`), and it is *data*, never a closure: a plan is introspectable and applicable wherever it is supplied.
A `path::T` out-edge is a `plan::T` too, the plainest kind: the rule's `name` and its `result`.

<!-- figure source: assets/tikz/cat-plan.tex (same recipe) -->
<img src="../assets/cat-plan.png" alt="a path::T out-edge is a plan::T (data); lower(plan::T) applies it and re-lifts, reading abstraction::T as the selector's surface" width="60%" style="float:right; margin:0 0 0.9em 1.5em"/>

A plan that states its rule is the rec `[name, cut, where]`: its `cut` names the anchor and its `where` sends it. The
local rules are no plans (each is a rewrite of `/m`, its body a `Law.Helper` method), so one such plan is live today:

| shape            | the `cut` reads                                                | the `where`                                            | example                                                                  |
|------------------|----------------------------------------------------------------|--------------------------------------------------------|--------------------------------------------------------------------------|
| **distribution** | a `form` + `law` anchor — the laws its `combiner` must declare | ships to `peers`, with the combiner re-applied locally | `law_shard` → `cut => [form => reducer, law => [monoidic, commutative]]` |

A second kind — the **cut-less** distribution rule — has no `cut` at all: its one placement names a `target`, and
`bind` (not `lower`) applies it. None is registered yet.

The application is a **type method**, not a field: `lower(plan::T)` is one instruction registered in
`catInstSet.insts()`, shared by every plan. It matches the plan's `cut` against the path's code, applies the rewrite,
and re-lifts the result to `path::T`. The plan carries no `result` λ; `lower` *is* the operator.

A relocation decision in `plan.where` is `[shape, target?, hop?, span]` — `shape` is the topology token (`local` /
`none` / `peer` / `peers` / `space` / `tree` / `shuffle`), `target` the concrete address. Each shape
declares the laws it demands of a cut shipped to it (§3, two directions):

| shape                    | obligations               |
|--------------------------|---------------------------|
| `local`, `space`, `none` | —                         |
| `peer`, `peers`, `tree`  | `monoidic`, `commutative` |
| `shuffle`                | `monoidic`                |

`PlanBuilder.create()` validates a cut plan against this table (`obligations(shape) ⊆ cut.laws`); the reverse
traversal `admissible(laws)` reads it the other way.

`bind(plan::T)` is the **cut-less operator** — the distribution rule. It is `lower` restricted to distribution plans:
a plan with a `cut` is `lower`'s, so `bind` **declines it** (the code passes through unchanged). A cut-less plan
carries exactly one placement, and `bind` requires a placement with a `target` whose scheme resolves a dialer
(`Signatures.resolves`); otherwise it is the identity, like `lower` on a plan that matches nothing. The one cut-less
relocation implemented is `move`: it appends a terminal `to(<target>)` that ships the *whole program* as a program —
the quine rule, the payload is a program the receiver re-plans on compile, never its value. `chain`/`star`/`lanes`
shapes are deferred to later phases, and **no cut-less plan is registered in the rewrite table yet** — every
registered rewrite has a `cut` — so `bind` is currently unexercised by the default rules.

**A distribution plan requires peers.** `law_shard` (a rule of `/m`, the category imported or not) is live only over
dialed peers: its guard reads the machine's dialed peers, and with no peer it matches nothing, so `lower` is the
identity. `spawn` forks a node on this host, another machine as far as the network is concerned, and a `ws_client`
dialed at it self-registers a `peer::T` into the network; that registration is the condition that turns the rule live.
A dial back to this machine's own listener registers a `peer::T` too, but a machine is never its own peer, so that one
turns nothing live:

```mtron
mtron> 0.spawn(<//localhost/peer>,<//peer>).-<[host=>_].as(ws_client::T)>>host
==>ws://localhost:43245/mtron
mtron> *::net
==>network::[pattern=>::net/#,
             analyzer=>analyzer::[
              state=>!λ(#{*}::T){<j>},
              format=>!λ(#{*}::T){<j>},
              analysis=>!λ(#{*}::T){<j>},
              mute=>!λ(#{*}::T){<j>}],
             q=>[
              subq::[
               pattern=>subq,
               pre_read=>inst(uri::T){<j>},
               pre_write=>inst(uri::T,#::T){<j>},
               qless_write=>inst(uri::T,#::T){<j>},
               obj=>[,]],
              mimeq::[
               pattern=>mimeq,
               post_read=>inst(uri::T,#::T){<j>}]],
             topology=>!λ(){<j>}]
```
`*~::net` reads back the current machine's network block — the dialed `peer::T` at the spawned node's address.
With the `machine::T` now holding that `peer::T`, the `path::T` lists `law_shard` among its out-edges.

```mtron
mtron> [start({1,2,3,4,5}).plus(10).sum()]==[as(cat:path::T)]
==>[path::[obj=>start({1,2,3,4,5}).plus(10).sum(),
           law_shard=>plan::[
            name=>law_shard,
            result=>!λ(#{*}::T){<j>}]]]
```
`law_shard` is Theorem 19 of the stream-ring algebra ([Stream Ring Theory](../../../articles/stream-ring-theory.html)):
monoidic reducers are **semi-right distributive**,
$$(a+b)\cdot r \;=\; (a\cdot r + b\cdot r)\cdot r,$$
so a fold factors across parallel branches and re-combines through the same reducer — sound, not merely partitioned.
The two composition operators, $+$ (parallel branching) and $\cdot$ (serial composition), are where that law was
latent: the split axiom $\langle x\rangle (a+b) = \langle x\rangle a + \langle x\rangle b$ and the merge axiom say an
object fans out across branches and merges back, and Thm 19 is the one reduce law that makes the fan-out *sound*. The
same algebra that says $x + 0 \leadsto x$ (a time rewrite) says $(a+b)\cdot r \leadsto (a\cdot r + b\cdot r)\cdot r$
(a space rewrite) — the location model is the algebra's parallel-execution laws, surfaced as rules.

Finally, the `law_shard` edge reaches the same chain distributed — the examples read `>>law_shard>>result`, a
`path::T` whose `obj` is the distributed layout and whose `where` lists the places it shipped to: one `branch` keyed by place,
whose lanes carry their part of the seed (`start(part)`), the floatable run and a fold stating the remaining hop budget
(`sum?hop=0` at a leaf — the depth rides the fold, never the seed). Each lane runs at its roster member, and the lanes'
partials recombine at home through the reducer's combiner (Thm 19). A peer handed a shard with budget left plans it
again over its own peers, so the shards
form a tree. Every rewrite of the machine's pool is an edge, so the rewrite table is the category itself.

```mtron
mtron> [start({1,2,3,4,5}).plus(10).sum()]==[as(cat:path::T)]==[>>law_shard>>result]
==>[path::[obj=>branch?int{*}<={0}(cut(<ws://localhost:43245?hop=0>,
                          start({1,2,3,4,5}).plus?int<=int(10).sum?int<=int{*}())).sum(),
           where=>[[span=>at]=>[//localhost:43245=>1]]]]
```
A keyed fold distributes the same way, its master recombining pointwise: the `sum()` after the branch deep-merges the
partial recs and `select([_=>sum()])` folds each key (see *the deep merge*).

```mtron
mtron> [start({1,2,3,4,5,6}).group([mod(3)=>sum()])]==[as(cat:path::T)]==[>>law_shard>>result]
==>[path::[obj=>branch?rec{*}<={0}(cut(<ws://localhost:43245?hop=0>,
                          start({1,2,3,4,5,6}).group?rec<=int{*}([mod(3)=>sum()]))).sum?rec<=rec{*}().select([id()=>sum()]),
           where=>[[span=>at]=>[//localhost:43245=>1]]]]
```
### may / must — the fiber modality

An abstraction stands for its **fiber** — every concrete chain that lifts to it — so the moves a `path::T` exposes,
decided by reading the abstraction, are claims quantified over that set in one of two strengths:

| modality   | the claim                                                          | example                                                                             |
|------------|--------------------------------------------------------------------|-------------------------------------------------------------------------------------|
| **must** □ | the rule fires for *every* fiber member — its guard reads no value | `law_shard` on $[\mathrm{initial}, \{\ast\}\mathrm{floatable}, \mathrm{reducer}]$   |
| **may** ◇  | the rule fires for *some* members; undecidable without values      | unit removal at $\mathrm{plus}(\mathrm{int})$ — only the $\mathrm{plus}(0)$ members |

Thus, the degree ordering $\mathrm{edges} (p) \subseteq \mathrm{edges} (\alpha (p))$ holds: the abstraction licenses
a move for the whole fiber when a rule's type-part matches its morphisms, and equality holds exactly when every edge
is a must-edge. Refinement is **edge-antitone** (order-reversing) — descending the rungs ($\mathrm{plus (int)} \to
\mathrm{plus?int \le int (int{::}T)} \to \mathrm{plus} (0)$)
shrinks the fiber and discharges the ◇ into a □. A rule becomes *exact* at the rung whose type absorbs its residue.
Counting instances rather than rules, the ordering reverses: one licensed move fans out to one concrete edge per
match *site*, so the abstraction licenses more kinds of moves while the path licenses more copies of fewer kinds.

**Planning.** The lossy lift makes the fiber $\gamma$ of a vertex an infinite family, so no descent is made from an
arbitrary abstraction.
What the abstract walk computes is therefore not code but a **route**: a sequence of rule names, chosen in the
abstraction, where the graph is small, then **replayed on the path's code** (`path::T.obj`, the γ anchor), where the
values and sites exist (the path-lifting property of a fibration). Must-edges lift unconditionally; may-edges are the
backtrack points, known in advance — a plan's remaining ◇-count is readable as the degree gap between the path and its
abstraction. The replayed route *is* the derivation witness.

## the fourth lift — places (`place::T`)

`place::T` is the **location coordinate**: the machine a chunk runs on, lifted into the same graph as a vertex beside
`path::T`. It is read-through from the machine's two network tables — the **roster** (who is known) and the **peer
map** (who is dialed) — and is not a rewrite projection at all: a place is a machine, a `path::T` is code.

```mtron
mtron> <//localhost>.as(place::T)
==>place::[obj=>//localhost,
           authority=>[ws://localhost:43245],
           linked_to=>!λ(){<j>},
           linked_from=>!λ(){<j>},
           status=>!λ(){<j>}]
```
| field         | what it is                                                                                                                                 |
|---------------|--------------------------------------------------------------------------------------------------------------------------------------------|
| `obj`         | the machine address `//host[/path]` — `host()` is the roster key, `path()` the frame vid (empty = the host's root machine). Who evaluates. |
| `authority`   | the transports that reach it (`scheme://host:port[/route]`); two aliases of one machine are values, never two places                       |
| `instset`     | (reserved — the ISAs resolvable here, the vocabulary coordinate; joined when `/m/math/cat/signature` lands)                                |
| `source`      | (optional) who declared it (`mdns`, boot profile, a dial)                                                                                  |
| `linked_to`   | **derived** — the peers this machine dialed to this place (outbound edges)                                                                 |
| `linked_from` | **derived** — the peers this machine accepted from this place (inbound edges)                                                              |
| `status`      | **derived** — `known` (roster only) / `up` / `down` (dialed, probed)                                                                       |

`obj` and `authority` are read from the roster once at lift; `linked_to`/`linked_from`/`status` are `auto` insts that
re-read the live peer map each dereference (the `object::T.morphed_to` pattern). The alias quotient is
`sameService`: a peer dialed at `127.0.0.1` links the place whose roster row says `0.0.0.0` — loopback aliases are one
place, and so is this host's `::net/host` at the same port. A wildcard peer lifts the same way — the `http/#` / `https/#` web gateway is the place
`place::[obj=>//#, authority=>[http://#, https://#]]`: a location reachable in the abstract but not yet dialed to a
concrete host.

### the place/peer capability — the inst-f swap

A `place::T` is a coordinate; a `peer::T` is how you *talk* to it. The bridge is the peer's **client**, which declares
a **mini-instset** — `inst => { tid => override }`. Each override is the native instruction with a different `f()` and
nothing else: `Network.Helper.accepts` checks the override has the instruction's own signature (base, dom, rng, arg
types), and `Network.Helper.dispatch` binds to the native definition then swaps `f()`. An override *is* the
instruction it replaces, with another body — the transport, serialization and protocol particulars live in the body,
the signature stays the same.

<!-- figure source: assets/tikz/cat-place-capability.tex (same recipe) -->
<img src="../assets/cat-place-capability.png" alt="a place::T is a machine; a peer::T is how you talk to it — its client's inst is a mini-instset of from/to/eval overrides, reached by swapping f() alone" width="90%" style="margin:0.3em 0 0 0"/>

The three wire instructions are `from` (read), `to` (write) and `eval` (evaluate). `from`/`to` take an address, which
computes to itself; `eval?block(code)` ships the code as a *payload* — the `?block` keeps it raw so the far side is
the one that evaluates it (without the block the code is evaluated here and only its result ships). Which instructions
a client overrides is its protocol's capability:

| client                  | overrides                                                                                                                 |
|-------------------------|---------------------------------------------------------------------------------------------------------------------------|
| `http_client`           | `from` (GET), `to` (POST) — no `eval`: a web document is read or written, never asked to evaluate                         |
| `ws_client`             | `eval`, `from`, `to` — the full set over the socket                                                                       |
| `id_client` (`loop`)    | `eval`, `from`, `to` — all local: `eval` applies against this machine, `from`/`to` read/write it                          |
| `mcp_client`            | one per tool; a client of `mcp_mtron` also gets `eval`, `from` and `to`, all through `eval_mtron`                         |
| `mqtt_client`           | `to` publishes at the address, `from` reads through the broker's `$from` topic, and `eval` submits code through `$eval` |

A metatron MQTT broker answers each read or evaluation on the requesting client's session.
The request topic includes a fresh ID, so simultaneous calls can finish in any order.
Distributed peers set `out => application/x-mtron` on both ends to carry typed values and stream multiplicities.

`Network.Helper.atPeer` does the **compile-time binding**: when the resolver binds `from(<uri>)` / `to(<uri>)` /
`eval?block(code)` and the uri's authority names a dialed peer that overrides it, the peer's body is swapped in, so
the *compiled code shows which peer's body runs* — the `eval?<=code(<ws://booger.local:8555>)` a `law_shard` layout
emits. A call whose authority no peer overrides, or whose address is computed at run time, resolves native and still
reaches the peer through the run-time dispatch.

### the location liveness lattice

<!-- figure source: assets/tikz/cat-location-lattice.tex (same recipe) -->
<img src="../assets/cat-location-lattice.png" alt="the location liveness lattice: origin → reachable → admissible (declared) → serves (realized) → shardTargets, addressed by wire authority" width="55%" style="float:right; margin:0 0 0.9em 1.5em"/>

Distribution liveness has the same declared/realized split as a-priori pruning, on the location side. A place is a
candidate (**declared**) when some authority's scheme has a dialer in the ISA — `Signatures.resolves(scheme)`, the
`ws → ws_client`, `http`/`https → http_client`, `loop → id_client` table, read with no dial attempted. A dialed peer
can *take* a placement (**realized**) when its client **overrides every instruction the placement requires** and is
`online` — `LocationResolver.serves(peer, placement)`. A distributing placement ships through `to` + `eval`, so an
`http_client`
(no `eval`) is not a shard target; an offline peer is not a target either, so an outage *shrinks* the fan-out rather
than poisoning the reduction.

`law_shard` fans out over the surviving set: `shardTargets` keeps only **dialed** peers (they carry a `host` — the
out/in marker, where to dial them back) that `serve` the route, and ships to their **wire authority** (never the
local map key, which is a path that would ship the shard nowhere). The seed bulk is factored over whatever is left,
so nothing is dropped and nothing is computed twice.

### origin and the two `where`s

Three location fields, three questions — easy to conflate because two share the name `where`:

| field    | on               | computed by                                                                                    | the question it answers                                                                    |
|----------|------------------|------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------|
| `origin` | `path::T`        | `Places.self()` at lift                                                                        | where the code **starts** — this machine's listeners (`//0.0.0.0`); absent → not placeable |
| `where`  | `path::T`        | `realizedWhere()` after a distribution                                                         | where it **went** — `{[span=>at] => [place…]}`, read back off the emitted `branch`'s keys  |
| `where`  | `abstraction::T` | `placeWord()` — `Places.reachable()`, or the realized `path.where` places after a distribution | where it **can go** — dialed peers (the α place-class word)                                |

`Places.reachable()` deliberately excludes the origin — it is where the code starts, not where it can go. The
`path::T.where` is the *realized* placement (the shard actually shipped); the `abstraction::T.where` is the *reach* a
plan's placement guard reads to decide liveness. `law_shard` is a live out-edge only over a non-empty reach, and
`bind` applies a distribution rule to whatever code it is handed — the lift, not `bind`, marks placeability by
attaching (or omitting) the `origin`. `place.instset` (the vocabulary coordinate) and `path.peer` (the peers a
deployment used) are declared but not yet written — reserved slots, pending `/m/math/cat/signature`.

### the two fibers — a plan as a natural transformation

The third and fourth lifts are the *same construction over two words*. A `path::T` anchors both: its `obj` is the
value code — the **instruction fiber**, α-lifted to `abstraction::T.obj` — and its `origin`/`where` are the actual
places — the **location fiber**, α-lifted to `abstraction::T.where`. A `plan::T` acts over both at once: its `cut`
over the code, its `where` over the location. That simultaneity is what makes the plan a single rewrite rather than
two unrelated ones — a natural transformation whose two components read the two α-words, and whose one application
(`lower`/`bind`) moves the path on both.

<!-- figure source: assets/tikz/cat-fibration.tex (same recipe) -->
<img src="../assets/cat-fibration.png" alt="the two fibers: the instruction fiber (path::T ⇄ abstraction::T) and the location fiber (origin/where ⇄ reachable), with a plan::T acting over both via cut and where" width="90%" style="margin:0.3em 0 0 0"/>

The naturality is a **commuting square**: the location projection $L$ (a path's place — `origin` before, `where`
after) makes the plan's code-side and location-side agree. Applying the rewrite and then reading the location (top →
right) equals reading the location and then applying the relocation (left → bottom):
$\mathrm{where} \circ \mathrm{lower} (\mathrm{plan}) = \mathrm{plan.where} \circ \mathrm{origin}$.

<!-- figure source: assets/tikz/cat-commute.tex (same recipe) -->
<img src="../assets/cat-commute.png" alt="the commuting square: lower/bind(plan) on the code edge, plan.where on the location edge, origin and where as the location projection — the square commutes" width="80%" style="margin:0.3em 0 0 0"/>

### the machine ring — process, dual of the stream ring

`catInstSet` models *data* as a category (types/insts as objects/morphisms) and *place* as its location coordinate.
The machine those places address is its own algebra — the **machine ring**, dual of the stream ring over process:
`+` (union the data fibers, branch the processor) and `·` (`move` navigation, identity `stay()`), with Thm 19 as the
distributive law that makes `law_shard` sound. Sketched in `docs/design/machine-ring.md`. Only what `catInstSet`
already needs is encoded today — `move`/`stay`/`pop` and `law_shard` — the explicit `0` element and the `+` operator
are future work.

## see also

* [mtron type system](type-system-mtron.md) — vid/tid, coefficients, nominal vs structural, casting.
* [mtron language reference](m-instset-mtron.md) — `.as(type::T)`, `>>` rshift, coefficients.
* [math instruction set](math-instset-mtron.md) — `/m/math`, where the category and its theories live.
* [rewrite system](../metatron/references/rewrite-system-java.md) — the `rewriter::T` stage and rewrite instructions.
* [Stream Ring Theory](../../../articles/stream-ring-theory.html) — the coefficient algebra the laws speak:
  `floatable` / `blocked`, and Thm 19 which `law_shard` realizes.
* figure sources — `assets/tikz/cat-*.tex` (TikZ, rendered with the tikz MCP server; the PNGs sit beside them in
  `assets/`).