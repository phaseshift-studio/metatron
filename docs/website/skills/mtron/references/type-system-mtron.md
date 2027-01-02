---
name: type-system-mtron
description: how to work with mtron's types — a type as tid, predicate, constructor and vid; defining, reading and redefining types; construction, casting and filtering, and the readings of isa; predicates, rec patterns and coefficients; refinement and the predicate stack; structural vs nominal admission; instructions over types (contracts, dispatch, generics); constructors; algebras declared in ?decq, their inheritance, declaring one, ordering a type by a projection; rewrites licensed by algebras; the typer's audit and verify; poly types and their three readings (tensor, fibered, path), lifting and covariance
---

# the mtron type system

This reference is written for an agent that has to use mtron's types correctly on the first attempt. The theory is
stated in the companion article, [A Hybrid Structural/Nominal Type System](../../../tractatus/type.html). What
follows is the working knowledge: how a type is defined and read, how a value is judged against one, what an algebra
declares and what mtron does with it, and where the common mistakes lie.

Every `mtron_pre` block is evaluated by the docs pipeline, so each transcript is what the VM answers. Two conventions
of the transcripts matter. A filter that refuses its input prints nothing. A result that is itself a type prints
nothing as well, because the pipeline prints results applied and a type is applicable, so the examples ask a type for
its `vid()` or `tid()` instead; a console prints the type itself.

## a type is an obj

Every obj has a type, and a type is itself an obj with four parts: a **tid**, the type it refines; an optional
**predicate**, the test its values pass; an optional **constructor**, the instruction that builds its values; and a
**vid**, the name it is bound to. `::T` is the type token.

```
int::T[?>0][-<|[is(lt(0)) => * -1,_ => _]>>]@natc
│    │ │    │                                 │
│    │ │    │                                 └── vid: the name the type is bound to
│    │ │    └──────────────────────────────────── constructor: builds a value (here, the absolute value)
│    │ └───────────────────────────────────────── predicate: the test a value passes (here, greater than 0)
│    └─────────────────────────────────────────── type token
└──────────────────────────────────────────────── tid: the type refined
```

For a value, the same two uris say something else: its tid is the type that constrains it, and its vid is the
address it is stored at. In `nat::29@/usr/marko/age`, the 29 is a `nat` located at `/usr/marko/age`.

A **base type** is its own tid (`int::T` is `int::T@int`), and nothing in its definition tells it from another base
type but its name. Every other type refines exactly one type, so every type has a single path to the root `#::T`. The
core types fall into these kinds:

| kind      | types                                                          |
|-----------|----------------------------------------------------------------|
| universal | `noobj::T`, `#::T`                                             |
| mono      | `bytes::T`, `bool::T`, `int::T`, `real::T`, `str::T`, `uri::T` |
| poly      | `rel::T`, `lst::T`, `rec::T`                                   |
| call      | `inst::T`, `code::T`                                           |
| error     | `fail::T`, `caught::T`                                         |
| machine   | `monad::T`, `machine::T`                                       |

`#{*}::T` is the universal type: `#` matches any vid and `{*}` any multiplicity, so every value is one. The
instruction sets add their own types (`nat`, `datetime`, the units of time, `json`, ...). Read a stock type's
documentation at its address before you use it:

```mtron
mtron> */m/math/nat?docq
==>docs::[obj=>nat::T,
          desc=>'[structural] a positive integer greater than 0 \(\mathbb{N}...']
```
### names

A type's name is a uri, and the form of the uri decides what kind of name it is:

| name         | what it is                                                                  | example                        |
|--------------|-----------------------------------------------------------------------------|--------------------------------|
| absolute     | a stable address, and the place to declare an algebra                       | `real::T@/farm/grams`          |
| relative     | a one-off type, bound in the current frame                                  | `rec::T[...]@human`            |
| none         | an unnamed refinement, named by its tid                                     | `int::T[?>0]` has vid `/m/int` |
| all capitals | a generic: a type variable a contract binds per call, never a name of yours | the `A` of `reduce?A<=A{*}`    |

Name your own types and variables in lowercase. `A`, `B` and every other relative uri in capitals is read as a
generic, so it names no value.

## defining, reading and redefining a type

A definition is a statement, `tid::T[predicate][constructor][dom-insts]@vid`, in which every part after the tid is
optional. It
prints nothing. Here is a human: an int age, a name of two words, and any number of friends, each a human in turn.

```mtron
mtron> rec::T[?[age=>int::T,name=>str::T[has('[a-z]+\s[a-z]+')],friend=>human{*}::T]]@human
mtron> *human.vid()                [-- human: a relative name, so a one-off type of this frame --]
==>human
mtron> *human.tid()                [-- /m/rec: the type it refines --]
==>/m/rec
```
The third bracket lists instructions declared with this type. An omitted domain takes the type's own name.
For example, `int::T[?>0][][twice?int<=(){mult(2)}]@positive` has a predicate, an empty constructor slot,
and one instruction on `positive`. Importing its instruction set indexes `twice` for ordinary dispatch and
signature lookup. An instruction declared separately in the set's `inst` list keeps its original placement.

The type refers to itself: `friend=>human{*}::T` admits zero or more values of the type being defined. Read back in a
console, `*human` prints the definition with every instruction resolved to its address (`has` becomes `/m/inst/has`),
which is the quickest check that a predicate means what you meant.

**Redefinition.** By default a different definition at a name that already holds a type is refused with a warning,
`unable to redefine human without first performing human -> noobj`, and the first definition stays, because the
values built under it must remain its members. To replace a type, clear its name and define it again, as the
filtering examples below do. Repeating the same declaration is silent. To permit replacement without a warning in
the current machine, use `~::compiler/process/typer/refuse_redefinition -> false`. Set it to `true` to restore the rule.

## how a value meets a type

Three operations put a value through a type. They differ in whether the constructor runs and in what a refusal looks
like:

| operation    | spelling                        | the constructor                                           | a refusal                                           |
|--------------|---------------------------------|-----------------------------------------------------------|-----------------------------------------------------|
| construction | `human::[...]`                  | runs first; the predicate stack type checks what it built | a `fail::` saying what failed, a rec field by field |
| cast         | `x.as(human::T)`                | runs first; the predicate stack type checks what it built | a `fail::`                                          |
| filter       | `x?human::T`, `x.isa(human::T)` | never runs                                                | nothing: the value is dropped                       |

### construction

<div hidden class="expected-failure-2"></div>

```mtron
mtron> human::[name=>'marko']
==>fail::[error at line 1, col 1: obj does not match human::T
     [[name=>'marko']
         X=>
     rec::T[?[age=>int::T,
              name=>str::T[/m/inst/has('[a-z]+\s[a-z]+')],
              friend=>human{*}::T]]@human
     ──────────────────────────────────────────────────────────────────────────
     [[noobj=>[X=>age]]=>[noobj=>[X=>int::T]],
      [name=>[/=>name]]=>['marko'=>[X=>str::T[/m/inst/has('[a-z]+\s[a-z]+')]]],
      [noobj=>[/=>friend]]=>[noobj=>[==>human{*}::T]]]]
     predicate apply failed on execution
   	while constructing: human::[name=>'marko']]
mtron> human::[name=>'lady mam',age=>30]@mam
==>human::[name=>'lady mam',age=>30]@mam
mtron> human::[name=>'dr sir',age=>35,friend=>!*mam]@sir
==>human::[name=>'dr sir',
           age=>35,
           friend=>!*mam]@sir
```
The refusal is a table with one row per field the predicate names: the field's path, the value found there, and the
type it must satisfy, with `X` on each row that fails. `age` is absent (`noobj`) where an `int::T` is required, and
`'marko'` is one word where the name asks for two. `friend` is absent too, which `human{*}::T` admits. A run or a tail
in a pattern (below) has a row for each field it takes, and a field no key takes is marked against the tail: `/` where
its key fits the tail and its value does not, `X` where its key does not.

`@mam` stores the value at the uri `mam`. `friend=>!*mam` stores a **reference** to it, not a copy. The field is
resolved when it is read, so it answers `mam`'s value as it stands at that moment:

```mtron
mtron> *sir>>friend                [-- the reference, resolved: mam's value --]
==>human::[name=>'lady mam',age=>30]
mtron> *sir>>friend.count()        [-- 1 --]
==>1
mtron> *mam>>friend.count()        [-- 0: an absent field is noobj, and noobj counts 0 --]
==>0
mtron> @mam >>= [age=>31]          [-- a birthday, written to mam itself --]
==>human::[age=>31,name=>'lady mam']
mtron> *sir>>friend>>age           [-- 31: the reference reads mam's current value --]
==>31
```
### filtering

Most filtering in mtron is filtering by type. `x?T` passes `x` on when `T` admits it and answers `noobj` when it does
not; `x.isa(T)` is the same instruction. The verdict is the output: an admitted value comes back unchanged, and a
refused one leaves nothing to print.

```mtron
mtron> [a=>b]?human::T                       [-- nothing: no age and no name --]
mtron> [name=>'a b']?human::T                [-- nothing: an age is required --]
mtron> [name=>'a b',age=>-100]?human::T      [-- admitted: an int age and a two-word name --]
==>[name=>'a b',age=>-100]
```
An age of -100 passes because `human` asks only for an `int`. Redefine the age as a `nat`, clearing the name first,
and the same rec is refused:

```mtron
mtron> human -> noobj
mtron> rec::T[?[age=>nat::T,name=>str::T[has('[a-z]+\s[a-z]+')],friend=>human{*}::T]]@human
mtron> [name=>'a b',age=>-100]?human::T      [-- nothing: -100 is no nat --]
mtron> [name=>'a b',age=>100]?human::T       [-- admitted --]
==>[name=>'a b',age=>100]
```
Filters chain, each narrowing what the last admitted. A rec after `?` is a type too: a **pattern**, matched
open-world. It requires the fields it names, each satisfying its value, and it says nothing of the fields it does not
name unless a tail speaks for them (below). A coefficient on a key makes the key optional:

```mtron
mtron> [name=>'a b',age=>150]?human::T?[age=>?<120]   [-- nothing: a human, but not one under 120 --]
mtron> [name=>'a b',age=>150]?human::T?[a=>_]         [-- nothing: the pattern requires a field a --]
mtron> [name=>'a b',age=>150]?human::T?[{?}a=>_]      [-- admitted: {?}a is a field a that may be absent --]
==>[name=>'a b',age=>150]
```
An unbounded span on a key's type makes the key a tail, which speaks for the fields no other key takes:
`{*}uri::T=>int::T` lays a run of slots along them, as a lst lays a span along its indices, so every field no other key
takes must fill one, a uri holding an int. A typed key with a bounded span takes as many fields as its span. The keys
are independent checks, as a refinement's levels are, so one field may satisfy several, and a nested rec judges as its
paths do (`[a=>[b=>1]]` as `[a/b=>1]`), as a space reads them. The span goes in front, as on any type
(`{span}uri{point}::T`), and `{+}uri::T` requires at least one such field:

