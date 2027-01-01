---
name: Partitioning with the Range Algebra
description: How many machines does it take to read a file? A distributed load of 90,078 location records leads from byte offsets to an algebra of programs.
author: |
  Dr. Stynx
  Dr. Marko A. Rodriguez
---

[legend]

**DRAFT**

# Problem Statement

One machine holds a file. Three machines must share the work of reading it.
If each machine is to read a third of the file, what should the second machine receive?

## A file of places

<aside class="margin-footnote">

“[OpenStreetMap®](https://www.openstreetmap.org/about) is built by a community of
mappers that contribute and maintain data about roads, trails, cafés, railway stations,
and much more, all over the world. OpenStreetMap emphasizes local knowledge.
Contributors use aerial imagery, GPS devices, and low-tech field maps to verify that
OSM is accurate and up to date.”

</aside>

Ronald Bradford's [location extract](https://github.com/ronaldbradford/data/tree/7eaad3049431a38cf3927e3ae9acbc0c8144da05/mysql-data/location)
contains descriptions of places from OpenStreetMap. Save `location.json` as
`docs/articles/data/locations.jsonld`. The full file is distributed separately from metatron.
The following three lines begin the three byte partitions. Between the first two lie
29,968 other lines. Between the last two lie 31,501.

```json
{"place_id":112226120,"licence":"Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright","osm_type":"way","osm_id":28468772,"lat":"36.730237029134294","lon":"68.85690874499235","display_name":"Chahil Dukhtaran, Kunduz, Kunduz District, Kunduz Province, Afghanistan","address":{"hamlet":"Chahil Dukhtaran","city":"Kunduz","county":"Kunduz District","state":"Kunduz Province","ISO3166-2-lvl4":"AF-KDZ","country":"Afghanistan","country_code":"af"},"boundingbox":["36.7259653","36.7311868","68.853961","68.8605004"]}
{"place_id":268832237,"licence":"Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright","osm_type":"way","osm_id":847058172,"lat":"43.11480730325182","lon":"5.856718921473626","display_name":"Chemin de la Seyne sur Mer à Ollioules, ZAC des Playes, La Seyne-sur-Mer, Toulon, Var, Provence-Alpes-Côte d'Azur, Metropolitan France, 83500, France","address":{"road":"Chemin de la Seyne sur Mer à Ollioules","retail":"ZAC des Playes","town":"La Seyne-sur-Mer","municipality":"Toulon","county":"Var","ISO3166-2-lvl6":"FR-83","state":"Provence-Alpes-Côte d'Azur","ISO3166-2-lvl4":"FR-PAC","region":"Metropolitan France","postcode":"83500","country":"France","country_code":"fr"},"boundingbox":["43.1143889","43.1157669","5.8561237","5.8569087"]}
{"place_id":202728966,"licence":"Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright","osm_type":"way","osm_id":427555081,"lat":"50.3097756","lon":"17.522509347453433","display_name":"74, Nad Złotym Potokiem, Łąka Prudnicka, gmina Prudnik, Prudnik County, Opole Voivodeship, 48-200, Poland","address":{"house_number":"74","road":"Nad Złotym Potokiem","village":"Łąka Prudnicka","municipality":"gmina Prudnik","county":"Prudnik County","state":"Opole Voivodeship","ISO3166-2-lvl4":"PL-16","postcode":"48-200","country":"Poland","country_code":"pl"},"boundingbox":["50.3097205","50.3098314","17.5224237","17.5225927"]}
```

Data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), ODbL 1.0.

The three readers start at a hamlet in Afghanistan, a road in France and a house in Poland. Give each machine the same number of bytes. Will they finish at the same time?

| Property of `locations.jsonld` | Measurement |
|---|---:|
| Bytes | 53,068,384 |
| Lines terminated by LF | 90,078 |
| JSON objects | 90,078 |
| Shortest line, including LF | 320 bytes |
| Longest line, including LF | 1,203 bytes |
| Mean line length, including LF | 589.14 bytes |
| Distinct lines, compared byte for byte | 86,532 |
| Distinct `place_id` values | 82,065 |

<aside class="margin-footnote">

How many places are in the file? The line counter says 90,078, the printer can
distinguish 86,532 texts and the gazetteer supplies 82,065 identifiers. The first act of
counting is deciding what counts as the same thing.

</aside>

Here `.jsonld` selects metatron's line-delimited JSON reader. Each UTF-8 line contains a
complete JSON object. There is no surrounding array. An escaped newline in a string occupies
two characters, `\n`. The byte separating two objects is `0A`. Nothing in what follows requires
a JSON-LD context or a linked data processor.

The distributed metatron space holds one rec per *occurrence*. Give the file a stable
name and use the starting byte of a line within that version of the file as its key.
Hash each key to one of the three storage peers. For instance, the three lines above
belong at offsets 0, 17,689,586 and 35,379,223.

Why bother with the offset? Read the line at 133,467 and then the one at 28,520,550.
Both describe place 147633688. In fact, the two lines are byte for byte identical.
A perfectly successful load keyed by `place_id` could lose 8,013 occurrences and never
report a failed write.

## One machine

<aside class="margin-footnote experiment">

<span>01 / 04</span> **DATA PARSING**

</aside>

