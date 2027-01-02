---
name: tble instruction set
description: >
  The `/m/db/tble` instruction set and the `tblespace::T` it belongs to:
    a JDBC relational database mounted as a metatron space — tables that appear from the first rec write, typed rows, the rewrite family that pushes reads down into SQL, the key/value fall-through, `auto_from` foreign keys, and native `sql()`. TRIGGER: When connecting a database (SQLite, PostgreSQL, MariaDB, MySQL), writing or reading table rows in mtron, wondering whether a read was pushed down to SQL, mapping a row cell to a `!*` pointer, or asking what a table's schema is.
---

# tble instruction set (`/m/db/tble`)

A relational database is a space, a table is a collection, and a row is a `rec::T` whose vid **is** its primary key.
That is the whole idea, and it is why `/m/db/tble` is small: *one instruction* — `sql` — and a family of rewrites that
turn a mtron read into the SQL the backend is already good at. Everything else is the space protocol you already know:
write with `->`, read with `*`, walk the graph.

`tblespace::T` is a JDBC-backed `space::T` (SQLite, PostgreSQL, MariaDB and MySQL are the tested backends). It is
**dual-path**: a collection that names a table routes to a SQL table; every other collection falls through to a typed
key/value store in the same database.

## the space these examples use

Every block below runs against one sqlite database mounted as `tbledoc:#`. (`mtron_pre` blocks are executed by the
docs pipeline and inlined with their results; a plain `mtron` block is only shown.)

```mtron
mtron> import(/m/db/tble)
mtron> tblespace::[pattern => tbledoc:#,
                   host    => <sqlite:/tmp/mtron-tbledoc.db>,
                   driver  => <org.sqlite.JDBC>,
                   q       => [incrq::[=>],
                               docq::[tbledoc:person => docs::[
                                 desc    => "a person row: name, age, and a skill once one is written",
                                 example => ["*tbledoc:person/+.count()"]]]],
                   route   => [tbledoc: => <>]]@~::mem/space/tbledoc
```
The two `q` entries are the space's **query processors**, and both earn their place: `docq` is what lets *a space
document its own tables* — so `?docq` on a table tells an agent what it is looking at before it queries it — and `incrq`
is what makes a `_?incrq` write assign its own key (see *keys the database assigns* below).

## types

| type           | vid                          | tid        | meaning                                                               |
|----------------|------------------------------|------------|-----------------------------------------------------------------------|
| `tblespace::T` | `/m/db/tble/space/tblespace` | `space::T` | a JDBC database as a space; isa `rec[host=>uri::T,driver=>uri::T]`    |
| table types    | `/tble/tbledoc/<table>`      | `rec::T`   | one per table the catalog lists, read at `tbledoc:schema/<table>` and declared at the table's `?typeq`: `{2}T{*}` |

```mtron
mtron> *tblespace?docq      [-- the type, its ctor, and the space's own summary --]
==>docs::[obj=>tblespace::T,
          args=>[
           host=>'the location of the backing database',
           driver=>'the provider-specific uri reference for the connecting to t...',
           {?}schema=>'the schema: [location => the instruction set of its collect...'],
          desc=>'a metatron realization of a relational database',
          example=>['*<http://metatron.phaseshift.studio/skills/mtron/references...']]
mtron> *</m/db/tble/helper>    [-- the instset's helper rec: the llm chat schema, as a str --]
==>[llm_chat_schema=>inst?<=#{*}(){<j>}]
```
## configuration

| key          | type     | meaning                                                                                                                                                                               |
|--------------|----------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `pattern`    | `uri::T` | the uri subtree this space owns — `tbledoc:#`                                                                                                                                         |
| `host`       | `uri::T` | the JDBC url **without** its `jdbc:` prefix: `<sqlite:/tmp/x.db>`, `<postgresql://host:5432/db?user=..&password=..>`                                                                  |
| `driver`     | `uri::T` | the JDBC driver class — `<org.sqlite.JDBC>`, `<org.postgresql.Driver>`, `<org.mariadb.jdbc.Driver>`                                                                                   |
| `route`      | `rec::T` | scheme → path inside the space: `[tbledoc: => <>]` strips the scheme; a value can point a subtree elsewhere                                                                           |
| `q`          | `rec::T` | query processors — `incrq::[=>]` for `_?incrq` key assignment, `docq` to document tables (above)                                                                                      |
| `schema`     | `rec::T` | the schema's knobs: `location`, where the tables' types live (the database's catalog, at `/tble/` and the pattern's head, `/tble/tbledoc`, unless it names one of its own: `[location => /sql/people]`), and `auto_def`, for a table a schema of the space's own has no type for: true types it from its catalog and widens the type to hold what is written, false refuses a new table's first row and a row its type does not hold |
| `serializer` | `uri::T` | the serializer the key/value side uses; defaults to mtron's own                                                                                                                       |
| `table`      | `lst::T` | **deprecated and ignored** — table mapping is always on (older boot files still carry `table => [,]`)                                                                                 |

