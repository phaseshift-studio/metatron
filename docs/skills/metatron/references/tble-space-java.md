---
name: tble-space-java
description: Java-side tbleSpace architecture — relational-database space, dual-path reads (table-mapped + KV store), ExistingTableSchema lifecycle, SQL rewrite pushdown, a table's type via SchemaSpace.Helper, dialect handling, VID anchoring
---

# tbleSpace (Java)

## Package map

```
isa/tble/tbleSpace.java              ← space implementation (Constructor, directReader, addQ, close)
isa/tble/tbleInstSet.java            ← instruction set + SQL rewrite registration
isa/tble/KVStoreUtil.java            ← key-value URI-to-SQL LIKE translation
isa/tble/schema/SQLRewriteUtils.java ← SQL condition formatting (equality, comparison, AND-joiner)
isa/tble/space/ExistingTableSchema.java  ← table metadata, ALTER TABLE, type coercion, foreign keys, fields()
isa/tble/space/tbleCatalog.java          ← the space's schema: its database's catalog as an instset (/tble/<head>)
isa/SchemaSpace.java (Helper)            ← a table's type: declared, else its schema's (grph, dcmnt, vec infer none)
isa/tble/space/tbleIncrQ.java            ← DB-backed increment queue
isa/tble/schema/storage/TableSchema.java ← table-mapped read path
isa/tble/schema/storage/TypedKeyValueSchema.java  ← KV-store read path with type coercion
isa/tble/schema/storage/fURIAwareIndexedSchema.java ← URI-indexed KV reads
isa/tble/schema/storage/SimpleKeyValueSchema.java   ← raw KV reads
```

## Architecture overview

`tbleSpace` bridges metatron's URI-graph model to relational databases. It extends `AbstractSpace<Connection>` (JDBC
connection is the raw state) and implements `SchemaSpace`, giving it a schema-backed read path with metadata-driven type
coercion.

```
┌───────────────────────────────────────────────────┐
│                    tbleSpace                      │
│  extends AbstractSpace<Connection>                │
│  implements SchemaSpace                           │
├───────────────────────────────────────────────────┤
│  sjvm         → JDBC Connection                   │
│  backend      → "sqlite" | "postgresql" | "mysql" │
│  databaseName → catalog name                      │
│  schema       → TableSchema | TypedKeyValueSchema │
│  existingTableSchema → ExistingTableSchema        │
│  catalog             → tbleCatalog: the schema    │
│  ?typeq              → each table's type (Helper) │
│  routes              → URI-prefix routing map     │
├───────────────────────────────────────────────────┤
│  directReader:  dual-path (table-mapped + KV)     │
│  directWriter:  routed through schema             │
│  rewrites:      registered in tbleInstSet         │
└───────────────────────────────────────────────────┘
```

## Constructor and initialization

```java
public tbleSpace(final Connection sjvm, final Map<Obj, Obj> config,
                 final fURI tid, final fURI vid)
```

**Initialization sequence:**

1. **Store JDBC connection** as `sjvm` (raw state via `AbstractSpace<Connection>`)
2. **Extract backend name** from `DatabaseMetaData.getDatabaseProductName().toLowerCase()`
3. **Initialize schema**: introspects existing tables via `ExistingTableSchema`, builds `TableSchema` for known tables
   and `TypedKeyValueSchema` for KV paths
4. **Initialize table mapping**: creates the `ExistingTableSchema`; its catalog walk (`ensureTables()`) runs on the first
   table-mapped access
5. **Mount the catalog, attach the space's `?typeq` and route its schema**: the `schema` field is a rec of the
   space's schema knobs (Marko, 2027-01-01), `schema => [location => /sql/people, auto_def => true]`. A space whose
   schema names no location names its database's catalog, a `tbleCatalog` mounted at `/tble/<its pattern's head>`
   (`/tble/db` for `db:#`, filed as `schema => [location => /tble/db]`; see *A table's type* below).
   `SchemaSpace.Helper.mount(this)` then adds a typeq q-proc to the space (unless it declares one), whose store holds
   each table's type, declared when it is first asked for, and routes `<its pattern's head>/schema` to the schema's
   location, so `*db:schema/person` reads `/tble/db/person`, or `/sql/people/person` for a space that names
   `schema => [location => /sql/people]`, the type every row of `person` is declared by. Each type a named schema
   holds is declared at its table's `?typeq` when the space mounts, and no row is read: a declaration reads no data
   (Marko, 2026-12-26), and the writes after it are type checked by it

```java
// Backend detection
public String backend() {
    return this.backend;
}

