---
name: type-system-java
description: Java-side type system API — Type interface, MType factory, Fluent/StartLess, predicates, isRefinementOf vs test, generateLCD, coefficients, base types, Call/Inst/Code, gotchas
---

# Java Type System API

## Package overview

```
furi/c/cInt.java               ← coefficient type [min,max]
furi/C.java                    ← coefficient interface (span, within, plus, mult)
isa/m/type/Type.java           ← Type interface + Type.Helper
isa/m/type/Obj.java            ← Obj interface (base of all metatron objects)
isa/m/type/Poly.java           ← common collection operations
isa/m/type/PolyStruct.java     ← data structures (Lst, Rec, Rel)
isa/m/type/Call.java           ← executable calls
isa/m/type/PolyProcess.java    ← Poly and Call (Inst, Code)
isa/m/type/Inst.java           ← Inst interface (single instruction)
isa/m/type/Code.java           ← Code interface (multi-inst Call)
isa/m/type/impl/MType.java     ← MType: concrete Type implementation
isa/m/type/impl/TypeBuilder.java ← TypeBuilder: the fluent type builder (top-level, beside InstBuilder)
isa/m/type/impl/MObj.java      ← MObj: concrete Obj implementation
isa/m/type/impl/MCode.java     ← MCode: concrete Code / mFluent base
isa/m/type/impl/MInst.java     ← MInst: concrete Inst + factory methods
isa/m/type/impl/MRec.java      ← MRec: concrete Rec + rec() factories
isa/m/type/impl/MRecSingle.java ← MRecSingle: a rec of one entry, a step of a walk ([a=>[b=>c]]) + single()
isa/m/type/impl/MLst.java      ← MLst: concrete Lst + lst() factories
isa/m/type/impl/MUri.java      ← MUri: concrete Uri + uri() factories
isa/m/parser/mFluent.java      ← Fluent builder + StartLess entry points
isa/m/mInstSet.java            ← ISA definitions (/m namespace)
isa/m/mach/type/compiler/Typer.java  ← the typer::T stage; its `check` rec IS the type-check state
```

Use `isPolyStruct()` for data traversal and `isPolyProcess()` for calls. Both satisfy `isPoly()`.
For a process, `elements()` exposes the arguments of an instruction or the instructions of a code.
Use `atDirect(key)` to inspect a slot without firing a pointer. Iterating unblocked code executes it.

## Creating types

### The `T()` factory

```java
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;

// Bare type from a URI
Type intType = T(f("/m/int"));                     // int::T

// Type with VID (named type)
Type personType = T(f("/m/rec"), f("person"), null, null);  // rec::T@person

// Type with a predicate
Type natType = T(f("/m/int"), f("nat"),
    isa_(rec(uri("gt"), jnt(0))).tryToInst(),   // predicate Call
    null);                                        // no constructor
```

`MType.T()` consults `Typer.Helper.refuseRedefinition()` when a definition differs from the registered type.
The default is to warn and retain the original. Setting `typer/refuse_redefinition` to `false` permits silent
replacement. With the default policy, clear the name before declaring the new type.

```java
Machine.write(myVID, noobj());   // clear existing
T(..., myVID, ...);                    // create fresh
```

### The `TypeBuilder` API

```java
Type myType = TypeBuilder.build()
    .tid(REC_TID)
    .vid(f("myType"))
    .isaPredicate(rec(
        uri("name"), STR_TYPE,
        uri("age"), INT_TYPE
    ))
    .create();
```

Key builder methods:
- `.tid(fURI)` — base type TID
- `.vid(fURI)` — type name VID
- `.predicate(Call)` — raw predicate
- `.isaPredicate(Obj)` — shorthand for `?[...]` structural predicates. `.isaPredicate(Obj, Map)` and
  `.isaPredicate(DocArg...)` also document each slot, and `.slots(Map)` documents slots apart from the predicate
- `.unionPredicate(Obj...)` — a union of types, a coproduct: `#::T[union(int::T,real::T)]` admits a value that is any
  member. `.unionPredicate(List, Map)` and `.unionPredicate(DocArg...)` also document each member, as `.isaPredicate`'s
  forms document each slot