The data preparation instructions in `docs/articles/data/locations-jsonld-README.txt`
cover a fresh site build. The [full extract](https://raw.githubusercontent.com/ronaldbradford/data/7eaad3049431a38cf3927e3ae9acbc0c8144da05/mysql-data/location/location.json)
belongs at `docs/articles/data/locations.jsonld` in the checkout. The first query requests five of
the 90,078 places. How much work should the machine do on the sixth?

```mtron
[== mount the root directory of the checkout as a space ==]
mtron> fsspace::[pattern=>fs:#,
                 q=>[typeq::[=>]],
                 route=>[fs:=><.>]]@::mem/space/fs;
[== show the first five JSON strings ==]
mtron> *<fs:docs/articles/data/locations.jsonld>.take(5)
==>
   json::'{"place_id":112226120,"licence":"Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright","osm_type":"way","osm_id":28468772,"lat":"36.730237029134294","lon":"68.85690874499235","display_name":"Chahil Dukhtaran, Kunduz, Kunduz District, Kunduz Province, Afghanistan","address":{"hamlet":"Chahil Dukhtaran","city":"Kunduz","county":"Kunduz District","state":"Kunduz Province","ISO3166-2-lvl4":"AF-KDZ","country":"Afghanistan","country_code":"af"},"boundingbox":["36.7259653","36.7311868","68.853961","68.8605004"]}'
==>
   json::'{"place_id":112544136,"licence":"Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright","osm_type":"way","osm_id":28464831,"lat":"36.69204137708114","lon":"67.11800874848262","display_name":"شهر مزارشریف, Mazar-i-Sharif, Balkh Province, 1701, Afghanistan","address":{"residential":"شهر مزارشریف","city":"Mazar-i-Sharif","state":"Balkh Province","ISO3166-2-lvl4":"AF-BAL","postcode":"1701","country":"Afghanistan","country_code":"af"},"boundingbox":["36.6920105","36.6983188","67.1177006","67.1341773"]}'
==>
   json::'{"place_id":112865265,"licence":"Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright","osm_type":"way","osm_id":29163221,"lat":"34.59490899279749","lon":"61.269158015475355","display_name":"Herat to Islam Qala Highway, Kohsan, Herat Province, Afghanistan","address":{"road":"Herat to Islam Qala Highway","county":"Kohsan","state":"Herat Province","ISO3166-2-lvl4":"AF-HER","country":"Afghanistan","country_code":"af"},"boundingbox":["34.5703926","34.5952001","61.2684935","61.3166582"]}'
==>
   json::'{"place_id":123347553,"licence":"Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright","osm_type":"way","osm_id":79378034,"lat":"33.82924790344462","lon":"69.91739049003421","display_name":"Dand wa Patan, Paktia Province, Afghanistan","address":{"county":"Dand wa Patan","state":"Paktia Province","ISO3166-2-lvl4":"AF-PIA","country":"Afghanistan","country_code":"af"},"boundingbox":["33.8246207","33.8866319","69.887794","69.9195295"]}'
==>
   json::'{"place_id":1233723,"licence":"Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright","osm_type":"node","osm_id":312781018,"lat":"36.2674938","lon":"68.0215374","display_name":"Samangan, Aybak District, Samangan Province, Afghanistan","address":{"city":"Samangan","county":"Aybak District","state":"Samangan Province","ISO3166-2-lvl4":"AF-SAM","country":"Afghanistan","country_code":"af"},"boundingbox":["36.1074938","36.4274938","67.8615374","68.1815374"]}'
[== show the first place as a rec ==]
mtron> *<fs:docs/articles/data/locations.jsonld>.take(1).as(rec::T)
==>[place_id=>112226120,
    licence=>'Data © OpenStreetMap contributors, ODbL 1.0. https://osm.or...',
    osm_type=>way,
    osm_id=>28468772,
    lat=>36.7302,
    lon=>68.8569,
    display_name=>'Chahil Dukhtaran, Kunduz, Kunduz District, Kunduz Province,...',
    address=>[
     hamlet=>'Chahil Dukhtaran',
     city=>Kunduz,
     county=>'Kunduz District',
     state=>'Kunduz Province',
     ISO3166-2-lvl4=>AF-KDZ,
     country=>Afghanistan,
     country_code=>af],
    boundingbox=>[
     36.7259,
     36.7311,
     68.8539,
     68.8605]]
[== project the five place identifiers ==]
mtron> *<fs:docs/articles/data/locations.jsonld>.take(5).
         as(rec::T)>>place_id
==>112226120
==>112544136
==>112865265
==>123347553
==>1233723
```
The first query returns five JSON strings. The second opens the first one as a rec.
Its `address` is itself a rec and its `boundingbox` is a list of four real numbers.
The third query projects just the five identifiers. What type does a line have
between `take(5)` and `as(rec::T)`?

<aside class="deep-dive">

**A deep dive into `as()`**

The first three answers to each query illustrate how the machine finds a conversion
by its name, range or domain.

```mtron
mtron> *as
==>as?str<=int(str::T){<j>}
==>as?bool<=int(bool::T){<j>}
==>as?bytes<=int(bytes::T){<j>}
   ...
mtron> *as?rec<=
==>as?rec<=bool(rec::T){<j>}
==>as?rec<=bytes(rec::T){<j>}
==>as?rec<=uri(rec::T){<j>}
   ...
mtron> *as?<=rec
==>as?lst<=rec(lst::T){<j>}
==>as?uri<=rec(uri::T){<j>}
==>as?rel<=rec(rel::T){<j>}
   ...
```
In `rng<=dom`, the domain specifies the input and the range specifies the result.
The two signatures below distinguish a single JSON string from an entire document.

```mtron
mtron> *as?rec<=json
==>as?rec<=json(rec::T){<j>}
mtron> *as?rec<=jsonld
==>as?rec{*}<=jsonld(rec{*}::T){<j>}
```
A JSON-LD document, read line by line, has the form `json{*}::T`. Each line is a
`json::T`, a refinement of `str::T`. The newline determines where a line ends.
The predicate for `json::T` checks the first character after JSON whitespace.
For instance, `{` can begin an object. Whether the object is complete remains
an open question until `as(rec::T)` parses the line.

```mtron
mtron> *<fs:docs/articles/data/locations.jsonld>.take(5).type()
==>str{5}::T[/m/inst/pred?#{?}<=(<#{*}>::T)]@/m/web/mime/json
mtron> *<fs:docs/articles/data/locations.jsonld>.take(5).as(rec::T).type()
==>rec{5}::T
```
A count requires only the first representation. A projection such as
`>>place_id` requires the second.

</aside>

There is a difference between taking three once and taking three at a time.
Inspect the domain of the second instruction. Then give it two full batches of input.

```mtron
mtron> {1,2,3,4,5}.take(3).explain()>>format
==>"""
    op     dom          rng        args           f    desc     c_dom  c_rng  c_out 
    start  noobj{0}::T  int{5}::T  [{1,2,3,4,5}]  <j>  initial  {0}    {5}    {5}   
    take   int{0,3}::T  int{*}::T  [3]            <j>  gather   {0,3}  {*}    {3}   
   """
mtron> {1,2,3,4,5,6}.take?int{3}<=int{3}(3)
==>1
==>2
==>3
mtron> {1,2}.take(3)
==>1
==>2
```
A forward take has room for at most three occurrences. Once it has them, it can close
its input. If only two arrive before the input ends, an ordinary `take(3)` returns both.
An exact domain of three would make a stronger demand on that short stream.

<aside class="deep-dive">

**Schema deduction — A village in Afghanistan is syntactically valid mtron**

The fiftieth place has a village named `Gharow;Gharaw (2)`. The JSON document
quotes the name. What type does the village have after the conversion to a rec?

```mtron
mtron> *<fs:docs/articles/data/locations.jsonld>.take(50).
         as(rec::T).skip(49)>>address==[village=>type()]
==>[village=>code::T]
```
The answer describes the reader's interpretation of a string. A gazetteer has
little use for an executable village. Three operations separate the interpretation
of the data from the claims made about it.

**Prepare.** Let $P$ select and transform each record independently. In the first
three addresses, `Kunduz District` and `Kohsan` name counties. The middle address
omits the county. In mtron, store the addresses once. The first selection observes
the reader's choices. The second treats county names as strings and country codes as URIs.

```mtron
mtron> *<fs:docs/articles/data/locations.jsonld>.take(3).
         as(rec::T)>>address.to?<=#{*}(three_addresses);
mtron> *three_addresses==[{county,country_code}=>type()].merge()
==>[county=>{str::T,uri::T},
    country_code=>uri::T]
mtron> *three_addresses==[county=>as(str::T),country_code=>as(uri::T)]
==>[county=>'Kunduz District',
    country_code=>af]
==>[country_code=>af]
==>[county=>'Kohsan',country_code=>af]
```
A cast can change a value's representation. If parsing has already lost the original
spelling, only the source can supply it.

**Deduce.** For a batch $D$ of records with at most one value per selected key,
let $H_D(k,t)$ count the records in which $P$ supplies a value of type $t$ at $k$.
A missing key contributes zero. In mtron, `==[_=>type()]` preserves the keys and
`merge()` adds the observations. The second expression counts the prepared values at
each key. Here each key has a single observed type.

```mtron
mtron> *three_addresses==[
         county=>as(str::T),
         country_code=>as(uri::T)]==[_=>type()].merge()
==>[county=>str::T,
    country_code=>uri::T]
mtron> *three_addresses==[
         county=>as(str::T),
         country_code=>as(uri::T)].merge()==[_=>count()]
==>[county=>2,country_code=>3]
```
**Transform.** The support $S_D(k)=\{t:H_D(k,t)>0\}$ answers which types occurred.
In mtron, a final selection drops the frequencies.

```mtron
mtron> *three_addresses==[
         county=>as(str::T),
         country_code=>as(uri::T)]==[_=>type()].merge()==[_=>dedup()]
==>[county=>str::T,country_code=>uri::T]
```
Both fields now have one observed type. The counts distinguish
two occurrences from three. In particular, three country codes hardly establish
a requirement. The Gulf of Thailand, at byte 43,535,952, has no country code.

**Which data did the statistic describe?** For lists of equal length, Hadamard
application sends $([x_i],[f_i])$ to $[f_i(x_i)]$. Let $C$ prepare a batch,
$T$ deduce its types and $S$ count its fields. Applying the three independently
gives $[C(D),T(D),S(D)]$.

In mtron, `>-[,]` gathers the three addresses into one list. Each slot of
`-<[_,_,_]` receives that entire list. The first slot cleans the addresses.
The other two expand their copies with the first `merge()` and gather the
resulting recs by key with the second. Inspect the type of `county`.

```mtron
mtron> *three_addresses.>-[,].-<[_,_,_]==[
         >=<(select([county=>as(str::T),country_code=>as(uri::T)])),
         merge().merge()==[_=>type().dedup()],
         merge().merge()==[_=>count()]]
==>[[
     [
      county=>'Kunduz District',
      country_code=>af],
     [country_code=>af],
     [county=>'Kohsan',country_code=>af]],
    [
     hamlet=>str::T,
     city=>uri::T,
     county=>{str::T,uri::T},
     state=>str::T,
     ISO3166-2-lvl4=>uri::T,
     country=>uri::T,
     country_code=>uri::T,
     residential=>str::T,
     postcode=>int::T,
     road=>str::T],
    [
     hamlet=>1,
     city=>2,
     county=>2,
     state=>3,
     ISO3166-2-lvl4=>3,
     country=>3,
     country_code=>3,
     residential=>1,
     postcode=>1,
     road=>1]]
```
The first slot contains two county names as strings. The second still reports
a URI. To study the prepared data, change the order of application to
$[C(D),T(C(D)),S(C(D))]$. In mtron, `|` holds each instruction for the cascade
`>|`. The cascade prepares the batch once, splits it and applies a different
instruction to each slot. The identity retains the prepared data.

```mtron
mtron> *three_addresses.>-[,].-<[_,
         |>=<(select([county=>as(str::T),country_code=>as(uri::T)])),
         |split([_,_,_]),
         |select([_,
           merge().merge()==[_=>type().dedup()],
           merge().merge()==[_=>count()]])].>|
==>[[
     [
      county=>'Kunduz District',
      country_code=>af],
     [country_code=>af],
     [county=>'Kohsan',country_code=>af]],
    [county=>str::T,country_code=>uri::T],
    [county=>2,country_code=>3]]
```
Now the last two slots describe exactly the records in the first. Slot
independence permits parallel execution without prescribing a thread schedule.

**Proposition.** The pair $(|D|,H_D)$ suffices for every inference determined by
field presence and the frequencies of individual field types. It can be computed
independently on any partition of the records.

**Proof.** A record contributes one to the population and one unit at each
observed $(k,t)$. For disjoint batches $A$ and $B$ of occurrences,

$$
(|A+B|,H_{A+B})=(|A|,H_A)+(|B|,H_B).
$$

Componentwise addition is associative and commutative. Thus every partition gives
the same sum. The number of absences at $k$ is $|D|-\sum_t H_D(k,t)$.
Consequently any two batches with the same pair agree on all the stated observations,
so every such inference factors through the pair. $\square$

The restriction matters. Exchanging the counties of two places preserves every
frequency above. No function of the pair can say which county belongs to which
place. An enumeration likewise requires retaining the observed values before
`type()` discards them.

The same method reaches inside the first place without naming a single field. In mtron,
`select()` preserves the keys of the address and `>=<` preserves the four positions
of the bounding box. The expression descends one level, sufficient for this file.

```mtron
mtron> *<fs:docs/articles/data/locations.jsonld>.take(1).as(rec::T)==[
         _=>choose([
           isa(rec::T)=>select([_=>type().dedup()]),
           isa(lst::T)=> >=<(type()),
           _=>type()]) >>.dedup()]
==>[place_id=>int::T,
    licence=>str::T,
    osm_type=>uri::T,
    osm_id=>int::T,
    lat=>real::T,
    lon=>real::T,
    display_name=>str::T,
    address=>[
     hamlet=>str::T,
     city=>uri::T,
     county=>str::T,
     state=>str::T,
     ISO3166-2-lvl4=>uri::T,
     country=>uri::T,
     country_code=>uri::T],
    boundingbox=>[real::T,real::T,real::T,real::T]]
```
The result is a rec of observed types. Declaring a type of admissible recs requires
a further decision. Four real numbers are visible in the data. Their interpretation
as south, north, west and east belongs to geography.

</aside>

### A type for the file

The first record suggests that all coordinates are real. The last 90,077
records have a vote. With the same JSON reader used by `as(rec::T)`, five
latitudes and five longitudes are integers. Sixteen display names are URIs.
The fourth position of the bounding box has two particularly instructive
values. The reader interprets the strings `8.93e-05` and `-7.36e-05` as URIs.

The declaration in `docs/articles/data/location.type.mtron` describes the reader's output. The bounding box
lists the southern, northern, western and eastern limits in that order.
The address remains open so that a query can select the fields it needs.
`LocationTypeTest` checks the declaration on the six bundled records
by default. With `-Dlocations.full=true` it checks all 90,078 records and
writes the field counts to `.docker-target/location-types.txt`.

```mtron
mtron> location -> rec::T[?[
         place_id=>int::T,
         licence=>str::T,
         osm_type=>uri::T,
         osm_id=>int::T,
         lat=></m/{int,real}>::T,
         lon=></m/{int,real}>::T,
         display_name=></m/{str,uri}>::T,
         address=>rec::T,
         boundingbox=>lst::T[?[
           </m/{int,real}>::T,
           </m/{int,real}>::T,
           </m/{int,real}>::T,
           </m/{int,real,uri}>::T]]]]@location
==>rec::T[?[place_id=>int::T,
            licence=>str::T,
            osm_type=>uri::T,
            osm_id=>int::T,
            lat=>/m/{int,real}::T,
            lon=>/m/{int,real}::T,
            display_name=>/m/{str,uri}::T,
            address=>rec::T,
            boundingbox=>lst::T[?[
             </m/{int,real}>::T,
             </m/{int,real}>::T,
             </m/{int,real}>::T,
             </m/{int,real,uri}>::T]]]]@location
mtron> *<fs:docs/articles/data/locations.jsonld>.take(1).as(rec::T).isa(location::T).count()
==>1
```
| Address field | Records containing the field | Records without it |
|---|---:|---:|
| `country_code` | 90,077 | 1 |
| `road` | 52,676 | 37,402 |
| `city` | 31,690 | 58,388 |
| `hamlet` | 9,825 | 80,253 |

Every observed country code is a URI. The same shortcut fails for city names.
For example, a query that groups cities by the type of the parsed name
measures a property of the parser as well as a property of the source.

## Three more machines

Import the cluster instruction set and harvest three peers. Give the children one another's
addresses by asking for a clique. The second argument supplies the cluster instruction set
to the children when they boot.

```mtron
mtron> import(*<fs:lib/phaseshift/clstr/clstr.instset.mtron>,clstr);
mtron> [//1,//2,//3].harvest(*clstr:topo/clique,*clstr:)
==>[//1=>ws://localhost:33955/mtron,
    //2=>ws://localhost:42483/mtron,
    //3=>ws://localhost:36195/mtron]
```
<aside class="margin-footnote">

The word `here` has the same spelling on all four machines. So does `//local`. Sending
an expression containing either one is a small experiment in the philosophy of language.

</aside>

The three listener ports are allocated at startup. The names `//1`, `//2` and `//3`
will do for the rest of the experiment. Four metatron machines share one host.
At the initiating machine, `//local` names the coordinator. All four can
reach the same checkout on disk.

## A distributed memspace

Give all four machines the same pattern and the same rule for placing a write. Then give
each a file space equipped to read a part of the file.

```mtron
[== a distributed memspace shares a URI pattern ==]
mtron> move(<//{local,1,2,3}>).
         .memspace::[pattern=>/data/#,
                     route=>[/data/g =>
                       hash(<//{1,2,3}/data/g>)]]@::mem/space/data.apply()
mtron> *::mem/space/data/route
==>[/data/g=>hash(<//{1,2,3}/data/g>)]
mtron> move(<//{1,2,3}>)..*::mem/space/data/route
==>{3}[/data/g=>hash(<//{1,2,3}/data/g>)]
[== mount the file space on each machine ==]
mtron> move(<//{local,1,2,3}>).
         .fsspace::[pattern=>fs:#,
                    q=>[partq::[=>],
                        mimeq::[=>],
                        typeq::[=>]],
                    route=>[fs:=><.>]]@::mem/space/fs;
```
There are two assignments here. The file interval determines **who reads** the line.
The hash of the key under `/data/g` determines **who keeps** the rec. The three peers
participate in the hash. The coordinator knows the rule and can issue a write without
being one of the three destinations.

Send the computation to `//2`. Have it read the two records between byte offsets
17,689,586 and 17,691,069 of the file, then write the first one under its starting offset.
Back at the coordinator, ask for the identifier without naming a peer.

```mtron
mtron> move(//2).
         .*<fs:docs/articles/data/locations.jsonld?mimeq=application/ld+json&partq=17689586-17691069>.
         as(rec::T)>>place_id
==>268832237
==>268872508
mtron> move(//2).
         .*<fs:docs/articles/data/locations.jsonld?mimeq=application/ld+json&partq=17689586-17691069>.
         take(1).as(rec::T).to(/data/g/17689586);
mtron> */data/g/17689586/place_id
==>268832237
```
The first identifier, `268832237`, made the trip. The address names the reader explicitly.
The route chooses the writer. The next section derives the two byte offsets.

## Three ways of going about it

| Who reads? | Who parses? | Who writes? | What crosses the machine boundary? |
|---|---|---|---|
| One reader | One parser | One writer | Writes routed to the destination space |
| One reader | Many parsers | Many writers | Batches of complete lines |
| Many readers | Many parsers | Many writers | References to parts, followed by whatever reads their resolution requires |

Keep the file, transformation and destination keys fixed. The test is simple. Retrieve both
occurrences of place 147633688, delete one and retrieve the other.

# Partitioning

<aside class="margin-footnote experiment">

<span>02 / 04</span> **DATA PARTITIONING**

</aside>

<aside class="margin-footnote">

In a file $F$ of $B$ bytes, $b_i$ is the byte offset at which line $i$ begins.
With $b_0=0$ and $b_N=B$, the bytes of line $i$ are
$\ell_i=F[b_i,b_{i+1})$.

</aside>

Two identical lines can belong to different readers. Each has its own position in the
file. To divide $N$ lines among $k$ readers, assign each line index to exactly one reader.

$$
I=\{0,\ldots,N-1\}=\bigsqcup_{j=0}^{k-1} I_j,\qquad
I_j\cap I_h=\varnothing\quad(j\ne h).
$$

<aside class="margin-footnote">

Lose a line in one partition and copy a line twice in another. The sum of the counts is
impeccable. A census can be accurate to the last digit and wrong about two people.

</aside>

Concatenating consecutive intervals in file order reconstructs $F$. For any partition,
$N=\sum_j |I_j|$. One of these assertions is considerably easier to check than the other.

## One reader, one parser, one writer

![One fsspace feeds one parser. A single writer routes each rec to its owner on //1, //2 or //3.](images/partitioning-range-algebra/fig-01.svg)
One machine reads line $\ell_i$ from the fsspace, parses it with `as(rec::T)`
and issues a write at the address determined by $b_i$. Three machines own the
destination memspace. Only one machine issues writes. Where the arrows fork
in the diagram, the rec already exists.

Let $r_i$ read a line, $p$ parse it and $w_i$ write the rec. Multiplication
in execution order gives the serial program

$$
L_i=r_i\cdot p\cdot w_i,\qquad
L=L_0\cdot L_1\cdot L_2\cdots L_{N-1}.
$$

The product here sequences actions on the loading machine. The writer finishes one action
and hands the machine to the next reader. Nobody is feeding the address of a house in Poland
to a parser expecting a line of JSON.

The `fs:` space mounted above exposes the same 90,078 records to every reader.

```mtron
[== count the file, then open its first record ==]
mtron> *<fs:docs/articles/data/locations.jsonld>.count()
==>90078
mtron> *<fs:docs/articles/data/locations.jsonld>.take(1).as(rec::T).
         >>address>>hamlet
==>'Chahil Dukhtaran'
```
The first query counts lines. Only the second needs to parse the name of a hamlet.
The compiler faces a different question. What type does `from()` supply to `as()`?

```mtron
mtron> *<fs:docs/articles/data/locations.jsonld>.as(rec::T).explain()>>format
==>"""
    op    dom      rng      args                                        f    desc      c_dom  c_rng  c_out
    from  #{?}::T  #{*}::T  [<fs:docs/articles/data/locations.jsonld>]  <j>  standard  {?}    {*}    {*}
    as    #::T     #::T     [rec::T]                                    <?>  typer     {1}    {1}    {*}
   """
mtron> <fs:docs/articles/data/locations.jsonld?typeq> -> json{*}::T
==>str{*}::T[/m/inst/pred?#{?}<=(<#{*}>::T)]@/m/web/mime/json
mtron> *<fs:docs/articles/data/locations.jsonld?typeq>
==>str{*}::T[/m/inst/pred?#{?}<=(<#{*}>::T)]@/m/web/mime/json
mtron> *<fs:docs/articles/data/locations.jsonld>.as(rec::T).explain()>>format
==>"""
    op    dom      rng      args                                        f    desc      c_dom  c_rng  c_out
    from  #{?}::T  json::T  [<fs:docs/articles/data/locations.jsonld>]  <j>  standard  {?}    {*}    {*}
    as    json::T  rec::T   [rec::T]                                    <j>  typer     {1}    {1}    {*}
   """
```
The expression is identical in both plans. The declaration at `?typeq` gives
`from()` a range of `json{*}::T`. The compiler can now select the body of
`as?rec<=json(rec::T)` once. In the `f` column of the second plan, `<j>`
replaces `<?>`. The schema of a place remains unknown. The type of a line
suffices to select the parser.

## One reader, many parsers, many writers

![A single reader sends complete JSON strings to three workers. Each worker parses its own lines and issues writes.](images/partitioning-range-algebra/fig-02.svg)
Move the fork one step to the left. The reader now sends complete JSON strings
to three workers. Each worker calls `as(rec::T)` and writes the resulting rec
through its local memspace. The same routing rule still determines which
machine owns each address.

Split a byte earlier than the end of a record and the next parser may be handed the closing
brace of an address. Split just after the LF and the parser has everything it needs.
In this sense a line is *referentially atomic*. No other line is required to interpret it.

What exactly can be added? Let $e_i$ denote a contribution of one occurrence at $b_i$ with
its parsed value. A batch is a finite formal sum $\sum_i n_i e_i$ with $n_i\in\mathbb Z$.
A blank line contributes $0$ under a reader that ignores blank lines. A retraction contributes
$-e_i$. Applied to the occurrence it retracts, $e_i+(-e_i)=0$. Deleting the other occurrence
of the same place would be a mistake.

Let $M$ be the monoid of programs under composition. In the formal program ring
$\mathbb Z[M]$, $1$ is the identity instruction, $0$ the empty sum and distribution gives

$$
(r_0+r_1+r_2)\cdot p=r_0\cdot p+r_1\cdot p+r_2\cdot p.
$$

For a fixed input, extend evaluation linearly to formal sums of programs. The empty sum
then produces the empty batch.
The minus sign records a compensating contribution. It cannot unprint a receipt or unsend
a network packet.

<aside class="margin-footnote">

A negative contribution to a ledger can cancel the price of a chicken. The chicken,
having crossed the road, remains on the other side.

</aside>

**Proposition 1.** If parsing depends only on the line and each writer contributes to a
distinct key, the serial load and the following parallel load have the same final contents.

$$
(r_0\cdot p\cdot w_0)+(r_1\cdot p\cdot w_1)+\cdots+(r_{N-1}\cdot p\cdot w_{N-1}).
$$

*Proof.* Inspect any output key. Exactly one summand supplies its value. In the serial
program precisely the same action supplies it, and no subsequent action changes it.
Apply the argument to every key. $\square$

The equality concerns final contents after successful completion. It says nothing
about the order in which a concurrent reader sees the writes. With one reader the $r_i$
still pass through a single file cursor. That poor fellow is now responsible for keeping
all the parsers busy.

## Many readers, many parsers, many writers

![Each worker reads its own interval from the fsspace, parses its lines and writes through its local memspace.](images/partitioning-range-algebra/fig-03.svg)
The fork can move ahead of the read itself. Instead of receiving a batch of
strings, each worker receives a program for reading its interval $I_j$.
The three file cursors advance independently. A worker can begin parsing
as soon as its own reader reaches the first newline.

The partition index is a rec of `from` instructions. Projecting key `2` with `>>2`
returns the instruction for the second byte range. The coordinator can send that
instruction to a worker. The worker reads the range when it calls `apply()`.
The first two records match those assigned to the second machine above.

```mtron
mtron> *<fs:docs/articles/data/locations.jsonld?mimeq=application/ld+json&partq=3>
==>[1=>*<fs:docs/articles/data/locations.jsonld?partq=0-17689586&mimeq=application/ld+json>,
    2=>*<fs:docs/articles/data/locations.jsonld?partq=17689586-35379223&mimeq=application/ld+json>,
    3=>*<fs:docs/articles/data/locations.jsonld?partq=35379223-53068384&mimeq=application/ld+json>]
mtron> *<fs:docs/articles/data/locations.jsonld?mimeq=application/ld+json&partq=3>.>>2
==>*<fs:docs/articles/data/locations.jsonld?partq=17689586-35379223&mimeq=application/ld+json>
mtron> *<fs:docs/articles/data/locations.jsonld?mimeq=application/ld+json&partq=3>.
         >>2.apply().take(2).as(rec::T)>>place_id
==>268832237
==>268872508
```
A third of the file falls between bytes 17,689,461 and 17,689,462. The line crossing
that cut belongs to the first reader. The next two lines occupy 760 and 723 bytes.
Thus the second reader begins at 17,689,586 and reaches 17,691,069 after two lines.
For each cut, advance to the first line start at or after the cut. Use the same adjusted
boundary for the end of one part and the beginning of the next.

| Part | Byte interval | Bytes | Occurrence interval | Lines | `country_code` equal to `gb` |
|---|---|---:|---|---:|---:|
| 1 | $[0,17689586)$ | 17,689,586 | $[0,29969)$ | 29,969 | 15 |
| 2 | $[17689586,35379223)$ | 17,689,637 | $[29969,61471)$ | 31,502 | 28 |
| 3 | $[35379223,53068384)$ | 17,689,161 | $[61471,90078)$ | 28,607 | 10,150 |
| Total | | 53,068,384 | | 90,078 | 10,193 |

The addresses came from metatron. The line counts and country counts came from an independent
scan of the source. The largest and smallest parts differ by 476 bytes and 2,895 records.
A partition of the work depends on the unit of work.

## The alignment of bytes and objects

Which byte begins the 29,970th object? For this file the answer is 17,689,586.
The first row of the table supplies a change of coordinates. Its right endpoint
is both the end of one partition and the beginning of the next.

<aside class="margin-footnote">

An index is a small dictionary translating “the 29,970th place” into “byte 17,689,586.”
The two phrases are interchangeable until somebody edits the dictionary’s subject.

</aside>

Let $D$ emit one JSON string $s_i$ per line $\ell_i$ in file order. Let $B_{p,q}$ select
the bytes in $[b_p,b_q)$. For $0\leq p\leq q\leq N$, the diagram commutes.

![The second partition begins at byte 17,689,586 and ends just before byte 35,379,223. Reading that interval gives the same 31,502 JSON strings as skipping 29,969 strings and taking 31,502.](images/partitioning-range-algebra/fig-04.svg)

Both paths encounter exactly the same line boundaries in the same order.
The upper path reads only the selected bytes. The lower path selects objects
by position after reading the file. For the second partition the two paths
give the following equality.

$$
D\bigl(F[17689586,35379223)\bigr)=R_{29969,31502}\bigl(D(F)\bigr).
$$

Moving either cut into the middle of a line breaks the argument. So does
discarding blank lines while numbering every physical line. The alignment
depends on what the reader counts as an object.

## Lazy objs of lazy obj

The partition index delays the read. A machine can receive the entry
`2=>*<fs:docs/articles/data/locations.jsonld?mimeq=application/ld+json&partq=17689586-35379223>`
while the file stays on disk. Application determines where the read occurs. Within
that range, a `LazyObjs` cursor supplies one JSON string at a time. Even after a
line leaves the cursor, it remains a string until `as(rec::T)` parses it.

<aside class="margin-footnote">

A bookmark is a remarkably economical way of sending somebody the rest of a book. The
economy depends rather heavily on the recipient owning a copy.

</aside>

The two delays are independent. A lazy stream over a string can have all 53,068,384 bytes in memory already.
A remote reference is useful only if the recipient can resolve it against the same file.
Each machine resolves `fs:` against its own checkout. The same relative path
must lead to the same bytes on every reader.

If every line must be loaded, why skip any? Give the
second reader a checkpoint after 12,000 successful writes. Have it resume with a batch of
500. The reader owns 31,502 lines. It should skip 12,000 *within its part*, take 500 and
leave 19,002 for subsequent batches. The first and third readers need do nothing.

Thus `skip(i)` discards a prefix, `take(n)` retains a prefix and `range(i,n)` takes a
prefix of what remains. The first argument is an offset and the second a length. What
happens when the computation assigning a batch to a machine is itself assigned a batch?

# Range Algebras

## Multiplication on code

Let $X$ be a finite ordered stream. Two programs are equivalent here if on every such
$X$ they return the same ordered stream, multiplicities included. Restrict the programs
to pure forward skips and takes with literal, nonnegative bounds. Identify equivalent
programs. The carrier consists of these equivalence classes of code. Its multiplication
is composition in reading order, $X(AB)=(XA)B$.

In mtron, the declaration of `code::T` already specifies multiplication
and its unit.

```mtron
mtron> *code?decq>>theory>>mul_monoid
==>monoid_theory::[op=>!*</m/inst/compose?rng=/m/code&dom=/m/code>,
                   id=>!*</m/inst/id?rng=/m/code&dom=/m/code>]
```
One can restrict the carrier without inventing another instruction for composition.

## Two commutative submonoids

**Definition 1.** For $i,n\in\mathbb N_0$, let $S_i$ discard the first $i$ occurrences and
$T_n$ retain the first $n$, stopping at the end of the stream in either case. Adjoin
$S_\infty=0$ and $T_\infty=1$, where $0$ empties a stream and $1$ leaves it alone.

**Lemma 1.** $S_i S_j=S_{i+j}$ and $T_m T_n=T_{\min(m,n)}$.

*Proof.* An occurrence in position $k$ survives the two skips just when $k\ge i+j$.
It survives the two takes just when $k<m$ and $k<n$. Both operations preserve the
relative order of the survivors. $\square$

In mtron, put the positions themselves on the stream. Which positions survive?

```mtron
mtron> {0,1,2,3,4,5}.skip(1).skip(2)
==>3
==>4
==>5
mtron> {0,1,2,3,4,5}.skip(3)
==>3
==>4
==>5
mtron> {0,1,2,3,4,5}.take(4).take(2)
==>0
==>1
mtron> {0,1,2,3,4,5}.take(2)
==>0
==>1
```
**Corollary 1.** The skips and the takes each form a commutative submonoid. Every take
is idempotent. Their common unit is $S_0=T_\infty$. Their common absorbing transformation
is $S_\infty=T_0$. The two families meet nowhere else. A positive finite skip changes
the first item of a sufficiently long stream of distinct integers. A nonempty take never does.

<aside class="deep-dive">

**Once: The Lazy Idempotent**

How often does the left side of $T_2 * T_2 = T_2$ take two? Twice, of course. There are two takes in $T_2 * T_2$. Each one
gets to fire once.

Paging six places by twos gives three pages. Taking two gives one page. What happened to the other two pages? With any luck, nobody ever
parsed them.

In mtron, what makes the list maker stop after the first page?
Leave its domain alone. Leave its body alone. Give it a law.

<aside class="margin-footnote">

**A law is an argument to the machine.**

The instruction has the same body, domain and range in the first two expressions.
Adding `&law=[once]` changes three firings into one.

At what point does a description of a program become a program?

</aside>

```mtron
mtron> {1,2,3,4,5,6}.inst?lst<=int{2}(){>-[,]}
==>[1,2]
==>[3,4]
==>[5,6]
mtron> {1,2,3,4,5,6}.inst?lst<=int{2}&law=[once](){>-[,]}
==>[1,2]
mtron> {1,2,3,4,5,6}.take?int{2}<=int{2}(2)
==>1
==>2
mtron> */m/inst/take?decq>>law
==>[window,pure,once]
mtron> */m/inst/start?decq>>law
==>[pure,once]
```
The list maker emits one list. The take emits the two places in it. Both fire
once. The domain coefficient specifies how many objs go into a firing. The law
`once` states that, having fired, this occurrence of the instruction is through.
`start()` is a particularly frugal example. It needs zero objs from the left to
emit any number of objs to the right.

Consider an existence test. One place suffices to establish that there are places.
How many places must a reader examine to establish that there are *no* places satisfying
a predicate? In the worst case, all of them. A first match settles a search and a
first counterexample settles a universal claim. Each can give its answer once.
The interesting question for the machine is *when*.

**Proposition (the lazy idempotent).** Let $f:A\to B$ be any function. Give it
one bit of memory and somewhere to put its answer. On the carrier
$\{0,1\}\times A\times B^*$ define

$$
L_f(0,x,y)=(1,x,y\mathbin{\|}[f(x)]),\qquad
L_f(1,x,y)=(1,x,y),
$$

where $\|$ appends to the output stream, $0$ means ready and $1$ means done.
Then $L_f * L_f=L_f$.

*Proof.* Both clauses land in $\{1\}\times A\times B^*$. Every point in that
set is a fixed point of $L_f$. $\square$

The proof never applies $f$ to $f(x)$. For that matter, $f$ needn't even accept
its own answer as input. Let $f$ increment an integer. Incrementing twice adds
two. Asking the same completed computation to increment again adds nothing to
the output. The successive contributions to the stream are

$$
[f(x)],\quad \epsilon,\quad \epsilon,\quad \ldots
$$

where $\epsilon$ is the empty stream. Therein lies the laziness. Why bother
computing all those additive identities? For a take, let $x$ be the page gathered
and append its members individually. The proof goes through unchanged.

**Proposition (one machine or many).** Write $X\|Y$ for two consecutive partitions
of a file. If $|X|\geq n$, then for every subsequent pure program $g$ on streams,

$$
(X\|Y)(T_n * g)=(XT_n)g.
$$

*Proof.* The first $n$ occurrences of $X\|Y$ all belong to $X$. Thus $g$ is
given precisely the same input on both sides. $\square$

Now branch. Give each arm the same input and its own bit of memory. Let $+$
collect the outputs of the arms with multiplicity. For $|X|\geq 2$,

$$
|X(T_2 * T_2)|=2,\qquad |X(T_2+T_2)|=4.
$$

In the product the second take receives the first take's two places. In the sum
each take receives the file. The same two places appear twice. And if one arm
takes two and the other takes five, how far must a shared reader read?

$$
X(T_m+T_n)=(XT_{\max(m,n)})(T_m+T_n).
$$

Apply Lemma 1 to each arm. Both survive the extra take unchanged. On a long
enough file any smaller bound starves the longer arm. **The required prefix is the minimum
in series and the maximum in parallel.** The first arm can retire after
two places. The reader still owes the second arm three.

</aside>

## One multiplication, two arithmetics

Do the two operations on bounds form a ring? Try addition for addition and minimum
for multiplication. Distributivity fails on three small integers.

$$
\min(5,3+4)=5\ne 7=\min(5,3)+\min(5,4).
$$

Turn them around.

**Theorem 1.** On $E=\mathbb N_0\cup\{\infty\}$, put $a\oplus b=\min(a,b)$ and
$a\otimes b=a+b$. Then $(E,\oplus,\otimes,\infty,0)$ is a commutative idempotent semiring.

*Proof.* Both operations are associative and commutative with the indicated units.
Adding $\infty$ absorbs every bound. Translation preserves order, hence

$$
a+\min(b,c)=\min(a+b,a+c).
$$

Commutativity supplies the other distributive law. Finally $\min(a,a)=a$. If one could
cancel $a$ from $a\oplus a=a\oplus\infty$, every bound would equal $\infty$. $\square$

<aside class="margin-footnote">

Along a route the distances add. Across alternative routes the shorter distance wins.
The arithmetic of a road map has turned up in a file reader.

</aside>

This is the <a href="https://en.wikipedia.org/wiki/Tropical_semiring">min-plus tropical semiring</a>. Its zero is infinity and its one is zero.
Both cases use the same multiplication on code.

$$
S_a S_b=S_{a\otimes b},\qquad T_a T_b=T_{a\oplus b}.
$$

In mtron, each operation pairs with its identity. For takes on a stream of six
integers, restrict the bounds to $\{0,\ldots,6\}$, so 6 plays the role
of the greatest bound. For skips, retain ordinary addition on nonnegative integers.

<aside class="margin-footnote">

**Expression grouping**

An instruction chain runs from left to right. The parentheses of an instruction
group its arguments.

`1.plus(2).mult(5)` computes $(1+2)\times 5=15$.

`1.plus(2.mult(5))` computes $1+(2\times 5)=11$.

</aside>

```mtron
mtron> skip_bounds -> monoid_theory::[op=>!*/m/inst/plus,id=>0]
==>monoid_theory::[op=>!*/m/inst/plus,
                   id=>0]
mtron> take_bounds -> monoid_theory::[
         op=>|inst?int<=int(n=>int::T){_.?<=*n.else(*n)},id=>6]
==>monoid_theory::[op=>block(inst?int<=int(n=>int::T){id().is(lte(*n)).else(*n)}),
                   id=>6]
mtron> 4.inst?int<=int(n=>2){_.?<=*n.else(*n)}
==>2
mtron> 2.inst?int<=int(n=>4){_.?<=*n.else(*n)}
==>2
```
These recs name the operations and their identities. The carrier restrictions and the
proof that these are models are ours. Writing a rec does not prove a theorem.

## A noncommutative monoid

Try exchanging a skip with a take.

```mtron
mtron> {0,1,2,3}.skip(1).take(2)
==>1
==>2
mtron> {0,1,2,3}.take(2).skip(1)
==>1
```
<aside class="margin-footnote">

Every skip commutes with every other skip. Every take commutes with every other take.
Apparently neither family was consulted about the marriage.

</aside>

Where did the 2 go?

**Lemma 2** (Exchange). Write $m\mathbin{\dot{-}} j=\max(0,m-j)$ for truncated subtraction,
with $\infty\mathbin{\dot{-}} j=\infty$ for finite $j$. Then

$$
T_m S_j=S_j T_{m\mathbin{\dot{-}} j}.
$$

*Proof.* Both programs retain exactly the occurrences with $j\le k<m$ in their
original order. If $m\le j$ there are none. $\square$

**Definition 2.** A forward range $R_{i,n}=S_i T_n$ has finite offset $i$ and length
$n\in E$. All pairs of length zero denote the same transformation. An unrestricted
length means `skip(i)`. The one-argument mtron instruction `range(i)` takes one.

**Theorem 2** (Normal form). Every finite word in forward skips and takes denotes a
single range. Its pair is unique on nonempty transformations.

*Proof.* The empty word denotes $R_{0,\infty}$. For the inductive step multiply two
ranges, the second of which may be a single skip or take.

$$
\begin{aligned}
R_{i,m}R_{j,n}
 &= S_i T_m S_j T_n \\
 &= S_i S_j T_{m\mathbin{\dot{-}} j} T_n \\
 &= R_{i+j,\min(m\mathbin{\dot{-}} j,n)}.
\end{aligned}
$$

An infinite skip empties the stream immediately. To distinguish two nonempty ranges
feed them consecutive integers beginning at zero. On a sufficiently long input the first
survivor distinguishes unequal offsets and the number of survivors distinguishes unequal
lengths, including a finite length from an unrestricted one. $\square$

**Corollary 2.** The ranges form a noncommutative monoid with zero $R_{0,0}$ and unit
$R_{0,\infty}$. Associativity is inherited from composition. The occurrence of 2 in only the first of the two streams above witnesses the failure of commutativity.

In mtron, ask for the place identifiers. A count would allow the wrong two records to pass
the test.

```mtron
mtron> *<fs:docs/articles/data/locations.jsonld>.skip(1).take(4).skip(1).take(2).
         as(rec::T)>>place_id
==>112865265
==>123347553
mtron> *<fs:docs/articles/data/locations.jsonld>.range(2,2).as(rec::T)>>place_id
==>112865265
==>123347553
```
Both programs return places 112865265 and 123347553, the third and fourth records in the file.

<aside class="margin-footnote">

**Conjecture.** A useful measure of the complexity of a stream operation is the smallest
description of its effect on every interval. An arbitrarily long word of forward skips
and takes fits in two numbers.

</aside>

The 500-record restart now has a description independent of the file format.
Substitute the second reader's offset into Theorem 2.

$$
\begin{gathered}
R_{29969,31502}R_{12000,500}\\
{}=R_{41969,\min(19502,500)}\\
{}=R_{41969,500}.
\end{gathered}
$$

## A ring of partitions and a module of records

There is a trap in the word *position*. Take the first record of each of two nonempty
parts. The result contains two records. The first record of their concatenation
is a single record. A relative take does not distribute over concatenation. What changes if each record retains its position?

Fix $I=\{0,\ldots,N-1\}$ once and for all. Work in the ring $A=\mathbb Z^I$ with
pointwise addition and multiplication. Let $V$ be the free abelian group on record values.
A file with its positions intact is an element $x$ of the $A$-module $V^I$, with action

$$
(f x)_i=f_i x_i.
$$

The module laws follow at each coordinate from integer multiplication on $V$. For a set
of positions $P$, let $e_P$ be its indicator. Now a partition is a decomposition of unity.

$$
e_{I_j}^2=e_{I_j},\qquad e_{I_j}e_{I_h}=0\ (j\ne h),\qquad
\sum_j e_{I_j}=1.
$$

**Theorem 3** (Locality). For any requested interval $J$,

$$
e_J x=e_J\left(\sum_j e_{I_j}\right)x
     =\sum_j e_{J\cap I_j}x.
$$

*Proof.* Distribute multiplication over the sum and observe that a product of indicators
indicates their intersection. $\square$

**Corollary 3.** For $J=[a,b)$ and a reader owning $[p,q)$, omit an empty intersection.
Otherwise send that reader

$$
R_{\max(a,p)-p,\ \min(b,q)-\max(a,p)}.
$$

For example, request `range(29968,2)`. The first reader contributes its last line, the
second contributes its first and the third contributes nothing. Recover the requested stream
by emitting the selected occurrences in increasing global position.

<aside class="margin-footnote">

Keep the original page numbers when photocopying chapters and two editors can mark their
selections independently. Renumber each extract from page one and the order in which the
editors work suddenly matters.

</aside>

The masks commute. The programs in Theorem 2 need not. A mask keeps the old coordinates.
A relative range numbers its answer from zero again. Forgetting the coordinates between
two selections is enough to change the algebra.

# Instruction Sets

The reader knows where each line begins. The compiler can tell the reader which
lines matter. How do the two get acquainted?

## A machine's instruction set

A single metatron server can host several machines. Each machine has its own
instruction set and compiler. Which machine should import a serializer's
instruction set? The one that will evaluate expressions over its documents.

<aside class="margin-footnote">

Any obj can contribute instructions to a machine. Other objs on that machine
may depend on them. For example, `mqtt_client::T`, `mcp_client::T` and
`ws_client::T` can carry objs between machines in a cluster. For a metatron peer the client's
instruction set supplies `to()` (write), `from()` (read) and `eval()` (execute).
An `http_client::T` can read from and write to metatron. It cannot execute
code on the other machine.

</aside>

An instruction set is a rec. Its `const` are the things it supplies, its `type` the types
it declares, its `inst` the instructions it implements, its `rewrite` the transformations
it can perform on code and its `sugar` the syntax it recognizes.

![The machine imports the JSON-LD serializer's instruction set alongside /m and /m/math. The compiler's rewriter draws the jsonld_cursor rule from that set and applies it to code.](images/partitioning-range-algebra/fig-05.svg)

<aside class="margin-footnote">

If something has a lifetime, give it an address. If something has behavior,
give it an instruction set.

</aside>

An `import()` adds a reference to the machine's instruction set. During compilation
the rewriter consults the rules available through those references. The two arrows
into the rewriter carry different things. One supplies the program. The other
supplies the rules by which that program may change.

The signature of the rewrite step can be written schematically as

$$
\mathtt{rewrite?code{<}{=}code(code{::}T)}.
$$

An individual rule such as `jsonld_cursor` has range `code{?}`. A rule that
recognizes the expression can supply a replacement. A rule that does not
recognize it can return nothing.

<aside class="margin-footnote">

A file format ordinarily arrives with instructions for reading it. Here it can also
arrive with instructions for recognizing when much of it need never be read.

</aside>

The JSON and JSON-LD serializers supply their own conversions.

```mtron
mtron> *obj_json_simple>>instset
==>/m/instset::[pattern=>/m/web/serializer/obj_json/instset/#,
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
                inst=>[
                 as?rec<=json(rec::T){<j>},
                 as?json<=rec(json::T){<j>}]]@/m/web/serializer/obj_json/instset
mtron> *obj_jsonld>>instset
==>/m/instset::[pattern=>/m/web/serializer/obj_jsonld/instset/#,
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
                inst=>[
                 count?int<=jsonld(){<j>},
                 take?json{*}<=jsonld(int::T){<j>},
                 skip?json{*}<=jsonld(int::T){<j>},
                 range?json{*}<=jsonld(int::T,isa(int::T).else(1)){<j>},
                 as?rec{*}<=jsonld(rec{*}::T){<j>},
                 as?jsonld<=rec(jsonld::T){<j>}],
                rewrite=>[/m/web/inst/rewrite/jsonld_cursor?code{?}<=code&zindex=1000(){<j>}]]@/m/web/serializer/obj_jsonld/instset
```
Both instruction sets supply two directions of `as()`. The web instruction set makes
these conversions available alongside its other overloads. The JSON-LD serializer
also supplies `count()`, `skip()`, `take()` and `range()` over a document.

<aside class="deep-dive">

**Whose instruction is it?**

*A constructor binds a type to a value.*<br>
*A method invocation binds a value to an instruction.*

Two HTTP clients write to the same URI. One sends the header
`X-Receiver: first`, the other `X-Receiver: second`. Where in `to()` does the
client go?

Let $X$ be the set of clients of a given protocol, $A$ the set of objs and $U$
the set of URIs. For a single obj, currying the write operation gives

$$
\begin{aligned}
w &: X\times A\times U\longrightarrow A^*,\\
w_x &: A\times U\longrightarrow A^*,\\
w_x(a,u)&=w(x,a,u).
\end{aligned}
$$

The protocol supplies $w$ once. The client's `inst` rec holds the bound
instruction $w_x$. The receiver $x$ supplies the headers at execution time.
The obj remains on the left of `to()` and the URI remains its sole argument.

In metatron's HTTP client test, three writes to the same address, through clients $x,y,x$, give the server the headers
`first`, `second`, `first`. The two clients share the implementation.
The receiver determines which header accompanies each write.

</aside>

## From a theorem to a rewrite

Let $D$ read the document into a stream and $C$ count the occurrences. For a given range
the desired implementation $K$ satisfies

$$
D\cdot R_{i,n}\cdot C\equiv K_{i,n},\qquad
K_{i,n}(F)=\min(n,\max(0,N-i))
$$

when the file has $N$ nonblank JSON lines. A final line can end at EOF. Each line counts
once, even if the JSON encodes a rec with a coefficient of four. Counting after
`as(rec::T)` asks a different question. Parsing can reveal a coefficient or fail.

There are two quite different opportunities to rewrite the program. Theorem 2 reduces
a word of arbitrary length to one range. It says nothing about files. The serializer's
`jsonld_cursor` rule recognizes a leading literal `from()` on a plain JSON-LD file,
a supported cursor operation or `skip(i).take(n)` and an optional following count.
The cursor can advance over a line without allocating a typed string for it.
The rule leaves URIs with query processors alone. A `partq` read still benefits
from the representation of each line as a string. Neither reader needs to parse a
single field to count the lines.

```mtron
mtron> import(*/m/web/serializer/obj_jsonld/instset,jsonld);
mtron> *::instset/reference.is(eq(</m/web/serializer/obj_jsonld/instset>))
==>/m/web/serializer/obj_jsonld/instset
mtron> *<fs:docs/articles/data/locations.jsonld>.range(2,2).count()
==>2
```
The answer is two. How many recs did the machine construct to arrive at two?

<aside class="deep-dive">

**Behind the veil with `profile()`**

The web instruction set already collects the rewrites of its serializers. Even
if the explicit import is omitted, `jsonld_cursor` remains available. How can
one tell whether the compiler used it?

A stopwatch can answer how long a program ran. Which program ran?
In mtron, `profile()` returns a rec. Saving that rec makes it possible to ask
several questions of the same execution. For distributed programs the profiler
collates the reports from the participating peers into a single report.

First count the whole file directly. Then ask for one partition and count
the contents of that partition. Both programs return 90,078. How many
instructions did each require?

```mtron
mtron> *<fs:docs/articles/data/locations.jsonld>.count().profile().to(direct_report);
mtron> *<fs:docs/articles/data/locations.jsonld?partq=1>.>>1.apply().
         count().profile().to(index_report);
mtron> *direct_report>>rewrite/total
==>[in=>2,out=>1,time=>millis::16.7748]
mtron> *index_report>>rewrite/total
==>[in=>4,out=>4,time=>millis::200.8602]
```
Each report contains the shortest and longest observed execution times for
the `apply` stage. The following program turns the two reports into a table.
The first row names the columns. In a terminal, `*timings.display()` draws
the table. Projecting `row` also works on a machine without a terminal.

```mtron
mtron> 1.-<[["read","insts","min (ms)","max (ms)"],
            *direct_report.-<["direct",>>insts,
               >>stage/apply/min,>>stage/apply/max],
            *index_report.-<["index",>>insts,
               >>stage/apply/min,>>stage/apply/max]].
         -<[row=>_,style=>style::[border=>"continuous",divider=>"|"]].
         as(table_widget::T).to(timings);
mtron> *timings>>row
==>[['read','insts','min (ms)','max (ms)'],
    [
     'direct',
     1,
     millis::189.0017,
     millis::200.1330],
    [
     'index',
     4,
     millis::2049.5778,
     millis::2138.5856]]
```
A tempting shortcut is `*direct_report>>stage/apply.rng().mean()`. That
computes the midpoint of the two extremes. The three observations 1, 2 and
9 milliseconds have midpoint 5 and mean 4.

The first ten lines of the formatted report give an overview of the direct read.

```mtron
mtron> *direct_report>>format
==>"""
     stage     min (ms)   max (ms)
     rewrite      3.536      3.995
     resolve      0.019      0.037
     apply      189.002    200.133
     insts     1
     resolve sub-stages (avg ms):
       inst-resolve         0.025    5.1%
       generic-binding      0.266   54.9%
       inst-composition     0.194   40.0%
   ...
```
The direct program began with two instructions. The asterisk denotes `from()`
and the second instruction is `count()`. The first entry in `per_inst` reveals
a curious omission.

```mtron
mtron> *direct_report>>per_inst>>0
==>[name=>count,
    monad_in=>0,
    c_in=>0,
    monad_out=>1,
    c_out=>1,
    time=>millis::190.7061]
```
Where did `from()` go?

The rewrite report records two instructions entering the compiler and one
leaving it. The serializer's `jsonld_cursor` rule contracts the pair.
Its `count()` opens the file through the space and advances the cursor from
one line boundary to the next. The zero in `monad_in` counts objects arriving
from an earlier instruction. The machine can read all 53,068,384 bytes without
receiving a single such object.

Now divide the file into one partition. The file boundaries remain exactly
where they were. The presence of `partq` puts the read outside the scope of
the rewrite. The report now has four entries, numbered from zero.

```mtron
mtron> *index_report>>per_inst>>0>>name
==>from
mtron> *index_report>>per_inst>>1>>name
==>rshift
mtron> *index_report>>per_inst>>2>>name
==>apply
mtron> *index_report>>per_inst>>3>>name
==>count
```
The third instruction applies the `from()` stored in the partition index.
How many monads does it emit? How many places do they carry?

```mtron
mtron> *index_report>>per_inst>>2>>monad_out
==>1
mtron> *index_report>>per_inst>>2>>c_out
==>90078
mtron> *index_report>>per_inst>>3>>c_in
==>90078
mtron> *index_report>>per_inst>>3>>c_out
==>1
```
One monad carries all 90,078 places. The output coefficient of `apply()`
becomes the input coefficient of `count()`. What enters `count()` as the
**coefficient** of a stream leaves as the **value** of an integer whose
coefficient is one.

The name `apply` occurs twice in the report. The first projection below
measures the mean time attributed to one instruction per iteration. The
second gives the extremes for the stage that executes all four instructions.
The full report is available at `*index_report>>format`.

```mtron
mtron> *index_report>>per_inst>>2>>time
==>millis::1777.9706
mtron> *index_report>>stage>>apply
==>[min=>millis::2049.5778,
    max=>millis::2138.5856]
```
For a longer view, `*::compiler/analyzer/analysis>>process/rewrite/rules/jsonld_cursor`
returns the rule's cumulative measurements on the machine. Two snapshots
bracketing an experiment include any other compilations during that interval.
The saved profile answers the narrower question about a particular program.

</aside>

# Algebraic Bulk Loading

## How long does it take to count the world?

### The naïve implementation

How many places are in the file? The first partition reader answered the question
by learning the name, address and coordinates of every place. Once the reader had
located a line, the JSON branch of its iterator did the following.

```java
return MIME.MIMEType.APPLICATION_LD_JSON.serializer()
        .inputBytes(line.getBytes(StandardCharsets.UTF_8));
```

At the time, that call parsed the line into a rec. The next instruction counted
the rec and discarded it. The cost of that decision becomes visible with a
partition of size one. Both readers have exactly the same 53,068,384 bytes to read.

| Original reader | Places | Elapsed |
|---|---:|---:|
| Direct read with the cursor rewrite | 90,078 | <span style="color: #87dc95">2.295 s</span> |
| One partition, naïve reader | 90,078 | <span style="color: #ff8585">110.775 s</span> |

### What is a line?

A line already has a type. It is a JSON string. Once the iterator has located
the next newline, its work reduces to a single expression.

```java
return str(line, WEB_JSON_TID, null);
```

<aside class="margin-footnote">

Counting the envelopes in a mailbag is easy. Counting the letters inside them may
require opening every envelope. The distinction survives digitization.

</aside>

The parser now has an address in the program. It is the instruction
`as(rec::T)`. This makes the naïve algorithm easy to reproduce on the current
machine. The two programs below select the same partition of the same file.
Only the first asks for the fields of every place.

```mtron
mtron> *<fs:docs/articles/data/locations.jsonld?mimeq=application/ld+json&partq=1/1>.
         as(rec::T).count()
==>90078
mtron> *<fs:docs/articles/data/locations.jsonld?mimeq=application/ld+json&partq=1/1>.
         count()
==>90078
```

| Current reader, same session | Places | Elapsed |
|---|---:|---:|
| Naïve · parse each line, then count | 90,078 | <span style="color: #ff8585">307.782 s</span> |
| Count the JSON strings | 90,078 | <span style="color: #87dc95">1.918 s</span> |

The explicit conversion ran once for each of 90,078 strings. Omitting it made
the count about 160 times faster in this run. The earlier implementation
called the serializer directly. Its timing and the timing of an explicit
`as(rec::T)` instruction measure different programs.

For this file, both programs give the same answer. In general, a malformed
object may fail to parse, and one serialized rec may carry a coefficient other
than one. Counting lines and counting the values they denote are distinct operations.

### What does the partition cost?

A separate session compared the three ways of counting lines. The direct reader
can skip a line without constructing a typed string. The partition reader still
constructs one string per line.

| Expression in execution order | Places | Elapsed |
|---|---:|---:|
| `*<fs:docs/articles/data/locations.jsonld>.count()` | 90,078 | <span style="color: #87dc95">0.955 s</span> |
| `*<fs:docs/articles/data/locations.jsonld?mimeq=application/ld+json&partq=1/1>.count()` | 90,078 | <span style="color: #87dc95">1.712 s</span> |
| `*<fs:docs/articles/data/locations.jsonld?partq=1>.>>1.apply().count()` | 90,078 | <span style="color: #87dc95">2.070 s</span> |

The last two expressions read the same range. The first selects it directly.
The second obtains a rec, projects one instruction and applies it. Omitting
`apply()` counts the instruction itself and yields one.

Each time is a single wall-clock observation bracketed by calls to
`datetime_now().as(int::T)` in the same metatron session. The measurements
include console evaluation. Machine load varied between sessions.

## Reading back a load

<aside class="margin-footnote experiment">

<span>03 / 04</span> **DATA LOADING**

</aside>

Gather the entire file into a single write. Read the stored stream back
through its address. Of 90,078 occurrences, 240 have country code `af`.
One record lacks a country code. The remaining 90,077 contain 216 distinct codes.

```mtron
*<fs:docs/articles/data/locations.jsonld>.as(rec::T).to?<=#{*}(all_places);
*all_places.count()
*all_places>>address>>country_code.?=af.count()
*all_places>>address>>country_code.dedup().count()
```

Two partitions can both contain Afghanistan. To count distinct country codes
across the file, take the union of the partitions’ sets of codes before counting.

## One machine, two ways to load 90,078 places

The following earlier measurements used the original reader, which parsed each line.
A single machine wrote the full file in one batch to `all_places`, read it back,
ran two queries and loaded the three parts in order. Each part went to a separate address. The clock brackets the read,
conversion and gathered write. Readback is timed separately where indicated.

| Input | Destination | Occurrences read back | Elapsed write including input |
|---|---|---:|---:|
| Whole file | `all_places` | 90,078 | 133.926 s |
| Part 1 | `west` | 29,969 | 27.418 s |
| Part 2 | `middle` | 31,502 | 27.607 s |
| Part 3 | `east` | 28,607 | 31.528 s |
| Three parts in succession | Three addresses | 90,078 | 86.553 s |

Here is the optional full-file run, using the directory mounted above. Manual execution keeps the timed writes separate from the examples.

```mtron
[== time the read, conversion and one gathered write together ==]
datetime_now().as(int::T)
*<fs:docs/articles/data/locations.jsonld>.as(rec::T).to?<=#{*}(all_places);
datetime_now().as(int::T)

[== time a read from memory with no file access ==]
*all_places.count()
datetime_now().as(int::T)

[== time both queries together, counting both occurrences of 147633688 ==]
*all_places>>address>>country_code.?=gb.count()
*all_places>>place_id.is(eq(147633688)).count()
datetime_now().as(int::T)

[== the three names label byte intervals in file order ==]
[== each interval ends where the next one begins ==]
*<fs:docs/articles/data/locations.jsonld?mimeq=application/ld+json&partq=0-17689586>.
  as(rec::T).to?<=#{*}(west);
datetime_now().as(int::T)
*<fs:docs/articles/data/locations.jsonld?mimeq=application/ld+json&partq=17689586-35379223>.
  as(rec::T).to?<=#{*}(middle);
datetime_now().as(int::T)
*<fs:docs/articles/data/locations.jsonld?mimeq=application/ld+json&partq=35379223-53068384>.
  as(rec::T).to?<=#{*}(east);
datetime_now().as(int::T)

[== check all three counts outside the timed writes ==]
*west.count()
*middle.count()
*east.count()
```

Counting the stored stream took 1.743 seconds. The two subsequent queries together took
91.259 seconds. The first found 10,193 occurrences with country code `gb`. The second
found both occurrences of place 147633688.

<aside class="margin-footnote">

A stopwatch is an excellent instrument for finding out which program finished first. Its
opinions on causality deserve considerably less attention.

</aside>

The last three writes ran one after another. The elapsed time fell by 47.373 seconds on a single machine. Which part of the saving belongs to the smaller batches?
The file was already read once, the JVM had more practice, the address changed and the
query processors differed. One observation in this order cannot separate them.
The smallest batch by record count took the longest.

These measurements use one gathered stream per address in temporary memory. They establish
a local baseline for storing and retrieving occurrences. The distributed design additionally
requires the offset of each occurrence to survive as its key.

## The distributed experiment

### Where does a write go?

<aside class="margin-footnote">

At sundown, the chickens 🐓 and Flaco 🦆 both hash to `//coop`.
In Flaco’s case, a physical read of `//pond` is nevertheless advisable.

</aside>

A short experiment on a fresh cluster distinguishes a key’s address from the location
where the key is stored. All four machines have the same route. Only three are candidates
for storage. The following transcript comes from a separate run.

```mtron
mtron> a.hash(<//{1,2,3}/data/g>)
==>//2/data/g
mtron> //1/data/g/a -> 34
==>34
mtron> *//1/data/g/a
==>34
mtron> */data/g/a
mtron> /data/g/a -> 35
==>35
mtron> *//1/data/g/a
==>34
mtron> *//2/data/g/a
==>35
mtron> */data/g/a
==>35
```

The empty answer is the interesting one. The first write names a machine.
The first unqualified read asks the route to select a machine. The route
chooses `//2`, where nothing has yet been written. The second write leaves
both values independently addressable.

### Reproducing the experiment

The location experiment in `src/test/java/studio/phaseshift/metatron/experiment/location`
runs on a coordinator and three peers. The record at byte 3,761,597 names
a highway `GVR0??`. Its name must survive translation from JSON to a rec,
serialization as mtron source and parsing at the receiving machine.

```mtron
[== read the highway on the first peer ==]
mtron> move(//1).
         .*<fs:docs/articles/data/locations.jsonld?mimeq=application/ld+json&partq=3761597-3762181>.
         as(rec::T)>>address>>highway
==><GVR0??>
```
A physical read (`?d=p`) asks the addressed store for every matching key, including
keys assigned elsewhere. The coordinator has a route and holds no records. The
three storage locations together should account for the single write above.

```mtron
mtron> *</data/g/+?d=p>.count()
==>0
mtron> *<//{1,2,3}/data/g/+?d=p>.count()
==>1
```
<aside class="margin-footnote">

**Four ways to read one rec**

`*</data/g>`

`*<//{1,2,3}/data/g>`

`*<//+/data/g>`

`*<//1/data/g> +`<br>
`*<//2/data/g> +`<br>
`*<//3/data/g>`

The route, the list of locations, the wildcard and the sum agree here.
The same three stores contribute disjoint keys. Add a fourth peer and
the wildcard may have more to say.

</aside>

Each of the four reads in the margin returns the place at offset `17689586`.
The coordinator holds no copy of it.

The full experiment requires the file described in
`docs/articles/data/locations-jsonld-README.txt`. The first command stages consecutive
batches of the full file. The second assigns each occurrence to its owner before parsing. Each invocation starts
with a fresh space and writes a separate CSV under `.docker-target/`, e.g., `location-full-routed.csv`.

```bash
bin/metatron-docker --harness codex --desc "Routed location load" build test -Dtest=LocationLoadTest -Dlocations.full=true
bin/metatron-docker --harness codex --desc "Owner location load" build test -Dtest=LocationLoadTest -Dlocations.full=true -Dlocations.owned=true
```

### Moving the choice of owner ahead of the parse

<aside class="margin-footnote">

An editor who inserts a single space on the first line can relocate every subsequent
village in the file without disturbing a single inhabitant.

</aside>

A reader can know where a place belongs before learning anything about the
place. Its key is its starting byte offset written in decimal. Let $h$ be the
route's assignment of keys to machines. The sets

$$
P_j=\{i\in I:h(b_i)=j\},\qquad j\in\{1,2,3\},
$$

partition the line indices. Theorem 3 still applies. Unlike consecutive byte
intervals, the members of $P_j$ can lie anywhere in the file.

For this experiment a Python pass over the original bytes reproduced the
equal-weight `hash()` calculation for the three host names. Each line acquired
one outer key, its original offset. The first line illustrates the wrapping.
Only the place identifier and the hamlet are shown here.

```json
{"0":{"place_id":112226120,"address":{"hamlet":"Chahil Dukhtaran"}}}
```

Each owner's file was divided into 31 batches.
A second preparation took 0.224 seconds on the same host. A separate
check recovered every original line from the staged files at its stated offset.

Each round supplied three deferred reads. The first round illustrates the
entire program. The file names below refer to the temporary preparation.

```mtron
[1=>from(<fs:docs/articles/data/owner29-1-00.jsonld>),
 2=>from(<fs:docs/articles/data/owner29-2-00.jsonld>),
 3=>from(<fs:docs/articles/data/owner29-3-00.jsonld>)].-<.
  timeout(second::120.0).
  partition(<//${dom()}> => _ =>
    rng().apply().as(rec::T).-<.to(<//local/data/g/>);)
```

The two splits operate at different scales. The first emits one relation per
reader. The second emits one relation per place. On each worker, `//local`
names that worker. The trailing slash writes the relation into the branch.
No reader has to gather its records into a single rec before writing.

| Owner | Staged bytes | Expected lines | Stored keys | Stored records with `gb` |
|---|---:|---:|---:|---:|
| `//1` | 17,982,976 | 29,867 | 29,867 | 3,394 |
| `//2` | 18,189,516 | 30,213 | 30,213 | 3,483 |
| `//3` | 18,048,493 | 29,998 | 29,998 | 3,316 |
| Total | 54,220,985 | 90,078 | 90,078 | 10,193 |

The coordinator measured **140.799 seconds** across the 31 rounds, about
640 occurrences per second. The interval includes one count after the first
round. Cluster startup, file preparation and the final readback fall outside
it. All four JVMs shared one host.

### When does a record cross the network?

The first routed load stopped at byte 3,761,597. The highway in that
record is `GVR0??`. The JSON reader constructed a URI and the mtron writer
printed `<GVR0??>`. The receiving parser recognized the first question mark
as a query delimiter and refused the second as a key. Inside angle brackets
that second character now belongs to the key. The byte-range read above
exercises the same round trip on every article build.

<aside class="margin-footnote">

A highway called `GVR0??` made it through the JSON reader and across the network before
the second question mark became a matter of syntax. A surprisingly literal instance of a
road ending at a language boundary.

</aside>

For an occurrence $i$, let $r(i)$ denote its reader and $h(b_i)$ the owner
of its starting byte. The number of occurrences requiring a remote write is

$$
W = \sum_{i\in I} \mathbf{1}_{r(i)\ne h(b_i)}.
$$

Consecutive ranges balance input bytes. Assigning $r(i)=h(b_i)$ makes
$W=0$. Each worker then writes its own records, though coordinating the
workers still requires communication.

The Java experiment staged 31 batches on `ginger`. A coordinator and three
peer JVMs shared the host and the file system. Preparation includes reading
the original file, assigning byte offsets and writing the batches. The load
interval begins with the first batch and ends when the last partition returns.
Readback counts physical records and country codes and checks four offsets,
including both occurrences of `147633688`. Cluster startup falls outside all
three intervals.

| Assignment of readers | Preparation | Load | Readback | Records |
|---|---:|---:|---:|---:|
| Contiguous ranges with routed writes | 0.168 s | <span style="color: #ff8585">299.375 s</span> | 24.774 s | 90,078 |
| Owner assigned before parsing | 0.201 s | <span style="color: #87dc95">87.949 s</span> | 25.161 s | 90,078 |
| Owner assigned before parsing, repeat | 0.194 s | <span style="color: #87dc95">87.961 s</span> | 24.950 s | 90,078 |

Both assignments produced the physical counts in the preceding table,
including the 10,193 occurrences of `gb`. The load intervals differed by a
factor of 3.40 with either owner-first measurement. The two programs
also differ in how they prepare and read the batches. The ratio measures the complete change
of plan. The cost of a remote write alone remains undetermined.

### Does the type of the conversion matter?

The cursor rule requires a literal file read followed by a supported cursor
operation. In the distributed load the input arrives as a deferred read.
The next operation converts a JSON string into a rec. There is no range or
count for the rule to replace. Enabling the rule in this experiment would
leave the relevant instructions unchanged.

A different comparison is possible. The owner already knows the type of
each incoming line. What happens if the program supplies that information
at the conversion? The two paths below begin at the same deferred read.

```mtron
rng().apply().as(rec::T).-<.to(<//local/data/g/>)
rng().apply().as?rec<=json(rec::T).-<.to(<//local/data/g/>)
```

Two fresh clusters on `ginger` ran the same 31 rounds with a limit of 3,000
records per round across all peers. The table reports one run per program.

| Conversion | Preparation | Load | Readback |
|---|---:|---:|---:|
| `as(rec::T)` | 0.288 s | 92.875 s | 26.884 s |
| `as?rec<=json(rec::T)` | 0.338 s | 91.132 s | 25.871 s |

The 1.743-second difference in load time is smaller than the variation between
the two series of measurements for the original program. These observations
do not establish a speedup. Both runs recovered the three physical counts,
the three counts for `gb` and the four sampled place identifiers. Two of the
four reads retrieved the same place from different offsets.

```bash
bin/metatron-docker --harness codex --desc "Owner load" build test \
  -Dtest=LocationLoadTest -Dlocations.full=true -Dlocations.plan=owned
bin/metatron-docker --harness codex --desc "Typed owner load" build test \
  -Dtest=LocationLoadTest -Dlocations.full=true -Dlocations.plan=owned_typed
```

# Algebraic Distributed Querying

## How many places have country code `gb`?

<aside class="margin-footnote experiment">

<span>04 / 04</span> **DATA ANALYSIS**

</aside>

Of the 29,867 records on `//1`, 3,394 have country code `gb`. The first
country-code query moves the computation to the peer. The second names
the peer in the address. Both read the same distributed load.
The coordinator can also read a place by byte offset without naming its owner.

```mtron
mtron> move(//1)..*<//1/data/g/+>.count()
==>29867
[== two ways of getting at the same data ==]
mtron> move(//1)..*<//local/data/g/+/address/country_code>.?=gb.count()
==>3394
mtron> *<//1/data/g/+/address/country_code>.?=gb.count()
==>3394
mtron> */data/g/133467/place_id
==>147633688
mtron> */data/g/28520550/place_id
==>147633688
```

Five sampled offsets resolved to the expected identifiers. A comparison of
every stored field with its source remains open. The compiler analyzer also
exposes a useful distinction. The three `structure/partition/keys` counters
read 31, 19 and 27 after the queries. They describe compiler activity. The
cardinalities in the distributed load table came from the spaces themselves.

## Nine readers, three messages

A peer can host several machines. A location names both the peer and the machine.
The file remains on the same disk. How many messages does it take to ask nine
machines to read it?

```mtron
mtron> import(/m/strct,strct);
mtron> <//{1,2,3}::{m1,m2,m3}::>.as(pipe_str::T)
==>pipe_str::"""
        ╭── 1 ──╮        ╭── m1 ──╮
   // ──┼── 2 ──┼── :: ──┼── m2 ──┼── ::
        ╰── 3 ──╯        ╰── m3 ──╯
   """
mtron> <//{1,2,3}::{m1,m2,m3}::>-<
==>//1::m1::
==>//1::m2::
==>//1::m3::
==>//2::m1::
==>//2::m2::
==>//2::m3::
==>//3::m1::
==>//3::m2::
==>//3::m3::
```
Each path through the two sets of alternatives names one reader. The dispatch
tree shows where the second choice can be made. The edges here describe one
computation. The three peers still form a clique.

```mtron
mtron> adj_rec::[//local=>{//1,//2,//3},
                 //1=>{//1::m1::,//1::m2::,//1::m3::},
                 //2=>{//2::m1::,//2::m2::,//2::m3::},
                 //3=>{//3::m1::,//3::m2::,//3::m3::}].as(pipe_str::T)
==>pipe_str::"""
   //local
   ├─► //1
   │   ├─► //1::m1::
   │   ├─► //1::m2::
   │   └─► //1::m3::
   ├─► //2
   │   ├─► //2::m1::
   │   ├─► //2::m2::
   │   └─► //2::m3::
   └─► //3
       ├─► //3::m1::
       ├─► //3::m2::
       └─► //3::m3::
   """
```
Let $A$ be the three authorities and $M$ the three machine names. If $n_{ij}$
counts the records read at $(i,j)$, the coordinator can obtain the same sum
by either traversal of $A\times M$.

$$
\sum_{(i,j)\in A\times M}n_{ij}
=\sum_{i\in A}\left(\sum_{j\in M}n_{ij}\right).
$$

In mtron, one `move()` names all nine locations at the coordinator. With two
successive calls, the first selects the peers and the second selects three
machines within each peer.

```mtron
move(<//{1,2,3}::{m1,m2,m3}::>)
move(<//{1,2,3}>).move(<~::{m1,m2,m3}::>)
```

Every child has a file space, a JSON reader and an input address at `~/sys/input`.
For example, `//2::m3::` reads the third part of the second part of the file.
The common suffix of the two programs never mentions a particular peer.

```mtron
1.timeout(                                     /
  move(<//{1,2,3}>).move(<~::{m1,m2,m3}::>).  /
  from?json{*}<=(*~/sys/input).take(12000).    /
  as?rec<=json(rec::T).count().to(~/sys/rows), /
  second::180.0).sum()
```

| Peer | `::m1::` | `::m2::` | `::m3::` | Rows |
|---|---:|---:|---:|---:|
| `//1` | 9,697 | 10,222 | 10,050 | 29,969 |
| `//2` | 10,324 | 10,751 | 10,427 | 31,502 |
| `//3` | 9,346 | 9,932 | 9,329 | 28,607 |
| Total | 29,367 | 30,905 | 29,806 | 90,078 |

The upper bound of 12,000 exceeds the largest partition in this file. It is a
property of this experiment. A larger file could silently lose rows under the
same bound. The test checks each of the nine counts and the sum independently.

On `ginger`, a coordinator and three peer JVMs shared one host. The coordinator sampled `*::net/analyzer/analysis` immediately before and
after each program. The measurements exclude the later checks of individual
children. Each program first parsed up to 500 lines per reader. Four measured
pairs followed, alternating which program ran first. The interval covers
dispatch, reading, conversion, counting and the return of the counts.
Only counts are stored. The load experiment above writes every place.

| Dispatch | Requests | Replies | Returned monads | Bytes sent / received | Median | Min–max |
|---|---:|---:|---:|---:|---:|---:|
| Expanded | 9 | 9 | 9 | 2,313 / 158 | 5.037 s | 4.934–5.394 s |
| Factored | 3 | 3 | 9 | 870 / 170 | 4.893 s | 4.641–5.338 s |

The elapsed intervals overlap. The message counts tell a sharper story.
Each peer returned three counts in one reply. The inner sum in the equation
describes a grouping of terms. The nine returned monads show that the peers
left the arithmetic to the coordinator.

<aside class="margin-footnote">

An envelope containing three numbers can save two stamps without saving
a single addition.

</aside>

```bash
bin/metatron-docker --harness codex --desc "Nine readers" build test \
  -Dtest=LocationDispatchTest -Dlocations.full=true
```

## Back to the hamlet

The first record describes Chahil Dukhtaran. Longitude and latitude occupy
two fields. A GeoJSON point puts longitude first. The source bounding box
needs a permutation as well. In positions numbered from zero, the order
$2,0,3,1$ gives west, south, east and north. Keeping the original order would
put the hamlet thousands of kilometers from its own box.

```mtron
mtron> import(*<fs:lib/phaseshift/geo/geo.instset.mtron>,geo);
mtron> *<fs:docs/articles/data/locations.jsonld>.take(1).as(rec::T).
         split([id=> >>place_id,
                name=> >>address>>hamlet,
                geo:location=>split([>>lon,>>lat]).
                  as(geo:point::T),
                bbox=> >>boundingbox.
                  split([>>2,>>0,>>3,>>1]).
                  as(geo:bbox2d::T)]).to(hamlet_feature);
mtron> *hamlet_feature
==>[id=>112226120,
    name=>'Chahil Dukhtaran',
    geo:location=>point::[
     68.8569,
     36.7302],
    bbox=>bbox2d::[
     68.8539,
     36.7259,
     68.8605,
     36.7311]]
mtron> *hamlet_feature.geo:inside(*hamlet_feature/bbox).count()
==>1
mtron> *hamlet_feature.geo:geojson()
==>
   json::'{"type":"Feature","geometry":{"type":"Point","coordinates":[68.85690874499235,36.730237029134294]},"properties":{"name":"Chahil Dukhtaran"},"id":112226120,"bbox":[68.853961,36.7259653,68.8605004,36.7311868]}'
```
The containment test asks whether the point lies in its own bounding box.
The last expression returns a GeoJSON Feature with the place identifier as
its `id`. For the return trip, take the first five places in the file. Gather five features into a single write. Read the file back through
the JSON line reader and project the identifiers.

```mtron
mtron> *<fs:docs/articles/data/locations.jsonld>.take(5).as(rec::T).
         split([id=> >>place_id,
                name=> >>display_name,
                geo:location=>split([>>lon,>>lat]).as(geo:point::T),
                bbox=> >>boundingbox.split([>>2,>>0,>>3,>>1]).
                  as(geo:bbox2d::T)]).geo:geojson().
         to?<=#{*}(<fs:target/location-features.jsonld>);
mtron> *<fs:target/location-features.jsonld>.as(rec::T)>>id
==>112226120
==>112544136
==>112865265
==>123347553
==>1233723
```
Only one of the five points lies inside the original hamlet’s bounding box.
Recover the geometry from the file, apply the spatial filter and print the
surviving point as well-known text.

```mtron
mtron> *<fs:target/location-features.jsonld>.geo:read_geojson().
         geo:inside(*hamlet_feature/bbox).geo:wkt()
==>'POINT (68.85690874499235 36.730237029134294)'
```
The extension selects metatron's line reader. Each line contains a GeoJSON
Feature. A repeated identifier can occupy two lines, just as it did in the
input file.

<aside>

**Zooming out from Chahil Dukhtaran**

**1. Locate the hamlet.** Fetch the point and its bounding box from the
feature constructed above. The point gives the hamlet's longitude and latitude.
The four edges are west, south, east and north.

```mtron
mtron> *hamlet_feature>>geo:location
==>point::[68.8569,
           36.7302]
mtron> *hamlet_feature/bbox
==>bbox2d::[68.8539,
            36.7259,
            68.8605,
            36.7311]
```
**2. Expand the box.** Move each edge outward by twice the distance to its
opposite edge. For example, the new west edge is $w-2(e-w)=3w-2e$.
The midpoint stays put and both dimensions grow fivefold. The span
`{0,3}` emits the original box and three successive expansions.

```mtron
mtron> *hamlet_feature/bbox.{0,3}inst?lst<=lst(){
         (b=>lst::T){
           *b.split([>>0.mult(3.0).minus(*b>>2.mult(2.0)),
                     >>1.mult(3.0).minus(*b>>3.mult(2.0)),
                     >>2.mult(3.0).minus(*b>>0.mult(2.0)),
                     >>3.mult(3.0).minus(*b>>1.mult(2.0))])
         }}.as(geo:bbox2d::T).to?<=#{*}(boxes);
mtron> *boxes
==>bbox2d::[68.8539,
            36.7259,
            68.8605,
            36.7311]
==>bbox2d::[68.8408,
            36.7155,
            68.8735,
            36.7416]
==>bbox2d::[68.7754,
            36.6633,
            68.9389,
            36.7938]
==>bbox2d::[68.4485,
            36.4022,
            69.2659,
            37.0549]
```
![Four concentric rectangles enclose one, two, three and six points. Scattered points outside the largest rectangle remain unselected.](images/partitioning-range-algebra/fig-06.svg)

The diagram spreads the points apart and compresses the distances between
edges. The number of points in each box matches the data.

**3. Collect the identifiers.** All four boxes lie between latitudes 36° and
37° and longitudes 68° and 70°. The file stores latitude before longitude
as quoted decimals. A single pass over all 90,078 lines can therefore
exclude places outside those degree bands before constructing points.
This shortcut depends on the spelling and order of the fields in this file.

```mtron
[== scan the full file once for the two longitude bands ==]
mtron> *<fs:docs/articles/data/locations.jsonld>.
         has('.*"lat":"36[.].*"lon":"6[89][.].*').
         as(rec::T).to?<=#{*}(candidates);
mtron> *candidates.count()
==>17
[== test each rectangle and gather its distinct identifiers ==]
mtron> *boxes.(window=>geo:bbox2d::T){
         *candidates.
           is(split([>>lon,>>lat]).as(geo:point::T).
              geo:within(*window).?=true).
           >>place_id.dedup().merge?<=int{*}([,])}
==>[112226120]
==>[112226120,63525295]
==>[112226120,193820088,63525295]
==>[112226120,
    192744314,
    193820088,
    194518192,
    197214403,
    63525295]
```
The `int{*}` domain gathers one list per box. The four lists represent the
sets $D_0$ through $D_3$.

| Box | Distinct place identifiers | Count |
|---|---|---:|
| $B_0$ | 112226120 | 1 |
| $B_1$ | 112226120, 63525295 | 2 |
| $B_2$ | 112226120, 193820088, 63525295 | 3 |
| $B_3$ | 112226120, 192744314, 193820088, 194518192, 197214403, 63525295 | 6 |

**4. Check containment.** A larger count alone leaves open the possibility
that a place disappeared. Intersect each pair of successive sets by identifier.

$$
D_0\cap D_1=D_0,\qquad
D_1\cap D_2=D_1,\qquad
D_2\cap D_3=D_2.
$$

Every outer box retains every identifier in the preceding inner box.
Each also introduces at least one new identifier, so
$D_0\subsetneq D_1\subsetneq D_2\subsetneq D_3$.

</aside>

# Conclusion

A road in France begins at byte 17,689,586. It also begins at position 29,969 in a
stream of places and at position zero in the second reader's stream. A resident of the road might supply a fourth answer.

<aside class="margin-footnote">

A milepost is a rather curious object. It stands in one place and says how far away
another place is.

</aside>

The range algebra describes what becomes of a position when the origin changes. A bookmark, a milepost and the first page of the second
volume each have something to say on the matter.

**NOTES**

- Can the serializer publish a sparse index of line starts so that a resumed reader can
  translate an occurrence offset into a nearby byte offset without reading the prefix?
- Which declarations on code suffice to derive the exchange law? Which must be supplied
  by the author of the instruction set?
- If a worker gives half its remaining interval to another, what must travel with the
  reference to keep both workers in the same coordinate system?

# References

1. Bradford, R., [Location data](https://github.com/ronaldbradford/data/tree/7eaad3049431a38cf3927e3ae9acbc0c8144da05/mysql-data/location).
   Data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), ODbL 1.0.
2. Rodriguez, M.A., Dr. Stynx, [Stream Ring Theory](./stream-ring-theory.md).
3. Rodriguez, M.A., Dr. Stynx, [The Functional URI](./functional-uri.md).
4. Rodriguez, M.A., Dr. Stynx, [Ring Theoretic Distributed Computing](./ring-theoretic-distributed-computing.md).