public boolean isSqlite() {
    return this.backend != null && this.backend.contains("sqlite");
}
```

## Dual-path read: table-mapped vs key-value

`directReader()` is the heart of tbleSpace. It dispatches reads to one of two paths based on the URI:

```
read(pattern)
    │
    ├─ URI matches a known table?  ──→  TableSchema.read()
    │   (collection name in existingTableSchema.getTableNames())
    │   • Column-level type coercion via ExistingTableSchema
    │   • VID anchoring from primary key columns
    │   • Poly unrolling for wildcard patterns
    │
    └─ URI doesn't match any table?  ──→  TypedKeyValueSchema.read()
        (or SimpleKeyValueSchema)
        • fURIAwareIndexedSchema for URI-prefix matching
        • Translate URI patterns to SQL LIKE clauses via KVStoreUtil
        • Deserialize JSON from kv_store.obj column
```

**Key difference:** table-mapped reads return rows as `Rec` objects with typed columns. KV-store reads return rows
serialized as JSON blobs, deserialized on read.

**Table guard predicate** (`tableGuard` in `tbleInstSet`):

```java
final BiPredicate<tbleSpace, List<Inst>> tableGuard = (space, matches) -> {
    final Obj ref = matches.getFirst().arg(0);
    if (!ref.isUri()) return true;
    final fURI resolved = space.redirect(ref.uriValue(), true);
    final DataPath dp = DataPath.withoutDB(resolved);
    if (!dp.hasCollection() || dp.collectionIsWildcard()) return false;
    return space.existingTableSchema != null
            && space.existingTableSchema.getTableNames()
            .contains(dp.collection().toLowerCase());
};
```

Guards SQL rewrite pushdown: only fires when the URI's collection name matches an actual table in the database.

## ExistingTableSchema

Manages table metadata discovered at construction time. Key capabilities:

- **`getTableNames()`** — all table names in the database
- **`getColumnTypes(tableName)`** — column name → metatron type URI (from `_mtron_meta`)
- **`coerceRow(tableName, rawRow)`** — apply column types to a raw JDBC row
- **`addColumnOnTheFly(tableName, columnName, value)`** — `ALTER TABLE ADD COLUMN` when a write introduces a new field
  (race-safe: falls back to `DatabaseMetaData` re-read on concurrent column add)
- **`widen(conn, metadata, column, value)`** — every write path, `?incrq`'s insert included, widens a column too narrow
  for the value before writing it: to `TEXT` for a value of another shape (a uri or a poly in a numeric column), to
  `BIGINT` for an int (or a numeric str, or an int reference's key) past a narrower integer column of an existing table.
  An mtron int is a long, so `INTEGER`, `SMALLINT`, `TINYINT` and `MEDIUMINT` columns, signed or `UNSIGNED` (read from
  the type name, as the MySQL driver reports them as `INTEGER`, `SMALLINT` or `TINYINT`), become `BIGINT` when an int
  does not fit them. The column keeps its `NOT NULL`, and an integer column its default. A key column is never widened
  to `BIGINT`: a key past it is refused. SQLite is dynamically typed and its `INTEGER` is 64-bit, so nothing is altered
  there. Without the widening, MySQL and MariaDB would clip the value silently, as tble's session is not strict.

Column types are stored in `_mtron_meta` (with a `$table` sentinel row for the first record's tid), and a read gives a
value back its recorded type. **`fields(conn, table)`** is the table's type as its catalog states it, no row read: it
reads the table's columns afresh (`registerTable`), a NOT NULL column a required field and a nullable one `{?}`, typed
by the logical type `_mtron_meta` recorded where that refines its SQL type, else by its SQL type, and a foreign-key
column by the address of the rows it points at (`{?}owner=>db:owner/+`, `buildFKReferencePath` with `+` for the row),
as a read of the key gives a pointer to one (`!*db:owner/1`); the rows' type is the schema's for their table, so no
table's type holds another's. A table first named after discovery is registered by the name the catalog reports
(`reportedName`), as the space lists its tables lowercased. `altered()` drains the tables a write made, gave a column
or recorded a column's value anew as another type, since the last ask.

## SQL rewrite pushdown

Registered in `tbleInstSet.setup()` under `uri(REWRITE)`. All rewrites follow the `DBRewriteBuilder` pattern
(space-aware
native pushdown).

| Rewrite                  | Match pattern                  | SQL generated                                                |
|--------------------------|--------------------------------|--------------------------------------------------------------|
| `sql_count`              | `from(uri).count()`            | `SELECT COUNT(*) FROM table`                                 |
| `sql_sum`                | `from(uri).sum()`              | `SELECT SUM(column) FROM table`                              |
| `sql_mean`               | `from(uri).mean()`             | `SELECT AVG(column) FROM table`                              |
| `sql_limit`              | `from(uri).take(n)`            | `SELECT * FROM table LIMIT n`                                |
| `sql_offset`             | `from(uri).skip(n)`            | `SELECT * FROM table OFFSET n`                               |
| `sql_offset_limit`       | `sql_offset.take(m)`           | `SELECT * FROM table LIMIT m OFFSET n`                       |
| `sql_has`                | `from(uri).has()`              | `SELECT EXISTS(SELECT 1 FROM table LIMIT 1)`                 |
| `sql_where`              | `from(uri).isa(pred)`          | `SELECT * FROM table WHERE conditions`                       |
| `sql_where_count`        | `sql_where.count()`            | `SELECT COUNT(*) FROM table WHERE conditions`                |
| `sql_where_limit`        | `sql_where.take(n)`            | `SELECT * FROM table WHERE conditions LIMIT n`               |
| `sql_where_offset`       | `sql_where.skip(n)`            | `SELECT * FROM table WHERE conditions OFFSET n`              |
| `sql_where_offset_limit` | `sql_where_offset.take(m)`     | `SELECT * FROM table WHERE conditions LIMIT m OFFSET n`      |
| `sql_order`              | `from(uri).order(select(col))` | `SELECT * FROM table ORDER BY col1, col2`                    |
| `sql_distinct`           | `from(uri).dedup(select(col))` | `SELECT DISTINCT col1, col2 FROM table`                      |
| `sql_select`             | `from(uri)>>{cols}`            | `SELECT col1, col2 FROM table`                               |
| `kv_count`               | `from(kvPattern).count()`      | `SELECT COUNT(*) FROM kv_store WHERE furi LIKE ...`          |
| `kv_limit`               | `from(kvPattern).take(n)`      | `SELECT furi, obj FROM kv_store WHERE furi LIKE ... LIMIT n` |

`sql_order` sorts a uri column as `uri::T` orders it, by `fURI.compareTo`: on sqlite the space registers the
`mtron_uri` collation (`ORDER BY col COLLATE mtron_uri`), and on PostgreSQL, MySQL and MariaDB the plan declines an
order by a uri column, which `order()` then sorts.

A table plan stands in only for a source that reads every row of one table, routed to a relative path: `table/+`
(`table/+/col` for `sql_sum` and `sql_mean`, `table/+>>col` for `sql_sum_column`, where `col` is one numeric column of
the table). A single row (`table/1`), the table itself, `table/#`, a source no route made relative, a column below a
row for any other plan (`table/+/col.take(2)` answers values, not rows), and a sum or a mean of no column, of a path
below a column, or of a column that holds no number or that the table lacks are read by the walk. The sum plans
declare the generic range `A` over their nullary domain `#{0}`, so a REAL, DOUBLE or scaled DECIMAL column sums to the
real the walk answers, and an INT column to an int; a whole DECIMAL column's sum comes back unscaled, as an int, where the walk reads
DECIMAL as a real. An empty table's mean is noobj.