Two practical notes: sqlite will not create the parent directory of the database file, so it must already exist; and
mariadb/mysql hosts carry their credentials in the uri. A space may also be built by the ctor alone —
`tblespace::[host=>..,driver=>..]` — and mounted at any vid.

## writing rows — the table appears from the first write

There is no DDL to write. The first `rec` written to a collection creates the table from the rec's fields; the vid's
last segment becomes the primary key; and a field the table has never seen widens the table (`ALTER TABLE`) and the
collection's type with it.

```mtron
mtron> tbledoc:person/1 -> [name=>'marko',age=>29]
==>[name=>'marko',age=>29]
mtron> tbledoc:person/2 -> [name=>'grant',age=>25]
==>[name=>'grant',age=>25]
mtron> tbledoc:person/3 -> [name=>'metis',age=>41]
==>[name=>'metis',age=>41]
mtron> tbledoc:person/4 -> [name=>'xilo',age=>33,skill=>'graph']    [-- a field the table has not seen --]
==>[name=>'xilo',age=>33,skill=>'graph']
```
SQL column types follow the obj types, and the column catalog is readable as data — `_mtron_meta` is where metatron
keeps what SQL cannot say:

```mtron
mtron> *~::mem/space/tbledoc.sql('SELECT table_name, column_name, base_vid, obj_tid, ref_table FROM _mtron_meta')
==>[table_name=>'person',
    column_name=>'$table',
    base_vid=>'/m/rec',
    obj_tid=>'/m/rec']
==>[table_name=>'person',
    column_name=>'skill',
    base_vid=>'/m/str',
    obj_tid=>'/m/str']
==>[table_name=>'award',
    column_name=>'$table',
    base_vid=>'/m/rec',
    obj_tid=>'/m/rec']
==>[table_name=>'award',
    column_name=>'trophy',
    base_vid=>'/m/str',
    obj_tid=>'/m/str']
==>[table_name=>'award',
    column_name=>'recipient',
    base_vid=>'/m/inst',
    obj_tid=>'/m/inst/auto_from?args=[/m/uri]',
    ref_table=>'person']
==>[table_name=>'note',
    column_name=>'$table',
    base_vid=>'/m/rec',
    obj_tid=>'/m/rec']
==>[table_name=>'person',
    column_name=>'age',
    base_vid=>'/m/int',
    obj_tid=>'/m/int']
==>[table_name=>'person',
    column_name=>'name',
    base_vid=>'/m/str',
    obj_tid=>'/m/str']
==>[table_name=>'note',
    column_name=>'body',
    base_vid=>'/m/str',
    obj_tid=>'/m/str']
```
A structural obj (`tags=>['a','b']`) rides in a `TEXT` column with its type preserved in `obj_tid`, so a read
reconstructs the lst rather than a string that looks like one.

## reading rows

```mtron
mtron> *tbledoc:person/+              [-- every row as a rec --]
==>[name=>'marko',age=>29]
==>[name=>'grant',age=>25]
==>[name=>'metis',age=>41]
==>[name=>'xilo',age=>33,skill=>'graph']
==>[name=>'vela',age=>53]
mtron> *tbledoc:person/1              [-- one row --]
==>[name=>'marko',age=>29]
mtron> *tbledoc:person/+/             [-- id => row, keyed below the table --]
==><1>=>[name=>'marko',age=>29]
==><2>=>[name=>'grant',age=>25]
==><3>=>[name=>'metis',age=>41]
==><4>=>[name=>'xilo',age=>33,skill=>'graph']
==><5>=>[name=>'vela',age=>53]
mtron> *tbledoc:person/+/name         [-- one column, across rows --]
==>'marko'
==>'grant'
==>'metis'
==>'xilo'
==>'vela'
mtron> *tbledoc:person/1/name         [-- one field: the row is unrolled --]
==>'marko'
mtron> *tbledoc:person/+/id           [-- the keys: they live in the vid, not in the body --]
==>1
==>2
==>3
==>4
==>5
```
Rows come back in whatever order the backend chose — say so in the expression (`.order(select(col))`) when position
matters.

