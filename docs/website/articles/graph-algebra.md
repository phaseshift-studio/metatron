---
name: Graph Algebra
description: An algebraic approach to modern graph computing. A review of graph theory, directed labeled graph theory, tensor theory and how they relate and can be leveraged by graph database systems.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend]

**DRAFT**: This article is currently being developed. As of December 14, 2026, the algebraic subsumption hierarchy has
been specified in mtron and the introspection and validation of instances of the algebraic theories has been made
accessible to mtron.

# Algebraic Theories

Algebra does not study things. It studies what can be done with things, and what must then be true. An algebraic
theory names a few operations and states the equations they satisfy, and it says nothing else: not what its elements
are, not how its operations are computed, not what they mean. Anything that interprets the operations so that the
equations hold is a *model* of the theory, whether its elements are integers, strings, relations, streams or programs.
It is the case that whatever the theory proves, whatever entailments can be deduced from its axioms, every model
obeys.

**Definition (algebraic theory).** A *signature* $\Sigma$ is a set of operation symbols, each with an arity
$n \in \mathbb{N}$; a symbol of arity $0$ is a *constant*. An *algebraic theory* $\mathbb{T} = (\Sigma, E)$ is a
signature with a set $E$ of equations $s = t$ between terms built from $\Sigma$ and variables. A *model* of
$\mathbb{T}$ is a set $A$, its *carrier*, with a function $f^A : A^n \to A$ for each $n$-ary $f \in \Sigma$, such
that every equation of $E$ holds under every assignment of its variables to elements of $A$.

The equations are universally quantified, and that is their power. An equation is a claim about every element at once,
so a consequence derived from the equations alone is a theorem about every model at once. It is proved once, for the
theory, and every system that satisfies the axioms receives it without a proof of its own.
[Stream Ring Theory](./stream-ring-theory.md) derives seven consequences of the ring axioms in its Theorem 1, the
cancellation of sums and the signs of products among them. Each holds for the integers, for the stream ring of
programs and for every ring yet to be built, because none depends on what a ring's elements are.

This is why algebra divides its subject so finely. Every law is a claim, and every claim cuts both ways. A theory with
fewer laws asks less of a system, so more systems model it, and it entitles one to conclude less about them. A theory
with more laws admits fewer systems and says more about each. Between the two runs a hierarchy of theories, each a law
or two from its neighbors, and the craft is to describe a system by the weakest theory that entails what is needed of
it. String concatenation is associative, with the empty string as its unit, but it does not commute: $ab \neq ba$.
The maximum of two numbers commutes and is idempotent, $\max(a, a) = a$, but nothing undoes it. Integer addition obeys
every one of these laws but idempotence, and it can be undone. Each system has earned a different set of entailments,
and the finely graded theories record exactly which.

Read for what a system that obeys it may do, each law is a license:

| law                                       | equation                                                                             | what a system that obeys it may do                                            |
|-------------------------------------------|--------------------------------------------------------------------------------------|-------------------------------------------------------------------------------|
| `magmadic`                                | $a \cdot b \in A$                                                                    | combine any two values without leaving the carrier                            |
| `monoidic`                                | $(a \cdot b) \cdot c = a \cdot (b \cdot c)$                                          | cut a fold anywhere and combine the parts: reduce as a tree, on many machines |
| `unit`                                    | $e \cdot a = a = a \cdot e$                                                          | give an empty part a value, $e$                                               |
| `commutative`                             | $a \cdot b = b \cdot a$                                                              | combine partial results in the order they arrive                              |
| `idempotent`                              | $a \cdot a = a$                                                                      | let a value delivered twice count once                                        |
| `inverse`                                 | $a \cdot a^{-1} = e = a^{-1} \cdot a$                                                | retract a contribution, take a difference, solve $a \cdot x = b$              |
| `left_distributive`, `right_distributive` | $a \cdot (b + c) = a \cdot b + a \cdot c$, $(a + b) \cdot c = a \cdot c + b \cdot c$ | push a product through a sum: run a step in every branch                      |
| `absorbing`                               | $0 \cdot a = 0 = a \cdot 0$                                                          | stop early: a zero factor decides the product                                 |