**Composition:** Multiple rewrites can chain via the `Code.rewrite()` fixed-point loop. Simple example —
`from(uri).skip(100).take(10)` fires two rewrites in sequence:

1. `sql_offset`: `from(uri).skip(100)` → `sql_offset(uri, 100)`
2. `sql_offset_limit`: `sql_offset(uri, 100).take(10)` → `sql_offset_limit(uri, 100, 10)`

Result: a single `SELECT * FROM table LIMIT 10 OFFSET 100`.

A more complex chain — `from(uri).isa(pred).skip(n).take(m)` fires three rewrites:

1. `sql_where`: `from(uri).isa(pred)` → `sql_where(uri, pred)`
2. `sql_where_offset`: `sql_where(uri, pred).skip(n)` → `sql_where_offset(uri, pred, n)`
3. `sql_where_offset_limit`: `sql_where_offset(uri, pred, n).take(m)` → `sql_where_offset_limit(uri, pred, n, m)`

Result: a single `SELECT * FROM table WHERE pred LIMIT m OFFSET n`.

### Dialect handling

The standalone `sql_offset` and `sql_where_offset` rewrites need per-backend SQL because
`OFFSET` without `LIMIT` is dialect-specific:

```java
if(space.isSqlite()){
sql ="SELECT * FROM "+tableName +" LIMIT -1 OFFSET "+skip;
}else if(space.

backend() !=null
        &&(space.

backend().

contains("mysql") ||space.

backend().

contains("mariadb"))){
sql ="SELECT * FROM "+tableName
        +" LIMIT 18446744073709551615 OFFSET "+skip;  // max BIGINT UNSIGNED
}else{
sql ="SELECT * FROM "+tableName +" OFFSET "+skip;  // PostgreSQL
}
```