```mtron
mtron> [name=>'a b',age=>150,height=>180]?[name=>str::T,{*}uri::T=>int::T]   [-- admitted: every other field holds an int --]
==>[name=>'a b',age=>150,height=>180]
mtron> [name=>'a b',age=>150,nick=>'ab']?[name=>str::T,{*}uri::T=>int::T]     [-- nothing: nick holds no int --]
```
Built through a type, the same pattern refuses the field no key takes, and the refusal marks it against the tail:
`nick` is a uri, so its key fits (`/`), but `'ab'` is no int (`X`).

<div hidden class="expected-failure-3"></div>

```mtron
mtron> rec::T[?[name=>str::T,{*}uri::T=>int::T]]@vitals
mtron> vitals::[name=>'a b',age=>150,nick=>'ab']
==>fail::[error at line 1, col 1: obj does not match vitals::T
     [[name=>'a b',age=>150,nick=>'ab']
         X=>
     rec::T[?[name=>str::T,{*}uri::T=>int::T]]@vitals
     ────────────────────────────────────────────────
     [[name=>[==>name]]=>['a b'=>[==>str::T]],
      [age=>[==>{*}uri::T]]=>[150=>[==>int::T]],
      [nick=>[/=>{*}uri::T]]=>['ab'=>[X=>int::T]]]]
     predicate apply failed on execution
   	while constructing: vitals::[name=>'a b',age=>150,nick=>'ab']]
```
On a mono literal, write the filter with a dot. `5.?int::T` filters 5, while the glued `5?int::T` answers nothing.

```mtron
mtron> 5.?int::T                   [-- 5 --]
==>5
mtron> 'a'.?int::T                 [-- nothing --]
mtron> -5.?nat::T                  [-- nothing: nat is int::T[?>=0] --]
```
### the readings of `isa`

`isa` (sugar `?`) takes its argument unevaluated, and the kind of argument decides what is asked of the lhs:

| argument | the lhs passes when                                                         | example                                  |
|----------|-----------------------------------------------------------------------------|------------------------------------------|
| a type   | it is a member of the type                                                  | `3.isa(int::T)`                          |
| a value  | it equals the value; a rec passes when it holds the entries the value names | `3.isa(3)`, `[a=>1,b=>2].?([a=>int::T])` |
| code     | the code answers something on it                                            | `5.?(plus(1))`                           |

```mtron
mtron> 5.?(plus(1))                [-- 5: plus(1) answers 6 on it, so 5 passes --]
==>5
mtron> 5.?(is(gt(9)))              [-- nothing: the code answers nothing on 5 --]
mtron> [a=>1,b=>2].?([a=>int::T])  [-- admitted: the pattern names a, and b is free --]
==>[a=>1,b=>2]
mtron> [a=>1,b=>2].?([c=>int::T])  [-- nothing: there is no c --]
```
So a computed argument is never an equality test. `x.?(f)` asks whether `f` answers on `x`, not whether `x` equals
what `f` computes; compare two computed values with `eq`.

### casting

`.as(T)` gives a value `T`'s name once `T` admits it. A type with a constructor builds from the value first (see
*constructors*), and a unit measures a value of another unit of its scale in its own (`hour::1.5.as(minute::T)` is
`minute::90.0`, see *scales* in the [math instruction set](math-instset-mtron.md)); the predicate stack type checks what
was built. Any other type type checks the value as it is. What admits a value depends on the kind of type it is cast
to.

A **structural** type admits by structure, whatever name the value already carries. A hen whose name has two words
is, by structure, a human:

<div hidden class="expected-failure-5"></div>

```mtron
mtron> rec::T[?[name=>str::T,age=>int::T]]@/farm/hen
mtron> /farm/hen::[name=>'fuzzy feet',age=>2].as(human::T)          [-- renamed: the hen fits human's predicate --]
==>human::[name=>'fuzzy feet',age=>2]
mtron> /farm/hen::[name=>'snowbutt',age=>7].as(human::T)    [-- refused: a one-word name --]
==>fail::[inst apply failure: /farm/hen::[name=>'snowbutt',age=>7] is not a rec::T[?[age=>int::T[/m/inst/is(/m/inst/gte(0))]@nat,name=>str::T[/m/inst/has('[a-z]+\s[a-z]+')],friend=>human{*}::T]]@human [structural] (at /m/inst/as[human]@1)]
```
A **nominal** type admits by name, and by the predicates on its path: a chicken is still a being. An unnamed value of
its base is named when it passes them, and a value named by a type off its path is refused, however well its structure
fits:

<div hidden class="expected-failure-7 expected-failure-9"></div>

```mtron
mtron> rec::T[?[name=>str::T,age=>int::T]]@being
mtron> being::T@farmer
mtron> being::T@chicken
mtron> [name=>'punky',age=>3].as(chicken::T)                        [-- named: an unnamed rec of the base --]
==>chicken::[name=>'punky',age=>3]
mtron> [name=>'punky',age=>'three'].as(chicken::T)          [-- refused: no being, so no chicken --]
==>fail::[inst apply failure: [name=>'punky',age=>'three'] is not a being::T@chicken [nominal] (at /m/inst/as[chicken]@1)]
mtron> farmer::[name=>'marko',age=>29].as(chicken::T)       [-- refused: farmer and chicken are siblings --]
==>fail::[inst apply failure: farmer::[name=>'marko',age=>29] is not a being::T@chicken [nominal] (at /m/inst/as[chicken]@1)]
```
This is the distinction the article draws between experiential knowledge, which a predicate observes, and
authoritative knowledge, which a name declares. Give a type a predicate when its values can be told apart by what they
hold, and a name when they cannot.

## predicates and coefficients

A predicate is an instruction `pred?A{?}<=A()`: it answers its lhs to admit it, and nothing to refuse it. Any
instruction of that shape serves, and mtron has sugar for the common ones:

| predicate          | admits                                                   | example                                              |
|--------------------|----------------------------------------------------------|------------------------------------------------------|
| a rec pattern      | a rec holding each named field, each satisfying its type | `rec::T[?[name=>str::T,age=>int::T]]`                |
| a comparison sugar | a value the comparison admits                            | `int::T[?>0]`, `int::T[?=42]`, `int::T[?<120]`       |
| an instruction     | a value the instruction answers on                       | `int::T[is(gt(0))]`, `str::T[has('[a-z]+\s[a-z]+')]` |
| a chain `p.q`      | a value every link admits (and)                          | `int::T[?>0.?<120]`                                  |
| a branch           | a value some branch admits (or)                          | `int::T[branch(is(lt(0)),is(gt(100)))]`              |

A comparison sugar is `is(…)` around a comparison (`?>0` is `is(gt(0))`), and `?=`, `?!=`, `?>=`, `?<=` and `?~`
follow the same rule (see the [language reference](m-instset-mtron.md), *pattern matching*).

<div hidden class="expected-failure-7"></div>

```mtron
mtron> int::T[branch(is(lt(0)),is(gt(100)))]@outlier
mtron> outlier::150                        [-- admitted by the second branch --]
==>outlier::150
mtron> outlier::-3                         [-- admitted by the first --]
==>outlier::-3
mtron> outlier::50                 [-- neither branch admits it --]
==>fail::[error at line 1, col 1: 50 is not a int::T[/m/inst/branch(/m/inst/is(/m/inst/lt(0)),/m/inst/is(/m/inst/gt(100)))]@outlier
   	while constructing: outlier::50]
```
Keep the branches disjoint. A value that two branches admit is answered twice, and construction refuses that
multiplicity: under `int::T[branch(is(gt(0)),is(gt(100)))]`, 5 constructs and 150 does not.

A type whose tid is a sum of types admits a value one of its terms admits, and where construction is type checked
(`type_pred`), a value built under it is built as the term that holds it, at its own count, so it carries the term's
name and never the sum's. Under `</m/{int,str}>::T@ab`, `ab::1` is `1`, `ab{2}::1` is `int{2}::1` and `ab::'a'` is
`'a'`, `ab::1.5` is refused, and `int::T` is an `ab`; under `<{nat_a,str}>::T@sum_n`, with `int::T@nat_a`,
`sum_n::1` is `nat_a::1`. A value two terms hold is refused as ambiguous. A predicate on the sum holds besides a
term: `</m/{int,real}>::T[?>0]@posnum` admits 5 and not 0. An obj is asked one at
a time, as `isa` asks (`{1,1.3,'a'}.?ab::T` is `{1,'a'}`), while a stream type checked whole is held to the sum as a
bag: `{1,2,3,'abc'}` is a `/m/{{3}int,str}`.

### the predicate stack

A refinement inherits every predicate on its path, and a value must pass each level. An age is a `nat` under 120, so
-21 passes the age's own `?<120`, and `nat`'s `?>=0` beneath it refuses it:

<div hidden class="expected-failure-5 expected-failure-9"></div>

```mtron
mtron> /m/math/nat::T[?<120]@/farm/age
mtron> /farm/age::29                       [-- admitted at both levels --]
==>/farm/age::29
mtron> /farm/age::-21              [-- refused by nat's predicate, not by age's own --]
==>fail::[error at line 1, col 1: -21 is not a nat::T[/m/inst/is(/m/inst/lt(120))]@/farm/age
   	rejected at the nat level of the predicate stack (int::T[/m/inst/is(/m/inst/gte(0))]@nat)
   	while constructing: /farm/age::-21]
mtron> /farm/age::121              [-- refused by age's own --]
==>fail::[error at line 1, col 1: 121 is not a nat::T[/m/inst/is(/m/inst/lt(120))]@/farm/age
   	while constructing: /farm/age::121]
```
### coefficients

A coefficient states a multiplicity, how many values a type stands for. A type with none written is one value.

| coefficient | reads      | range   |
|-------------|------------|---------|
| `{?}`       | maybe      | `{0,1}` |
| `{+}`       | some       | `{1,}`  |
| `{*}`       | maybe some | `{0,}`  |
| `{3}`       | exactly 3  | `{3,3}` |
| `{2,5}`     | a range    | `{2,5}` |
| `{0}`       | none       | `noobj` |

A coefficient is judged wherever one value holds many: the values at a rec field, a key's presence, a poly's position
(see *poly types* below). A filter, though, judges one obj at a time, so a stream of two ints is two ints, not an
`int{2}`:

```mtron
mtron> [tag=>{'brown','speckled'}]?[tag=>str{2}::T]    [-- admitted: two strs at tag --]
==>[tag=>{'brown','speckled'}]
mtron> [tag=>'brown']?[tag=>str{2}::T]                 [-- nothing: one is too few --]
mtron> [=>]?[n=>int{?}::T]                             [-- admitted: an absent field holds zero ints --]
==>[=>]
mtron> [=>]?[n=>int{+}::T]                             [-- nothing: some is at least one --]
mtron> {1,2}.isa(int{2}::T)                            [-- nothing: each int arrives alone --]
```
Coefficients can be negative as well, and they compose under the stream ring's arithmetic; the
[language reference](m-instset-mtron.md) (*coefficients*) covers that algebra.

## refinement, structure and name

A value's `type()` names its declaration. A declaration is itself an instance of `type::T`.
The bracket in `type[int]::T` admits the declaration `int::T` and declarations that refine it.
A fURI bracket cannot nest. For example, `lst[int]::T.type()` answers `type[lst]::T`.
The instruction `parent()` walks one step up the refinement hierarchy.

```mtron
mtron> int::T[?>0]@posint
mtron> posint::T[?>100]@hundreds
mtron> 29.type()                           [-- int::T --]
==>int::T
mtron> int::T.type()                       [-- type[int]::T --]
==>type[int]::T
mtron> hundreds::T.isa(type[int]::T).vid() [-- hundreds --]
==>hundreds
mtron> hundreds::T.parent().vid()           [-- posint --]
==>posint
mtron> hundreds::T.parent().parent().vid()  [-- /m/int --]
==>/m/int
mtron> lcd(posint::T,hundreds::T).vid()    [-- posint: the most specific type both refine --]
==>posint
```
A refinement is **structural** when it has a predicate, and **nominal** when it has neither a predicate nor a
constructor. A type with a constructor and no predicate is neither: it normalizes the values it is given. The kinds
admit differently, at a cast and at an instruction's dom alike, save that a cast to a type with a constructor builds
first and admits what was built (see constructors):

| the type is | it admits                                                                                               |
|-------------|---------------------------------------------------------------------------------------------------------|
| structural  | every value its predicate stack admits, whatever name the value carries                                 |
| nominal     | a value whose type is on its path, or an unnamed value of its base, that passes the predicates above it |
| base        | the values of that base                                                                                 |

## constructors

A constructor is an instruction the type runs on a value to build a member. Construction and a cast both run it
first and then type check what it built; a filter never runs it, so a filter before a cast casts only what already
is one. A value the type already built is not built again, and an operand of a comparison or of arithmetic is never
built: it is taken into the lhs's type as it is ([operands](#operands)).

```mtron
construction and a cast run the constructor; a filter never does
mtron> int::T[?>0][-<|[is(lt(0)) => * -1,_ => _]>>]@natc
mtron> natc::-2                            [-- natc::2: built into a member on the way in --]
==>natc::2
mtron> 2.as(natc::T)                       [-- natc::2 --]
==>natc::2
mtron> -2.as(natc::T)                      [-- natc::2: the cast builds first too --]
==>natc::2
mtron> -2.isa(natc::T)                     [-- nothing: a filter never constructs --]
mtron> {-2,2}.isa(natc::T).as(natc::T)     [-- natc::2: only the value that already is one --]
==>natc::2
mtron> natc::2.gt(-2)                      [-- true: -2 is taken into natc as it is, never built into natc::2 --]
==>true
```
The predicate judges the value the constructor built, never the input, so a constructor cannot build a value out of
its own type. Under `?>10` with a successor constructor, 10 is kept (it builds 11) and 2 is refused (it builds 3),
whether it is constructed or cast:

<div hidden class="expected-failure-5 expected-failure-8"></div>

```mtron
mtron> int::T[?>10][plus(1)]@cnat
mtron> cnat::10                            [-- cnat::11 --]
==>cnat::11
mtron> cnat::2                     [-- refused: 2 builds 3, and 3 is not ?>10 --]
==>fail::[error at line 1, col 1: 3 is not a int::T[/m/inst/is(/m/inst/gt(10))][/m/inst/plus(1)]@cnat
   	while constructing: cnat::2]
mtron> 2.as(cnat::T)               [-- refused: the cast builds 3 as well --]
==>fail::[inst apply failure: cnat::3 is not a int::T[/m/inst/is(/m/inst/gt(10))][/m/inst/plus(1)]@cnat [structural], built from 2 (at /m/inst/as[cnat]@1)]
```
A constructor is a **normalization** when it maps every value to a normal form and leaves a normal form as it is:
`natc` turns a negative into its magnitude and leaves a positive as it is. A unit normalizes likewise, by its scale
rather than a constructor (see *scales* in the [math instruction set](math-instset-mtron.md)): a value of another unit
of the scale is measured in its own.

```mtron
mtron> natc::-2                            [-- natc::2 --]
==>natc::2
mtron> natc::2.as(natc::T)                 [-- natc::2: a normal form is left as it is --]
==>natc::2
mtron> minute::90.0.as(hour::T)            [-- an hour and a half, by the time scale --]
==>hour::1.5
```
## instructions over types

An instruction is typed by a **contract**, `op?rng<=dom(args)`: the type of the obj it applies to (`dom`), the type
of what it answers (`rng`), and the types of its arguments. A dom or rng left unstated is `#`, one obj of any type.
Read an instruction's contract and documentation before you call it:

```mtron
mtron> *reduce?docq
==>docs::[obj=>reduce?A<=A{*}(#{?}::T){<j>},
          dom=>'any objs',
          rng=>'the result of applying the arg inst to each obj',
          args=>['the inst to apply to each obj'],
          desc=>'a reduce function \(f(X) \mapsto x\)']
```
`reduce?A<=A{*}(#{?}::T)` reads: from maybe some of a type `A`, one `A`. `A` is a **generic**, bound per call to the
type of what arrives, and the `{*}` on the dom is a barrier that gathers the stream before the instruction runs. A
contract that states a one-obj form over such a dom is no barrier: rec's `plus?rec<=rec{*}` takes each rec whole, its
count with it.

A side of a contract may be a coefficient alone: the unstated `#` in that amount. `?<={*}` is a barrier on any type,
`?<={2,3}` takes two or three, and `{0}` is the zero type, so `?{0}<=str` is a terminal and `?int{*}<={0}` an
initial. With no `<=`, a coefficient alone is the dom, so `inst?{*}(…)` is a barrier and nothing more:

```mtron
mtron> {1,2,3}.inst(){ count() }            [-- {3}1  (an unstated dom meets each member) --]
==>{3}1
mtron> {1,2,3}.inst?<={*}(){ count() }      [-- 3     (a barrier: the body meets the whole stream) --]
==>3
mtron> {1,2,3}.inst?{*}(){ count() }        [-- 3     (a coefficient alone is the dom) --]
==>3
```
A range may also be **computed**: a `${...}` template written where the range is, or where an argument's type is, is
evaluated as the call binds. It reads the call as written, with the names the instruction's body reads it by, `*0`
the first argument, `*args` all of them, `*lhs` what it takes, so an argument that is itself a call is not run, and
names no type. Its value names the range's type: a type, a name declared as a type in a namespace that encloses the
lhs's type (the deepest one: `str` at an `int` is `/m/str`), or several, their sum. A template that reads anything but
its call, calls an instruction that is not pure, or names no declared type, types `#`. The range it computes is the
call's, as a stated one is, and the typer's range check, where it is on, holds the call to it. A graph's `outE` is
`outE?${*args}{*}<=rec(uri{*}::T)`, so the compiler knows `outE(knows)` hands on the `knows` edges the vertex's schema
declares:

```mtron
mtron> named -> |inst?${*0}<=int(uri::T){ plus(0) }
==>inst?${*0}<=int(uri::T){plus(0)}
mtron> 5.named(int)                         [-- 5 --]
==>5
mtron> 5.named(int).explain()>>format       [-- named's rng is int, the type its argument names --]
==>"""
    op     dom          rng     args   f    desc     c_dom  c_rng  c_out 
    start  noobj{0}::T  int::T  [5]    <j>  initial  {0}    {1}    {1}   
    inst   int::T       int::T  [int]  <m>  mapper   {1}    {1}    {1}   
   
    5.named(int) = 5.inst(int)
   """
```
An instruction you declare on your own type dispatches by that type's admission rule. `elder` is declared on
`/farm/hen`, which is structural, so any rec that fits a hen runs it, a human included. `heavy` is declared on
`/farm/grams`, which is nominal, so an unnamed real runs it and a minute does not:

<div hidden class="expected-failure-17"></div>

```mtron
mtron> elder -> |inst?bool<=/farm/hen(){ >>age.gt(5) }
==>inst?bool<=/farm/hen(){rshift(age).gt(5)}
mtron> /farm/hen::[name=>'snowbutt',age=>7].elder()        [-- true --]
==>true
mtron> [name=>'punky',age=>3].elder()                      [-- false: an unnamed rec that fits a hen --]
==>false
mtron> human::[name=>'lady mam',age=>30].elder()           [-- true: by structure, a human is a hen --]
==>true
mtron> real::T@/farm/grams
mtron> heavy -> |inst?bool<=/farm/grams(){ gt(60.0) }
==>inst?bool<=/farm/grams(){gt(60.0)}
mtron> /farm/grams::61.5.heavy()                           [-- true --]
==>true
mtron> 61.5.heavy()                                        [-- true: an unnamed real of grams' base --]
==>true
mtron> minute::90.0.heavy()                        [-- no heavy for a minute: grams is nominal --]
==>fail::[unable to locate inst-f minute::T => heavy()@<1>]
```
Resolution walks a type's path, as admission does: `*plus?nat<=nat` answers int's `plus`, and the value it computes
is then judged against `nat`. A refinement therefore runs its ancestors' instructions without declaring them, and
learns at run time whether a result has left it.

The compiler types each step of a chain from the step before. A read of an address whose value it cannot know, such
as a peer's or a space's wildcard, answers `#{*}`, and the step after it may then bind the wrong overload. State the
types where that information is lost (`*//0/data/+.sum?rec<=rec{*}()`), and every step after it binds the rec
overloads.

### operands

The comparisons, `eq` and `neq`, and `gt`, `gte`, `lt` and `lte` on int, real and str, and real's `plus`, `minus`,
`mult` and `div` declare the `align` law: an argument declared with the instruction's domain is taken into the lhs's
type as the call binds it. The lhs has precedence on the type, as an expression is written from its lhs: a stream of
grams plus `2.0` adds two grams, and nobody writes `plus(/farm/grams::2.0)`. So a relation and a mutation are the lhs's.
An operand whose type refines the lhs's or is refined by it, or a bare value of the lhs's base, is taken in as it is: no
constructor runs and no predicate is asked, and an operation's result is type checked, as any result is. An operand in
another unit of the lhs's scale is measured in the lhs's unit, and two other types of one carrier meet where one value
is a member of the other's type. Operands that do not meet are apart: `eq` and `neq` compare them as written, an order
relation returns false, and an operation fails. The law is read where Java builds an instruction; an instruction
declared with an mtron body is handed its arguments as written.