The laws compound. Associativity and a unit make a monoid, whose folds may be cut wherever convenient, the license on
which every parallel reduction rests. Inverses make the monoid a group, in which every equation $a \cdot x = b$ has
exactly one solution, $x = a^{-1} \cdot b$. A second operation that distributes over the first makes a ring, in which
neither operation can be understood without the other: the integers' sign rules, below, are theorems of distributivity,
not of addition or multiplication alone. A theory is the conjunction of its laws, and its theorems are what the
conjunction entails beyond any one of them.

In metatron a theory is data. Its laws are named, its equations are rules written in mtron, and its rewrites are
equations the compiler applies in one direction. A type declares which theories it models and which of its
instructions play each role. `verify` checks such a declaration against the rules, and the compiler instantiates a
theory's rewrites only for the instructions a declaration binds. Every theory is a `theory::T`:

```mtron
mtron> */m/theory
==>rec::T[?[{?}law=>lst[{+}law]::T,
            {?}theory=>[uri::T=>rec::T],
            {?}sort=>lst::T,
            {?}rule=>[uri::T=>lst::T]]]@/m/theory
```
In mtron, `theory::T` is a rec type of four optional fields: `law`, the names of the theory's laws; `rule`, each law's
equations as code over variables such as `$a`, `$b` and `$c`; `theory`, the named theories it realizes, each through a
map of roles; and `sort`, the sorts of a theory whose operations span more than one carrier. A theory adds the roles
it is about, the operations and constants its rules name, such as `op` and `id` for a monoid.

## The Theory Hierarchy

[To be written: one theory refines another by adding roles and laws. Figure 1 shows the refinement hierarchy of the
theories in metatron today, and the expression after it reads the same hierarchy from the machine as a sum of arrows.]

![The refinement hierarchy of the theories in metatron, read left to right. theory is refined by magma, near_ring, rig, graph, poset, lattice, boolean, action and monoid_action. magma is refined by monoid and semilattice, monoid by group and commutative_monoid, and group by commutative_group. rig is refined by ring and tensor, and ring by field. graph is refined by directed_graph, and directed_graph by directed_labeled_graph and boolean_graph. lattice is refined by bounded_lattice.](images/graph-algebra/fig-01.svg)

```mtron
mtron> */m/theory/+.-<[tid().name() => vid().name()].sum()
==>[rig_theory=>{ring_theory,tensor_theory},
    monoid_theory=>{group_theory,commutative_monoid_theory},
    theory=>{magma_theory,rig_theory,boolean_theory,lattice_theory,near_ring_theory,poset_theory,graph_theory,action_theory,right_monoid_action_theory},
    magma_theory=>{monoid_theory,semilattice_theory},
    group_theory=>commutative_group_theory,
    ring_theory=>{field_theory,polynomial_theory},
    lattice_theory=>bounded_lattice_theory,
    graph_theory=>directed_graph_theory,
    directed_graph_theory=>{directed_labeled_graph_theory,boolean_graph_theory},
    right_monoid_action_theory=>monoid_action_theory]
```
```mtron
mtron> import(/m/strct,strct)
...
mtron> */m/theory/+.-<[tid().name() => vid().name()].sum().as(strct:adj_rec::T).as(strct:pipe_str::T)
==>pipe_str::"""
   theory
   ├─► magma_theory
   │   ├─► monoid_theory
   │   │   ├─► group_theory
   │   │   │   └─► commutative_group_theory
   │   │   └─► commutative_monoid_theory
   │   └─► semilattice_theory
   ├─► rig_theory
   │   ├─► ring_theory
   │   │   ├─► field_theory
   │   │   └─► polynomial_theory
   │   └─► tensor_theory
   ├─► boolean_theory
   ├─► lattice_theory
   │   └─► bounded_lattice_theory
   ├─► near_ring_theory
   ├─► poset_theory
   ├─► graph_theory
   │   └─► directed_graph_theory
   │       ├─► directed_labeled_graph_theory
   │       └─► boolean_graph_theory
   ├─► action_theory
   └─► right_monoid_action_theory
       └─► monoid_action_theory
   """
```
## A Simple Theory

[To be written: monoid_theory. The roles op and id, the laws monoidic and unit, each stated as a rule in mtron, and the
rewrite op(id) => id().]