The combined `sql_offset_limit`, `sql_where_offset_limit` rewrites don't need dialect handling —
`LIMIT m OFFSET n` is standard SQL across all backends.

### How order/dedup extract columns

Both `order()` and `dedup()` take a column spec wrapped in a `select()` (`==`) or `rshift()` (`>>`)
instruction. The `OrderRewriteBuilder` and `DedupRewriteBuilder` unwrap the wrapper and extract column names via
`CommonRewrites.extractColumnNames()`, which handles all legal mtron forms (in desugared and sugar notation):

| mtron (desugared)                 | mtron (sugar)               | extracted columns |
|-----------------------------------|-----------------------------|-------------------|
| `order(select(name))`             | `order(==name)`             | `["name"]`        |
| `order(select([name=>_,age=>_]))` | `order(==[name=>_,age=>_])` | `["name", "age"]` |
| `order(rshift(name))`             | `order(>>name)`             | `["name"]`        |
| `order(rshift({name, age}))`      | `order(>>{name,age})`       | `["name", "age"]` |
| `dedup(select(name))`             | `dedup(==name)`             | `["name"]`        |
| `dedup(select([name=>_,age=>_]))` | `dedup(==[name=>_,age=>_])` | `["name", "age"]` |
| `dedup(rshift(name))`             | `dedup(>>name)`             | `["name"]`        |
| `dedup(rshift({name, age}))`      | `dedup(>>{name,age})`       | `["name", "age"]` |

### DISTINCT return types

Single-column `dedup(select(name))` returns scalar values (strings or numbers). Multi-column
`dedup(select([name=>_, value=>_]))` returns `Rec` objects with column-name keys.

### VID anchoring