### anchor vs clone: who keeps the address

`*` is a **clone** and `@` is an **anchor**, and for a table row that is the difference between a value and an
*addressable* value. Take the fields out of the rows and the clone loses the row it came from:

```mtron
mtron> *tbledoc:person/+/+      [-- clone: fields detached from their rows --]
==>'marko'
==>29
==>'grant'
==>25
==>'metis'
==>41
==>'xilo'
==>33
==>'graph'
==>'vela'
==>53
mtron> @tbledoc:person/+/+      [-- anchor: the same fields, each still addressed to its row --]
==>'marko'@tbledoc:person/1/name
==>29@tbledoc:person/1/age
==>'grant'@tbledoc:person/2/name
==>25@tbledoc:person/2/age
==>'metis'@tbledoc:person/3/name
==>41@tbledoc:person/3/age
==>'xilo'@tbledoc:person/4/name
==>33@tbledoc:person/4/age
==>'graph'@tbledoc:person/4/skill
==>'vela'@tbledoc:person/5/name
==>53@tbledoc:person/5/age
```
The same holds for a rewrite's result: the SQL a `*` becomes hands its rows back as values, with no vid, and the SQL an
`@` becomes keeps each whole row's address (a projection's SQL answers its columns as values), which is why the
anchored form is the one to keep when the rows might be written back:

```mtron
mtron> *tbledoc:person/+.take(2)     [-- clone path --]
==>[name=>'marko',age=>29]
==>[name=>'grant',age=>25]
mtron> @tbledoc:person/+.take(2)     [-- anchor path --]
==>[name=>'marko',age=>29]@tbledoc:person/1
==>[name=>'grant',age=>25]@tbledoc:person/2
```
## the rewrites — reads that become SQL

The interesting half of `/m/db/tble`: a read that matches a table is rewritten to SQL before it runs, so `count()` is
`SELECT COUNT(*)`, `isa()` is `WHERE`, and a projection is a column list. The match is on the *code*, not the data — the
same expression over a `memspace` stays in mtron.

```mtron
mtron> *tbledoc:person/+.?[age=>?<30]        [-- SELECT * FROM person WHERE age < 30 --]
==>[name=>'marko',age=>29]
==>[name=>'grant',age=>25]
mtron> *tbledoc:person/+.count()               [-- SELECT COUNT(*) FROM person --]
==>5
mtron> *tbledoc:person/+/age.sum()             [-- SELECT SUM(age) FROM person --]
==>181
mtron> *tbledoc:person/+/age.mean()            [-- SELECT AVG(age) FROM person --]
==>36.2
mtron> *tbledoc:person/+.==[name=>_]           [-- SELECT name FROM person --]
==>[name=>'marko']
==>[name=>'grant']
==>[name=>'metis']
==>[name=>'xilo']
==>[name=>'vela']
mtron> *tbledoc:person/+.order(select(age))    [-- ... ORDER BY age --]
==>[[name=>'grant',age=>25],
    [name=>'marko',age=>29],
    [name=>'xilo',age=>33,skill=>'graph'],
    [name=>'metis',age=>41],
    [name=>'vela',age=>53]]
mtron> *tbledoc:person/+.dedup(select(name))   [-- SELECT DISTINCT name FROM person --]
==>'marko'
==>'grant'
==>'metis'
==>'xilo'
==>'vela'
mtron> *tbledoc:person/+.take(2)               [-- ... LIMIT 2 --]
==>[name=>'marko',age=>29]
==>[name=>'grant',age=>25]
mtron> *tbledoc:person/+.skip(1)               [-- ... OFFSET 1 --]
==>[name=>'grant',age=>25]
==>[name=>'metis',age=>41]
==>[name=>'xilo',age=>33,skill=>'graph']
==>[name=>'vela',age=>53]
```
| rewrite                  | mtron                                 | sql                                                 |
|--------------------------|---------------------------------------|-----------------------------------------------------|
| `sql_where`              | `*db:table/+/+.?[col=>pred]`          | `SELECT * ... WHERE`                                |
| `sql_where_count`        | `*db:table/+/+.?[col=>pred].count()`  | `SELECT COUNT(*) ... WHERE`                         |
| `sql_where_order`        | `...?[..].order(select(col))`         | `... WHERE ... ORDER BY`                            |
| `sql_where_order_offset` | `...?[..].order(select(col)).skip(n)` | `... ORDER BY ... OFFSET n`                         |
| `sql_where_limit`        | `...?[..].take(n)`                    | `... WHERE ... LIMIT n`                             |
| `sql_where_offset`       | `...?[..].skip(n)`                    | `... WHERE ... OFFSET n`                            |
| `sql_where_offset_limit` | `...?[..].skip(m).take(n)`            | `... WHERE ... LIMIT n OFFSET m`                    |
| `sql_select`             | `*db:table/+/+.==[col=>_]`            | `SELECT col ...`                                    |
| `sql_order`              | `*db:table/+/+.order(select(col))`    | `... ORDER BY col`                                  |
| `sql_distinct`           | `*db:table/+/+.dedup(select(col))`    | `SELECT DISTINCT col ...`                           |
| `sql_count`              | `*db:table/+/+.count()`               | `SELECT COUNT(*)`                                   |
| `sql_sum`                | `*db:table/+/col.sum()`               | `SELECT SUM(col)`                                   |
| `sql_mean`               | `*db:table/+/col.mean()`              | `SELECT AVG(col)`                                   |
| `sql_limit`              | `*db:table/+/+.take(n)`               | `... LIMIT n`                                       |
| `sql_offset`             | `*db:table/+/+.skip(n)`               | `... OFFSET n`                                      |
| `sql_offset_limit`       | `*db:table/+/+.skip(m).take(n)`       | `... LIMIT n OFFSET m`                              |
| `kv_count`               | `*db:kv/+.count()`                    | `SELECT COUNT(*) FROM kv_store WHERE furi LIKE ...` |
| `kv_limit`               | `*db:kv/+.take(n)`                    | `... LIMIT n` (broken on the typed schema — below)  |