```mtron
mtron> *monoid_theory
==>magma_theory::T[?[op=>inst::T,
                     id=>#::T,
                     {?}law=>[monoidic,unit],
                     {?}rule=>[
                      unit=>[
                       *$a.$op(*$id).eq(*$a),
                       *$id.$op(*$a).eq(*$a)],
                      monoidic=>[*$a.$op(*$b).$op(*$c).eq(*$a.$op(*$b.$op(*$c)))]],
                     {?}rewrite=>[[op(id)=>id()]]]]@/m/theory/monoid_theory
```
## Refinement

[To be written: group_theory refines monoid_theory, its type is monoid_theory::T. It adds the role inv and the law
inverse, and its rewrites cancel an element against its inverse.]

```mtron
mtron> *group_theory
==>monoid_theory::T[?[op=>inst::T,
                      id=>#::T,
                      inv=>inst::T,
                      {?}law=>[inverse],
                      {?}rule=>[inverse=>[*$a.$op(*$a.$inv()).eq(*$id),
                                          *$a.$inv().$op(*$a).eq(*$id)]],
                      {?}rewrite=>[
                       [op(a::T).op(inv(a::T))=>id()],
                       [op(inv(a::T)).op(a::T)=>id()]]]]@/m/theory/group_theory
```
## Combination