Every row-returning SQL rewrite anchors its rows at routable VIDs so the Router can locate the space for subsequent
operations, and keys each row as a read of its table does: `ExistingTableSchema.rowId(rs, tableName)` is the one rule
both use (the schema's key columns read off the result set, a composite key joined by `_`, a NULL key as `null`).
The row's body holds no key column (readRow leaves them out; the key lives in the vid), so a key read from the body was
`noobj`. A keyless row has no key: it is numbered by its place in its result set, a read's and a plan's alike, so the
two numbers agree only by chance. `sql_distinct` and `sql_select` are the exceptions: they return
scalar values or projected recs, not full database rows, and are anchored at no VID.

```java
final Objs rows = objs0();
while (rs.next()) {
    final Rec row = space.existingTableSchema.readRow(rs, tableName);
    final fURI rowVID = externalPrefix.apply(space).extend(tableName).extend(space.existingTableSchema.rowId(rs, tableName));
    rows.append(row.selfVID(rowVID));
}
```

Whether a plan's rows keep these VIDs depends on the read it stands for: a plan that replaced a `*` answers values,
stripped by `DBRewriteBuilder.build()`, and one that replaced an `@` keeps them, so an update through it writes back.

## A table's type

A TABLE SPACE'S SCHEMA IS ITS DATABASE'S CATALOG (Marko, 2026-12-31: "Database catalog as instset backend"; 2026-12-26:
"In no universe is it okay to do a linear scan of the database to derive types"). `tbleCatalog` is an instset whose
types are the tables the catalog lists, each read from the catalog when a read names it (`tbleSpace.catalogType`,
`fields` above), at `/tble/<the pattern's head>/<table>`: its scheme, host, port and path in turn (`/tble/db` for
`db:#`, `/tble/db/ginger.local/3306` for `db://ginger.local:3306/#`, `/tble/usr/dr` for `/usr/dr/#`), so two databases
file two catalogs. The space's `schema` field names it, so `db:schema/<table>` reads it there, as a graph's
`g:schema/person` reads `/tp3/modern/person` (a table named `schema` is then read through `sql`), and a type is named
by its vid (`/tble/db/person::T`) or through the route (`<db:schema/person>::T`):

- a mount reads none of it (`declaresSchemaOnMount` is false): the set is a member of the machine's instruction set
  (`BasicInstSet.refer`, no `setup`), and a table is read when a read names it, as the space's discovery is lazy
- the set holds what the catalog's last read found. A read of a table, or of a pattern or branch below the schema
  (`db:schema/+`, `db:schema/`), reads the catalog again, one read at a time, and a type that differs is a change of
  the set (`SchemaSpace.Helper.states`; `isaChanged`, `typeGraph().onWrite`): a name is resolved to the table's type
  again and a compile that read the set is retaken. A read that finds what the set holds changes nothing. The fallback
  read (`readDeclared`) reads no catalog
- the space's `sql` reads the tables the set holds again after DDL (`CREATE`, `ALTER`, `DROP`, `RENAME`, past a leading
  comment), a table it made read when a read names it, and a write that made a table, gave it a column or recorded a
  column's value anew as another type (`ExistingTableSchema.altered`) reads that table again; either reads after it
  succeeded, and a read that fails then is logged, or suppressed in the statement's own failure. Another client's DDL is
  the type the next read of the schema states: a type named by its vid is as fresh as the catalog's last read, and a
  read of a table's `?typeq` is one. A write reads no catalog for its own sake (`SchemaSpace.Helper.admit` returns for
  a schema that describes)
- each table's type is declared at the table's own address in the space's `?typeq` (Marko, 2026-12-06), its rows the
  level below the table, any number of them: `*db:<table>?typeq` reads `{2}T{*}`, `*db:<table>/<id>?typeq` a row's
  type. The declaration is named by the table's address (`db:<table>`, no query in it, Marko 2026-12-25), so it
  describes (`tbleSpace.describes`): typeq's guard type checks no write by it, as the database checks its columns, and
  `SchemaSpace.Helper.type` returns a type of the user's own declared there first. A table the catalog no longer lists
  has its declaration withdrawn (`SchemaSpace.Helper.withdraw`). The name reads as the table's rows, never as its type,
  and no row carries it as its tid: the SQL plans name a row by its table's DECLARED type alone
  (`SchemaSpace.Helper.declared`, which a describing schema declares nothing for), so a row copied into another table
  never names this one. `*db:<table>` reads the table as data. A branch read of the space's `?typeq` (`*db:+/?typeq`,
  or `*/usr/dr/?typeq` on a space mounted at a path) lists every table's type, keyed by its table: tbleSpace.read reads
  every table the catalog lists first, and typeq returns each declaration below the head
- the schema takes no write: `db:schema/<table> -> ...` and `/tble/db/<table> -> ...` are refused. The catalog closes
  with the space: memory routes no read to it, and it holds no type a name would still find (`tbleCatalog.clear`)

A space that names its own `schema` keeps it, and its types constrain. A table that schema holds no type for is
inferred with the algorithm in `SchemaSpace.Helper` (Marko, 2026-11-16), from the same catalog fields, no row read:

- a NOT NULL column is required and a nullable one `{?}`: a field is made optional in the schema's type, never by the
  space (Marko, 2027-01-01); the type is open (`{?}uri::T=>_`) and named by the table's address