`sql_order` sorts a uri column as `order()` does, by uri's own order: on sqlite the database sorts it with the
`mtron_uri` collation, and on PostgreSQL, MySQL and MariaDB the order by a uri column is left to `order()`.

The instset prints that list itself, and each rewrite documents its own before/after code:

```mtron
mtron> */m/db/tble?docq
==>docs::[obj=>/m/instset::[
           pattern=>/m/db/tble/#,
           q=>[
            docq::[
             pattern=>docq,
             pre_read=>inst(uri::T){<j>},
             pre_write=>inst(uri::T,#::T){<j>},
             obj=>memspace::[pattern=><#>,q=>[,]],
             inst=>/m/instset::[q=>[,]]],
            decq::[
             pattern=>decq,
             pre_read=>inst(uri::T){<j>},
             pre_write=>inst(uri::T,#::T){<j>},
             obj=>/m/instset::[q=>[,]]]],
           const=>[[llm_chat_schema=>inst?<=#{*}(){<j>}]@/m/web/helper],
           type=>[/m/space::T[?[host=>uri::T,
                                driver=>uri::T,
                                {?}schema=>[location=>uri::T,{?}auto_def=>bool::T]]][ctor?tblespace<=(rec::T){<j>}]@/m/db/tble/space/tblespace],
           inst=>[sql?rec{*}<=tblespace(str::T){<j>}],
           rewrite=>[
            /m/db/tble/inst/rewrite/sql_count?code{?}<=code(){<j>},
            /m/db/tble/inst/rewrite/sql_sum?code{?}<=code(){<j>},
            /m/db/tble/inst/rewrite/sql_sum_column?code{?}<=code(){<j>},
            /m/db/tble/inst/rewrite/sql_mean?code{?}<=code(){<j>},
            /m/db/tble/inst/rewrite/sql_limit?code{?}<=code(){<j>},
            /m/db/tble/inst/rewrite/sql_offset?code{?}<=code(){<j>},
            /m/db/tble/inst/rewrite/sql_offset_limit?code{?}<=code(){<j>},
            /m/db/tble/inst/rewrite/sql_where?code{?}<=code(){<j>},
            /m/db/tble/inst/rewrite/sql_where_count?code{?}<=code(){<j>},
            /m/db/tble/inst/rewrite/sql_where_order?code{?}<=code(){<j>},
            ...(9 more)]]@/m/db/tble,
          desc=>'relational tables, typed rows, and SQL rewrites within the ...',
          example=>['*acme:customer.where[person=>[name=>_=>age=>?>29]]'],
          space=>[tblespace=>docs::[obj=>tblespace::T,
                                    args=>[
                                     host=>'the location of the backing database',
                                     driver=>'the provider-specific uri reference for the connecting to t...',
                                     {?}schema=>'the schema: [location => the instruction set of its collect...'],
                                    desc=>'a metatron realization of a relational database',
                                    example=>['*<http://metatron.phaseshift.studio/skills/mtron/references...']]]]
```
### when a read stays in mtron