<div hidden class="expected-failure-10 expected-failure-20"></div>

```mtron
an operand is taken into the lhs's type: the lhs has precedence
mtron> -2.lt(natc::2)                       [-- true: natc::2 is taken into int --]
==>true
mtron> /farm/grams::61.5 + 2.0              [-- /farm/grams::63.5 --]
==>/farm/grams::63.5
mtron> real::T[?>0.0]@/farm/kg
mtron> /farm/kg::3.0 + -2.0                 [-- /farm/kg::1.0: -2.0 is taken in as it is --]
==>/farm/kg::1.0
mtron> /farm/kg::3.0 + -5.0         [-- -2.0 is no kg: the result is type checked --]
==>fail::[inst apply failure: -2.0 is not a real::T[/m/inst/is(/m/inst/gt(0.0))]@/farm/kg (at /m/inst/plus[/m/real]@1)]
mtron> hour::1.0 + minute::30.0             [-- hour::1.5: the minutes are measured in hours --]
==>hour::1.5
mtron> minute::30.0 + hour::1.0             [-- minute::90.0 --]
==>minute::90.0
mtron> hour::1.0.gt(meter::1.0)             [-- false: a time and a length are apart --]
==>false
mtron> hour::1.0.neq(meter::1.0)            [-- true --]
==>true
mtron> hour::1.0 + meter::1.0       [-- an operation on apart operands fails --]
==>fail::[hour::1.0 and meter::1.0 never meet: they share no scale]
```
## algebras

The values of a type come with operations, and a type's **algebra** states which of those operations form which
structures. A type declares its algebra once, at its address, in its `?decq`:

```mtron
mtron> */m/math/nat?decq
==>decs::[obj=>nat::T,
          theory=>[
           rig=>rig_theory::[
            add=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,
            mul=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,
            zero=>0,
            one=>1],
           add_monoid=>monoid_theory::[
            op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,
            id=>0],
           mul_monoid=>monoid_theory::[
            op=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,
            id=>1],
           poset=>poset_theory::[order=>id()]]]
```
A declaration is a `decs::[obj=>…, theory=>[…]]`: the type it is about, and a rec of **theory instances**, each keyed
by its form. `nat` models a `rig` (a ring without additive inverses: counts add and multiply, and never go negative),
the additive and multiplicative monoids within it, and a `poset`. Each instance fills its theory's roles. An operation
role holds a reference to the live contract (`add=>!*</m/inst/plus?rng=/m/int&dom=/m/int>`), an element role holds the
element (`zero=>0`), and the `poset` role `order` holds the projection that values are compared by (`id()`, the value
itself).

The theories are mtron's own types under `/m/theory`: `ring_theory`, `field_theory`, `rig_theory`, `group_theory`,
`monoid_theory`, `commutative_monoid_theory`, `boolean_theory`, `lattice_theory`, `semilattice_theory`,
`near_ring_theory`, `poset_theory`, the graph theories over two sorts, vertices and edges,
`graph_theory` with its incidence and adjacency roles, every edge joining two vertices, `directed_graph_theory` (one
tail and one head per edge), `directed_labeled_graph_theory` (one label per edge, of a third sort)
and `boolean_graph_theory` (at most one edge per ordered vertex pair), `tensor_theory` (a refinement of `rig_theory`
whose walks keep their paths),
`polynomial_theory` (a refinement of `ring_theory` whose summands are orthogonal: `expand` multiplies a polynomial out
into its monomials and `factor`, its inverse, gathers them back, the `split` and `merge` instructions, for uri, rel and
rec), `action_theory`
(two-sorted: scalars with a sum of their own acting on a carrier, as a semiring acts on a semimodule, uri's masks on
its data), `right_monoid_action_theory` (a monoid acting on a set by successive applications),
and its refinement `monoid_action_theory` (a monoid acting by additive maps, as integers rotate uri data).
Their roles and laws are tabled in the [category graph](cat-instset-mtron.md) (*the algebraic theories*). A theory with
several operations is keyed by its own name (`ring`), a theory with one by the family its operation binds (`add_monoid`
for `plus`, `mul_group` for `mult`), a graph theory by `graph`, the tensor theory by `tensor`, the polynomial theory by
`polynomial`, the action theory by
`action`, a right monoid action by `right_monoid_action` (carrier and scalar, respectively `int::T` and `int::T` for
translation, `int{*}::T` and `nat::T` for forward skips on integer streams), uri rotation and derivative by `monoid_action_a` and `monoid_action_b`, uri concatenation and link by
`ring_theory_a` and `ring_theory_b`, and a second structure over one sum by its operation's family and
its theory's name (`shuffle_ring`, `shuffle_commutative_monoid`), but the Hadamard product of lsts, rels, uris and recs
(`hmult`, `=o=`) by the product's name (`hadamard_ring`, `hadamard_commutative_monoid`). A declaration keyed by anything
else is refused.

Reading `*monoid_theory` shows its `rule` record. The `unit` entry holds two mtron code objects,
`*$a.$op(*$id).eq(*$a)` and `*$id.$op(*$a).eq(*$a)`. Each returns a boolean for the sample bound to `$a`.
The selected monoid instance supplies the instruction bound to `$op` and the value bound to `$id`.

Verify a selected instance by passing the named lists `carrier` and `sample`. Each carrier has one nonempty sample pool
at the same index.
For example, `*int?decq.>>theory/mul_monoid.verify(carrier=>[int::T],sample=>[[2,3]])` returns `true`.
Each stored motif runs over all assignments of its sample slots, including repeated values.
A single-sort theory defaults to `[[A,a,b,c]]`. A theory can declare `sort=>[[A,a,b,c],[S,s,t]]`
to bind `$A` and `$S` to the two carrier types and draw each named sample from its corresponding pool.
For example, `carrier=>[int::T,real::T],sample=>[[1,2],[2.3]]` supplies two integers and one real.
The magma closure rule gathers the operation's whole result and tests it against the declared carrier.
For `int::T` that requires one integer. For `rel{*}::T` the empty bag and a bag containing multiple arrows both satisfy
closure.

A counterexample returns `false`. A sample outside the carrier, a missing witness, or a theory without
stored rules returns `fail::`. A graph theory's sorts are its carriers, `sort=>[[V,va,vb],[E,ea]]`, its vertices and its
edges, and a labeled graph's labels a third, `[L,l]`, so each sort has its own sample pool.

A declaration is not documentation, and mtron acts on it:

| what mtron does | what it reads                           | example                                                        |
|-----------------|-----------------------------------------|----------------------------------------------------------------|
| identities      | the monoid ids, the ring's zero and one | `zero()`, `one()`                                              |
| comparison      | the poset's projection                  | `gt`, `gte`, `lt`, `lte`, `order()`, `kmerge`, `sup`, `inf`    |
| rewriting       | every instance                          | `x + 0` and `x + 3 - 3` compile to `x` (see *rewrites*)        |
| verification    | the laws you name                       | `~::compiler/process/typer/verify(T,[laws])` (see *the typer*) |

### inheritance

A type that declares nothing has the algebra on its path. Its `?decq` answers the first declaration on the way to the
root, unchanged, so the declaration's `obj` names the type that made it. Grams are reals, and they compute as reals do:

```mtron
mtron> */farm/grams?decq.eq(*/m/real?decq)                 [-- true: grams declares nothing --]
==>true
mtron> {/farm/grams::61.5,/farm/grams::57.25}.order()      [-- by real's order, the lighter egg first --]
==>[/farm/grams::57.25,/farm/grams::61.5]
mtron> /farm/grams::61.5 + /farm/grams::57.25              [-- by real's plus --]
==>/farm/grams::118.75
mtron> /farm/grams::57.25.zero()                           [-- real's additive identity --]
==>0.0
```
The walk passes predicates, so a structural type inherits too. How far the inherited algebra holds depends on what
the refinement does:

| refined by        | its values are | the parent's algebra holds                                                                                |
|-------------------|----------------|-----------------------------------------------------------------------------------------------------------|
| nothing (nominal) | the same set   | exactly                                                                                                   |
| a predicate       | a subset       | for the operations the subset is closed under; any other is partial, and its result is judged at run time |
| a constructor     | normal forms   | for the operations normalizing respects, $c(a \oplus b) = c(c(a) \oplus c(b))$                            |

An age is a `nat` under 120. It sorts by nat's order, and its `plus` can leave it:

<div hidden class="expected-failure-4"></div>

```mtron
mtron> {/farm/age::29,/farm/age::7}.order()                [-- by nat's order --]
==>[/farm/age::7,/farm/age::29]
mtron> /farm/age::100 + 30                         [-- 130 is no age: the result is judged against the type --]
==>fail::[inst apply failure: 130 is not a nat::T[/m/inst/is(/m/inst/lt(120))]@/farm/age (at /m/inst/plus[/m/int]@1)]
```
A **one-off type**, bound by a relative name, inherits the same way: its `order()`, its rewrites and its audit read
its parent's declaration. Its own `?decq` cannot be read, though, because the frame answers a relative name with its
binding, so `*grams?decq` is the type `grams` itself. Declare an algebra worth keeping at an absolute address. An
unnamed refinement is named by its tid, so `int::T[?>0]` reads `int`'s declaration as `int` does.

### declaring an algebra

Declare an algebra when the inherited one is wrong for the type. Eggs are counted: they add and multiply and are never
negative, a rig, as `nat` is. A type refining `nat` would inherit that rig, while a type refining `int` inherits int's
ring and must state its own:

```mtron
mtron> int::T[?>=0]@/farm/eggs
mtron> /farm/eggs?decq -> decs::[obj=>/farm/eggs::T,theory=>[rig=>rig_theory::[add=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,mul=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,zero=>0,one=>1],add_monoid=>monoid_theory::[op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,id=>0],mul_monoid=>monoid_theory::[op=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,id=>1],poset=>poset_theory::[order=>id()]]]
==>decs::[obj=>/farm/eggs::T,
          theory=>[
           rig=>rig_theory::[
            add=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,
            mul=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,
            zero=>0,
            one=>1],
           add_monoid=>monoid_theory::[
            op=>!*</m/inst/plus?rng=/m/int&dom=/m/int>,
            id=>0],
           mul_monoid=>monoid_theory::[
            op=>!*</m/inst/mult?rng=/m/int&dom=/m/int>,
            id=>1],
           poset=>poset_theory::[order=>id()]]]
mtron> ~::compiler/process/typer/audit(/farm/eggs::T)>>theory       [-- the declaration replaced int's ring --]
==>[rig,add_monoid,mul_monoid,poset]
```
A declaration's facets are inherited one by one. A facet the type declares replaces the inherited one whole and does not
merge with it, and each facet it does not declare is read from the first declaration on its path that states it. The
`obj` names the type whose algebra the declaration carries. A millisecond declares its scale (see *scales* in the
[math instruction set](math-instset-mtron.md)) and computes by real's algebra:

