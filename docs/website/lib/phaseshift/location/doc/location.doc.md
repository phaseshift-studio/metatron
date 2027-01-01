# location

Instruction set `/phaseshift/location`

Load the [Nominatim location extract](https://github.com/ronaldbradford/data/tree/main/mysql-data/location)
into three peers. The source contains 90,078 JSON objects, one per line. Several rows share a
`place_id`. Each peer assigns its own row numbers with `_?incrq`, so the address of a row
includes its peer. The `name` field holds the source record, including its address and bounding box.

Data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), ODbL 1.0.

## Prepare each peer

Use three connected peers named `//1`, `//2` and `//3` at the coordinator. On each peer, use a
fresh machine with `fs:`, an HTTPS gateway and the module library available. Import the module,
then mount a file space for reading ranges of lines. On a shared filesystem, only one peer needs
to fetch the file. On separate disks run the cache instruction on each peer.

```mtron
import(/m/db/tble)
import(<fs:lib/phaseshift/location/location.instset.mtron>,location)
fsspace::[pattern=>source:#,q=>[lineq::[=>],mimeq::[=>]],route=>[source:=><.data>]]@~::mem/space/source
<source:location.txt>.location:cache()
```

The cache uses the pinned GitHub revision. It reads the source with `?mimeq=text/plain` because
the file contains multiple JSON objects. A cache hit uses the local file. The complete download
is 53,068,384 bytes with SHA-256 `c9e0cc9f37a6a8cc750ec1e827abe3bb95d358491092d8d59604db77bc3d87ac`.

On peer 1 mount a fresh database as follows. Use `location-2.db` on peer 2 and `location-3.db`
on peer 3. Keep the same pattern and schema on all three.

```mtron
tblespace::[pattern=></data/#>,host=><sqlite:.data/location-1.db>,driver=><org.sqlite.JDBC>,
            schema=>[location=>/phaseshift/location],q=>[incrq::[=>]],route=>[</data>=><>]]@~::mem/space/data
*</data/place?typeq>
```

The declaration is available before the first row. The first write creates the table.
Read its declaration through `*</data/place?typeq>` and a row's type through `*</data/place/1?typeq>`.

## Load one range per peer

Line numbers are zero-based and both ends are included. Run only the corresponding line on each
peer. A load appends rows. When reopening an existing database, skip the load.

```mtron
[-- //1 --]
*<source:location.txt?lineq=0-30025>.location:load()
[-- //2 --]
*<source:location.txt?lineq=30026-60051>.location:load()
[-- //3 --]
*<source:location.txt?lineq=60052-90077>.location:load()
```

Each peer should report 30,026. For a smaller trial use a fresh database and read lines
`0-99`. To reduce memory use, load successive smaller ranges without overlapping their endpoints.

## Query the cluster

On a peer, `'gb'.location:country()` counts the rows with country code `gb`.
The three counts are 15, 28 and 10,150. At the coordinator, read all three authorities together.

```mtron
*//{1,2,3}/data/place/+.count()
*//{1,2,3}/data/place/+.isa([country_code=>'gb']).count()
*//1/data/place/1/display_name
*//1/data/place/1/name
```

The first two queries return 90,078 and 10,193. The last two read one column and the full record.

## Test and generate the reference

The [module tests](../test/location.test.mtron) use synthetic records. They need no download.

```mtron
mtest::[module=><fs:lib/phaseshift/location/location.instset.mtron>].run()>>format
mdoc::[module=><fs:lib/phaseshift/location/location.instset.mtron>,output=><fs:lib/phaseshift/location/doc/>].run()
```
