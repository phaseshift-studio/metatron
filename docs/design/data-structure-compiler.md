# Data Structure Compiler

The process compiler lowers source into an ordered list of instructions. The structure compiler
lowers a value into a record of parts, storage addresses, and references. Both belong to
`compiler::T`. The process compiler asks where the data a program reads already lives. The
structure compiler can use those same reads to decide where the data should live.

| Representation | Carrier                                                   | Composition                         | Rewrite                 |
|----------------|-----------------------------------------------------------|-------------------------------------|-------------------------|
| `code::T`      | Ordered instruction list (`lst::T` in the language model) | `*` composes instructions in series | `code::T → code::T`     |
| `struct::T`    | Record of addressed parts and references (`rec::T`)       | `+` assembles named parts           | `struct::T → struct::T` |

In the current Java API, `Code` exposes its ordered carrier as a `List<Inst>`. The proposed
`struct::T` is a record the referencer manipulates as data. Lowering the record produces the
`code::T` that realizes it. In the simplest case, independent writes form a branch and checking
and publication follow in series.

$$
(\mathrm{write}_0+\mathrm{write}_1+\mathrm{write}_2)
\ast \mathrm{check}
\ast \mathrm{publish}.
$$

[Code](../../src/main/java/studio/phaseshift/metatron/isa/m/type/Code.java).

## Compiler structure

```text
::compiler                         compiler::T
  process
    parser                         source → code
    rewriter                       code → code
    resolver                       code → code
      selector                     inst → inst
      binder                       make a candidate instruction concrete
    typer                          code → code
  structure
    partitioner                    value → bag of key/value relations
    assigner                       bag of relations → parts grouped by location
      placer                       key/value relation → location ⇒ key/value relation
    referencer                     struct → struct
    iso-referential checker        original and candidate reads → comparison results
  treasurer                        candidate and workload → costs

processor                          executes the code emitted by either compiler branch
```

The existing `Compiler.apply(Obj)` schedule is parse → rewrite → resolve → type. Its four
stages are direct entries of `::compiler` today. Moving them under `process` means
migrating their addresses. During a transition, both addresses should resolve to the same stage
object so writes to the rewriter or typer have one effect.
[Compiler](../../src/main/java/studio/phaseshift/metatron/isa/m/mach/type/Compiler.java),
[BasicCompiler](../../src/main/java/studio/phaseshift/metatron/isa/m/mach/type/compiler/BasicCompiler.java),
[machInstSet](../../src/main/java/studio/phaseshift/metatron/isa/m/mach/machInstSet.java).

Expose the structure stages as callable records with typed inputs and outputs. An mtron
partitioner can build its relations using ordinary record operations. A Java placer can call
the space route primitives. The identity, single-pass, and fixpoint rewriters give a model
for composition and substitution. Native components and mtron instruction bodies need a
common way to invoke a stage.

The `structure::T` schema declares four optional stage slots. A constructor supplies the
defaults for omitted slots. Each stage has a contract type and a concrete default, as the
process stages do. A schema references a stage through `T(stage_tid)`, so it can name
a stage before its type is installed.

| Stage contract   | Concrete default         |
|------------------|--------------------------|
| `partitioner::T` | `address_partitioner::T` |
| `assigner::T`    | `route_assigner::T`      |
| `referencer::T`  | `address_referencer::T`  |
| `validator::T`   | `address_validator::T`   |

The schemas document the instruction-valued `apply` slots and the route assigner's and
address referencer's additional callable fields.

## Partitioner

The partitioner takes a value $D$ and a function $p$ that makes both the key and the payload
of each part. In the proposed mtron signature, $p$ goes from `#{*}` to `{**}rel::T`.
Its result is an additive collection of relations. The key says which part a contribution
belongs to. The value carries what readers will need to recover the original data.

For weather, $p$ can emit `temp => (taos => 23)` and `temp => (santa_fe => 18)` as
separate contributions, and similarly emit the names. Factoring the common keys gives these
parts, shown here with two stations.

```mtron
{name => {taos=>'Taos',santa_fe=>'Santa Fe'},
 temp => {taos=>23,santa_fe=>18}}
```