- a write to a table whose type is inferred widens the type (the directWriter admits the row once the write has passed
  the space's q-procs, `SchemaSpace.Helper.admit`, so a refused write declares nothing): a new column is `{?}`, a
  column the row leaves out becomes `{?}`, a value of another type widens the column to the LCD. With
  `schema => [..., auto_def => false]` (`SchemaSpace.Helper.autoDef`, which subsumes the retired `widen`) a row no type
  holds is a type error instead. The inferred type describes: typeq's guard type checks no write by it, and it shadows
  no declaration above the table
- a type declared at the table's `?typeq` under another name (`db:people?typeq -> {2}person{*}::T`) declares the table:
  it keeps its own vid, is never widened, and refuses a row it does not hold (the write answers a fail). A type named
  by its table's address is the table's inferred type, which widens. A type written to the table's path
  (`db:people -> person::T`) is refused, naming the `?typeq` it is declared at
- the store still refuses what it cannot hold: `validateColumnWrite` refuses a non-numeric str in a numeric column

## KVStoreUtil

Translates URI patterns into SQL `LIKE` clauses for the key-value storage path:

```java
// URI: /col/user123/profile/email
// → WHERE furi LIKE '/col/user123/profile/email' OR furi LIKE '/col/user123/profile/email/%'
public static String translateKVPatternToSQL(final fURI stored)
```

Handles wildcard patterns (`+`, `#`), exact matches, and hierarchical prefix matching.

## SQLRewriteUtils

SQL-specific formatting for predicate translation. Used by `sql_where`:

```java
public static final CommonRewrites.ConditionFormatter CONDITION_FORMATTER =
        new CommonRewrites.ConditionFormatter() {
            @Override
            public String equality(String field, String value) {
                return field + " = " + value;
            }

            @Override
            public String comparison(String field, ComparisonOp op, String value) {
                return field + " " + op.symbol() + " " + value;
            }

            @Override
            public String exists(String field) {
                return field + " IS NOT NULL";
            }

            @Override
            public String escapeLiteral(String s) {
                return s.replace("'", "''");
            }
        };

public static final CommonRewrites.PredicateJoiner PREDICATE_JOINER =
        conds -> String.join(" AND ", conds);
```

## Increment queue (tbleIncrQ)

Replaces the default in-memory `?incrq` with a database-backed implementation:

```java

@Override
public Space addQ(final QProc qProc) {
    final QProc toAdd = qProc.pattern().equals(QCollection.INCRQ_PATTERN)
            ? new tbleIncrQ(this) : qProc;
    // ... register in QPROC list
}
```

Uses `RETURN_GENERATED_KEYS` for auto-increment — the database assigns the VID, which propagates back through the
`?incrq` instruction. A table an `?incrq` creates keys its rows with a 64-bit id (`BIGSERIAL` on PostgreSQL,
`BIGINT AUTO_INCREMENT` on MySQL and MariaDB, SQLite's `INTEGER PRIMARY KEY` rowid), and the key is read as a long.

## Close lifecycle

```java

@Override
public void close() {
    try {
        this.sjvm().close();     // close JDBC connection
    } catch (final Exception e) {
        LOG.error(e);
    } finally {
        super.close();           // remove from Router, close QProcs
    }
}
```

A table's type leaves with the space's `?typeq`, and its catalog with the space (`memory().removeSpace`). The schema a
space names is not closed with it: spaces share a schema, and it lives at its own address.

## Test infrastructure

```
AbstractTbleSpaceTest           ← shared test base (schema setup, rewrite tests)
├── PostgreSQLTbleSpaceTest     ← PostgreSQL backend
├── MariaDBTbleSpaceTest         ← MariaDB backend
├── MySQLTbleSpaceTest           ← MySQL backend
└── SqliteTbleSpaceTest          ← SQLite backend (in-memory)
```

Each backend provides a `DatabaseConfig` with DDL templates, boolean literal representation, and connection setup. Tests
use `@ParameterizedTest` with a static `@BeforeAll` that seeds 10 rows into `rewrite_test(id, value, name, active)` plus
additional tables (`users`, `products`, `companies`, `people`).

## Foreign key inference

`ExistingTableSchema` infers foreign key relationships through three mechanisms and wraps FK column values
in `auto_from_()` on read so they resolve lazily to the referenced row.

### Discovery mechanisms

1. **JDBC metadata** (`discoverReferencesAndRegister`): reads `DatabaseMetaData.getImportedKeys()` for SQL-level
   `REFERENCES` constraints.
2. **`_mtron_meta` persistence** (`loadMetaTable`): reads FK registrations persisted by `persistColumnType()`.
   Survives restarts.
3. **Naming convention** (`discoverFKByConvention` + `inferFKByConvention`): a column whose name matches another
   table name (case-insensitive, with or without trailing "s") is treated as a FK. Examples:
    - `people.company` → table `companies`
    - `message.session` → table `session`

The lazy path (`inferFKByConvention`) fires at **read time** — if a column hasn't been registered as a FK yet,
it checks naming convention on the first read and registers the FK permanently.

### FK target path

`FKTarget.targetPath` is `"tableName/+/columnName"` — e.g. `"session/+/id"`.  `buildFKReferencePath()` strips the
`/+columnName` suffix to get the target table, then names the row as the space's reads name its rows: through the
space's routes, else below the pattern's literal head (`Space.Helper.routeToSpace(space, path)`). A target that is an
address, a scheme or an absolute path, is kept as written.

### Path construction and the scheme-vs-path trap

`buildFKReferencePath()` routes the target table and row ID back out of the space, so the reference is named where
the space's reads put the row (2026-12-12). Before, it prepended `space.pattern().retractPattern()`, which kept a
branch pattern in the reference (`!*</{bodies,laplace}/laplace/1>` under `/{bodies,laplace}/#` routed `[/ => <>]`):

```java
// For a space mounted at </usr/dr/#> routed [/usr/dr/ => <>]:
Space.Helper.routeToSpace(this.space, f(refTable).extend(rowId))  // session/1 → /usr/dr/session/1
// and at </{bodies,laplace}/#> routed [/ => <>]:                  // laplace/1 → /laplace/1
```

**Critical distinction**: scheme-based patterns (`drdb:#`) vs path-based patterns (`/usr/dr/#`):

| Pattern     | Bare PK `1` → FK path | Absolute value `/usr/dr/session/1` in column   | Problem                                                   |
|-------------|-----------------------|------------------------------------------------|-----------------------------------------------------------|
| `drdb:#`    | `drdb:session/1`      | `drdb:session/1` (scheme prefix distinguishes) | None — easy to distinguish                                |
| `/usr/dr/#` | `/usr/dr/session/1`   | `/usr/dr/session//usr/dr/session/1`            | **Path doubling** — can't tell bare PK from absolute path |

When callers store full URIs (e.g. `uri(/usr/dr/session/1)`) in FK columns instead of bare primary keys (e.g. `1`),
the path-based pattern can't distinguish them — both look like path segments.

### `readColumnWithMetadata` guards

Three guards prevent FK miswrapping in `readColumnWithMetadata()`:

| Guard           | Value example           | Action                                | Why                                      |
|-----------------|-------------------------|---------------------------------------|------------------------------------------|
| Starts with `/` | `/usr/dr/session/1`     | Return plain `uri()` — no FK wrapping | Caller stored a full URI, not a bare PK  |
| Contains `:`    | `drdb:session/1`        | Return plain `uri()` — no FK wrapping | Scheme-based absolute path               |
| Starts with `[` | `[!*/usr/dr/msg/4,...]` | Skip FK, fall through to type reader  | JSON list of references, not a single FK |

Without these guards, three bugs occur:

1. Absolute paths get doubled (`/usr/dr/session//usr/dr/session/1`)
2. Plain URIs get wrapped in unnecessary `auto_from_` (`session=>!*/usr/dr/session/1` instead of
   `session=>/usr/dr/session/1`)
3. JSON lists get treated as single FK path segments (`!*/usr/dr/message/[...]`)

### FK persistence in `_mtron_meta`

`persistColumnType()` writes FK info to `_mtron_meta.ref_table`. When reading rows, `processMetaRow()` calls
`registerFK()`, which records the key in the foreign keys `ExistingTableSchema` keeps. For a reference to a row of the
space's own tables the `ref_table` column stores the bare table name (e.g. `"session"`); any other reference (another
space's, an absolute path, one below a row) keeps the address before its key (`g:V`, `/other/x`, `/` for `/ollama`).
`buildFKReferencePath()` reconstructs the path at read time. The cell holds the key, in a column of the referenced key
column's kind (BIGINT for any integer key, an int being a long; text otherwise), so SQL joins integers with integers and
text with text.

### When to avoid FK columns

If a column stores a **list** of references (e.g. `message => [!*/usr/dr/msg/1, !*/usr/dr/msg/2]`), the column
should NOT have a FK inferred. The naming convention may still match (e.g. column `message` matches table `message`),
but the `[` guard in `readColumnWithMetadata` prevents miswrapping. For new schemas, consider naming list-of-reference
columns differently from their target tables to avoid the convention match entirely.

## See also

- `rewrite-system-java.md` — RewriteBuilder, Rewriter, Code.rewrite () loop
- `type-system-java.md` — Type interface, MType, Fluent API
- `mtron-skill-reference.md` — mtron expression syntax (from, skip, take, isa, count)