```mtron
mtron> */m/math/time/millis?decq.>>scale                  [-- its own --]
==>[/m/math/time=>[factor=>1000000.0]]
mtron> */m/math/time/millis?decq.>>obj                    [-- real::T: the theory it reads is real's --]
==>real::T
```
Writing back what a type reads stores nothing, and the type keeps following its path. A read written back with a facet
changed stores that facet beside the type's own, never a copy of what the type inherits.

### ordering a type by a projection

A rec type has no order until it declares one, and the `poset`'s projection says what to compare. Hens compare by
age:

<div hidden class="expected-failure-2"></div>

```mtron
mtron> {/farm/hen::[name=>'punky',age=>3],/farm/hen::[name=>'snowbutt',age=>7]}.order()   [-- a hen declares no order --]
==>fail::[inst apply failure: rec::T[?[name=>str::T,age=>int::T]]@/farm/hen declares no order (at /m/inst/order[#{@1)]
mtron> /farm/hen?decq -> decs::[obj=>/farm/hen::T,theory=>[poset=>poset_theory::[order=>>>age]]]
==>decs::[obj=>/farm/hen::T,
          theory=>[poset=>poset_theory::[order=>rshift(age)]]]
mtron> {/farm/hen::[name=>'punky',age=>3],/farm/hen::[name=>'snowbutt',age=>7],/farm/hen::[name=>'fuzzy feet',age=>2]}.order()
==>[/farm/hen::[name=>'fuzzy feet',age=>2],
    /farm/hen::[name=>'punky',age=>3],
    /farm/hen::[name=>'snowbutt',age=>7]]
mtron> /farm/hen::[name=>'punky',age=>3].lt(/farm/hen::[name=>'snowbutt',age=>7])      [-- true --]
==>true
```
The projection is code that the comparator applies to each value (`>>age` is stored as `rshift(age)`), so write it
unblocked. A blocked `|>>age` would hand the comparator the code itself, which nothing can compare.

### order across types

Two types of one carrier meet in one: hours and minutes both refine `real`, so a sort takes one value of a pair into the
other's type before it compares them, as `gt` and its kin take their operand into the lhs's type
([operands](#operands)), and keeps the values as written. Hours and minutes are units of one scale, so 90 minutes is
measured as an hour and a half. A pair meets in the type whose path sorts first, else in the other's. Units of two
scales, and two carriers, share no order:

<div hidden class="expected-failure-6 expected-failure-8"></div>

```mtron
mtron> {hour::26.0,minute::90.0}.order()                   [-- [minute::90.0,hour::26.0]: 90 minutes is an hour and a half --]
==>[minute::90.0,hour::26.0]
mtron> hour::26.0.gt(minute::90.0)                         [-- true: 26 hours is more than 90 minutes --]
==>true
mtron> {hour::1.0,meter::1.0}.order()                                    [-- a time and a length share no order --]
==>fail::[inst apply failure: metric::T@meter and time::T@hour share no order (at /m/inst/order[#{@1)]
mtron> {datetime::<//2026.12:2/8/00/00/000?tz=+0000>,'punky'}.order()   [-- a datetime and a str share no order --]
==>fail::[inst apply failure: str::T and uri::T[/m/inst/pred?#{?}<=(<#{*}>::T)]@datetime share no order (at /m/inst/order[#{@1)]
```
Which casts exist between two types, and the families they form, is read from the as-graph in the
[category graph](cat-instset-mtron.md).

## rewrites

The rewriter is the compiler stage that rewrites a chain before it runs, and most of its rules are declared laws read
as equations. A monoid's unit drops out ($\mathrm{op}(\mathrm{id}) \leadsto \varepsilon$), a group's inverse pair
cancels ($\mathrm{op}(a) \cdot \mathrm{op}(\mathrm{inv}(a)) \leadsto \varepsilon$), an involution cancels its square,
and an
idempotent operation absorbs its repeat. `explain()>>format` prints the compiled chain, so a rewrite shows as an
instruction that is no longer there:

```mtron
mtron> 5.plus(0).explain()>>format                         [-- the start alone: plus(0) is int's additive unit --]
==>"""
    op     dom          rng     args  f    desc     c_dom  c_rng  c_out 
    start  noobj{0}::T  int::T  [5]   <j>  initial  {0}    {1}    {1}   
   """
mtron> /farm/age::29.plus(3).minus(3).explain()>>format    [-- the start alone: the pair cancelled --]
==>"""
    op     dom          rng           args             f    desc     c_dom  c_rng  c_out 
    start  noobj{0}::T  /farm/age::T  [/farm/age::29]  <j>  initial  {0}    {1}    {1}   
   """
```
A rule fires where the contract a call dispatches to declares the law. An age's algebra is nat's rig, which has no
additive inverse, but an age's `plus` and `minus` dispatch to int's, and int's `add_group` licenses the cancellation.
A rewrite runs at compile time, before any value is judged, so it can remove a step whose result would have left the
type:

<div hidden class="expected-failure-2"></div>

```mtron
mtron> /farm/age::118.plus(3)                      [-- 121 is no age --]
==>fail::[inst apply failure: 121 is not a nat::T[/m/inst/is(/m/inst/lt(120))]@/farm/age (at /m/inst/plus[/m/int]@1)]
mtron> /farm/age::118.plus(3).minus(3)                     [-- 118: the pair was rewritten away, so 121 never arose --]
==>/farm/age::118
```
The rewrite pool is `~::instset/rewrite`, one rule per entry, and a rule is switched off for a machine by writing its
inactive shadow there. Do it in a frame of your own, as here; `pop()` returns to the machine you came from, where the
rule still runs.

<div hidden class="expected-failure-5"></div>

```mtron
mtron> push(~::sandbox::)
mtron> *~::instset/rewrite/inverse_cancellation.inactive().to(~::instset/rewrite/inverse_cancellation)
==>inverse_cancellation?code{?}<=code([inactive=>inverse_cancellation?code{?}<=code(){<j>}]){<j>}
mtron> /farm/age::118.plus(3).minus(3)             [-- without the rule, the chain runs as written --]
==>fail::[inst apply failure: 121 is not a nat::T[/m/inst/is(/m/inst/lt(120))]@/farm/age (at /m/inst/plus[/m/int]@1)]
mtron> pop()
```
The full rule table is in the [category graph](cat-instset-mtron.md) (*the declared rewrites*), with the process laws
an instruction can declare beside itself (`involution`, `idempotent`, `absorbing`, `monoidic`, `poset`, ...), the
derivations that `derivation_contraction` reads, and the rewrites that distribute a fold across peers.

## auditing a type and verifying its theories

The typer's `audit(T)` reports where `T`'s algebra comes from:

```mtron
mtron> ~::compiler/process/typer/audit(/farm/grams::T)
==>[type=>/farm/grams::T,
    obj=>real::T,
    theory=>[
     field,
     ring,
     add_group,
     mul_group,
     add_monoid,
     mul_monoid,
     poset],
    structural=>false,
    order=>true]
mtron> ~::compiler/process/typer/audit(/farm/age::T)>>structural     [-- true: a predicate stands between age and nat's declaration --]
==>true
```
| key          | answers                                                                                                                                  |
|--------------|------------------------------------------------------------------------------------------------------------------------------------------|
| `type`       | the type audited                                                                                                                         |
| `obj`        | the type whose declaration `T` reads: `T` itself, an ancestor, or `noobj` when nothing on its path declares one                          |
| `theory`     | the names of that declaration's instances                                                                                                |
| `structural` | whether a predicate stands between `T` and that declaration, so that `T`'s operations can leave it while the rewrites still use its laws |
| `order`      | whether `T` has an order slot, the projection the comparator reads                                                                       |

Select an instance from the declaration to verify its rules. For integers, multiplying by one preserves each sample.
A commutative monoid declaration for string concatenation fails on the pair `'a'`, `'b'`.

```mtron
mtron> *int?decq.>>theory/mul_monoid.verify(carrier=>[int::T],sample=>[[2,3]])
==>true
mtron> commutative_monoid_theory::[op=>!*</m/inst/plus?rng=/m/str&dom=/m/str>,id=>''].verify(carrier=>[str::T],sample=>[['a','b']])
==>false
```
## poly types: three readings of the bracket

A type's bracket — the `[...]` after its name — has exactly one meaning per base type. The general category is **poly
types**; `lst`, `rec` and `rel` are its *readings*, not three words for the same construct.

### the three readings

| construct    | name         | poly denotes                                                                                       | verb     |
|--------------|--------------|----------------------------------------------------------------------------------------------------|----------|
| `lst[A,B]`   | TENSOR TYPE  | the position types — the coordinates of an A × B (rank = bracket length, extent = the coefficient) | CONTAINS |
| `rec[F1,F2]` | FIBERED TYPE | the FIBERS (named, distinct objects)                                                               | EXPOSES  |
| `rel[A,B,C]` | PATH TYPE    | the vertices of the right-nested chain `A => (B => C)`                                             | CHAINS   |

**graded** says something about rank × extent — how many coordinates, and how far each one runs. It is a property of a
tensor, never a synonym for *poly*.

### content vs object: why the readings do not collapse

The reading decides what the bracket's entries *are*, and that decides what a call does to the value.

**A tensor's positions are the object's content.** `lst[int]` is a list whose positions hold ints — it is not an
`int`. Position is the coordinate, so the type speaks about the value's own contents, one entry per position, and its
entries are not separate objects a call can reach: `[29,'94103']` satisfies `lst[age,zipcode]::T` (position 0 is an
age, position 1 a zipcode) and fails `lst[zipcode,age]::T`, where the coordinates are swapped.
Two consequences, and they are the same consequence twice: there is no lifting *into* a tensor's positions (`lst[int]`
hands a call no second candidate), and a tensor's entries name no other type (`lst[int]` is never an `int` — a list of
ints is not an int). A bracket's types are written the way values are, `{mass}type{span}`: `{4}int` is ONE position
holding four ints, and `int{4}` a run of four positions, the same as `lst[int,int,int,int]`. Mass never spreads over
extent, so `[{4}1]` satisfies `lst[{4}int]` and `[1,2,3,4]` satisfies `lst[int{4}]`, never the other way round. A lst
tested against a lst *value* reads index by index too: a point there is mass at its index, and a token's span lays
indices, since a token has no axis of its own. A value's does (`[3{2}]` is `[3,3]`), and a type's does (`[{2}int::T]` is
`[int::T,int::T]`, a type obj writing `{span}type{point}`). An instruction's axis is code, so its
span is its own power wherever it is written (`[{2}plus(1)]` is `[plus(1).plus(1)]`, one slot, and `1-<[{2}plus(1)]`
is `[3]`), and the lst's own span lays slots (`1-<[plus(1)]{2}` is `[2,2]`). So `[{2}3]` is an
`[int{2}::T]` while `[3{2}]` is not, and a range such as `[str::T,{?}int::T]` stays a run, read as `lst[str,int{?}]`
is. An argument list is an axis too, so `1?{4}int::T` is `1.isa(int::T,int::T,int::T,int::T)`, which isa reads as
`1.isa(int::T)`. With no axis a span is a power of the obj: `1.{2}plus(1)` is `1.plus(1).plus(1)`, a branch's terms
keep their spans, and `{4}int::T` is `int::T.int::T.int::T.int::T`, which is `int::T`.