The match is structural and it DECLINES rather than guesses, so a read that names a table can still run in the VM. Each
of these is a deliberate fall-back, not a silent downgrade — `explain()` shows which one happened:

* **the predicate does not fit the formatter** — a non-`rec` predicate, a wildcard field (`_`, `+`), or a value that is
  not a uri/int/real/str/bool/comparison (a call, a variable, a nested rec). The `where` rewrite leaves the pair alone
  and the rows are filtered in mtron.
* **the collection is not a real table** — a `kv_store` path (see `kv_count`/`kv_limit` above) or a wildcard collection.
  `where`/`count`/`take` match only a collection that the discovered schema actually holds, so the key/value rules
  handle the kv form and nothing else pushes down.
* **the read is not a plain row multiplicity** — `count()` after a field or an extension (e.g.
  `*db:table/+/name.count()`
  is a count of *distinct names*, i.e. `SELECT COUNT(name)`) does not match the row-count rule; it is a different
  question, not a missed optimization.

A fused op is only fused because the space could be resolved from it: `sql_where` stores the address as the `from`
instruction wrote it (`db:table/+`), and every `sql_where_*` rule resolves the space from that address before it agrees
to fuse. An arg that no longer names a space is a rule that declines, quietly.

## native sql

When the vocabulary is not enough, go to the backend. `sql` takes a `str` — templates included — and yields `rec{*}`,
which mtron then treats like any other objs.

```mtron
mtron> *~::mem/space/tbledoc.sql('SELECT name, age FROM person WHERE age < 30')
==>[name=>'marko',age=>29]
==>[name=>'grant',age=>25]
mtron> *~::mem/space/tbledoc.sql('SELECT name, age FROM person WHERE age < 30')>>age.sum()
==>54
```
A `sql` str may carry several statements: all but the last run as updates, the last is the query whose result set comes
back. Templates reach the graph, so a query can be parameterized by live state — the instruction's own example is
`sql('SELECT * FROM movie WHERE runtime < ${*next_event} - time(now)')`.

## foreign keys: a `!*` in the cell

`auto_from` is metatron's **structural** foreign key: the pointer is part of the row value, and it stays lazy until a
traversal forces the read. Where a `where`-join computes a relationship at query time, a `!*` cell *is* the
relationship.

```mtron
mtron> tbledoc:award/1 -> [trophy=>'gold',recipient=>!*tbledoc:person/1]
==>[trophy=>'gold',
    recipient=>!*tbledoc:person/1]
mtron> tbledoc:award/2 -> [trophy=>'silver',recipient=>!*tbledoc:person/2]
==>[trophy=>'silver',
    recipient=>!*tbledoc:person/2]
mtron> *tbledoc:award/+                [-- the cell renders as an unresolved pointer --]
==>[trophy=>'gold',
    recipient=>!*tbledoc:person/1]
==>[trophy=>'silver',
    recipient=>!*tbledoc:person/2]
mtron> *tbledoc:award/1/recipient      [-- traversal resolves it to the row --]
==>[name=>'marko',age=>29]
```
The SQL footprint is deliberately plain: the column is a bare `BIGINT` (`TEXT` for string keys), as an int is a long;
there is no SQL `FOREIGN KEY` constraint, and the pointer metadata — including `ref_table` — lives in `_mtron_meta`. An
intra-space pointer stores the bare table name; an inter-space pointer (`!*mem:venue/1` into a `memspace`, a
`grphspace`, an fsSpace…) keeps its scheme and routes through the router, so a row can point anywhere in the metatron
graph. Both kinds may sit in one row.

## the schema of what you are querying

A table space's **schema is its database's catalog**: an instruction set at `/tble/tbledoc` whose types are the tables
the catalog lists, each read from the catalog when a read names it. No row is read to type a table, the mount reads no
table, and a table that DDL makes or alters — the space's own `sql`, a write that adds a column, another client's — is
the type the next read states. The space routes `tbledoc:schema` there, as a graph routes `g:schema` to its own (so a
table named `schema` is read through `sql`):

