# clmnSpace — a column-store Space, with Cassandra as its first backend

**Date:** 2026-12-01
**Status:** design (not yet implemented)
**Context:** `tbleSpace` (SQL), `dcmntSpace` (MongoDB), `grphSpace` (Gremlin) and `vecSpace` are all
`DataPath`-backed spaces. This document maps the same Space semantics onto a column store — Apache
Cassandra — and proposes `clmnSpace`, the `clmn` instruction set, and a Cassandra cluster as a
backend that metatron can distribute computation over.

---

## 0. Recommendation in one paragraph

Build `clmnSpace` as **`tbleSpace`'s twin on a CQL session**, not as a new kind of space: one
`clmn` package (`isa/m/db/clmn`) holding `clmnSpace` (extends `AbstractDataPathSpace<CqlSession>`,
implements `SchemaSpace`), `clmnInstSet`, and a `ClmnTableSchema` (the CQL analogue of
`ExistingTableSchema`). Map `db → keyspace`, `collection → CQL table`, `entry → partition key`,
`field → a promoted CQL column`, `extension → a path in the row's ext map<text,text>`, and park
the reserved/unknown namespace in a shard-bucketed `kv_store` table. One CQL table per collection,
created on first write; a short mono field becomes a native column (so `count`/`sum`/`where` can push
down), everything else — long names, poly values, later fields — lives in `ext` with no DDL. Do
**not** give the space a metatron placement function: Cassandra's token ring already places the
data, and metatron's job with this backend is to ship *computation* to machines that each hold a
client to the same ring.

The two rejected alternatives and the reasons are in §3.

---

## 1. Why a separate space and not a `tbleSpace` backend

`tbleSpace` is JDBC: `Connection`, `DatabaseMetaData`, `ResultSet`, `ObjSQLSerializer`, and a
`TypedKeyValueSchema`/`fURIAwareIndexedSchema` pair for the flat tier. Cassandra has no JDBC driver,
and CQL is not SQL:

| SQL / JDBC assumption in `tbleSpace` | Cassandra / CQL reality |
|---|---|
| `DriverManager.getConnection(jdbc:…)` | DataStax driver, `CqlSession.builder()` (binary protocol, no JDBC) |
| `CREATE TABLE` with arbitrary later columns | same statement exists, but the schema is *cluster* metadata (schema agreement) |
| `SELECT … WHERE` on any column | only partition/clustering key columns, or `ALLOW FILTERING`, or an index |
| `OFFSET n` | does not exist |
| `ORDER BY any column` | only clustering columns, and only within one partition for multi-row ordering |
| transactions, joins | none (single-partition batches only, LWT via Paxos) |
| `LIKE` for the flat kv prefix scan | no partition-key prefix scan without an index/filtering |

What *does* carry over, unchanged: the `DataPath` decomposition, the two-tier
structured/flat model, `SchemaSpace` inference, the pushdown registration recipe, and the
`AbstractSpace` read/write pipelines. That is exactly the size of the change: a new storage
adapter, not a new architecture.

---

## 2. The contracts a backend space must satisfy

These are the things `clmnSpace` must get right, with the code that enforces them.

### 2.1 The Space law — one read door, from which the whole tree is derived

`Space` is a small interface (`pattern`, `sjvm`, `routes`, `read`, `write`, `redirect`, plus the
`directReader`/`directWriter` pair). `AbstractSpace` supplies the `read`/`write` pipelines
(q-procs, routes, placed writes, root constraint). A concrete store supplies only
`directReader` and `directWriter`
(`Space.java:67-115`, `AbstractSpace.java:71-127`).

`Space.Helper.resolveRead` then derives **the whole logical tree** from `directReader` alone
(`Space.java:373-393`):

- an exact address answers what is stored there, else what the nearest stored poly above it holds
  there, else its subtree;
- `+` lists one level — implemented as `directReader.apply(address.extend("+"))` and grouped by
  depth (`Space.Helper.children`, `Space.java:617-653`);
- `#` answers only leaves, at full flattened URIs (`Space.java:661-683`);
- a trailing `/` names the relation `x => *x`.

**Consequence for clmnSpace:** `directReader` must answer, at minimum,
`collection/entry/field` (exact), `collection/entry` (exact row), `level/+` (list one level) and
`level/#` (everything below). It never needs to implement `+` itself: `AbstractDataPathSpace.flat`
already turns a `#`-style scan into the `+` listing (`AbstractDataPathSpace.java:136-152`), and
`Space.Helper.children` unrolls a poly held at an address into its keys.

### 2.2 The write door — nested writes are read-modify-write of the nearest stored poly

`Space.Helper.resolveWrite` (`Space.java:720-798`) first asks `directReader(vid)` whether something
is stored at the address; if not, it finds the nearest stored poly above it and writes the modified
poly back at *that* base address. So:

- a write to `collection/entry/field` when `field` exists → one cell write;
- a write to `collection/entry/field/sub` where `field` holds a rec → **rewrite of the `field` cell**
  (the column value), not of the row;
- a write to `collection/entry/newfield` → the base poly is the row at `entry`, so the **whole row**
  is rewritten (and the column must be added by DDL first).

That is precisely Cassandra's cell/row upsert model, with no space-side magic needed. One constraint
follows and must be respected by the physical model: `resolveWrite` writes only into a **stored**
poly (`locateBasePoly`, `Space.java:881-896`), never into a derived subtree. So `entry` must be a
stored row (the wide model guarantees it) and `entry/field/sub` is writable only when `entry/field`
holds a stored value — which the wide model also guarantees, because a field's cell *is* stored.

### 2.3 `SchemaSpace` — collections and fields