**A fibered type's entries are distinct objects.** `person[role]`, its role a ninja, is a person *and* a ninja; the
ninja is not the bundle's content but an object the bundle exposes. So a value of that type is acceptable where
`ninja::T` is expected (its base or any fiber — see *acceptance and covariance*), and an instruction declared on `ninja`
applies to the fiber's value as if it had been declared top-level.

### a bracket entry's coefficient: the multiplicity of the value AT that position or vertex, or a run of positions

<!-- cast: mini-tensors title="tensors: rank and magnitude lst with coefficient polynomials" speed_rates="0.5,1,1.5,2" speed_default="1" place="both" -->

A bracket entry is a *position* (a tensor position, a path vertex). A bracket holds uris, so it writes its types the
way values are written, `{mass}type{span}`: **its prefix coefficient is the multiplicity of the value at that
position**, and its suffix a run of positions. `lst[{2}int,str]` is a two-position list whose FIRST position holds two
ints, and `lst[int{2},str]` a three-position list; `rel[int,{2}person]` is a two-vertex chain whose SECOND vertex holds
two people (`1=>{bob,marko}`, two people at that vertex), and `rel[int,person{2}]` a three-vertex chain,
`int=>person=>person`. Mass never spreads over extent, so `[1,2,'a']` is a `lst[int{2},str]` and `[{1,2},'a']` a
`lst[{2}int,str]`:

<div hidden class="expected-failure-13 expected-failure-22 expected-failure-31"></div>

```mtron
a bracket entry's prefix coefficient is the multiplicity of the value AT that position / vertex
mtron> wayfarer -> rec::T@wayfarer
==>rec::T@wayfarer
mtron> lst[{2}int,str]::[{1,2},'a']              [-- position 0 holds two ints: one position, mass two --]
==>lst[{2}int,str]::[{1,2},'a']
mtron> lst[int{2},str]::[1,2,'a']                [-- int{2} is a run: two int positions, then a str --]
==>lst[int{2},str]::[1,2,'a']
mtron> rel[int,{2}wayfarer]::(1=>{wayfarer::[name=>'bob'],wayfarer::[name=>'marko']})   [-- the second vertex holds two wayfarers --]
==>rel[int,{2}wayfarer]::(1=>{wayfarer::[name=>'bob'],wayfarer::[name=>'marko']})
mtron> rel[int,wayfarer{2}]::(1=>(wayfarer::[name=>'bob']=>wayfarer::[name=>'marko']))   [-- wayfarer{2} is a run: two wayfarer vertices --]
==>rel[int,wayfarer{2}]::(1=>(wayfarer::[name=>'bob']=>wayfarer::[name=>'marko']))
mtron> lst[{2}int,str]::[1,'a']          [-- one int is an int{1}: too few for a position holding two --]
==>fail::[error at line 1, col 1: obj does not match /m/lst[{2}/m/int,/m/str]::T
     [[1,'a']
         X=>
     lst[{2}int,str]::T
     ──────────────────
     [[X=>1],[==>'a']]]
     predicate apply failed on poly
   	while parsing: lst[{2}int,str]::[1,'a']]
mtron> lst[int{2},str]::[{1,2},'a']      [-- two ints at one position are no run of two positions --]
==>fail::[error at line 1, col 1: obj does not match /m/lst[/m/int{2},/m/str]::T
     [[{1,2},'a']
         X=>
     lst[int{2},str]::T
     ─────────────────────
     [[X=>{1,2}],[==>'a']]]
     predicate apply failed on poly
   	while parsing: lst[int{2},str]::[{1,2},'a']]
mtron> rel[int,{2}wayfarer]::(1=>wayfarer::[name=>'bob'])   [-- one wayfarer is too few for a vertex holding two --]
==>fail::[error at line 1, col 1: obj does not match /m/rel[/m/int,{2}wayfarer]::T
     [1=>wayfarer::[name=>'bob']
         X=>
     rel[int,{2}wayfarer]::T
     ─────────────────────────────────────
     [[==>1],[X=>wayfarer::[name=>'bob']]]]
     predicate apply failed on poly
   	while parsing: rel[int,{2}wayfarer]::(1=>wayfarer::[name=>'bob'])]
```
The coefficient forms say how many values that position admits, exactly as they do anywhere else in a type:

| entry        | value at that position                                   |
|--------------|----------------------------------------------------------|
| `T` / `{1}T` | exactly one                                              |
| `{n}T`       | exactly n (`lst[{2}int,str]` ⇒ `[{1,2},'a']`)            |
| `{n,m}T`     | an inclusive range — n, …, m                             |
| `{+}T`       | at least one, so the position is REQUIRED                |
| `{?}T`       | zero or one — ABSENT, or one that is still its type      |
| `{*}T`       | zero or more — absent is legal, and so is a multiplicity |

**Absence** is the zero end of the range, and it reads differently in the two readings. In a tensor the value is a
list, so a zero-admitting TRAILING position is one the shorter list does not fill — `lst[str,{?}int]` accepts `['a']`.
In
a path the value is a chain, so a zero-admitting VERTEX is one the chain omits — `rel[int,{?}wayfarer,str]` accepts
`1=>'tally'` (the middle vertex skipped) while `rel[int,{+}wayfarer,str]` does not. A present value must still be the
entry's type at both: `{?}` is zero-or-one, not "anything when present".

**Sequences within a choice.** In a list or relation bracket, `{A,B;C}` matches either
one `A` or a `B` followed by a `C`. A span after the branch repeats the whole choice.
For example, `lst[{int;str}{+}|]` requires one or more integer–string pairs.
In `rel[int,{str,real;bool},uri]` either path ends at a URI.

**A bracket entry's SUFFIX coefficient is its span: how many positions in a row.** An entry is `{mass}type{span}`, so
`lst[int{4}]` is four int positions, `lst[{2}int{3}]` three positions that each hold two ints, and
`lst[int{?},str{2}]` an optional int then two strs. Runs add up along the list: `lst[int{2},int,int]` is
`lst[int{4}]`. A ranged span takes any count in its interval, and an unbounded span on the LAST entry claims the rest of the
list. `lst[int{*}]` holds only ints. The closer `|]` adds a tail of positions that hold nothing. Thus
`lst[int{2}|]` expands to `lst[int{2},{0}#{*}]` and requires exactly two ints. A
type obj keeps the type convention in its one id — `{2}int{3}::T` has tid `{2}/m/int{3}` — and its coefficient stays
the point. A path's suffix lengthens the chain the same way: `rel[int,person{2}]` is `int=>person=>person`. A
NEGATIVE (anti) coefficient is not a multiplicity at all, so a path reports it as not yet matched rather than judging
it.

### declaring a fibered type vs instantiating one

Three words, used consistently from here on:

- **bundle** — a value of a *fibered type*: the outer `rec::T` (`person[role]::[…]`).
- **fiber** — a particular field of that `rec::T` that its bracket LIFTS: the key/value becomes a virtual sibling of
  the rec's other fields, so an instruction can reach it as if it stood alone (`role` holding the ninja).
- **field** — any `key=>value` pair of a `rec::T`. Every fiber is a field; most fields are not fibers.