```mtron
mtron> *~::mem/space/tbledoc>>schema     [-- where the space's schema lives --]
==>[location=>/tble/tbledoc]
mtron> *tbledoc:schema/person            [-- the person table's type, as the catalog states it --]
==>rec::T[?[{?}name=>str::T,
            {?}age=>int::T,
            {?}skill=>str::T,
            uri{?}::T=>#::T]]@/tble/tbledoc/person
mtron> *tbledoc:schema/award             [-- a foreign key is the address of the rows it points at --]
==>rec::T[?[{?}trophy=>str::T,
            {?}recipient=>tbledoc:person/+,
            uri{?}::T=>#::T]]@/tble/tbledoc/award
```
Each type is a refinement of `rec::T` naming every column: `name=>str::T` for a `NOT NULL` column and
`{?}name=>str::T` for a nullable one (a table a write made has nullable columns), typed by its SQL type or by the
logical type `_mtron_meta` recorded for it. A foreign-key column (above, `recipient`) holds the address of a row of the
table it points at, `{?}recipient=>tbledoc:person/+`, as a read of it gives a pointer to that row; the row's type is
the schema's for its table, so no table's type copies another's. A type is reached by its name
(`/tble/tbledoc/person::T`, or through the route, `<tbledoc:schema/person>::T`), and the schema takes no write: DDL
changes it.

The same type is declared at the table's `?typeq`, the rows the level below the table, any number of them:
`*tbledoc:person?typeq` reads `{2}rec{*}::T[?[…]]@tbledoc:person`, and `*tbledoc:person/1?typeq` one row's type,
`rec{*}::T[?[…]]` under that name, the table's address. The name reads as the table's rows, so the type is reached at
the table's `?typeq`:

```mtron
*tbledoc:person?typeq        [-- the table's type --]
*tbledoc:person/1?typeq      [-- a row's type --]
```

A branch read of the space's `?typeq` lists every table's type at once, each keyed by its table, and reads every table
the catalog lists: on a scheme like `tbledoc:` it is denoted `+/`, and on a space mounted at a path,
`*/usr/dr/?typeq`. A pattern without the trailing `/`, `*tbledoc:+?typeq`, asks what is declared for the tables as a
level, which is nothing here:

```mtron
mtron> *tbledoc:+/?typeq            [-- every table's type, by table --]
==>note=>{2}rec{*}::T[?[{?}body=>str::T,uri{?}::T=>#::T]]@tbledoc:note
==>award=>{2}rec{*}::T[?[{?}trophy=>str::T,
                  {?}recipient=>tbledoc:person/+,
                  uri{?}::T=>#::T]]@tbledoc:award
==>person=>{2}rec{*}::T[?[{?}name=>str::T,
                  {?}age=>int::T,
                  {?}skill=>str::T,
                  uri{?}::T=>#::T]]@tbledoc:person
```
Reading the schema is how you meet a table you have never seen. Its types describe, as the database checks its
columns; a type declared at the table's `?typeq` under a name of its own (`tbledoc:person?typeq -> {2}person{*}::T`)
declares the table instead, and a declared table refuses a row its type does not hold.

Discovery is **lazy**, and it is worth knowing exactly what fires it: the catalog walk runs on the first *write*, or on
a read of a table's type (`*tbledoc:person?typeq`, `*tbledoc:schema/person`). Until it has run, the space does not know which
collections are tables, so a table read falls through to the key/value side and comes back empty — a freshly mounted
space answers `0` to a count that the database file can prove is not zero (see *taking the space down* below).

## the key/value fall-through — and documents

`kv`, `kv_store`, `msg` and `_mtron_meta` are the reserved collections. A write to a reserved path is stored as a
typed key/value entry — same database, no table — and a nested `rec` turns that corner into a document store:

```mtron
mtron> tbledoc:kv/greeting -> 'salve, metatron'
==>'salve, metatron'
mtron> *tbledoc:kv/greeting
==>'salve, metatron'
mtron> tbledoc:kv/session/1 -> [user=>'marko',cart=>['fig','olive']]
==>[user=>'marko',cart=>['fig','olive']]
mtron> *tbledoc:kv/session/1/cart      [-- a field of the stored document --]
==>['fig','olive']
mtron> *tbledoc:kv/+/                  [-- key => value --]
==>greeting=>'salve, metatron'
==>session=>[<1>=>[user=>'marko',cart=>['fig','olive']]]
```
## patching a row (a write replaces it)