`SchemaSpace` requires `collections()` (what the store holds) and `fields(collection)` (the fold
`SchemaSpace.Helper.fields(Stream)` over the collection's records) (`SchemaSpace.java:63-75`).
`Helper` then infers a collection's type lazily, declares it at the
collection's `?typeq` (`<collection>?typeq`), widens it on write, and refuses writes to a declared type
(`SchemaSpace.java:126-378`). Cassandra gives `collections()` cheaply from `system_schema.tables`;
`fields()` is a fold (see §6).

### 2.4 The two-tier flat namespace

`AbstractDataPathSpace` (`AbstractDataPathSpace.java:57-224`) gives every data-path space a
reserved flat namespace plus a deduced one:

- `isFlatRead` / `isFlatWrite`: reserved first segment, or an unknown collection; a deduced flat
  write needs **2+ segments and a non-Rec value** (`:158-176`);
- `flat()` answers a `+` level from one scan of everything below it (`:136-152`);
- `migrateFlatToStructured` promotes flat entries when a collection's first rec arrives (`:186-206`).

A space may decline the whole two-tier model: `vecSpace` extends `AbstractSpace` directly, not
`AbstractDataPathSpace`, and folds entry/field/extension into one document id (`vecSpace.java:75,
137`). clmnSpace should **not** decline it — the flat tier is what the deduced-flat contract rows
exercise, and Cassandra is a perfectly good place for a `kv_store` table.

### 2.5 Push-down

`DBRewriteBuilder.forDatabase(SpaceClass)` matches an instruction sequence in front of a `from`/`at`
and replaces it with a native op (`DBRewriteBuilder.java:96-223`). `CommonRewrites` defines the
17 generic rewrites; each space registers the bodies it can honor (see §7).

### 2.6 The test contracts a new space inherits

| test contract | what it proves |
|---|---|
| `AbstractSpaceTest` (via `AbstractDataPathTest` / `AbstractDataPathSpaceTest`) | the Space law: factorization-invariance, `+`/`#`/interior reads, list/nest/leaf laws, flat deduction and migration |
| `SchemaSpaceTestContract` | declared vs inferred collection types, widening, refusal |
| `CommonRewritesTestContract` | every pushdown rewrite answers as the walk it stands in for |
| `IncrQTest` | `?incrq` (deferred; see §10) |
| `AbstractMultiServerSingleSpaceTest` | one backend, N forked satellites, code shipped to each (the distributed proof) |

The harness is concrete, not aspirational. `CassandraClmnSpaceTest extends AbstractDataPathSpaceTest`
must supply `super(baseURI, () -> clmnSpace.of(...))`, `deducedBaseUri()`, `testUri()`,
`getTestDataUriPrefix()`, `make(expr, Method)`, `supportsLosslessFlatMigration()`,
`dropDeducedCollection()`, `expectWriteRejection()`, and the `schemaCollection`/`seedCollection` pair
— and `seedCollection` must write **past the space**, straight into the store, or discovery of a
collection created outside the space is never exercised.

Skips are declared with `@SkipRegexTest` (`src/test/java/…/SkipRegexTest.java:78`), which composes
across the hierarchy; the row-level form matches invocation parameters. (`@SkipInheritedTests`,
named in `AGENTS.md`, does not exist.) The inherited law test is
`testReadsAreInvariantUnderFactorization`: every read × every layout, 13 structures, 226 rows — and
the only thing a store cannot derive is its own terms-vs-views distinction, which is the open
question behind the five base-class skips every space inherits.

### 2.7 Lifecycle obligations (the ones that bite after the first test run)

- **Mount order.** `AbstractSpace`'s constructor registers the space in the machine's memory
  *before the subclass body runs*, so a constructor that throws leaves a half-built space claiming
  its vid. Build through `Space.Helper.construct` (as `tbleSpace.of` does, `tbleSpace.java:149`)
  and make `SchemaSpace.Helper.mount(this)` the **last** statement of the constructor.
- **`close()` runs both halves.** `SchemaSpace`'s `close()` default shadows `Space`'s, so a space
  that overrides `close()` must end with `try { SchemaSpace.super.close(); } finally {
  super.close(); }` (`tbleSpace.java:209-218`) or it stays mounted — and answering — after
  teardown.
- **A declared q-proc is a promise.** `QProc.Helper.checkQProcs` refuses a query the space does not
  speak, so a config that says `q => [incrq::[=>]]` requires the space to implement incrq. Phase 0
  declares none.
- **Round-trip fidelity is a duty.** Every `Obj` written must read back equal: use
  `ObjmtronSerializer` (lossless, carries tids, coefficients and codes), or accept that the store's
  native encoding drops what it cannot express — the rows other spaces skip in `AbstractSpaceTest`
  are exactly those losses.

---

## 3. Address mapping, and the two physical models we rejected

`DataPath` is the database's theory (`docs/design/db-pushdown-plan-architecture.md` §2): it
normalizes any URI into

```
/db/collection/entry/field/extension...
```

The mapping to Cassandra is:

| metatron | DataPath role | Cassandra |
|---|---|---|
| `keyspace` | `db` | keyspace (one per space instance) |
| collection | `collection` | **CQL table** |
| entry / row / document | `entry` | **partition key value** (the row's identity) |
| field / column | `field` | a **promoted CQL column** when it fits one (`mono`, short name), else a key in `ext` |
| sub-field / nested path | `extension` | the tail of the `ext` key (or of the promoted cell), mtron-serialized |
| reserved/unknown namespace | flat tier | shard-bucketed `kv_store`, keyed by the whole path |

That is one row per entry and one cell per field: a **wide row** in the DataPath sense, with the
fields a CQL column cannot carry (long names, poly values, later additions) held in one per-row map
whose keys are their paths. §4 explains why the split is forced rather than chosen.

### 3.1 Rejected: one tall table `(entry, field) -> value` per collection

The classic "dynamic column family" (`PRIMARY KEY ((entry), field)`, one cell per row) is the most
schema-free option and would make every field write a single upsert. It was rejected because:

- **entry identity is lost to push-down.** `SELECT COUNT(*)` counts *cells*, not entries; a correct
  entry count needs `COUNT(DISTINCT entry)`, which CQL does not have, or a row-marker convention.
  `from.count` is the most-used rewrite in the codebase; a backend that cannot answer it natively
  fails the pushdown contract in its cheapest case.
- **values are untyped** (`text`/`blob`), so `SUM`, `AVG` and `ORDER BY` over a field are
  impossible: aggregates in CQL apply to *columns of selected rows*, not to values selected by
  another column.
- `fields()` and every `+` listing become scans of the whole table with a filter, not a partition
  read or a metadata read.

The tall model is the right shape for a *single-collection* high-cardinality store, and it is noted
as an open option if DDL churn becomes the problem (§10).

### 3.2 Rejected: reuse `tbleSpace` with a Cassandra JDBC driver

No maintained open-source Cassandra JDBC driver exists; the commercial ones are not an option for
this tree. And even with one, the SQL assumptions in §1 (OFFSET, ORDER BY, WHERE, LIKE) would fail
at runtime in ways the push-down guards do not model.

---

## 4. The physical model

### 4.1 Keyspace

One keyspace per mounted space. Name from config (`keyspace`), default derived from the space's vid.

```sql
CREATE KEYSPACE IF NOT EXISTS metatron
  WITH replication = {'class': 'NetworkTopologyStrategy', 'dc1': 3}
   AND durable_writes = true;
-- dev / single node: {'class': 'SimpleStrategy', 'replication_factor': 1}
```

The driver requires a local datacenter, so `datacenter` is a config key too (the driver's
`local-datacenter`), defaulting to the keyspace's first DC.

### 4.2 One table per collection — three kinds of cell

```sql
CREATE TABLE IF NOT EXISTS metatron.person (
  e      text,               -- the entry (DataPath.entry): the partition key
  f_name text,               -- promoted: a short mono field, native type, pushdown-able
  f_age  bigint,
  ext    map<text, text>,    -- everything else: one key per top-level field name
  PRIMARY KEY (e)
);
```

- **Row identity = the `entry` string** (Mongo's `_id` analogue). A `DataPath` entry is one segment
  by construction, so an identity that spans segments is the `vecSpace` pattern
  (`vecSpace.java:133-145`), not this one: clmnSpace's entry is exactly one path segment.
- **Promoted columns** are for a field that is a mono type, has a short ASCII name, and is read or
  filtered often. They are what makes `count`/`sum`/`where`/`select` push-down possible, because CQL
  aggregates and predicates only see columns.
- **`ext`** is a **non-frozen** `map<text, text>`: every key is its own cell, so a top-level field is
  written, read, TTL'd and deleted without DDL, and without rewriting the row's other cells. It holds
  everything that does not fit a promoted column: long names, poly values (the mtron serializer's
  text), and any field that appears after the table was created. **One key per top-level field**: a
  poly value is serialized whole, and a write below it rewrites that field's cell, because the Space
  write door only writes into a *stored* poly (§2.2).
- **Sparse cells are free** in Cassandra: a row missing `age` stores no cell for it. So a collection
  whose records have different field sets is one table with absent cells, not a schema problem —
  the reason `CREATE`/`ALTER` on first write is cheap in practice.
- **`PRIMARY KEY (e)` with no other column is legal**, so a collection whose first write is a bare
  id needs no placeholder column.

### 4.3 Column names, types, and the one catalog

Two CQL rules shape the mapping, and neither is negotiable:

1. **A column name is capped at 48 characters** by the CQL grammar (and unquoted names fold to
   lowercase). A metatron field name is a URI segment and can be longer, or contain characters an
   identifier cannot. So a promoted column is `f_` + an encoded, lowercased name, and the encoding is
   recorded — the field's real name never has to survive as an identifier.
2. **There is no schema-less write.** An unknown column is an error, and `ALTER TABLE ADD` — while
   O(1) — is a cluster-wide serialized schema change, so DDL must stay off the hot write path. That
   is exactly why `ext` exists: new/odd/poly fields land there with no DDL at all.

| mtron | promoted CQL column | in `ext` | note |
|---|---|---|---|
| `bool` | `boolean` | text | |
| `int` (incl. `nat`, refinements) | `bigint` | text | 64-bit; an int wider than long is `text` |
| `real` | `double` | text | |
| `str` | `text` | text | |
| `bytes` | `blob` | text (base64/mtron) | |
| `uri`, `tid`, `inst`, `code`, `rec`, `lst`, `rel` | — (not promotable) | **serialized text** | `ObjmtronSerializer`, lossless, the same encoding tble already writes |
| a field whose type *changes* | widen the column to `text` | — | the `ExistingTableSchema` "widen to TEXT" precedent (`:786-860`) |

One catalog table serves both jobs (the field set, and the tid of a promoted column):

```sql
CREATE TABLE IF NOT EXISTS metatron._field (
  collection     text,
  path           text,   -- the metatron field path (field + extension, '/'-joined)
  column         text,   -- the promoted CQL column name, or null when the value lives in ext
  obj_tid        text,   -- the metatron tid to stamp on read
  ref_collection text,   -- when the field holds an auto_from: the collection it points into
  PRIMARY KEY ((collection), path)
);
```

`ref_collection` is what lets a reader rebuild `auto_from(<collection>/<id>)` from a stored id —
the role tble's `_mtron_meta.ref_table` plays (§4.5).

It is written on the write path and read once per collection (cached). It has two consumers:
`fields(collection)` (§6) and the reader that must restore a `nat` from a `bigint`.

### 4.4 The flat tier and the counter table

The flat namespace is a key-prefix space, so a whole collection under one partition would be the
classic Cassandra trap (one partition holding millions of cells, 10–100× the documented
100k-cell/100MB guidance). The partition key is therefore bucketed:

```sql
CREATE TABLE IF NOT EXISTS metatron.kv_store (
  c text,     -- the collection (first path segment)
  s int,      -- the shard: crc32(path) % 32
  p text,     -- the whole space-relative path
  v text,     -- the value, mtron-serialized
  t text,     -- its tid
  PRIMARY KEY ((c, s), p)
);
```

- an exact read/write derives `(c, s)` from the path → one partition read/write;
- a `collection/#` or `collection/+` scan fans out N=32 async single-partition **range** scans (each
  ordered by `p`), which is a bounded scan, not a full-table one;
- `PRIMARY KEY ((c), p)` is the trap (one partition = the whole collection); `PRIMARY KEY ((p))` is
  the no-scan pure-KV mode.

```sql
-- phase 3 (?incrq): counters cannot share a table with normal columns
CREATE TABLE IF NOT EXISTS metatron._mtron_counter (
  name text PRIMARY KEY,
  c    counter
);
```

`kv_store`'s bucketed partition key is what makes both access shapes single-partition: an exact
read/write derives `(c, s)` from the path, and a prefix scan (`flat()`, `scanFlat`, migration) fans
out the 32 shards as async range scans over `p`. The shard count is a config constant (`shards`,
default 32), not a table property, so it can only change with a migration — pick it once.

### 4.5 References (`auto_from`): the foreign key, the DBRef, and the edge

`!*<uri>` is metatron's lazy pointer: the stored value is the target's *address*, and it is
dereferenced on access (`Obj.autoResolve` fires only when the value itself is an auto inst, so a
row read stays lazy and a field read pays the dereference — `Space.java:392`). Each backend
realizes the same idea differently:

| backend | what is stored | read | enforced |
|---|---|---|---|
| `tble` | the referenced PK in a typed column; the target table/column in `_mtron_meta.ref_table` | re-wrapped as `auto_from(<space>:table/id)` | a real SQL FK, when declared |
| `dcmnt` | a native DBRef `{$ref: <collection>, $id: <id>}`; cross-space `{$ref: "<scheme>:<collection>"}` | re-wrapped as `auto_from` | nothing |
| `grph` | a first-class edge; a cross-space pointer is a vertex with a serialized `auto_from` in its `:redirect` property | the endpoint traversal resolves it | nothing |

Cassandra has **no foreign key, no DBRef, no join, and no referential integrity** — a reference is
just data. So the design answers three questions: what to persist, how to answer the reverse
query, and what integrity to claim.

**(a) What to persist.** A reference is `(target collection, target entry)`, plus the target's space
when it points elsewhere. Three shapes, in order of how often they are the right one:

```sql
ALTER TABLE person ADD f_manager uuid;   -- (1) the target's entry as a typed column
-- the target collection is metadata: _field.ref_collection (see §4.3)
```

1. **A promoted typed column + `_field.ref_collection`** — tble's shape. The id is a real typed
   column, so `WHERE f_manager = ?` and an SAI index both work, and the collection stays metadata.
   This is the default when references are *queried*.
2. **A `frozen<tuple<text, text>>` (or a UDT `ref {collection, id}`)** — the DBRef shape:
   self-describing, one cell, no catalog. It is frozen, so there is no predicate on its parts; this
   is the right choice when references are only *read*.
3. **`text` holding the full URI** — only for **cross-space** pointers (`!*grph:V/1`), which no
   collection/entry pair describes. Always the escape hatch, never the default.

On read the store wraps the persisted pair back into `auto_from`, exactly as tble and dcmnt do, so
laziness holds: a row read answers `[…, manager => !*clmn:person/7]`, and `>>manager` costs one
partition read. That N+1 is the design, not a defect — the alternative (resolving every pointer on
read) is a join, which Cassandra cannot do and the other backends do not do either.

**(b) The reverse query is the edge.** "Who points at me" has no FK index to ride. Cassandra's two
honest answers:

```sql
-- (1) an index on the reference column: equality/numeric range, SELECT-only
CREATE CUSTOM INDEX ON person (f_manager) USING 'StorageAttachedIndex';

-- (2) an adjacency table, written beside the data: this IS the edge list
CREATE TABLE _ref     (target text, source text, path text, PRIMARY KEY ((target), source, path));
CREATE TABLE _ref_out (source text, path text, target text, PRIMARY KEY ((source), path, target));
```

`_ref` is a graph's edge table with the names changed: `source`/`target` are the endpoints and
`path` is the label. In a graph store the edge is first-class; in a column store it is this row,
*derived from* the pointer. So `auto_from` and the edge are two faces of one fact — the pointer is
what the record holds, the adjacency row is what makes it traversable (`_ref_out` is the
out-traversal, `_ref` the in-traversal).

**(c) Integrity is soft.** Nothing in Cassandra refuses a dangling pointer, no delete cascades, and
the store cannot check the target without a second partition read that would be advisory anyway
(§14). tble's real SQL foreign key is the one guarantee clmnSpace cannot match, and the design
should say so rather than pretend otherwise. Two mechanical consequences:

- a reference and its `_ref` row live in **different partitions**, so they cannot be written
  atomically (only single-partition batches are) — the index can lag a failed write, and a repair
  pass is the honest fix;
- a dangling pointer reads `noobj` and a re-point is a normal cell write (no constraint to
  violate).

Finally, type inference must report the **pointer's declared type**, not the stored id's type:
tble's `fields()` types an FK column as `isa_(<target>).auto_from_(id::T)` (`ExistingTableSchema`),
and clmnSpace's `_field`-based `fields()` must do the same for `ref_collection` columns.

---

## 5. Reads and writes, shape by shape

`directReader` and `directWriter` mirror `tbleSpace`'s structure: route the vid through the space,
prepend the keyspace, decompose to a `DataPath`, then dispatch.

```
aligned = Space.Helper.routeFromSpace(pattern, routes())
dp      = DataPath.of(f(keyspace).extend(aligned))
```

| DataPath shape | read (CQL) | write (CQL) |
|---|---|---|
| `collection` (no entry) | the collection's declared/inferred type (`resolveCollectionSchema`) | a `Type` written here declares the collection (`SchemaSpace.Helper.admit`) |
| `collection/entry` | `SELECT * FROM t WHERE e = ?` → one rec: promoted columns plus the `ext` map's entries | upsert the row: one `INSERT` for promoted cells, one `UPDATE … SET ext = ?` for the rest |
| `collection/entry/field` | promoted: `SELECT f_x FROM t WHERE e = ?`; otherwise `SELECT ext['path'] FROM t WHERE e = ?` | promoted: `UPDATE t SET f_x = ? WHERE e = ?`; otherwise `UPDATE t SET ext['path'] = ? WHERE e = ?` — **no DDL** |
| `collection/entry/field/…` (extension) | the field's cell (promoted column or `ext['field']`), then navigate inside it (`DataPath.navigateWithin`) | read-modify-write of that one cell (`resolveWrite` hands the base poly back at `entry/field`) — nested structure never becomes a second cell |
| `collection/+` | `SELECT e FROM t` (each row is one partition), one `IdObj` per entry | wildcard write expands to matches, then writes each (`tbleSpace.directWriter`) |
| `collection/entry/+` | the row's **non-null** promoted cells ∪ the first segments of its `ext` keys — not the table's declared columns, which would list fields *this* entry does not have | — |
| `collection/#`, `level/#` | `SELECT * FROM t` (full scan) then `flat()`/`Space.Helper.nest` | — |
| reserved / unknown collection | `flat()` over `kv_store` (32 shard range scans) | `writeFlat` |
| delete (`noobj`) | — | `DELETE FROM t WHERE e = ?` (row), `DELETE f_x FROM t WHERE e = ?` (promoted cell), `DELETE ext['path'] FROM t WHERE e = ?`; `kv_store` delete |

Notes that will bite during implementation:

1. **The write door reads first.** `resolveWrite` calls `directReader(vid)` to decide
   existed-vs-not, so every write pays one read (one partition read; cheap).
2. **`null` means absent, and you cannot write one.** A CQL column that was never written comes back
   as `null`; the reader must answer **no `IdObj`** for it (not `noobj` as a stored value), and a row
   read must drop null cells from the rec. In the other direction, `INSERT … null` writes no cell at
   all, so a value can only be *cleared* with a `DELETE` (a tombstone, purged after
   `gc_grace_seconds`). `noobj` therefore maps to `DELETE`, never to an upsert.
3. **Wildcard writes are per-match.** `directWriter` sees `pattern.hasPattern()` and re-writes each
   concrete address — the same code tble uses (`tbleSpace.java:412-421`).
4. **DDL stays off the write path.** A field that does not fit a promoted column goes straight to
   `ext` with no schema change; promotion is a deliberate later step (`ALTER TABLE ADD`, then update
   `_field`), never something a user write triggers implicitly. A promotion is a cluster-wide
   serialized schema change, so doing it per-write turns a data workload into a DDL workload.
5. **A rec write should be one statement per row.** Do not use `INSERT` with only some columns and
   expect the rest to survive — CQL upserts per column, but read §2.2: the space-level RMW decides
   what "the whole row" is, so the writer receives either the whole rec (write all its columns) or a
   cell (write that column). Both are single statements; a multi-column row write is one
   `INSERT INTO t (e, a, b) VALUES (?, ?, ?)`.
6. **A single-partition batch is atomic.** When a row write must touch several columns that the
   rec splits into separate statements, use `BEGIN UNLOGGED BATCH … APPLY BATCH` on the same
   partition key; never batch across partitions.
7. **`directWriter` returns the obj with the aligned vid**, as tble does
   (`tbleSpace.java:477-480`), so an auto-addressed write can report where it landed.
8. **Collection names are lowercased** for the CQL identifier (tble lowercases table names;
   `tbleSpace.java:440`), and quoted when they are not plain identifiers.

---

## 6. Schema: discovery, creation, widening

- `collections()` = `SELECT table_name FROM system_schema.tables WHERE keyspace_name = ?`, minus
  `kv_store`, `_field`, `_mtron_counter`. O(partition of metadata), cached with invalidation on
  DDL.
- `isStructuredCollection(relativePath)` = the first segment names one of those tables (the
  `ExistingTableSchema.isTablePath` role).
- `fields(collection)` = the `_field` catalog ∪ the promoted columns from `system_schema.columns`,
  **folding records only as a fallback**. The fold (`SchemaSpace.Helper.fields(records)`, the tble
  way, `ExistingTableSchema.fields:1603-1633`) is what makes required-ness real, but it is a full
  scan; the catalog makes it O(1). The fallback is not optional: the test harness's `seedCollection`
  deliberately writes **past** the space, and an empty or behind catalog must still answer the truth.
- Create-on-first-write: the first rec write to `collection/entry` creates the table from the rec's
  *promotable* fields (`admit` first, so a declared type is honored); everything else goes to `ext`.
  Promotion of a later field is a deliberate `ALTER TABLE … ADD` plus a `_field` update — never an
  implicit consequence of a user write (§5 note 4). A type conflict widens the column to `text`
  (the tble precedent).
- The keyspace and the four reserved tables (`kv_store`, `_field`, `_mtron_counter`, and the schema
  instset's own mount point) are created when the space mounts, before
  `SchemaSpace.Helper.mount(this)`. Because the partitioned `kv_store`'s shard count is fixed in the
  table's primary key, it is chosen once, at creation.

**Deferred:** tble's foreign-key plumbing (`auto_from`, which tble keeps in `_mtron_meta`) is not part of phase 1;
`auto_from` values serialize to text and round-trip as data, so no behavior is lost except lazy
pointer resolution.

---

## 7. Push-down: what CQL can honor

`CommonRewrites` defines 17 rewrites (`CommonRewrites.java`). Their CQL fate:

| rewrite | CQL | register? |
|---|---|---|
| `from_count` | `SELECT COUNT(*) FROM t` — rows are entries, so this is right | ✅ |
| `from_where_count` | count with the same WHERE caveat | ✅ (gated) |
| `from_sum`, `from_rshift_sum` | `SELECT SUM(f_x) FROM t` — a **promoted numeric column** only; `ext` values are text and invisible to aggregates | ✅ (gated) |
| `from_mean` | `SELECT CAST(AVG(f_x) AS double) FROM t` — `avg(int)` truncates in CQL, so the cast is not cosmetic | ✅ (gated) |
| `from_take` | `LIMIT n` | ✅ |
| `from_select` | column projection (promoted columns; `ext` is one column and stays whole) | ✅ |
| `from_where` | `WHERE <pred>` — the partition key, or one SAI-indexed column with equality/numeric range; CQL has no `OR` and no predicate on `ext` map values | ✅ (gated) |
| `from_where_limit` | `WHERE … LIMIT n` | ✅ (gated) |
| `from_skip`, `from_skip_take`, `from_where_skip`, `from_where_skip_take`, `from_where_order_skip` | **no OFFSET in CQL** (five skip-flavored rewrites; `PER PARTITION LIMIT` is not a substitute) | ❌ |
| `from_order`, `from_where_order`, `from_where_order_skip` | `ORDER BY` only when the partition key is restricted by `=`/`IN`, and only the clustering order or its exact reverse | ❌ |
| `from_dedup` | `DISTINCT` only on partition-key/static columns, and it must name all PK columns; not a field dedup | ❌ |
| kv `from_count`/`from_limit` on `kv_store` | `SELECT COUNT(*)` / `LIMIT` over the 32 shard partitions — bounded, but still a scan | ✅ (documented cost) |

The gate matters more than the table. Every rewrite already has `matchFromOrAt(reads)`
(`DBRewriteBuilder.java:171-194`): a plan stands in only for a source that reads `collection/+`
and nothing below it. `clmnSpace` adds a space predicate of its own: for `where`, the predicate's
fields must all be the partition key or SAI-indexed columns (SAI is SELECT-only — it cannot back an
`UPDATE`/`DELETE` predicate); for `sum`/`mean`, the field must be a promoted numeric column. A
declined rewrite falls back to the walk, which is the correct answer, just slower. That refusal is
deliberate: emulating `skip` or `order` inside the space would make an unbounded scan look like a
push-down.

Registration is the same recipe as tble: a `clmnInstSet` (`/m/db/clmn`) that declares the native CQL
instruction (e.g. `?cql`) and the rewrite ops, and registers the type constructor that builds the
space. The native bodies call a thin `clmnSpace.cql(String, Object…)` that returns `Obj` rows, the
analogue of `tbleSpace.sql(...)` (`tbleSpace.java:353-401`).

**What the push-down buys in a distributed store** is not only fewer bytes on the wire: a count or
a sum pushed down runs as one scatter-gather inside the ring, coordinated by a Cassandra node,
instead of shipping every row to the metatron JVM.

### 7.1 The registration recipe, concretely

`clmnInstSet` declares the ops in `uri(REWRITE), lst(...)` inside `setup()` and does nothing else —
`instset().rewrites()` collects them (`tbleInstSet.java:67-69, 182`). One call per capability:

```java
CommonRewrites.countRewrite(clmnSpace.class,
    CLMN_ISA_REWRITE_TID.extend("cql_count"),
    (space, dp) -> space.count(dp.collection()),   // NativeOptimization
    guard);                                        // BiPredicate<clmnSpace, List<Inst>>
// … cql_sum / cql_sum_column / cql_mean / cql_limit / cql_select / cql_where /
//    cql_where_count / cql_where_limit, and cql_kv_count / cql_kv_limit on kv_store
```

The knobs a CQL store should register: `cql_count`, `cql_sum`, `cql_sum_column`, `cql_mean`,
`cql_limit`, `cql_select`, `cql_where`, `cql_where_count`, `cql_where_limit`, and (flat tier)
`cql_kv_count`, `cql_kv_limit`. It must **not** register `cql_offset`/`cql_offset_limit` (no
OFFSET), `cql_order` (no clustering column), `cql_distinct` (partition-key-only), nor the three
composites that are registered-but-inert in tble — `whereOffsetRewrite`, `whereOrderRewrite`,
`whereOrderOffsetRewrite` are identity rewriters gated on ticket `t-mw19gny3-hhgle5`
(`CommonRewrites.java:1456,1540,1641`).

Definition of done: `isa.rewrites()` returns the ops, the fixpoint applies them, and a chain off the
space is left untouched (`DBRewriteBuilderTest:79-82`), plus the `CommonRewritesTestContract` rows.

Three recipe gotchas:

1. **Do NOT override `dataPath(fURI routed)`.** A clmnSpace's routed path has lost the space prefix,
   so the inherited `DataPath.withoutDB` (`AbstractDataPathSpace.java:75`) is correct — unlike grph,
   whose routed paths keep `/g` (`grphSpace.java:749`). `DBRewriteBuilder.sourcePath`
   (`DBRewriteBuilder.java:229`) consults this method, and a wrong answer pushes down against the
   wrong collection.
2. **`where` needs a formatter.** `SQLRewriteUtils`, `MQLRewriteUtils` and `GremlinRewriteUtils` all
   parse the same SQL-like clause string, so a `CQLRewriteUtils` is close to `SQLRewriteUtils` with
   CQL identifiers — and its guard is where the key/indexed-column rule lives (§7 table).
3. **The plan-engine migration has not happened.** There is no `route(native)` in
   `Placement.Shape`; `docs/design/db-pushdown-plan-architecture.md` is still the target, not the
   present. Keep using `DBRewriteBuilder`.

### 7.2 One design detail worth knowing before writing the space

`DataPath`'s parallel schema map (`DataPath.type`/`typeOf`, `DataPath.java:121-136`) has **no callers
in `src/main`**; both `resolveDataPath` implementations return a bare `DataPath`. clmnSpace does not
need to populate it, and `DataPath.db` is only ever *injected* by a space
(`tbleSpace.java:427,516`; `dcmntSpace.java:279`) — clmnSpace injects its keyspace exactly the same
way.

---

## 8. Distribution: the store places, metatron computes

There are two independent distribution layers, and the design rule is that they do not nest.

- **Cassandra's layer:** partition key → token → replica set; the driver's token-aware load
  balancer sends each statement to a replica; replication factor and consistency decide how many
  nodes answer. This is a complete placement function.
- **metatron's layer:** peers, routes, `?hop`, `partition()`/`hash()` placement functions, and
  `Space.Helper.places`/`reach` (`Space.java`, `AbstractSpace.write`). It exists for data whose
  placement metatron must choose (memSpace across peers).

**The rule:** a `clmnSpace` carries **no placement function** in its `route`. `Space.Helper.places`
then answers empty, reads and writes stay at the space instance, and the driver does the placement.
Sharding a clmnSpace with `partition(hash(...))` would be a second hash of the same data — it would
scatter a partition that Cassandra already co-locates, and it would make `collection/+` a metatron
gather of per-lane scans. So: no `hash()` route, no `?hop` on clmn addresses, and `partition()` over
a clmnSpace source is documented as a metatron-level scatter that the user asks for explicitly, not
something the space does.

Three facts from the distribution layer make this the only sound choice, not merely the tidy one:

- **A space's host is never part of its authority.** `Network.Helper.authorities()` is "a listener's
  socket, never a backend's host … a space's host is what it dials OUT to — a tblespace's is its
  database, and carries the login" (`Network.java:830-849`). So a clmn address never takes the
  network's authority dispatch and the space is local by construction — which is exactly right, since
  every machine must be able to answer any key.
- **Push-down runs before distribution.** `law_shard`/`law_bsp` are registered after the DB rewrites,
  and the comment says why: "a fold pushed into its store is no fold to deal" (`mInstSet.java:1703-1705,
  1947`). A store-computable count/sum therefore never reaches the shard.
- **A metatron-level shard of the ring is unsound, in all three shapes.** Placement is rendezvous
  hashing over the places you *name* (`PlaceSet`/`Hash`), while Cassandra's is a murmur3 token ring
  over nodes; a place must also be a host-bearing address a dialed peer serves. So: route-as-placement
  over per-node readers (B1) needs every ring node to also be a metatron peer with a disjoint range;
  plain dialed peers (B2) have no owner lane for a host-less address and fall back to the partition
  barrier — pull the whole store home, then deal it out (correct, but n× movement and no push-down);
  and `?split=owner` / replicated lanes (B3) genuinely **double-count**, because a partial reduce
  erases vids and nothing can deduplicate afterwards (`distributed-patterns-menu.md:121-122`).

**How a distributed metatron runs on it** is `AbstractMultiServerSingleSpaceTest`: a backend is
started once (`startBackend`), each forked satellite mounts the same space **from the config in its
shipped workload** (`spaceSource()` — host/driver/route), and the master ships one computation per
partition to each satellite. The master does **all** the DDL and writes the result rows; a satellite
mounts a space that is ready to read and write and performs no implicit DDL (a schema change from a
forked JVM must be visible to the master's connection, and creating tables on every satellite would
race). MariaDB's subclass supplies only the backend and the space source
(`MariaDBMultiServerSingleSpaceTest.java`); the Cassandra analogue is
`CassandraMultiServerSingleSpaceTest` with `spaceSource()` naming the contact points and keyspace.
The satellites are clients to the same keyspace; Cassandra replicates and resolves consistency; the
master never moves the data. Note what the fixture does *not* use: no `branch`, no `partition`, no
`hash`, no `?hop` — the "shard" is a partition *name* in the shipped code.

Config, therefore, is where the distribution policy lives:

```sql
host        => <cassandra://10.0.0.1:9042,10.0.0.2:9042>   -- contact points
keyspace    => 'metatron'
datacenter  => 'dc1'            -- the driver's local-datacenter: REQUIRED once contact points are given
consistency => 'LOCAL_QUORUM'   -- the driver's default is LOCAL_ONE; a space that needs read-your-writes sets this
rf          => '3'              -- used when the space creates the keyspace
```

Two driver facts belong to the config, not to tuning: the driver's default consistency is
**`LOCAL_ONE`** (a space that expects to read its own writes must raise it), and
`withLocalDatacenter(...)` is mandatory as soon as contact points are supplied — it is only inferred
when the driver is left to discover nodes itself.

and `AbstractMultiServerSingleSpaceTest` then proves what the initiative in
`kp-7bad287b20d64b5ca130f4ce82d0dfea` calls "authority-pushed computation over real backends" — the
compute runs on the satellite, the data stays in the store.

### 8.1 What of the ring-theoretic infrastructure can live in the store

[`docs/articles/ring-theoretic-distributed-computing.md`](../articles/ring-theoretic-distributed-computing.md)
makes distribution a theorem of the stream ring: a floatable run distributes by right distributivity, a
cut by Theorem 19, and the shard identity, `s f r = (s₁ f r + ⋯ + sₖ f r) C(r)`, is the one rewrite.
Its *infrastructure* — the branch, the barrier, the hop budget, the tree, the superstep, the profile —
is what metatron builds to run that theorem over peers. A Cassandra-backed space changes which of
those it should build, because the store already owns some of them.

| article infrastructure | what the store already has | verdict |
|---|---|---|
| placement: `partition(hash(places) => lanes)`, `?hop` | murmur3 token ring, replication, token map | **defer** — the ring is the placement function; `?hop` is 0 for store-local data |
| lane slicing (A, B, D, E, W) | token-range scans, `WHERE token(pk) > ? AND token(pk) <= ?` | **push down** — a lane is a token range, not a hash deal |
| the barrier (the star's gather) | consistency level + the coordinator's scatter-gather | **defer per read** — but a quorum is not "every lane answered" |
| tree reduction (E) | the coordinator is the tree | **push down** — one CQL query replaces the metatron tree |
| the fold's books (J, L) | UDF/UDA, `CREATE AGGREGATE` | **push down what is expressible** — a UDA is `ℓ` then `φ`, but it runs at the coordinator, not per replica |
| parallel fan-out (D) | `executeAsync` + `allOf`, token-aware routing | **push down** — one request per range; the wait is the longest round trip |
| hedging (H) | `SpeculativeExecutionPolicy` | **push down** — idempotent reads only |
| top-k (K) | `PER PARTITION LIMIT k` | **half** — each partition's top k is native; the merge stays home |
| durable results (R) | a table keyed by run | **push down** — a partial's address is a partition |
| profile collation (U) | a table keyed by `(run, place)` | **push down** — the collated report is a partition read |
| BSP superstep (N) | a table keyed by `(run, iter, lane)` | **push down with a changed guarantee** — durable and resumable, not atomic |
| ordered fold (F), monad migration (Q), frame migration (T), matrix mult (M), generative runs (V) | none | **keep in metatron** |
| keyed reduce over arbitrary keys (G) | `GROUP BY` only on partition/clustering keys | **half** — key by the partition key and it is native, otherwise keep it |
| holistic books (median, exact distinct) | none | **keep** — a sketch is a blob merged in metatron |
| the barrier over *compute* lanes | none | **keep** — a quorum is a data barrier, not a lane barrier |

The three that matter most:

- **Token ranges are the deal.** A full-collection fold over a clmnSpace does not need `hash(places)`:
  split the ring's ranges across lanes and scan `WHERE token(e) > ? AND token(e) <= ?`. The store's ring
  *is* the placement function, so menu B (data-local shard) needs no metatron placement and `?hop`
  disappears for store-local data.
- **The coordinator is the tree.** Menu E (tree reduction) is one CQL query for store-local data; the
  metatron tree exists for data that is not in one store.
- **Durability is the store's gift.** Menu R (durable results) and N (BSP frontiers) have no
  implementation in the article; a table keyed by `(run, iter, lane)` gives both a durable, resumable
  superstep — at the cost that the barrier is a count (all lanes' rows exist), not a transaction.

Two limits keep this honest:

1. **A UDA runs at the coordinator**, over the rows the coordinator reads. It moves the fold into the
   database's JVM (no row shipping to metatron) but does not distribute it per replica — the
   scatter-gather bytes are unchanged. UDFs are also off by default (`enable_user_defined_functions`)
   and sandboxed, so this is opt-in infrastructure, not a default.
2. **A consistency level is a quorum of replicas**, not "every metatron lane answered". It is the right
   barrier for an idempotent fold (H) and the wrong one for a holistic fold, whose books are its whole
   part.

The interaction with push-down is the ordering the code already has: a fold the store can answer is a
shard identity with one place (the store), so it must lower *before* `law_shard` runs — "a fold pushed
into its store is no fold to deal" (`mInstSet.java:1703-1705`). What changes with a Cassandra backend is
that the *single* place is a whole ring, and its coordinator is the star's gather.

---

## 9. What Cassandra cannot do (and why that is not a contract violation)

- **No OFFSET**, so the five `skip`-flavored rewrites decline. `take`/`limit` still pushes down;
  `skip` walks.
- **No ORDER BY outside clustering columns**, so the three order rewrites decline. If ordered reads
  become important, the design extension is a *clustering key per declared sort field* (a second
  table, or `PRIMARY KEY (e, sortfield)`), not a change to the space.
- **No DISTINCT on values**, so `dedup` declines.
- **No joins and no cross-partition transactions.** Neither is part of the Space contract; a space
  read answers entries, it does not join collections.
- **No schema-less tables.** Collections are DDL-managed. Widening is online and cheap, but it is
  still a cluster schema change, so a workload that creates a new field on every write is the wrong
  workload for this backend — which is why new fields land in `ext` and never trigger DDL.
- **No NULL and no "clear a cell".** `INSERT … null` writes nothing; only a `DELETE` (tombstone)
  removes a cell, and the tombstone lingers for `gc_grace_seconds` (10 days by default). `noobj`
  therefore maps to `DELETE`, never to an upsert of a null.
- **LWT is Paxos** (`IF NOT EXISTS` is ~4 round trips at `SERIAL`), **batches are atomic only within
  one partition** (and the driver caps a batch at 65,536 statements), and **counters are
  all-or-nothing tables** with no TTL and no idempotence — which is exactly why `?incrq` is a phase-4
  design question rather than a one-line write.
- **Full scans are expensive** — `collection/+`, `#`, `fields()` inference and any `ALLOW FILTERING`
  query. The Space contract does not promise cost, and the same reads are scans for any store
  without an index (tble's `kv_store` scan, dcmnt's collection scan). Documenting the cost, and
  caching `collections()`/`fields()`, is the honest treatment.
- **Deletes are tombstones**, so a delete-heavy workload pays compaction. Not a correctness issue.

---

## 10. Open questions for Marko

1. **One table per collection, or one table per keyspace?** Table-per-collection mirrors tble and
   DataPath exactly, but a workload that names thousands of collections pays a schema change each.
   The tall-model alternative (§3.1) trades that for losing native `count`/`sum`. Recommendation:
   table-per-collection now, revisit with a measured workload.
2. **`fields()`: maintain the `_field` catalog, or fold records?** The catalog is O(1) but adds a
   write per new field and can fall behind data written past the space; the fold is always correct
   but is a full scan. Recommendation: catalog written on the write path, `system_schema.columns` for
   promoted columns, fold as the fallback when the catalog is empty or the collection was written
   out of band (the test harness does exactly that).
3. **`where` push-down policy.** Register it only for key/indexed columns, or register the general
   form with `ALLOW FILTERING` behind a `filtering=>true` config? Recommendation: key/indexed only
   by default; `ALLOW FILTERING` opt-in, because an accidental table scan in a distributed store is
   a production incident, not a slow query.
4. **Promotion policy.** Which fields become native columns? Never promoting (everything in `ext`)
   is the simplest and fully correct, but forfeits `sum`/`where`/typed reads; promoting everything
   at first write is tble's model but turns schema evolution into DDL. Recommendation: promote the
   first record's short mono fields, then only on an explicit request.
5. **Does `clmn` mean "CQL" or "column store"?** The name is the family; Cassandra/ScyllaDB are the
   first client. If a second non-CQL column store is planned (HBase/Bigtable), the split is
   `clmnSpace` (Space) + a `ClmnClient` interface + `CassandraClient`. If only CQL stores matter,
   the driver's `CqlSession` *is* the `sjvm` and no extra seam is worth building.
6. **`?incrq`.** Cassandra has no sequences. The options are a counter table
   (`UPDATE … SET c = c + 1`, not linearizable, and one extra read to learn the value) or LWT
   (`UPDATE … IF c = ?`, linearizable, ~4 round trips). Which guarantee should a metatron
   auto-addressed write expect? Recommendation: counter table for phase 1, LWT behind a config flag.

---

## 11. Implementation plan

**Phase 0 — skeleton and the flat tier** (compiles, mounts, reads/writes):
`pom.xml` (+ driver, + testcontainers-cassandra), `isa/m/db/clmn/clmnSpace.java`
(`of(config, vid)`, keyspace/table bootstrap, `directReader`/`directWriter` for exact addresses and
`kv_store`), `ClmnTableSchema` (metadata, DDL, type mapping), and `clmnInstSet` — which registers
the *type constructor instruction* that makes `clmnsapce::[pattern=>…, host=>…]@<vid>` call
`clmnSpace.of(config, vid)`, exactly as `tbleInstSet:171` does for tble (there is no separate
"instset instruction"; mtron type application runs the type's constructor). Then
`AbstractClmnSpaceTest` + `CassandraClmnSpaceTest` (testcontainer).

**Phase 1 — the structured tier:** table discovery, create-on-first-write (promoted columns) plus
`ext` for everything else, the deliberate promotion path (`ALTER ADD` + `_field`), row/cell read and
write, delete, `+`/`#` listings, `SchemaSpace` (`collections`, `fields` from `_field` ∪
`system_schema.columns` with a fold fallback), `migrateFlatToStructured`, and **references**: an
`auto_from` field persists as its target id + `_field.ref_collection` (or a frozen tuple / full URI
for the cases in §4.5) and reads back as `auto_from`, so laziness holds from day one.

**Phase 2 — contracts and push-down:** run `AbstractDataPathSpaceTest` / `SchemaSpaceTestContract`
green (with explicit skips where the backend cannot), register the nine viable rewrites, run
`CommonRewritesTestContract`, and add the store-specific guards (numeric column for sums, key/index
for where). The q-proc promises start here — see §14 for which ones a Cassandra backend can keep and
why `subq` is deferred.

**Phase 3 — distribution and boot:** `CassandraMultiServerSingleSpaceTest`, a
`boot/space/clmn/cassandra.mtron` modeled on `boot/space/tble/mariadb.mtron` (dckrspace pull of a
Cassandra container with a healthcheck and a seed list), a compose service for a multi-node ring,
and the skill reference under `docs/skills/metatron/references/`.

**Phase 4 — the deferred conveniences:** `clmnIncrQ` (counter table), the `_ref`/`_ref_out`
adjacency tables and SAI indexes that turn references into traversable edges (§4.5b), eager
discovery, `ALLOW FILTERING` config, and a measured tuning pass on the shard count and promotion
policy.

Files, in the order they land:

```
src/main/java/studio/phaseshift/metatron/isa/m/db/clmn/clmnSpace.java
src/main/java/studio/phaseshift/metatron/isa/m/db/clmn/clmnInstSet.java
src/main/java/studio/phaseshift/metatron/isa/m/db/clmn/space/ClmnTableSchema.java
src/main/java/studio/phaseshift/metatron/isa/m/db/clmn/space/clmnIncrQ.java        (phase 4)
src/main/resources/META-INF/services/studio.phaseshift.metatron.isa.m.type.InstSet   (one line, like tble)
src/test/java/studio/phaseshift/metatron/isa/m/db/clmn/AbstractClmnSpaceTest.java
src/test/java/studio/phaseshift/metatron/isa/m/db/clmn/CassandraClmnSpaceTest.java
src/test/java/studio/phaseshift/metatron/isa/m/db/clmn/CassandraDatabaseConfig.java
src/test/java/studio/phaseshift/metatron/isa/m/db/clmn/CassandraMultiServerSingleSpaceTest.java
boot/space/clmn/cassandra.mtron
docs/skills/metatron/references/clmn-space-java.md
```

---

## 12. Build and test

The tree builds and tests only through the docker harness (never `mvn`/`mvnw` on the host):

```bash
bin/metatron-docker build test -Dtest=CassandraClmnSpaceTest
bin/metatron-docker build test -Dtest=CassandraMultiServerSingleSpaceTest
```

### 12.1 Dependencies (coordinates confirmed on Maven Central, 2026-12-01)

| artifact | version | note |
|---|---|---|
| `org.apache.cassandra:java-driver-core` | `4.19.4` | the **maintained** 4.x line: the driver moved to Apache Cassandra, and `com.datastax.oss:java-driver-core` stops at 4.17.0 (2023). Packages are unchanged (`com.datastax.oss.driver.*`); Java 8 bytecode, Netty 4.1.138, Jackson 2.20.1 — it runs on the tree's JDK 25 |
| `org.apache.cassandra:java-driver-core-shaded` | `4.19.4` | escape hatch if this pom's Netty/Guava pins (`netty.version 4.1.140.Final`, `guava.version 33.7.2-jre`, lines 118/120) fight the driver's |
| `org.testcontainers:testcontainers-cassandra` | `2.0.5` | matches the `testcontainers-bom` already pinned in `pom.xml`; the 2.x rename applies to every module (`mysql` → `testcontainers-mysql`), and the Cassandra class moved package: `org.testcontainers.cassandra.CassandraContainer` |

The test recipe (one container per test class, image tag pinned — the module's default image name
has no tag):

```java
final CassandraContainer c = new CassandraContainer(DockerImageName.parse("cassandra:5.0.9"))
        .withStartupTimeout(Duration.ofMinutes(3));
c.start();   // CASSANDRA_DC=datacenter1, waits on `SELECT release_version FROM system.local`
final CqlSession session = CqlSession.builder()
        .addContactPoint(c.getContactPoint())
        .withLocalDatacenter(c.getLocalDatacenter())
        .build();
```

Embedded Cassandra is not an option on a modern JDK (the in-process server line stopped at 3.x), so
containers are the only path — and the MariaDB/gremlin suites already rely on the same docker path
(`MariaDBDatabaseConfig`, `JanusGraphContainer`), so it is infrastructure that exists.

---

## 13. Verification notes

Claims above that were checked against the current tree (not memory):

- `Space.Helper.resolveRead` derives the tree from `directReader`; `children` lists a `+` level with
  `directReader(address.extend("+"))`; `leaves` handles `#` — `src/main/java/studio/phaseshift/metatron/isa/Space.java:373-393, 617-683`.
- Nested writes become a read-modify-write of the nearest stored poly — `Space.java:720-798`.
- The two-tier flat model and its 2+-segment deduced-write rule — `AbstractDataPathSpace.java:136-222`.
- `SchemaSpace` inference/widening/mount — `SchemaSpace.java:126-378`; `fields()` folds records in
  tble — `ExistingTableSchema.java:1603-1633`.
- Push-down builder and the 17 rewrite names — `algebra/rewrite/db/DBRewriteBuilder.java:96-223`,
  `CommonRewrites.java` (names extracted at `from_count`…`from_dedup`).
- tble's dispatch and the create-on-first-write/ALTER pattern — `tbleSpace.java:410-482`.
- The distributed proof harness and its small MariaDB subclass —
  `AbstractMultiServerSingleSpaceTest.java:217-290`, `MariaDBMultiServerSingleSpaceTest.java`.
- The reference shapes: tble stores an `auto_from` as the referenced PK and rebuilds it from
  `_mtron_meta.ref_table` (`ObjSQLSerializer.java:483-495`,
  `ExistingTableSchema.java:497-516, 541-560, 1636-1641`); dcmnt stores a DBRef
  (`ObjBSONSerializer.java:410`, `dcmntSpace.java:711-731`); grph writes a `:redirect` property
  holding a serialized `auto_from` for a cross-space pointer (`grphInstSet.java:905-916`,
  `EdgeRec.java:53-75`). A row read stays lazy because `Obj.autoResolve` fires only when the value
  itself is an auto inst (`Obj.java:535-544`, `Space.java:392`).
- Cassandra facts (COUNT/SUM/AVG built in, `avg` truncating an int without a cast, no OFFSET,
  ORDER BY only with an `=`/`IN`-restricted partition key and the clustering order, DISTINCT only on
  partition-key/static columns, the 48-character column-name cap, `ALLOW FILTERING`, SAI being
  SELECT-only, no NULL clearing, counters being all-or-nothing tables, online `ALTER ADD`) are
  external facts, not tree facts. The driver and testcontainers coordinates are confirmed on Maven
  Central (§12.1), and driver 4.19.4 is Java 8 bytecode that runs on the tree's JDK 25.

---

## 14. Q-procs (appendix): which of them a Cassandra backend can back

`QCollection` defines **fifteen primary q-procs**: `refq`, `lineq`, `mimeq`, `mintq`, `constq`,
`shortq`, `safeq`, `incrq`, `embedq`, `analq`, `docq`, `typeq`, `subq`, `lockq`, `decq`. A space
*declares* the ones it serves in its config (`q => [incrq::[=>], subq::[=>]]` on tble) and
`QProc.Helper.checkQProcs` refuses any other q on an access — so the declared list is a **promise**,
not a capability.

The split that decides the answer: a q-proc either carries **state** (locks, subscriptions,
counters, declarations, docs, meters, constants) or is a pure **transform** (a read/write shape
change). A transform does not care what the store is. A state-carrying q-proc's guarantee is only as
wide as its state — and today every one of them keeps that state in the JVM (an in-memory `Lst`,
`Map` or `AtomicLong`). On a distributed metatron over one ring, a lock taken on satellite 1 blocks
nothing on satellite 2, a subscription on 1 sees none of 2's writes, and an `incrq` on 2 collides
with 1's. **That is the sense in which they are "best embedded in Cassandra": the store is the only
place the state can live and be seen by every satellite.**

| q-proc | today | Cassandra primitive | verdict |
|---|---|---|---|
| `lockq` | advisory locks with `expire`, in-memory list, guard on every write | **LWT**: `INSERT … IF NOT EXISTS USING TTL` to take, `DELETE … IF EXISTS` to release, `SELECT` to list | **embed — the best fit in the set** |
| `incrq` | per-collection `AtomicLong`, in-memory | counter table (`UPDATE … SET c = c + 1`) or LWT on a bigint cell; the native id is a **timeuuid** | **embed, with a cost** |
| `analq` | per-space counters/timers in memory | counter columns (`reads = reads + 1`) | **embed** (caveats) |
| `constq` | in-memory Set of const addresses, guard | insert-once (`IF NOT EXISTS`) + a `_const` row read by the guard | **embed** |
| `typeq` | in-memory declarations, guard | **table-level: native** (CQL refuses a mistyped bind; `SchemaSpace.Helper.admit` already does the collection); per-address: a `_type` row | **native at table level, embed per address** |
| `docq` | docs in an in-memory `memSpace` + `DocInstSet` | `_docs (address) → doc` — docs are just rows | **embed** (durable, shared) |
| `decq` | declarations in an in-memory `DecInstSet` (mirror of docq) | `_dec (address) → code` | **embed** (a cache; staleness tolerable) |
| `embedq` | lazy embedding computed and cached at a parallel address | Cassandra 5.0 **`vector<float, n>` + SAI** with `ORDER BY … ANN OF` | **embed** (also makes clmn a vec backend) |
| `subq` | subscription registry + in-process broadcast on write | registry as rows + an append-only event table subscribers tail; **CDC** for external consumers | **embed, but the guarantee changes** (no push: at-least-once polling with lag) |
| `refq` | post-read follows `?refq=a,b`, one `Machine.read` each | no join; N single-partition reads | nothing to embed (a read fan-out) |
| `lineq` | line-range read/write of a `str`, read-modify-write of the cell | no substring; RMW the whole cell | nothing to embed (works, rewrites the cell) |
| `mimeq` | content-type tagging/serialization on read | — | nothing to embed (pure transform) |
| `shortq` | display truncation on read | — | nothing to embed |
| `mintq` | pre-write mints a short uuid as the vid | CQL has no `RETURNING`; the native id is still client-minted (`now()`) | nothing to embed |
| `safeq` | interactive confirm on every write | — | **do not declare** on a store |

Three concrete shapes for the strongest three:

```sql
-- lockq: a real distributed lock; TTL is the expire, Paxos is the cost (~4 RTT)
CREATE TABLE _lock (target text PRIMARY KEY, usr text, mode text);
INSERT INTO _lock (target, usr, mode) VALUES (?, ?, ?) IF NOT EXISTS USING TTL ?;
DELETE FROM _lock WHERE target = ? IF EXISTS;
SELECT * FROM _lock;                       -- the advisory list

-- incrq: atomic, but non-idempotent and not LWT-able (counters take no condition)
CREATE TABLE _seq (name text PRIMARY KEY, c counter);
UPDATE _seq SET c = c + 1 WHERE name = ?;  -- then read it back
-- the linearizable alternative is a bigint cell and IF c = <expected>, ~4 RTT

-- analq: a shared meter, but a read-triggered meter turns every read into a write
CREATE TABLE _meter (scope text PRIMARY KEY, reads counter, read_ns counter, writes counter);
UPDATE _meter SET reads = reads + 1, read_ns = read_ns + ? WHERE scope = ?;
```

And the caveats that decide whether a q-proc belongs in the space's `q` list at all:

- **A guard that is a separate read is advisory even when its state is in the store.** The guard
  runs, then the data write runs; another machine can interleave. Only a condition on the *data*
  write itself (`IF …` on the same partition) is atomic with it. So `lockq`/`typeq`/`constq`
  embedded in Cassandra give a *shared*, not a *linearizable*, guard unless the check and the write
  become one LWT.
- **Counters are non-idempotent** (a retried write double-counts), take no condition, allow no TTL,
  and cannot share a table with normal columns — so `incrq`/`analq` over counters are
  atomic-per-statement, not idempotent, and should be buffered rather than written per access.
- **Cassandra does not push.** `subq` in the JVM fans out on a virtual thread per subscriber;
  over a ring the publication must be an append and the delivery a tail (or CDC, which is a
  commit-log feed, not a CQL table). That is a different guarantee, and it must be documented as one.
- **Every embedded guard adds a round trip to the write path, and every embedded meter adds a write
  to the read path.** A column store's writes are cheap; a Paxos round per write is not.

**Recommended `q` config for `clmnSpace`**, phased with the implementation plan:

| phase | `q =>` | why |
|---|---|---|
| 0–1 | `[]` | no promises until the store layer is green |
| 2 | `[incrq::[=>], docq::[=>], decq::[=>]]` | tble declares `incrq` and `subq`; `subq` moves to phase 4 because its guarantee changes, so phase 2 keeps `incrq` and adds the two doc/dec caches |
| 3 | `[lockq::[=>], analq::[=>]]` | the distributed lock and shared meters, once the write path is measured |
| 4 | `[subq::[=>]]`, `[embedq::[=>]]` | subq as a poll (documented at-least-once); embedq only with Cassandra 5.0 + SAI |

The transform q-procs (`refq`, `lineq`, `mimeq`, `shortq`, `mintq`) need no store and can be declared
whenever the space's data actually needs the transform; `safeq` is a development aid and never
belongs on a database space.