- `.constructor(Call)` — value constructor (for value types)
- `.zero(Obj)` / `.one(Obj)` / `.add(Inst)` / `.mul(Inst)` / `.inv(Inst)` — ring operations
- `.poset(Inst)` — the type's order: a `poset` instance whose `order` role is the projection the comparator reads
  (`id()` for a carrier ordered as itself, `as(int::T)` for `datetime`). `gt`/`gte`/`lt`/`lte` and
  `order`/`kmerge`/`sup`/`inf` compare through it, and a type with no order on its path (its own, or the first an
  ancestor declares) cannot be compared
- `.scale(fURI scale, double factor)` / `.scale(fURI scale, double factor, double offset)` — declare the type a unit
  on `scale`, one of it holding `factor` of the scale's base unit, its zero `offset` of its own steps above the scale's
  zero (`base = (value + offset) * factor`). `create()` writes it as the `scale` facet of the type's `?decq`
  (`decs::[obj=>…,scale=>[<scale>=>[factor=>f,offset=>o]]]`), beside any theory, and declares it to
  `algebra.Scale`, the one table of units: `Obj.Helper.construct` measures a value of another unit of the scale in the
  type's own before any constructor runs, a value of another scale is refused, and `Scale.normalize`/`Scale.measure`
  read it with no type resolved (`mathInstSet.millis` on a peer that has not imported `/m/math`). A `?decq` write that
  states a scale declares a unit from mtron, at an absolute address, and a clear withdraws it; a unit measures reals.
  Choose a base that makes every factor whole (`/m/math`'s lengths are counted in micrometers, its temperatures in
  ninths of a kelvin): the arithmetic is decimal and a conversion is rounded once, from a 34-digit quotient, so a
  quotient that terminates is exact
- `.inst(fURI, Poly, BiFunction)` — register a custom instruction
- `.create()` — build and register. A type whose `isa` is a rec and that documents its slots documents exactly the
  fields the rec declares, each at the coefficient it is declared with (`{?}host` is documented as `{?}host`): a doc
  may walk into the rec a field declares (`{?}cache/run`), and every declared field is documented. Otherwise
  `create()` throws `the docs of <vid> describe another shape than its predicate: …`, naming each disagreement

## The Fluent API (`StartLess`)

Fluent is the DSL for building instruction chains. Entry points are in `mFluent.StartLess`:

```java
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.*;

// Build a predicate: is(gt(0))
Call pred = is_(gt_(jnt(0))).tryToInst();

// Chaining predicates via map(): ?>0.map(?<120)
Call chained = is_(gt_(jnt(0))).map_(is_(lt_(jnt(120)))).tryToInst();

// OR-ing predicates via split/merge: -<[?>0,?<120]>-
Call orPred = split_(lst(
    is_(gt_(jnt(0))).tryToInst(),
    is_(lt_(jnt(120))).tryToInst()
)).merge_().tryToInst();

// Structural predicate: ?[age=>int::T, name=>str::T]
Call isaPred = isa_(rec(
    uri("age"), INT_TYPE,
    uri("name"), STR_TYPE
)).tryToInst();
```

**Important**: Always call `.tryToInst()` to exit the Fluent chain back to `Call`. A single-inst chain returns the raw `Inst`; multi-inst returns a `Code`.

### Key Fluent methods

| Method | Inst TID | Purpose |
|---|---|---|
| `start_(obj)` | START | Begin chain with a value |
| `isa_(obj)` | ISA | Structural record constraint |
| `is_(obj)` | IS | Predicate from a call |
| `map_(obj)` | MAP | Feed LHS result through RHS predicate |
| `split_(obj)` | SPLIT | Branch into parallel alternatives (OR) |
| `merge_()` | MERGE | Rejoin branches |
| `gt_(obj)` / `lt_(obj)` / `eq_(obj)` | GT/LT/EQ | Comparison predicates |
| `and_(objs)` / `or_(objs)` | AND/OR | Logical combinators |
| `apply_(obj)` | APPLY | Apply an instruction |
| `block_(obj)` | BLOCK | Scoped code block |
| `where_(obj)` | WHERE | Conditional filter |
| `else_(obj)` | ELSE | Else branch |
| `repeat_(obj)` | REPEAT | Loop |
| `end_()` | END | End block/loop |
| `filter_(obj)` | FILTER | Filter elements |
| `get_(obj)` | GET | Field access |
| `update_(obj)` | UPDATE | Mutation |

## Predicate and constructor representation