A write to an existing key **replaces the row body** — fields left out of the rec are cleared:

```mtron
mtron> tbledoc:person/5 -> [name=>'vela',age=>52]
==>[name=>'vela',age=>52]
mtron> tbledoc:person/5 -> [age=>53]        [-- a partial write: `name` is cleared --]
==>[age=>53]
mtron> *tbledoc:person/5
==>[age=>53]
```
To patch, anchor the row and update it in place. `>>= [k=>v]` overlays fields the row already has; `+[k=>v]` promotes a
field it does not (creating the column, if the table has never had one):

```mtron
mtron> @tbledoc:person/5 >>= +[name=>'vela']     [-- set promotion --]
==>[age=>53,name=>'vela']
mtron> *tbledoc:person/5
==>[name=>'vela',age=>53]
```
## keys the database assigns

`_` as the last path segment asks the backend for the key — the uri says *where the row lives in the table*, the
database says *what its key is*. Two things have to be true for it to work: the space must declare the `incrq` query
processor (`q => [incrq::[=>]]`, in the setup block above), and the write must ask for it with `?incrq`:

```mtron
mtron> tbledoc:note/_?incrq -> [body=>'a note with a database-assigned key']
==>[body=>'a note with a database-assigned key']@tbledoc:note/55
mtron> tbledoc:note/_?incrq -> [body=>'another one']
==>[body=>'another one']@tbledoc:note/56
mtron> *tbledoc:note/+/id                                    [-- the keys the backend picked --]
==>1
==>2
==>3
==>4
==>5
==>6
==>7
==>8
==>9
==>10
==>11
==>12
==>13
==>14
==>15
==>16
==>17
==>18
==>19
==>20
==>21
==>22
==>23
==>24
==>25
==>26
==>27
==>28
==>29
==>30
==>31
==>32
==>33
==>34
==>35
==>36
==>37
==>38
==>39
==>40
==>41
==>42
==>43
==>44
==>45
==>46
==>47
==>48
==>49
==>50
==>51
==>52
==>53
==>54
==>55
==>56
```
## taking the space down

A space is a **mount**, not a copy. Writing `noobj` to its vid takes it down: the pattern stops routing, the JDBC
connection closes, and its schema and the table types its `?typeq` held go with it. The rows do not — they live in the database
file, so mounting a `tblespace` over the same file brings them back. The block below is also the shortest proof of how
lazy that mount is: it walks no catalog until something reads a table, its rows or its `?typeq`, and then the rows
are all there:

```mtron
mtron> ~::mem/space/tbledoc -> noobj                 [-- unmount --]
mtron> tblespace::[pattern => tbledoc:#,
                   host    => <sqlite:/tmp/mtron-tbledoc.db>,
                   driver  => <org.sqlite.JDBC>,
                   route   => [tbledoc: => <>]]@~::mem/space/tbledoc
mtron> *tbledoc:person/+.count()                   [-- the first read walks the catalog: the rows were in the file all along --]
==>5
mtron> *tbledoc:schema/person                      [-- and its type is the catalog's again --]
==>rec::T[?[{?}name=>str::T,
            {?}age=>int::T,
            {?}skill=>str::T,
            uri{?}::T=>#::T]]@/tble/tbledoc/person
mtron> ~::mem/space/tbledoc -> noobj                 [-- leave the graph as we found it --]
```
Unmount before re-mounting the same scheme under a different configuration: while a space is mounted it owns its
pattern, and reads of an unmounted scheme fall through to the router's catch-all rather than failing loudly.

## see also

* [tbleSpace (Java)](../metatron/references/tble-space-java.md) — the same space from the inside: dual-path reads, VID
  anchoring, `ExistingTableSchema`, schema generation, dialect handling.
* [Connecting Data Sources](connecting-datasources.md) — the pattern + route model every space shares, and `!*`.
* [dckrSpace](dckrspace-mtron.md) — an end-to-end SQLite container + tbleSpace walkthrough.
* the design records at `docs/design/tbleSpace-update-design.md` and `docs/design/sql_mqtt_schema_design.md`.
* `*/m/db/tble?docq` — the instset's own inventory (1 inst, 18 rewrites, 1 const) read straight from the VM.