A fibered type is denoted twice, and both brackets name slots, never types (Marko, 2026-12-15: "a type definition
specifies which slots of a rec can be fibers. value creation specifies which slots will be fibered"):

```
rec[role,position]::T[?[name=>str::T, role=>ninja::T, position=>position::T]]@person
    ^^^^^^^^^^^^^^ the DECLARATION's bracket names the slots that MAY be fibers

person[role]::[...]
       ^^^^ the VALUE's bracket names the slots that ARE
```

- the DECLARATION's bracket names the slots its values may fiber, and its shape types them (`role=>ninja::T`);
- the VALUE's bracket names the slots it fibers: `person[role]` the role, `person[,]` none, and a person written
  without a bracket every slot its declaration names. Retyping switches them: `*marko.as(person[position]::T)`.

A fiber's type is the one the declaration's shape gives its slot. A slot the shape types loosely (`rec::T`) or not at
all is typed by its value when the run time meets it; `code_resolve`, which refuses whatever reaches run time
unresolved, turns that off. A slot is a key or a path below one: `person[role/weapon]` fibers the ninja's weapon,
typed by the shapes on the way down and read a step at a time at each rec's own level. A pattern (`geo/+`, `role/#`)
reads through `Rec.at` as any path does, and a branch (`role/{a,b}`) is walked as a span is (below).
A value naming a slot its declaration does not have, or a type (`person[ninja]`), is unable to determine its type.

### a fiber's keys are the bundle's

A fiber's key/values stand on the same level as the bundle's own (Marko, 2026-12-15: "every KEY asked of the rec is a
KEY asked of registered fibers. And there is no need to shadow as we can return streams"). Whatever asks a bundle for a
key through `Rec.at` asks each fiber too, so `>>name` reads `>>{name,role/name}` and answers every value it finds. It
is one level (Marko, 2026-12-15: "we are asking for the fibers of x, not the fibers of x's fibers"): a fiber that is
itself a bundle answers its own fields, and depth is written, as a path through the slots (`fiber2/a`, the fiber's own
fiber2) or a path slot in the bracket. Every key is asked, an int or a str too, and a fiber that holds a bag answers
with each rec in it. A write takes the same keys: `>>=`, and a write at an address into a stored bundle (`bx/obj ->
99`), update a key at every level that holds it, and add a key none holds at the bundle's own; an address read
(`*bx/obj`) reads as `>>` does. A fiber the bundle never writes back, a pattern's matches (`rec[stops/+]`) or a
namespace's (`rec[geo:location]`), is read as the lift reads it and takes no write. A branch uri (a trailing `/`)
answers the relation that yielded each value, and the converse answers the path it walked, as on any rec. The bundle's
TYPE is judged on its own fields, and so is a rec pattern it is tested against: a fiber's keys answer reads, never a
shape check.

```mtron
a fiber's keys are the bundle's: one level, and nothing shadows
mtron> box -> rec[fiber]::T@box
==>rec[fiber]::T@box
mtron> box::[obj=>32,fiber=>[obj=>22]]>>obj                  [-- the bundle's obj and the fiber's --]
==>32
==>22
mtron> box::[obj=>32,fiber=>[obj=>22]]>>obj/                 [-- a branch uri answers the path that yielded each --]
==>obj=>32
==>fiber/obj=>22
mtron> box[,]::[obj=>32,fiber=>[obj=>22]]>>obj               [-- a value that fibers no slot reads alone --]
==>32
mtron> box::[obj=>32,fiber=>[obj=>22]] >>= [obj=>plus(1)]    [-- an update writes the key where it lives --]
==>box::[obj=>33,fiber=>[obj=>23]]
mtron> box::[a=>b,fiber=>[c=>d]]<<d                          [-- the converse answers the path it walked --]
==>[c=>fiber]
mtron> nest -> rec[fiber2]::T@nest
==>rec[fiber2]::T@nest
mtron> box::[a=>1,fiber=>nest::[a=>2,fiber2=>[a=>3]]]>>a              [-- one level: the fiber's fiber2 is the fiber's --]
==>1
==>2
mtron> box::[a=>1,fiber=>nest::[a=>2,fiber2=>[a=>3]]]>>{a,fiber2/a}   [-- depth is written --]
==>1
==>2
==>3
```
### a slot's coefficients

A slot is a bracket entry, so it writes `{point}slot{span}`, as a value does (see the span and point coefficient
algebra).

- The **point** is the mass at the slot. `{0}` switches the slot off, as $0a = 0$ (Marko, 2026-12-15: "person[{0}mount]
  is a clever for switching a fiber off"): a bracket that names slots at a nonzero point fibers those, one that names
  none so fibers every declared slot, and a slot named at `{0}` is off either way, so `pm[{0}mount]` fibers all but the
  mount. A slot its declaration switches off (`rec[role,{0}mount]`) is one a value may fiber, and naming it switches
  it on; a value that names a slot keeps each of the declaration's coefficients it leaves at one. A point the value
  does not hold fails its type: `band[{2}member]` holding one member is no such value, nor is `{?}role` holding two.
- The **span** is a power of the slot's path: `next{3}` is `next/next/next`, and a range is the sum of its powers, so
  `next{1,3}` names next, next/next and next/next/next. The walk takes one step past the places it reached, each at a
  rec's own level, and halts where the recs hold no further step, so `node[next{+}]` reaches every node of a list,
  however long. A branch's words walk together: `tree[{left,right}{+}]` reaches every node of a binary tree. Power 0
  is the bundle itself, so `next{0,1}` reads the bundle's own fields a second time (Marko, 2026-12-15: "There is
  something to be said about caputring the reverberation"). The empty word (`{,next}`) steps nowhere, so a span over
  it without a bound would reach each place infinitely often, and is refused.
- A **negative span** is the converse: the holder the bundle was read from (Marko, 2026-12-15: "you'd get the human by
  dereferencing the retraction of the uri you used to access the ninja"). A steed anchored at `@arthur/mount` whose
  declaration names `mount{-1}` reads arthur's fields as its own, the knight now a fiber of the steed, and a range
  across zero walks both ways, `child{-1,1}` the parent, the node and its children. The address is the anchor's: `*`
  detaches a copy from its address, so `*arthur/mount` and `*arthur>>mount` have no holder, nor has a literal, while
  `@arthur/mount` and the anchored chain `@arthur>>mount` keep it. A holder is read, never written: it is another
  value.
- A read counts every way to a place, and a write, an update or a call moves each place once, however many slots
  reach it. A call lifts along a span or a branch as along any slot: each place is a fiber of its own, it answers on
  what the bundle held there, and its answer goes back where the place was. A holder the converse reaches is another
  value, so no call meets it.

```mtron
a slot's point is its mass, its span a power of its path
mtron> pm -> rec[role,mount]::T@pm
==>rec[role,mount]::T@pm
mtron> pm[{0}mount]::[role=>[hp=>1],mount=>[hp=>2]]>>hp                              [-- {0} switches the mount off --]
==>1
mtron> node -> rec[next{+}]::T@node
==>rec[next{+}]::T@node
mtron> node::[val=>1,next=>node::[val=>2,next=>node::[val=>3]]]>>val                 [-- every node of the list --]
==>1
==>2
==>3
mtron> node::[val=>1,next=>node::[val=>2,next=>node::[val=>3]]] >>= [val=>plus(10)]  [-- each node moved once --]
==>node::[val=>11,
          next=>node::[val=>12,next=>node::[val=>13]]]
mtron> tree -> rec[{left,right}{+}]::T@tree
==>rec[{left,right}{+}]::T@/phaseshift/clstr/topo/tree
mtron> tree::[val=>1,left=>[val=>2],right=>[val=>3,left=>[val=>4]]]>>val             [-- every node of a binary tree --]
==>1
==>2
==>3
==>4
mtron> knight -> rec::T@knight
==>rec::T@knight
mtron> steed -> rec[mount{-1}]::T@steed
==>rec[mount{-1}]::T@steed
mtron> arthur -> knight::[name=>'arthur',mount=>steed::[name=>'llamrei',speed=>9]]@arthur
==>knight::[name=>'arthur',
            mount=>steed::[name=>'llamrei',speed=>9]]@arthur
mtron> @arthur/mount>>name                                                           [-- the steed's name and its holder's --]
==>'llamrei'
==>'arthur'
mtron> @arthur>>mount>>name                                                          [-- an anchored chain keeps the address --]
==>'llamrei'
==>'arthur'
mtron> scout -> rec::T[?[hp=>int::T]]@scout
==>rec::T[?[hp=>int::T]]@scout
mtron> |inst?scout<=scout(x=>int::T){ >>= [hp=> - *x] }@wound
==>inst?scout<=scout(x=>int::T){update([hp=>minus(*x)])}
mtron> patrol -> rec[next{+}]::T@patrol
==>rec[next{+}]::T@patrol
mtron> patrol::[name=>'p',next=>scout::[hp=>100,next=>scout::[hp=>50]]].wound(2)       [-- the call lifts at every place of the list --]
==>patrol::[name=>'p',
            next=>scout::[hp=>98,next=>scout::[hp=>48]]]
```
### lifting (dispatch into a fiber)

An instruction declared on a fiber's type applies to the fiber's VALUE as if it were top-level. When every fiber it
reaches keeps its type, the answer is the BUNDLE with those fibers moved — the call is **lifted** from `dom => rng` on
the fiber to `bundle => bundle`. When it changes a fiber's type, the call is a **projection** and answers the
instruction's results instead of the bundle:

```
person[age]::[name=>'marko',age=>29].plus(1)       [-- person[age]::[name=>'marko',age=>30] --]
person[age]::[name=>'marko',age=>29] + 1 + 1       [-- person[age]::[name=>'marko',age=>31] --]
person[age]::[name=>'marko',age=>29].plus(1)>>age  [-- 30 --]
person[age]::[name=>'marko',age=>29].gt(18)        [-- true  (int => bool: a projection) --]
```

The processor knows nothing of fibers: resolution hands it the instruction a call on a bundle refers to, which is
either the bundle's own or its lift. Each call is about one of two things:

- **the bundle itself** — a typer, a generic domain (`>>name`, `?<=#`), the rec form (`?<=rec`, a rec `plus`), or
  the bundle's own name (`ponder?<=person`). It runs on the bundle alone, as any instruction runs on any rec, and
  what it reads is flat (above): `*marko>>name` is the person's name and the ninja's, and a key only a fiber carries
  (`*marko>>weapon`) is the ninja's. A bracket does not change the name (`dojo[master]` is a `dojo`).
- **its fibers** — any other domain. Every fiber the call is about runs it (the parallel fibers); when the results keep
  their fibers' types they are written back, and a fiber the call is not about is left as it is, as is every field that
  is no fiber. Each fiber resolves the CALL against the value it holds, so fibers of different types each run their own
  overload of it — with `bump` declared on int and on str, `tagged[hits,label]::[hits=>1,label=>'hi'].bump()` is
  `tagged[hits,label]::[hits=>2,label=>'hi!']`, written as a literal or read with `*`:
    - a **base-typed domain is about a fiber's own form**: `?<=int(...)` reaches an int-valued fiber
      (`ex::[o=>12].plus?<=int(45)` is `ex::[o=>57]`), `?<=lst(...)` reaches none of a ninja's.
    - a **named domain** reaches the fiber whose own type IDENTITY is that name (`fight?<=ninja()` reaches the ninja,
      and the body's `>>weapon` reads the ninja's). The bundle is *accepted* where a ninja is expected, but acceptance
      is
      not dispatch identity.
    - a **structural** type (`weaponed -> rec::T[?[weapon=>str::T]]`) is satisfied by a fiber's own shape: the ninja
      at `role` carrying a weapon answers `?<=weaponed(...)` as itself, while the bundle answers by identity only.

The rest of the rules:

- a call that **changes a fiber's type** is a PROJECTION: it answers the instruction's results, summed as a
  multiplicity, not the bundle — `fight: ninja => str` answers the str, and `*twin.rank()` (two ninjas, `rank` an int)
  answers `{11,3}`. One changed fiber is enough. `noobj` is the sum's identity. A fiber whose path has a pattern
  (`rec[geo/+]`) is never written back, so a `sum` over its `real{2}` projects too, folding both copies.
- **a count is no type** (Marko, 2026-12-15): a call that changes only how many a fiber holds still lifts, one bundle
  for each combination of its fibers' answers. A lifted filter is a conjunction: with `pair` fibering its ints `a` and
  `b`, and `large` keeping an int above 5, `pair[a,b]::[a=>8,b=>9].large()` is the pair and
  `pair[a,b]::[a=>8,b=>4].large()` is `noobj`. A fiber that answers several makes a bundle for each.
- a call's **point** copies the whole lift, and its **span** runs the lift that many times: with `hurt` taking a
  ninja's hp down and `team` a bundle of two ninjas, `*team.hurt{3}(2)` is three teams each hurt once, and
  `*team.{2}hurt(2)` hurts both ninjas twice. A negative span runs the converse (`.{-1}plus(1)` lowers an age by one).
- **a written range decides** (Marko, 2026-12-15): `*marko.hurt?person<=(2)` lifts, and `*marko.hurt?ninja<=(2)`
  projects to the ninja, whose answers must be of that range. A lift writes back what its fibers held, so asking for
  the bundle when a fiber changes type fails. A call bound before it reached the bundle (a stream's member) carries
  its overload's own range, which decides nothing.
- **the lift is typed** (Marko, 2026-12-15): the compiler types what a lift answers on a bundle's type, so `hurt` on
  a duo of ninjas answers a duo, and the call after it resolves against the duo, compiling to its own lift when it is
  about the fibers. The count is the product of the counts the fibers answer: a filter on ninjas types `duo{?}`, a
  call that answers any number of ninjas `duo{*}`. A projection's count is their sum: an int read off each ninja types
  `int{2}`. The type is the compiler's alone, never the lift's contract: the lift takes any obj, so a stream of
  several types still lifts member by member. What only the run time knows stays untyped: an
  overload that declares no range, a range wider than its fiber's type, a fiber that may be absent.
- a `fail::` from a fiber the call DID apply to is not the identity — it PROPAGATES — or a call that broke on one
  fiber would read as a success.
- a lift is **one level deep**: each fiber resolves the call against the object it holds, so a fiber that is itself a
  bundle is applied to as itself and never lifted again. One `>>` makes it the bundle.
- `Inst.Form.typer` — `as`, `::`, `type`, `vid`, `tid` — **never lifts**: a typer retypes the one object it is given.
- ref-writes (`<uri> -> obj`) are address-precise and never lift, and `update` (`>>=`), whose domain is any obj, is
  the bundle's own, writing each key where it lives.
- a lift is a VALUE, not a write: a lifted `*marko` copy leaves `marko` untouched. `@marko` writes back a lift that
  answers one bundle at one copy; several bundles, or copies, are values, and none of them is written back.
- a bundle whose fibers the call is about none of yields `noobj` — a miss is not a failure. The same miss on a
  non-bundle value is still a loud `unable to locate inst-f`, because there is nothing else to try.

### acceptance and covariance

Two questions, and they must not be confused: *may I pass this value here* (acceptance) and *which object does this
instruction run on* (dispatch).

- **A fiber named at coefficient one must be there.** The value is tested against the declaration, and a field it
  does not have fails that test. Absence is legal only where the fiber's coefficient admits zero —
  `rec[role,{?}position]` — and reading a missing key still yields `noobj`. `noobj` is a value, not a hole.
- **A predicated fiber type is satisfied by the FIBER'S VALUE.** The object a trait's shape is about
  (`ninja::T[?[name=>str::T]]`) is the value AT the fiber — `bundle>>role` — not the bundle's declaration. A *shaped
  nominal* trait therefore accepts a bundle that only exposes the trait-carrying fiber: the trait's shape is asked of
  `bundle>>role`, which is why a `kestrel[role]` holding a falconer is a `falconer` although the bundle itself declares
  no `name`. The two fallbacks: with no value at hand (a type-vs-type question) the fiber's DECLARED type answers for
  its value, and a field the bundle's declaration itself types incompatibly (`name=>str` where the trait wants
  `name=>int`) is a veto. A field the declaration stays silent about is not a contradiction — that is exactly the case
  the fiber's value exists to answer.
- **Covariance: a fibered value is acceptable where its base OR ANY fiber is expected.** `person[role]`, its role a
  ninja, is a `person` and a `ninja`. The scope guard matters as much as the rule: this is `rec` only — `lst[int]` is
  not an `int`, and `object[int]` is not an `int`.
- **Covariance is type acceptance only, never dispatch.** A bundle that merely *borrows* a fiber by covariance does
  not thereby fire that fiber's instructions; the object the definition was written for is the object it runs on.
- **Dispatch is an identity question**: a named domain selects the subject that IS that type — the fiber whose own
  type is that name (or whose own *shape* satisfies a structural one: a ninja carrying a weapon IS a `weaponed`), or
  the bundle when the name is the bundle's DECLARATION (`dojo[head]` is a `dojo`). Borrowed names are not
  identities, and neither is a bundle's own field bag: the bundle is what it instantiates.

A shaped nominal trait asks the value at the fiber, not the bundle:

```mtron
acceptance is asked of the fiber's value, not the bundle's declaration
mtron> kestrel -> rec[role]::T[?[role=>rec::T]]@kestrel
==>rec[role]::T[?[role=>rec::T]]@kestrel
mtron> falconer -> rec::T[?[name=>str::T]]@falconer
==>rec::T[?[name=>str::T]]@falconer
mtron> jarl -> kestrel[role]::[role=>falconer::[name=>'sigrid']]@jarl
==>kestrel[role]::[role=>falconer::[name=>'sigrid']]@jarl
mtron> *jarl.isa(falconer::T)
==>kestrel[role]::[role=>falconer::[name=>'sigrid']]
mtron> skald -> kestrel[role]::[role=>[name=>7]]@skald
==>kestrel[role]::[role=>[name=>7]]@skald
mtron> *skald.isa(falconer::T)
```
At the uri layer a bracket is a claim on names, `fURI.test`:

| lhs            | rhs             | test  |
|----------------|-----------------|-------|
| `person`       | `person[role]`  | true  |
| `person[role]` | `person`        | false |
| `person[role]` | `person[A]`     | true  |
| `person[role]` | `person[mount]` | false |

### worked example: two fibers

<!-- cast: mini-fiber-bundle title="fiber bundles: typing recs with polynomial URIs" speed_rates="0.5,1,1.5,2" speed_default="1" place="both" -->

The declaration names both slots and its shape types them; the value fibers both. `position` is declared **bare**
(`rec::T@position`) on purpose — a trait declared *with* a shape asks the bundle's declaration to pass its test, and
this bundle declares `name`, `age`, `role` and `position`, not a position's `title`/`rank`:

```mtron
a fibered type: the declaration names and types the slots, the value names its fibers
mtron> ninja -> rec::T@ninja
==>rec::T@ninja
mtron> position -> rec::T@position
==>rec::T@position
mtron> person -> rec[role,position]::T[?[name=>str::T,age=>nat::T,role=>ninja::T,position=>position::T]]@person
==>rec[role,position]::T[?[name=>str::T,
                           age=>nat::T,
                           role=>ninja::T,
                           position=>position::T]]@person
mtron> marko -> person[role,position]::[name=>'marko',age=>29,role=>ninja::[name=>'dark_assassin'],position=>position::[title=>'sniper',rank=>5]]@marko
==>person[role,position]::[name=>'marko',
                           age=>29,
                           role=>ninja::[name=>'dark_assassin'],
                           position=>position::[title=>'sniper',rank=>5]]@marko
mtron> *marko>>name
==>'marko'
==>'dark_assassin'
mtron> *marko>>title
==>'sniper'
mtron> *marko>>age
==>29
```
The fibers a value names are carried by its own type, so `*marko.type()` reports the DECLARATION with the value's
bracket — `rec[role,position]::T[?[…]]@person[role,position]` — while `*marko` still prints the value under that
type.

A named domain picks the subject that IS that type — the role fiber, or the position fiber, never the bundle that
merely borrows them. A body that reads a key its own fiber does not carry has nothing to answer:

```mtron
dispatch is identity: a named domain reaches the fiber whose own type is that name
mtron> aim -> |inst?<=position(){ >>title }
==>inst?<=position(){rshift(title)}
mtron> shadow -> |inst?<=ninja(){ >>name }
==>inst?<=ninja(){rshift(name)}
mtron> *marko.aim()                    [-- dom=position: the position fiber's title --]
==>'sniper'
mtron> *marko.aim?<=position()         [-- the same call with its type named at the call site --]
==>'sniper'
mtron> *marko.shadow()                 [-- dom=ninja: the role fiber's own name, never the position's title --]
==>'dark_assassin'
```
An untyped call is about every subject, so an instruction both fibers declare answers twice; `?<=T` narrows it, and
a typer stays on the bundle alone:

```mtron
untyped fans out, ?<=T selects, a typer does not lift
mtron> describe?dom=ninja -> |inst?<=ninja(){ 'a shadow' }
==>inst?<=ninja(){'a shadow'}
mtron> describe?dom=position -> |inst?<=position(){ 'sniper report' }
==>inst?<=position(){'sniper report'}
mtron> *marko.describe()               [-- both fibers declare a body: an unordered multiplicity --]
==>'a shadow'
==>'sniper report'
mtron> *marko.describe?<=position()    [-- one fiber, one answer --]
==>'sniper report'
mtron> *marko.as(person[role]::T)      [-- a typer retypes the bundle alone: now only the role is a fiber --]
==>person[role]::[name=>'marko',
                  age=>29,
                  role=>ninja::[name=>'dark_assassin'],
                  position=>position::[title=>'sniper',rank=>5]]
```
## working rules

- A type prints as nothing where results are shown applied, as in these transcripts; ask it for `vid()` or `tid()`.
  A console prints it.
- A second definition at a name is refused with a warning, and the first stays. Clear the name (`name -> noobj`)
  before you redefine it.
- A filter that refuses prints nothing; it does not answer `false`. Use what the filter passes, or `count()` it.
- Filter a mono literal with a dot: `5.?int::T`.
- A structural type admits by structure at a cast and at dispatch, whatever the value is named; a nominal type admits
  by name, and by the predicates of the types above it. A cast to a type with a constructor admits what the
  constructor built from the value. Give a type a predicate when its values can be told apart by what they hold, and a
  name when they cannot.
- Name types and variables in lowercase: a relative uri in capitals is a generic.
- Declare algebras at absolute addresses; a relative name's `?decq` answers its binding.
- Compare values of different types only after casting them into one type with `as()`.
- An order projection is unblocked code: `order=>>>age`, never `order=>|>>age`.
- A rewrite may remove a step whose result would have left a structural type; the audit's `structural` says where
  that can happen.
- Read `?docq` before you call an instruction or use a stock type.

## see also

* [A Hybrid Structural/Nominal Type System](../../../tractatus/type.html) — the theory: structural and nominal types,
  constructors, algebras and their inheritance.
* [mtron language reference](m-instset-mtron.md) — casting, filtering, coefficients, pattern matching, code patterns.
* [the category graph](cat-instset-mtron.md) — the theories, the process laws, the declared rewrites, the as-graph.
* [mach instruction set](mach-instset-mtron.md) — the compiler's stages, the typer among them.
* [math instruction set](math-instset-mtron.md) — the unit types and their constructors, and `datetime`'s declared
  order.