A type stores both its predicate and constructor as `Call` objects in its JVM pair:

```java
Tuple.Pair<Call, Call> jvm = type.jvm();
Call predicate = jvm.get0();   // tests values (null or noobj if none)
Call constructor = jvm.get1(); // transforms values (null or noobj if none)
```

- **Predicate** (`jvm.get0()`): Tests whether a value qualifies as this type. Applied by `test()`, and to what the constructor built by `as()`, `::` and a retag.
- **Constructor** (`jvm.get1()`): Transforms a value to fit the type. Every construction runs it in `Obj.Helper.construct(obj, type, name, cast)`: a literal's (`::`), a cast's (`as()`, unless the value already carries the type's name) and a retag's (`objClone`, when the new tid names a type with a constructor or a unit). A unit's step comes first: `Scale.convert` measures a value of another unit of the type's scale in the type's unit, and a value of another scale is refused. That step names what was built (a copy, or in place for an obj of a class of its own), type checks it (always for a cast, through `objTypeCheck` where `type_pred` is on otherwise) and closes what the check refuses. Operand alignment runs no constructor: for an instruction that declares `Law.align`, `Processor.Helper.applyArgs` binds each argument declared with its domain into the lhs's type (`Inst.Alignment`, through `Inst.Helper.align`). An operand whose type refines the lhs's or is refined by it, or a bare value of its base, is relabeled; another unit of the lhs's scale is measured in the lhs's unit (-100 °C against a kelvin is 173.15); any two other types of one carrier meet where one value is a member of the other's type; arithmetic refuses two units of an interval scale (`Scale.mixesUnits`); and the result, never the operand, is type checked. Operands that do not meet are apart: `eq` and `neq` compare them as written, an order relation returns false, and an operation fails. A meeting is decided once per pair of absolute types while the type graph records generations (`TypeGraph.memoizes`). Only `InstBuilder` computes the alignment, so an instruction with an mtron body is handed its arguments as written. If absent, and the type is no unit, `as()` is a pure test (fails on non-members), save under a sum: where `type_pred` type checks construction, `as()` of a sum re-tags the value with the one term that holds it, as construction does (`1.as(ab::T)` is `1` under `</m/{int,str}>::T@ab`), and refuses a value two terms hold (ambiguous).

A structural type has a predicate; a nominal type does not. Either can have a constructor.

### Predicate stack

A type accumulates predicates from each level of its ancestry:

```java
List<Call> stack = type.predicateStack();
// For mortal -> person::T[is(lt(120))]@mortal:
// stack = [is(lt(120)), isa([age=>int::T,name=>str::T])]
```

Each element is a `Call` that can be an `Inst` (single) or `Code` (multiple).

### Isa vs non-isa detection

```java
// Check if top-level predicate is structural (isa)
if (type.isIsaPredicate()) {
    // Extract the record constraint: [age=>int::T, name=>str::T]
    Obj recordConstraint = type.isPredicateObj();
}

// Check if top-level predicate has poly bindings
Poly<?,?> poly = Type.Helper.polyTypePredicateObj(type);

// Check if top-level predicate is a union of types: #::T[union(int::T,real::T)]
if (type.isUnionPredicate()) {
    // its members, in order: [int::T, real::T]
    List<Type> members = type.getUnionPredicate();
}
// any other type is the union of itself alone: getUnionPredicate() is List.of(type)
```

`?typeq` returns a declared union as its members, each with the union's span and point, and judges a write by the
union, one type: a value is admitted when it is any member.

### Building predicates directly (bypassing Fluent)

```java
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;

// Single ISA inst
Inst isaInst = instB(ISA_INST_TID, lst(myRecordConstraint));

// MAP inst wrapping a predicate
Inst mapInst = instB(MAP_INST_TID, lst(innerPredicate));

// SPLIT/MERGE for OR
Inst splitInst = instB(SPLIT_INST_TID, lst(lst(branch1, branch2)));
Inst mergeInst = instB(MERGE_INST_TID, lst());

// Assemble into a Call
Call predicate = Call.from(List.of(splitInst, mergeInst));
```

Use `Call.from(List<Inst>)` to build multi-inst chains. Single-inst chains return the raw `Inst`.
Use `Call.tryToInst()` to normalize (Code→Inst if single, otherwise keep as Code).

**Gotcha**: Raw `mFluent` types have unusable erasure — `F extends Fluent<F>` erases to `Fluent`, not `Call`. When building predicates programmatically, use `instB()` + `Call.from()` rather than the raw Fluent API.

## Type hierarchy traversal

### parentType()

```java
Type parent = type.parentType();
// For non-base types (tid != vid): parent = T(tid)  — the type being refined
// For base types (tid == vid): parent = ALL_TYPE.c(this.c())
// For root type: returns this
```

### isRefinementOf()

**Predicate-blind** nominal ancestry check. Walks `this`'s parentType chain looking for a node whose VID matches `other`'s TID or VID:

```java
// True if this type is in the same nominal branch as other
boolean refines = natType.isRefinementOf(intType);  // true

// Also true for siblings (both extend rec, match at rec level)
personType.isRefinementOf(artifactType);  // true (by design)
```

Does NOT compare predicates. Uses coefficient `within()` check.

**Limitation**: Cannot match types whose only common ancestor is ALL_TYPE, because the while loop exits on root types before checking ALL's VID against other's TID.

### test()

Full type checking including predicates. Type-vs-type `test()`:

0. A sum (the other type's tid branches) → within one of its terms and carrying its own predicate
   (`Type.Helper.testSum`, which `Obj.Helper.testObjs` asks for a value and `Type.apply` for a filter's member)
1. Same VID → coefficient check + exact predicate equality
2. Other is root type → coefficient check only
3. VID pattern match → coefficient + exact predicate equality
4. Walk parent chain recursively
5. Base type check
6. **Exact predicate equality at top level** — composite predicates never match simple ones

```java
// Works: inputs have different VIDs, same TID, no predicates
intType.test(lcdType);  // true (if lcd has same TID and no predicate)

// Fails: predicates differ
natType.test(lcdWithOrPred);  // false — is(gt(0)) != split/merge
```

**Key insight**: `test()` requires exact `Objects.equals()` on predicates when the right-hand type has one. Composite/merged predicates (from LCD) will never pass `test()` against simple input predicates. Use `isRefinementOf()` for nominal verification of generated types.

### Ancestry chain

```java
// Collect all VIDs from type to root
List<fURI> chain = Type.Helper.vidAncestryChain(type);
// For mortal::T extending person::T extending rec::T:
// [mortal, person, rec]
// Used by generateLCD to find the deepest common VID via set intersection
```

## Coefficients (cInt / C)

### `C<Long, cInt>` interface

```java
cInt c = type.c();                    // get coefficient
type = type.c(cInt.of(2, 5));         // set coefficient range

// Key operations
c.within(other)     // this is tighter than or equal to other
c.contains(other)   // this is broader than or equal to other
c.plus(other)       // ring addition (sums mins and maxes)
c.mult(other)       // interval product (every pairwise product, min to max)
c.span(other)       // narrowest interval containing both (NEW)
c.bound()           // the upper bound as a long, for a reducer weighing copies; an open one refuses
                    //   ("stream runs to infinity and does not converge"), a named one is not stated
c.isZero()          // [0,0]
c.isMaybe()         // [0,1]
c.isSome()          // [1,∞)
c.isMaybeSome()     // [0,∞)
c.isZeroable()      // 0 is within this range
```

### `span()` semantics

The narrowest coefficient interval that contains both operands. Used by LCD to compute the coefficient that subsumes all input coefficients:

```java
cInt.of(2,2).span(cInt.of(3,3))       // [2,3]  — not [5,5] (what plus would give)
cInt.of(0,null).span(cInt.of(2,2))    // [0,∞)  — null means unbounded
cInt.of(null,5).span(cInt.of(2,7))    // (-∞,7]
```

## generateLCD vs findLCD

### `findLCD(List<Type>)` — original, nominal-only

- Finds the most specific nominal ancestor via `isRefinementOf` walk
- A parameterized ancestor is common by its base alone where the types' own parameters differ: `knows`
  (`rel[person,person]`) and `created` (`rel[person,software]`) meet at `rel`, and two `rel[int,int]` types keep
  `rel[int,int]`
- Does NOT merge predicates (loses all structural info)
- Uses `cInt::plus` for coefficient (bug: should use `span`)
- Preserved for backward compatibility

### `generateLCD(Set<Type>, fURI lcdVID)` — new, structural

Six-step algorithm:

1. **Find common TID**: Intersect VID ancestry chains → deepest common VID
2. **Separate predicates**: Split each type's `predicateStack()` into isa records and non-isa calls
3. **Merge isa records**: Field-by-field structural merge with recursive LCD on field types. Fields in all → LCD'd. Fields in some → LCD'd then coefficient relaxed to `{0, max}`.
4. **Build combined predicate**: All branches OR'd via split/merge. Isa records become ISA insts. Non-isa calls become bare Insts. All wrapped in `SPLIT([...])/MERGE`.
5. **Compute span coefficient**: `reduce(cInt::span)` across all input coefficients
6. **Assemble**: Clear Router cache for lcdVID, create new `T()` with combined predicate

**Disjoint hierarchies**: If common TID is ALL, returns `ALL_TYPE` directly (so `isRefinementOf` can reach the root).

```java
Set<Type> types = Set.of(personType, artifactType);
Type lcd = Type.Helper.generateLCD(types, f("lcd"));
// → rec::T[?[age=>int::T, name=>str{?}::T]]@lcd
```

### `meet(Obj in, Type type)` — what a filter by a type passes

The resolver types the step after `?T` (`isa(T)`) by `meet(in, T)` at a count of one (`Resolver.Helper.passed`). The
result is no lattice meet. It is a type that every passing value has, and the step after the filter is bound to it.
With `puppy` a refinement of `pet`, `animal` the union of `pet` and `car`, and `ride` the union of `puppy` and `car`:

- What comes in on T's path keeps its own type: `meet(pet, rec)` is `pet`.
- Anything else is T: `meet(rec, pet)` and `meet(int, pet)` are `pet`.
- A union that comes in meets T member by member, and keeps its own name unless its members meet T as one type:
  `meet(animal, pet)` is `pet`, but `meet(ride, pet)` is `ride`.
- A filter by a union passes what came in, as it came: `meet(rec, animal)` is `rec`.

## Base types and constants

```java
// From mInstSet (import static studio.phaseshift.metatron.isa.m.mInstSet.*)
BASE_TYPES   // Set<fURI>: FAIL, BOOL, BYTES, INT, REAL, STR, URI, REL, LST, REC, INST, CODE, OBJS, NOOBJ
ALL_TYPE     // Type: root/universal type (#{*}::T — any type VID × any cardinality)
INT_TYPE     // Type: /m/int::T
STR_TYPE     // Type: /m/str::T
REC_TYPE     // Type: /m/rec::T
BOOL_TYPE    // Type: /m/bool::T
// ... etc for all base types

// From fURI.Singleton
ALL          // fURI: # or /+/+ (universal wildcard)
```

## Record predicates as data

Isa predicate records are plain `Rec` objects mapping field URIs to Types:

```java
// The predicate ?[age=>int::T, name=>str::T]
// is stored as: rec(uri("age"), INT_TYPE, uri("name"), STR_TYPE)

// Extract from a type:
Obj predObj = type.isPredicateObj();  // → Rec {age→int::T, name→str::T}

// Iterate fields:
if (predObj.isRec()) {
    predObj.asRec().keys().forEach(key -> {
        Obj fieldType = predObj.asRec().at(key);
        // fieldType is a Type (e.g., int::T)
    });
}
```

## The typer's check state

There is no global registry: the type-check state is the `typer::T` stage's own rec, at `::compiler/process/typer/check`. It is
one `bool::T` per check point, grouped under `check` so the typer can grow other features beside them (and so a point
can later become a finer realization than true/false):

```
typer::[refuse_redefinition=>true,
        check=>[code_resolve=>false, inst_rng=>true, inst_dom=>true, type_pred=>true, obj_write=>true],
        unfold=>[uri=>100, lst=>100, rec=>100, str=>100], verify=>…, audit=>…, analyzer=>…]
```

The boot default is every point on except `code_resolve`; a boot profile names only the points it overrides
(`typer/check => [code_resolve => true]`).

`Typer.type(address)` answers the type at an address as the address's `?typeq` declares it, read up its path to the
nearest declaration, a union as its members, without reading the data or inferring a type (`QCollection.held`), and
`#{*}::T` where nothing is declared. The selector types a read (`*x`) by it where one type is declared at the address
itself, so that compile reads no data. A collection that reads as its records (`SchemaSpace.readsRecords`, a graph's
label as its elements) is typed at its own address by its records' declaration, one level below it, so `*g:person`
compiles to `/tp3/modern/person/prop{*}` with nothing read: a graph's vertex reads as its properties, typed by its label's
prop type (`SchemaSpace.recordType`, Marko 2026-12-27: `person::g:V/1`, `person/prop::[name=>'marko',age=>29]`). A space
that names a schema declares the records of each key the schema holds, at that key, when it mounts
(`SchemaSpace.Helper.mount`): the type held there, or the one `SchemaSpace.recordType` names (a graph's vertex label
`person` its `person/prop`), and reads no element: a declaration reads no
data (Marko, 2026-12-26: "Type errors will be found (if they exist) through normal operations"). The schema's `V/prop`
(the sum of its vertex labels' prop types, what a vertex reads as) and `E` are declared at V's and E's `?typeq` as the
schema states them, named by their addresses (`SchemaSpace.describes`), so they describe the vertices and the edges and
type check no write: which labels' types each is the union or the sum of is the schema's to say, and a graph reasons
about no union (Marko, 2026-12-26: "In no way should union type reasoning be in grphSpace"). No type is derived from the
store's elements, nor from a document or vector store's documents (`dcmntSpace`, `vecSpace`: a collection no schema or
`?typeq` declares answers `#{*}::T` at its `?typeq`), and no write changes a label's declared type. The one write that
changes the schema, adding a term to its `E` or `V/prop` and no more, is the first of a label it lacks, where the
space's schema rec says `auto_def => true`, the default (Marko, 2027-01-01): `grphSpace.admitLabel` defines the label
in the schema from what the write states (an edge's relation of its tail's and head's label types, a vertex's
refinement of `V` with its records typed by its fields, each `{?}`: `SchemaSpace.Helper.define`, `firstRecordType`),
adds it as a term of `E` or `V/prop` (`SchemaSpace.Helper.extend`) and declares it at its `?typeq`, logged
`[INFO] updated /tp3/modern schema with new relation type: ...`; with `auto_def => false` the write is a type error
against the schema (`SchemaSpace.Helper.undefined`). A label that names a base type (`rec`, a record written at `V`
with no label of its own) is left untyped. A write is type checked by the type checker alone (its construction, typeq's guard, the typer's
checks): a write at a label's address by the label's declaration, and one at `g:V/<id>` or `g:E/<id>` by no declaration;
an update there (`@g:V/1>>=[age=>'old']`) is still refused by its construction under the element's type. A label's kind,
vertex or edge, is type information the schema states (`InstSet.Helper.isMember`: the label's prop type is one of the
terms of the schema's `V/prop`, or its type one of the terms of `E`, the sum of its edge labels' relation types, read by
`Type.getUnionPredicate`, which reads a union predicate's members and a sum's terms alike), never the graph, so a
compile whose rewrite guard asks it of a schema's label reads no data and is kept for its text (`Cache`). A label the
schema names no kind of is read as both kinds; whether its data lies among the elements or in the flat namespace is a
query of the data (`grphSpace.carries`, which touches the cache), and a pushdown plan reads it as one traversal of both
kinds (`g.union`).
The address `Typer.type` is handed is the one a read names, its prefix aligned and `~` located (the selector names it
so). The selector reads the data where several types may hold (a union or a sum, as below `g:V`, typeq reading either as
its members, `Type.isUnion`): typed by the sum `/tp3/modern/{person,software}/prop`, a read admits a value one of its
terms holds (`Type.Helper.testSum`), but a store may hold a label its schema's `V/prop` does not name, so a read typed by
the sum would refuse values its address holds. It reads the
data too where the declaration holds only below any other address, for a read through a q-proc, of a branch, of a sum
or a named path, and for a read a route places elsewhere. A stream of several types ({1,'a'},
typed /m/{int,str}) meets a call that takes it an obj at a time at the lcd of its terms, and the lcd's binding stands
only where every term resolves the call to the same instruction; otherwise the call waits for run time, where each obj
takes its own (`Resolver.Helper.agreed`, Marko 2026-12-26: rule (i)). The typer's `analyzer` counts whether a
declaration answered each ask (`type/known`) or none did (`type/unknown`), read at
`::compiler/process/typer/analyzer/analysis`.

```java
Typer.Helper.asserts(Typer.INST_DOM);   // is a point on?
Typer.Helper.instDom();                 // the same, per point: instDom/instRng/typePred/objWrite/codeResolve
Typer.Helper.set(Typer.INST_DOM, false); // turn a point off IN THIS MACHINE
Typer.Helper.enabled();                  // the points currently on
Typer.Helper.level();                    // how many (the console's strictness level)

// the same act, as the canonical nested write
Machine.current().compiler().typer().at("check/inst_dom", BOOL_TRUE, Poly.MUTABLE);

// and from mtron (the address is part of the machine, so its space folds the write into the compiler)
//   @::compiler/process/typer/check >>= [inst_dom => false]
```

Enforcement sites ask the gateway (`Typer.Helper`), never a static set: the processor before invoking, the space
before a write, the obj before a type-predicate test, the selector before a dynamic resolution.

Beside `check`, the typer's `unfold` field bounds how many copies a span may unfold into, one `int::T` per carrier
(`unfold=>[uri=>100, lst=>100, rec=>100, str=>100]` by default; a boot profile overrides with
`typer/unfold => [uri => 1000]`).
The sites that unfold a span ask `Typer.Helper.unfolds`, which answers the span or throws past the bound. Three are a
uri's path: `mParser.m_uri` for `<w>{n}`, `MUri.clone` for a span a uri takes from its lhs, and `pow(n)`. Three are a
lst's: `Lst.Helper.laid` for the copies laid along a lst axis (`[3{2}]`); `Lst.Helper.power` and its `copies` for a
lst's span, its power in the word ring (`[1,2]{2}`, `pow(n)` on a lst, and the count a stream's product takes,
`{n}[a].prod()`), a range bounded by its farthest power and then by the copies all its powers hold, before any is
built, and its sum by its powers' copies together, as a rec's range is by its powers' walks; and `Lst.Helper.words` for
the words a sum or `as(uri::T)` expands a lst into, measured before any is built and bounded, as a rec's powers are, by
the copies of the lst's own letters it holds, each sub-word its copies share held once and each brace they share read
once, so nested spans of sub-words cannot hide their words.
Then `Rec.Helper.power`, which the rec parser calls for
`[…]{n}`: a finite span is bounded by its largest power, an open one (`{+}`, `{*}`) by each power that holds a walk,
and every power past the first, and the sum a range builds, by the copies of the rec's walks it holds, since a cycle
with a branch doubles them at every power. And the str sum (`mInsts.repeated`) asks `Typer.Helper.unfolds` for the
copies of each str it lays end to end (`{n}'a'.sum()`, `Typer.UNFOLD_STR`).
A span of one copy (the unit, the obj, its converse) reads no state:

```java
fURI.Helper.power(path, Typer.Helper.unfolds(Typer.UNFOLD_URI, n));   // <w>{n}: |n| copies of the path, or a fail
Rec.Helper.power(rec, cInt.of(2L));                                     // [a=>b,b=>c]{2}: the join's square, [a=>[b=>c]]
```

## Common gotchas

1. **`T()` caches by VID**: Two calls to `T(..., "foo", ...)` in the same JVM return the same type. Call `Router.writeToSpace(f("foo"), noobj())` first to clear.

2. **`.test()` requires exact predicate equality**: `typeWithPredA.test(typeWithPredB)` returns false unless predicates are object-equal. Use `isRefinementOf()` for purely nominal checks, or `isStructuralRefinementOf()` when you need predicate-stack inclusion (this's stack must contain all of other's predicates).

3. **`isRefinementOf` can't reach ALL**: The while loop exits on root types before matching types whose only common ancestor is the universal type. For disjoint hierarchies, return `ALL_TYPE` directly (as `generateLCD` does). A fix was attempted but reverted — advancing past the `isBaseType()` break subtly changed nominal typing behavior in existing tests.

4. **Raw `mFluent` erases to `Fluent`**: `mFluent<?>` method chaining returns `Fluent`, not `Call`. Build predicates directly with `instB()` + `Call.from()`, or use `.tryToInst()` to exit the Fluent chain as `generateLCD` does with the `isa_` branch.

5. **Predicate stack order**: `predicateStack()` returns predicates from most-specific (current type) to most-general (ancestor). The topmost predicate is at index 0. Use `combinedPredicate()` to get a single chained `Call` instead of iterating manually.