[To be written: rig_theory combines an additive commutative monoid and a multiplicative monoid, with multiplication
distributing over addition on both sides and zero absorbing, 0 · a = a · 0 = 0. ring_theory refines rig_theory and turns the additive monoid into an additive
group: its add_group component is a commutative_group_theory over the ring's add and zero.]

```mtron
mtron> *rig_theory
==>theory::T[?[add=>inst::T,
               mul=>inst::T,
               zero=>#::T,
               one=>#::T,
               {?}law=>[
                monoidic,
                unit,
                commutative,
                absorbing,
                left_distributive,
                right_distributive],
               {?}rule=>[
                unit=>[
                 *$a.$add(*$zero).eq(*$a),
                 *$zero.$add(*$a).eq(*$a),
                 *$a.$mul(*$one).eq(*$a),
                 *$one.$mul(*$a).eq(*$a)],
                monoidic=>[
                 *$a.$add(*$b).$add(*$c).eq(*$a.$add(*$b.$add(*$c))),
                 *$a.$mul(*$b).$mul(*$c).eq(*$a.$mul(*$b.$mul(*$c)))],
                commutative=>[*$a.$add(*$b).eq(*$b.$add(*$a))],
                absorbing=>[
                 *$zero.$mul(*$a).eq(*$zero),
                 *$a.$mul(*$zero).eq(*$zero)],
                left_distributive=>[*$a.$mul(*$b.$add(*$c)).eq(*$a.$mul(*$b).$add(*$a.$mul(*$c)))],
                right_distributive=>[*$a.$add(*$b).$mul(*$c).eq(*$a.$mul(*$c).$add(*$b.$mul(*$c)))]]]]@/m/theory/rig_theory
```
```mtron
mtron> *ring_theory
==>rig_theory::T[?[add=>inst::T,
                   mul=>inst::T,
                   zero=>#::T,
                   one=>#::T,
                   {?}law=>[inverse],
                   {?}theory=>[add_group=>[type=>/m/theory/commutative_group_theory,
                                           role=>[op=>add,id=>zero,inv=>[add_group,inv]]]]]]@/m/theory/ring_theory
```
## The Integers

The integers are the ring every reader already knows, which makes them the right place to be pedantic.
$\langle \mathbb{Z}, +, \cdot, 0, 1 \rangle$ is two structures on one set. Addition makes
$\langle \mathbb{Z}, +, 0 \rangle$ a commutative group: a sum may be grouped and ordered however one likes, $0$ adds
nothing, and every $a$ has a $-a$ that undoes it. Multiplication makes $\langle \mathbb{Z}, \cdot, 1 \rangle$ a
commutative monoid: a product may be grouped and ordered however one likes, and $1$ changes nothing, but there the
undoing stops. $2$ has no integer reciprocal, so the integers under multiplication are no group.

**NOTE**: `field_theory` refines `ring_theory`, and of the axioms it adds, the one the integers cannot satisfy is the
inverse: every element but $0$ must have a multiplicative inverse, $x \cdot x^{-1} = 1$, so that the nonzero elements
form a group under multiplication as every element does under addition. The integers fail at the first opportunity,
since $2 \cdot x = 1$ has no solution in $\mathbb{Z}$; its solution, $\frac{1}{2}$, lies outside the carrier. Division
is the territory of the reals, which `real::T` declares as a field (the rationals are the smallest field that contains
the integers). Zero alone is exempt, and must be, because $0 \cdot x = 0 \neq 1$ for every $x$.

A type declares at `?decq` each theory it models and which of its instructions plays each role, so the integers can
state these facts about themselves:

```mtron
mtron> *int?decq
==>decs::[obj=>int::T,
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
           poset=>poset_theory::[order=>id()]]]
```
The ring binds its `add` to int's `plus` and its `mul` to int's `mult`. The next three declarations see the same two
instructions through smaller theories: `add_group` binds `plus` with `0` and with `neg` as its inverse, `add_monoid`
binds `plus` with `0`, and `mul_monoid` binds `mult` with `1`. The last orders the integers by their own value. Of the
five, only the ring names both operations, and the ring is the theory with a law that relates them.

On the integers, multiplication is not a second primitive. For $n \in \mathbb{N}$,

$$
n \cdot a = \underbrace{a + \cdots + a}_{n},
$$

and $(-n) \cdot a = -(n \cdot a)$. Addition combines; multiplication counts how many times to combine. The law that
makes the counting consistent is distributivity, the only axiom of a ring that mentions both operations:

$$
a \cdot (b + c) = a \cdot b + a \cdot c \qquad\qquad (a + b) \cdot c = a \cdot c + b \cdot c
$$

Read for what it says, distributivity is a statement about maps. Fix $a$. The map $x \mapsto a \cdot x$ sends a sum to
the sum of the images, so it is a homomorphism of $\langle \mathbb{Z}, +, 0 \rangle$ to itself, and so is
$x \mapsto x \cdot c$. Every element acts on the additive group as a map that preserves its structure, and
multiplication is linear in each argument separately: it is *bilinear*. Without distributivity a ring would be a group
and a monoid that happen to share a carrier, and nothing proved of the one would constrain the other. With it, the
second operation must respect the first.

On the integers, that leaves multiplication no freedom at all. Every $b > 0$ is $1 + \cdots + 1$, so

$$
a \cdot b = a \cdot (1 + \cdots + 1) = a \cdot 1 + \cdots + a \cdot 1 = a + \cdots + a,
$$

and the unit and left distributivity fix every product from addition alone. Distributivity is the statement that
multiplication *is* counted addition.

It also settles what convention appears to settle. Because $0 = 0 + 0$, left distributivity gives
$a \cdot 0 = a \cdot 0 + a \cdot 0$, and adding $-(a \cdot 0)$ to both sides leaves $a \cdot 0 = 0$. Then

$$
0 = (-1) \cdot 0 = (-1) \cdot \bigl(1 + (-1)\bigr) = (-1) \cdot 1 + (-1) \cdot (-1) = -1 + (-1) \cdot (-1),
$$

so $(-1) \cdot (-1) = 1$. That a negative times a negative is positive is not a rule of thumb. It is forced by asking
multiplication to distribute over addition. [Stream Ring Theory](./stream-ring-theory.md) derives these and the other
sign laws of a ring in its Theorem 1. Both derivations above add an additive inverse to an equation, so neither is
available in a rig, which has none. That is why `rig_theory` states $0 \cdot a = a \cdot 0 = 0$ as a law of its own,
while in a ring the same equation is a theorem.

Distributivity is what makes algebra calculable. It is the rule by which a product of sums expands into a sum of
products, $(a + b)(c + d) = ac + ad + bc + bd$, and so the rule behind polynomial arithmetic, behind the product of
matrices, whose entries are sums of products, and, later in this article, behind the counting of walks in a graph,
where the walks through either of two routes number the walks through the one plus the walks through the other. In the
stream ring, $+$ branches a stream and $\cdot$ composes functions in series, and distributivity says that a function
composed with a branch is the branch of the compositions: the license to distribute a program across machines, the
subject of [Ring Theoretic Distributed Computing](./ring-theoretic-distributed-computing.md).

Both laws can be watched on integers:

```mtron
mtron> 2 * (3 + 4)
==>14
mtron> 2 * 3 + (2 * 4)
==>14
mtron> 3 + 4 * 2
==>14
```
The first two lines are left distributivity. $2 \cdot (3 + 4)$ adds first and $2 \cdot 3 + 2 \cdot 4$ multiplies
first, and both are $14$. The third line reads left to right, so it is $(3 + 4) \cdot 2$, the left side of right
distributivity, whose right side is $3 \cdot 2 + 4 \cdot 2 = 14$. On the integers the two laws say the same thing,
because multiplication commutes. They part ways for relations, whose product, composition, does not commute, which is
why `rig_theory` states each law separately.

**NOTE**: metatron always associates left to right. Any other grouping of operations is done in the arguments of an
instruction. As such, `(2 * 3) + (2 * 4)` is not a valid expression because `(2 * 3)`, while appearing to be an
argument, has no instruction, while `+ (2 * 4)` is valid as `+` is `plus(2 * 4)`.

A declaration is a claim, and a claim can be checked. The integers' additive monoid binds `monoid_theory`'s `op` to
`plus` and its `id` to `0`:

```mtron
mtron> *int?decq>>theory/add_monoid
==>monoid_theory::[op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,
                   id=>0]
```
The theory it claims states its laws as rules, equations in mtron over the variables `$a`, `$b`, `$c` and the roles
`$op` and `$id`:

```mtron
mtron> *monoid_theory
==>magma_theory::T[?[op=>inst::T,
                     id=>#::T,
                     {?}law=>[monoidic,unit],
                     {?}rule=>[
                      unit=>[
                       *$a.$op(*$id).eq(*$a),
                       *$id.$op(*$a).eq(*$a)],
                      monoidic=>[*$a.$op(*$b).$op(*$c).eq(*$a.$op(*$b.$op(*$c)))]],
                     {?}rewrite=>[[op(id)=>id()]]]]@/m/theory/monoid_theory
```
`verify` binds the roles to the declaration's instructions and evaluates every rule under every assignment of its
variables drawn from the samples: $4^3 = 64$ assignments for associativity, four for each unit rule, and sixteen for
the closure rule that `monoid_theory` inherits from `magma_theory`, that $a + b$ is again an `int`. Every one holds:

```mtron
mtron> *int?decq>>theory/add_monoid.verify(carrier=>[int::T],sample=>[[1,2,3,4]])
==>true
```
A check over samples is evidence, not proof. It shows that the laws hold on $\{1, 2, 3, 4\}$, not on all of
$\mathbb{Z}$. On a finite carrier, a sample that lists every element turns the same check into a proof by exhaustion.

`verify` does nothing a reader cannot do by hand. Bind the variables to one assignment, $a = 2$, $b = 3$ and $c = 4$,
and the roles to the integers' additive monoid:

```mtron
mtron> $a -> 2
==>2
mtron> $b -> 3
==>3
mtron> $c -> 4
==>4
mtron> $op -> |plus?int<=int(int::T)
==>plus?int<=int(int::T)
mtron> $id -> 0
==>0
```
In mtron, `->` writes a value to a variable and `*` reads it back. The bar in `|plus?int<=int(int::T)` blocks
evaluation, so `$op` holds the instruction `plus` itself rather than a result of applying it. With the bindings in
place, each rule of `monoid_theory`, copied word for word, is an ordinary expression:

```mtron
mtron> *$a.$op(*$id).eq(*$a)
==>true
mtron> *$id.$op(*$a).eq(*$a)
==>true
mtron> *$a.$op(*$b).$op(*$c).eq(*$a.$op(*$b.$op(*$c)))
==>true
```
The two unit rules ask whether $2 + 0$ and $0 + 2$ are $2$, and the associativity rule asks whether $(2 + 3) + 4$ is
$2 + (3 + 4)$. Each answers `true`. `verify` asks the same questions of every assignment.

# Graph Theories

```
ⴳ ⴻ ⴼ ⵄ ⵅ ⵋ ⵒ ⵛ ⵖ ⵤ
```

## From Integers to Relations

[To be written: the same theories over rel::T.]

```mtron
mtron> *rel?decq
==>decs::[obj=>rel::T,
          theory=>[
           ring=>ring_theory::[
            add=>!*</m/inst/plus?rng=/m/rel{*}&dom=/m/rel{*}>,
            mul=>!*</m/inst/mult?rng=/m/rel{*}&dom=/m/rel{*}>,
            zero=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>,
            one=>(id?A<=A()=>id?A<=A())],
           polynomial=>polynomial_theory::[
            add=>!*</m/inst/plus?rng=/m/rel&dom=/m/rel>,
            mul=>!*</m/inst/mult?rng=/m/rel&dom=/m/rel>,
            zero=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>,
            one=>(id?A<=A()=>id?A<=A()),
            expand=>!*</m/inst/split?rng=/m/rel{*}&dom=/m/rel>,
            factor=>!*</m/inst/merge?rng=/m/rel{*}&dom=/m/rel{*}>],
           lattice=>lattice_theory::[
            meet=>!*</m/inst/meet?rng=/m/rel{**}&dom=/m/rel{**}>,
            join=>!*</m/inst/join?rng=/m/rel{**}&dom=/m/rel{**}>],
           add_group=>group_theory::[
            op=>!*</m/inst/plus?rng=/m/rel&dom=/m/rel>,
            id=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>,
            inv=>!*</m/inst/neg?rng=/m/rel&dom=/m/rel>],
           add_monoid=>monoid_theory::[
            op=>!*</m/inst/plus?rng=/m/rel&dom=/m/rel>,
            id=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>],
           add_commutative_monoid=>commutative_monoid_theory::[
            op=>!*</m/inst/plus?rng=/m/rel&dom=/m/rel>,
            id=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>],
           action=>action_theory::[
            action=>!*</m/inst/select?rng=/m/rel{**}&dom=/m/rel{**}&args=[/m/lst]>,
            add=>!*</m/inst/plus?rng=/m/rel{*}&dom=/m/rel{**}>,
            scalar_add=>!*</m/inst/plus?rng=/m/lst&dom=/m/lst>,
            zero=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>,
            one=>[{*}id()]],
           monoid_action_b=>monoid_action_theory::[
            action=>!*</m/inst/deriv?rng=/m/rel{**}&dom=/m/rel{**}&args=[/m/lst[{*}/m/rel{**}]]>,
            add=>!*</m/inst/plus?rng=/m/rel{*}&dom=/m/rel{**}>,
            zero=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>,
            one=>id(),
            monoid=>mul_monoid],
           shuffle_ring=>ring_theory::[
            add=>!*</m/inst/plus?rng=/m/rel{*}&dom=/m/rel{**}>,
            mul=>!*</m/inst/shuffle?rng=/m/rel{*}&dom=/m/rel{*}>,
            zero=>!*</m/inst/zero?rng=/m/rel&dom=/m/rel>,
            one=>(id?A<=A()=>id?A<=A())],
           shuffle_monoid=>monoid_theory::[
            op=>!*</m/inst/shuffle?rng=/m/rel{*}&dom=/m/rel{*}>,
            id=>(id?A<=A()=>id?A<=A())],
           ...(3 more)]]
```
```mtron
mtron> (a => b) * (b => c)
==>a=>c
```
```mtron
mtron> (a => b).conv()
==>b=>a
mtron> {-1}(a => b)
==>{-1}(a=>b)
```
<aside class="deep-dive">

**A Write Is Right Distributive**

A graph can be written down in mtron two ways. As a relation it is a sum of arrows, its edge list, and so its
adjacency matrix. As a record it is its adjacency list, each vertex keyed to the branch of its successors. The same
six edges are both:

```mtron
[== a relation: a sum of six arrows, gathered by the barrier into one bag at x ==]
mtron> {ⴳ=>ⴻ, ⴳ=>ⴼ, ⴻ=>ⴳ, ⴼ=>ⵄ, ⵄ=>ⴻ, ⵄ=>ⴳ}.to?<=rel{*}(x)
==>ⴳ=>ⴻ
==>ⴳ=>ⴼ
==>ⴻ=>ⴳ
==>ⴼ=>ⵄ
==>ⵄ=>ⴻ
==>ⵄ=>ⴳ
[== a record: one value, its entries merged as it is built, written whole at y ==]
mtron> [ⴳ=>ⴻ, ⴳ=>ⴼ, ⴻ=>ⴳ, ⴼ=>ⵄ, ⵄ=>ⴻ, ⵄ=>ⴳ].to(y)
==>[ⴳ=>{ⴻ,ⴼ},ⴻ=>ⴳ,ⴼ=>ⵄ,ⵄ=>{ⴻ,ⴳ}]
```
The record needs nothing more than `to(y)`. The relation needs `?<=rel{*}`, and the reason is the stream ring. The
braces are a sum, and in the stream ring a sum is not one value. It is six: each arrow is an object of its own in the
stream, and an instruction whose domain is one object is applied to each summand separately. So `to(x)` is right
distributive over the sum, as a map
is [Ring Theoretic Distributed Computing](./ring-theoretic-distributed-computing.md):

$$
(r + s)\,\mathrm{to}_x = r\,\mathrm{to}_x + s\,\mathrm{to}_x
$$

The equation holds of the stream, since every arrow passes through the write unchanged. It does not hold of the
store. Each summand writes the same address, each write replaces the one before, and the address keeps whichever
arrow arrived last. Streams are atemporal (Theorem 5 of [Stream Ring Theory](./stream-ring-theory.md)), so which arrow
that is, is not even fixed:

```mtron
[== six arrows pass through the write ==]
mtron> {ⴳ=>ⴻ, ⴳ=>ⴼ, ⴻ=>ⴳ, ⴼ=>ⵄ, ⵄ=>ⴻ, ⵄ=>ⴳ}.to(w).count()
==>6
[== and one of them remains at w ==]
mtron> *w.count()
==>1
```
The query `?<=rel{*}` declares the write's domain to be `rel{*}`, any number of relations taken as one object. That
makes the write a *barrier*, a function of the whole stream, and a barrier is the kind of function that is not right
distributive. The sum contracts into a single bag, and the write runs once, on all of it:

```mtron
[== the barrier kept all six at x ==]
mtron> *x.count()
==>6
```
The record is already gathered. A record merges its entries as it is built, so `[…]` reaches the write as one value,
`[ⴳ=>{ⴻ,ⴼ},ⴻ=>ⴳ,ⴼ=>ⵄ,ⵄ=>{ⴻ,ⴳ}]`, and is written whole. A relation's graph lives in a stream and must be gathered to
be stored; a record's graph is a value. It is the distinction between a map and a reduce, met in an ordinary write.

</aside>

## Incidence and Adjacency

```mtron
mtron> *graph_theory
==>theory::T[?[adjV=>inst::T,
               incE=>inst::T,
               incV=>inst::T,
               {?}law=>[incidence],
               {?}sort=>[[V,va,vb],[E,ea]],
               {?}rule=>[incidence=>[*$ea.$incV().count().eq(2),
                                     *$va.$incE().is(eq(*$ea)).is(vid().else(0).eq(*$ea.vid().else(0))).count().eq(*$ea.$incV().is(eq(*$va)).is(vid().else(0).eq(*$va.vid().else(0))).count()),
                                     *$va.$adjV().is(eq(*$vb)).is(vid().else(0).eq(*$vb.vid().else(0))).count().eq(*$va.$incE().$incV().is(eq(*$vb)).is(vid().else(0).eq(*$vb.vid().else(0))).count().minus(*$va.is(eq(*$vb)).is(vid().else(0).eq(*$vb.vid().else(0))).count().mult(*$va.$incE().count()))),
                                     *$va.$incE().test(*$E).is(eq(true)).count().eq(*$va.$incE().count()),
                                     *$ea.$incV().test(*$V).is(eq(true)).count().eq(*$ea.$incV().count()),
                                     *$va.$adjV().test(*$V).is(eq(true)).count().eq(*$va.$adjV().count())]]]]@/m/theory/graph_theory
```
```mtron
mtron> *directed_graph_theory
==>graph_theory::T[?[adjV=>inst::T,
                     incE=>inst::T,
                     incV=>inst::T,
                     outE=>inst::T,
                     inE=>inst::T,
                     outV=>inst::T,
                     inV=>inst::T,
                     out=>inst::T,
                     in=>inst::T,
                     {?}law=>[directed_incidence],
                     ...(1 more)]]@/m/theory/directed_graph_theory
```
```mtron
mtron> *directed_labeled_graph_theory
==>directed_graph_theory::T[?[adjV=>inst::T,
                              incE=>inst::T,
                              incV=>inst::T,
                              outE=>inst::T,
                              inE=>inst::T,
                              outV=>inst::T,
                              inV=>inst::T,
                              out=>inst::T,
                              in=>inst::T,
                              label=>inst::T,
                              ...(3 more)]]@/m/theory/directed_labeled_graph_theory
```