A different $p$ can keep whole stations together or make every station field independently
placeable. In this example the keyed values above carry enough information to recover each
association. If the payloads are additive fragments of the original carrier, their
reconstruction is `p(D)>>.sum()`. To use that reconstruction for a weather record, the
temperature fragment would carry `[taos=>[temp=>23]] and the name fragment would carry
`[taos=>[name=>'Taos']].

The input can also be a `str::T`. A pagination rule or page index can produce
`page1_10 => 'and then he said...'`, `page11_26 => '...but it was not true...'`, and
`page27_45 => 'watch out, a chicken!'`. The reader can fetch only the first two chunks for
pages 9–12. Full reconstruction uses the page spans to order the chunks and concatenates
their text. This uses the same key/value contract with a different reconstruction operation.

`TypeHelper.parts` demonstrates how to walk poly slots, keep their paths, and read a slot
with `secondDirect()` without firing a literal `!*`. It builds a recursive index
containing parents and children. A partitioner chooses a grain so that parents and children
do not count the same contribution twice. Preserve the shape of opaque values and the common
parent of tagged URI branches where later reads need either. An inspector given only a root
and routes can describe symbolic parts. Enumerating the actual parts requires the source keys.
[TypeHelper](../../src/main/java/studio/phaseshift/metatron/isa/TypeHelper.java),
[AddressPartitioner](../../src/main/java/studio/phaseshift/metatron/isa/m/mach/type/compiler/structure/partitioner/AddressPartitioner.java#L52).

## Assigner and placer

The process resolver walks a chain and uses the selector to resolve an individual instruction.
The selector identifies the instruction the call refers to, using the binder to make a candidate
concrete, and returns an instruction with its body. The structure assigner similarly uses a
placer for an individual relation. Its location is an outer key, so the original relation stays
available to the referencer.

$$
\mathrm{placer}(k\Rightarrow v)=\ell\Rightarrow(k\Rightarrow v).
$$

The assigner maps the placer over the partitioner's output and factors equal location keys.
For the weather split it might return the following grouping.

```mtron
[//0 => (name => {taos=>'Taos',santa_fe=>'Santa Fe'}),
 //1 => (temp => {taos=>23,santa_fe=>18})]
```

A place key can identify a peer, a machine stack, a mounted space, or a full storage address.
Single-owner placement preserves the bag of original relations and their multiplicities when
the place keys are stripped and the shares are combined. Replication is an explicit policy.
Its copies give an ordinary read a choice of source and give a write several destinations.

For inspection, apply existing space routes. For a new arrangement, apply the proposed routes
and placement constraints. `Machine.Helper.align` aligns the address to the machine and
prefix context. `Space.Helper.placement` and `places` expose route decisions, and
`shares` computes the payloads for a routed write, including the difference between
replacement and branch merge. A known `hash()` can place a concrete key without querying
peers. A wildcard can yield possible places, and a custom route can remain unresolved when
deriving its result would require running code.
[Selector](../../src/main/java/studio/phaseshift/metatron/isa/m/mach/type/compiler/Selector.java),
[Space.Helper](../../src/main/java/studio/phaseshift/metatron/isa/Space.java#L446),
[Machine](../../src/main/java/studio/phaseshift/metatron/isa/m/mach/type/Machine.java).

For a read to run entirely at one place, intersect the sets of places that can supply each
required datum. An empty intersection for known places proves the read must cross a
placement boundary. If some required paths are unresolved, report the limit of the deduction.
Pinning the only copy of Taos's name to `//0` and its temperature to `//1` makes a
local read of the pair infeasible. Keep the matched route, required shares, possible owners, and
owner-local addresses available for this deduction. Observe reachability separately.

The routed-join rewrite consumes the same placement facts through
`~::compiler/structure/assigner/placement(address)`. Its result carries the route, ordered
target URIs, and a record of hash destinations and weights. `same_placement(left,right)`
compares the hash policy at those addresses. For a join on the same key, the rewrite pairs the
left and right read at each owner. This is a comparison of the partitioning policies.
The rewrite still establishes which key each side of the join uses.

## Referencer and struct::T

The referencer takes and returns a `struct::T`. It can change the parts, their keys and
locations, and the references that put them back together. It can call the partitioner or
assigner again as part of a rewrite. A stage can pass through the existing arrangement, rewrite
it once, or search for a fixpoint using a stopping rule and a cost criterion.

The read-only implementation exposes `~::compiler/structure/referencer/from(address)` to
localize a part and preserve the routing budget. Its `to(address)` marks a write as placed once
the caller has established that the rows stay with their owners. That mark prevents a lane from
routing its write through the whole dataset again.

A structure record carries the placed payloads and the logical view. A caller supplies the read
family to preserve. These are illustrative field names and values for one station in a larger
arrangement.

```mtron
struct::[
  parts => [<//1/data/staged/taos> => [name=>'Taos',temp=>23]],
  view  => [/data/weather => [taos=>!*<//1/data/staged/taos>]],
  reads => {</data/weather/taos/temp>,</data/weather/+/{name:A,temp:B}>}]
```

When a part held by one peer grows too large, the referencer can split it across other peers and
leave a record of IOUs at the original address. The logical station keys stay in the view, and a
read of `taos/temp` reaches just the referenced part. A field assembled from several parts
needs a route or reference that expresses the assembly. The view can keep routes as well as
literal `!*` links, and the referencer handles those links as data during a rewrite.

Sharing a live reference preserves the identity that subsequent reads and writes observe.
Replacing it with its current value needs an explicit snapshot policy. Relative references
require a stable base or rebasing before transfer. If a base cannot be established, record the
unresolved move. A read of an entire parent can observe raw links, so the read contract needs to
specify when the parent must be returned as a materialized value.

## Space capabilities and the treasurer

A logical station record can draw observations from an indexed relational database, current
conditions from memspace, and large history runs from disk. The reference view gives those
parts one logical root. The process branch can supply known access patterns from the code.
The placer can use them to choose a mounted space and a layout. A serial scan can favor a
contiguous run on disk. Repeated lookups by station and timestamp can favor an index on those
keys. Profiling can supply observed frequencies and accesses whose addresses are computed
at runtime.

A proposed `space::T` metadata record describes available operations and the cost of
specific access paths. Store bounds as evaluable expressions, with parameters and units.
Here $N$ is the number of entries, $K$ is the number returned, and $B$ is an effective number
of entries per block or page. These are example models a space could declare when the
preconditions hold.

| Access path             | Preconditions                               | Example bound                                                                     |
|-------------------------|---------------------------------------------|-----------------------------------------------------------------------------------|
| Sequential range        | Requested entries form a contiguous run     | $O(1+K/B)$ block reads                                                            |
| Indexed lookup or range | A usable B-tree index covers the lookup key | $O(\log_B N+K/B)$ index page reads, plus row fetches for an index that needs them |
| Scan and filter         | Space supports a scan                       | $O(N/B)$ page reads and $O(N)$ predicate evaluations                              |

| Additional metadata            | What a report needs to say                                                                            |
|--------------------------------|-------------------------------------------------------------------------------------------------------|
| Parallel read/write throughput | Operations/s and bytes/s versus concurrency, with operation size, access pattern, and read/write mix  |
| Transactions per second        | Sustainable commits/s, transaction size and isolation level, and the scope that can commit atomically |
| Capacity                       | Usable and currently occupied bytes, per-object limits, and the storage resource shared by mounts     |

Capacity can rule out a candidate. Count indexes, copies, and temporary staging data in that
check. Operation and transaction capabilities also constrain feasibility. Treat throughput
and operation costs as measurements for a stated workload and time, and keep unknowns explicit.
Two routes to the same disk or two memspaces in one JVM draw from shared resources.

The treasurer prices candidates for both compiler branches. The result can keep one-time
movement, recurring requests, wire bytes, storage, and estimated latency in their own units.
The caller or optimization policy can apply an objective to those costs. For weather, moving
the temperature column to one owner can make a temperature sum local. The same move can make
paired name and temperature reads cross peers. The estimated mix of those reads determines
which candidate costs less. `Analyzer` measurements can refine the estimates. An
`explain()` extension can show the chosen placement, its constraints, and where the observed
traffic differed from the forecast.
[Analyzer](../../src/main/java/studio/phaseshift/metatron/isa/m/mach/type/analyzer/Analyzer.java).

## Lowering to code and checking the result

Distribution is a program generated from the selected `struct::T`. The existing processor
executes the writes, using ordinary machine and space access. For example, a program can
dispatch `x.to(<//0/data/staged/x>)`, `y.to(<//1/data/staged/y>)`, and
`z.to(<//2/data/staged/z>)` independently. Collect their results before exposing the
public view. Use owner-local addresses when a route has already placed an access.
[Processor](../../src/main/java/studio/phaseshift/metatron/isa/m/mach/type/Processor.java),
[AbstractSpace.write](../../src/main/java/studio/phaseshift/metatron/isa/AbstractSpace.java#L105).

A write can also carry representation parameters. The proposed
`z.to(<//2/data/staged/z?mimeq=application/zip>)` is a good test case for the encoding
contract. The current `mimeQ()` hook is a post-read conversion, and the ZIP serializer
supports an archive round trip for objects. Confirm which path performs the encoding and the
decoding before using that form for writes. The treasurer can count reduced wire bytes when
encoding precedes transmission, and reduced storage bytes when the destination retains the archive.
[QCollection.mimeQ](../../src/main/java/studio/phaseshift/metatron/furi/q/QCollection.java#L362),
[ObjZipSerializer](../../src/main/java/studio/phaseshift/metatron/isa/m/web/type/ObjZipSerializer.java),
[ObjZipSerializerTest](../../src/test/java/studio/phaseshift/metatron/isa/m/web/type/ObjZipSerializerTest.java).

The iso-referential checker tests whether the original and candidate recover the same values
and relationships for a stated family of reads. A peer-pinned read is placement-sensitive
and can be included explicitly. A practical test uses the regular evaluator.

1. Capture the expected answers over a stable source. For weather, include individual fields,
   the wildcard temperature read, and the paired read `*<R/+/{name:A,temp:B}>`, with `R`
   standing for the dataset root.
2. Stage the payloads and routes or links under a temporary root. Bind the checks to that root
   so that they reach the staged data.
3. Run the read family again. Compare bags by multiplicity, lists in order, and relations with
   their keys intact. Report mismatches with the read and both answers.

Swapping two stations' temperatures can preserve both the temperature bag and the sum
of 91. The paired read still catches the swap. The checker's result records the read family
so an explanation can say exactly what was checked.
[Ring Theoretic Distributed Structures](../articles/ring-theoretic-distributed-structures.md).

After successful writes and checks, the program publishes the reference view. Return that
view with the write receipts so callers can inspect where the payloads went. Retrying can
replace the same staged values or use another fresh root. Retrying an additive merge can
change multiplicity. An in-place migration with concurrent writers needs a cutover policy
that covers those writes. Publishing a fresh root only needs to expose its completed view.

## Where `law_shard` fits

`law_shard` is a **process** rewrite that already asks several **structure** questions.

1. The rule in `mInstSet` applies `Parts` for placed right-hand arguments, binds literal reads via
   `Shard.pureReads`, and lowers `PlanInterpreter.SHARD_PLAN`. The plan specifies where a cut can be
   made and which spans of the chain can run by place. `Law.Helper.combiner` supplies the fold that
   reunites partials. These are code semantics and stay on the process side.
   [Rule registration](../../src/main/java/studio/phaseshift/metatron/isa/m/mInstSet.java#L3579),
   [PlanInterpreter](../../src/main/java/studio/phaseshift/metatron/algebra/rewrite/plan/PlanInterpreter.java#L50),
   [PlanBuilder](../../src/main/java/studio/phaseshift/metatron/algebra/rewrite/plan/PlanBuilder.java),
   [Law](../../src/main/java/studio/phaseshift/metatron/algebra/Law.java).
2. The partitioner recognizes a statically bound, single literal auto-reference in the read's
   calling frame. It aligns and expands the named read and keeps tagged projections together.
   The assigner derives the parts from space routes. A replicated read keeps its logical name
   so each lane can read the copy where it runs.
   [Partitioner.Helper.written](../../src/main/java/studio/phaseshift/metatron/isa/m/mach/type/compiler/structure/Partitioner.java#L41),
   [AddressPartitioner](../../src/main/java/studio/phaseshift/metatron/isa/m/mach/type/compiler/structure/partitioner/AddressPartitioner.java#L52),
   [RouteAssigner](../../src/main/java/studio/phaseshift/metatron/isa/m/mach/type/compiler/structure/assigner/RouteAssigner.java#L113).
3. `BasicStructureCompiler.owners` groups owner-local read addresses into a record of
   `uri::T => uri::T`. Its helper sums each owner's terms in encounter order. The mtron
   instruction `(*::compiler/structure).owners(</data/weather>)` shows declared owners,
   including home and undialed peers. The rewrite supplies a resolver that canonicalizes
   equivalent addresses to the same eligible dialed peer before grouping. It leaves the
   original read in place when any required owner is unresolved or every owner is home.
   `Env` freezes peer and roster membership and origin authorities for a rewrite. Space
   routes, peer liveness, and capabilities are read separately.
   [StructureCompiler](../../src/main/java/studio/phaseshift/metatron/isa/m/mach/type/compiler/structure/StructureCompiler.java),
   [LocationResolver](../../src/main/java/studio/phaseshift/metatron/algebra/rewrite/LocationResolver.java),
   [Env](../../src/main/java/studio/phaseshift/metatron/algebra/rewrite/plan/Env.java).
4. `Parts` uses the assigner's weighted placement comparison to identify compatible layouts.
   The assigner pairs parts by owner for the converse-and-join case. The referencer supplies
   the owner-local addresses, and `Parts` emits the join lanes. `Shard` similarly emits
   owner-local `from()` and remote `cut()` lanes for
   addressed data, and uses `partition()` when a flowing stream is dealt. These instructions
   distribute execution. The structure branch uses the same processor to execute generated
   writes and publish references that future reads can follow.
   [Parts](../../src/main/java/studio/phaseshift/metatron/algebra/rewrite/plan/Parts.java),
   [Shard lane emission](../../src/main/java/studio/phaseshift/metatron/algebra/rewrite/plan/Shard.java#L496).

Share the placement answer before changing the emitter. A logical read with one local owner is a valid
structural result even though it produces no distributed code. A declared remote owner that lacks
`eval` may still support storage operations. The inspection record keeps those distinctions available before the rewrite
chooses lanes.

## First implementation

The read inspection slice exposes the four stages under `::compiler/structure`. The
partitioner yields `[parts=>[uri,...]]`. The assigner wraps each term in `place=>uri`
and retains the order of the parts. The referencer preserves that arrangement, and the
validator checks that each part states a place and an address. `law_shard` uses these
same stages before projecting the arrangement onto the peers that can execute its lanes.
The process stages remain accessible at their existing compiler addresses during this slice.

1. **Inspect.** Extract the literal read-to-placement derivation used by `law_shard` for the
   placer. Cover a concrete hash key, a wildcard, a field route, a copied value, a tagged
   projection, and a remote owner that cannot execute a lane. Verify that the rewrite sees
   the same owner-local reads and keeps its decision about when to emit lanes. A per-place
   projection also gives the console or portal a structural overlay on network topology.
   [LocationResolverTest](../../src/test/java/studio/phaseshift/metatron/algebra/rewrite/LocationResolverTest.java),
   [AcceptedPeerShardTest](../../src/test/java/studio/phaseshift/metatron/isa/m/mach/network/AcceptedPeerShardTest.java).
2. **Rewrite.** Build a dry-run `struct::T` for the weather name and temperature split. Then
   move a paged-string chunk and update the reference to it with the same referencer.
   Compare two feasible weather candidates against a scan-heavy and a lookup-heavy workload
   using declared cost data.
   [AbstractDistributedStructuresTest](../../src/test/java/studio/phaseshift/metatron/isa/m/mach/network/AbstractDistributedStructuresTest.java).
3. **Realize.** Lower the arrangement to `code::T` and run it through the processor. Stage the
   weather split, compare the logical paired reads, and publish the view. Exercise a refused
   write and a deliberate swap of two temperatures. The public reference should remain
   unpublished after either failure.
