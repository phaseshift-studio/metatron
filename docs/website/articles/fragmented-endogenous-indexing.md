---
name: Part II — Fragmented Endogenous Indexing
description: The Structure, Process, and Language of Data · What does a place have to know about its neighbors to save a machine a trip around the world?
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend]

**DRAFT**

*Computing is the study of structure, process, and language and the manner in which
the boundaries between them blur. A structure can describe a process. A process can
generate a language. A language can determine a structure. This series explores these
relationships through the seemingly mundane task of loading, distributing, and
analyzing a collection of geographic data.*

# Problem Statement

A datum can contain information about the world. It can also contain information
about where to find other information about the world. When the latter is expressed
as a reference, the datum participates in the organization of the dataset to which
it belongs. A collection of such references need not constitute a connected
structure, adhere to a common schema, or be maintained by a common process.
Each reference is a fragment of an index whose only necessary organizing
structure is the dataset itself.

<aside class="margin-footnote">

A book need not contain an index for one sentence to refer to another page.

</aside>

[Part I — Partitioning with the Range Algebra](./partitioning-range-algebra.md)
distributed 90,078 descriptions of places among three machines. Each record
occupies an address of the form `/data/g/0`, where the last segment is the
starting byte of the record in the file. The first record describes Chahil
Dukhtaran, Afghanistan. A shoe market in nearby Kunduz begins at byte 119,661.
What would it take to get from the hamlet to the market?

The distributed transcript below comes from the full load in Part I. The
executable examples read the same [OpenStreetMap extract](#sec-references)
directly. The checkout's `docs/articles/data/locations-jsonld-README.txt`
describes where to obtain it. In mtron, mount the checkout as a file space.

```mtron
[== resolve file addresses relative to the checkout ==]
mtron> fsspace::[pattern=>fs:#,
                 q=>[mimeq::[=>],
                     partq::[=>],
                     typeq::[=>]],
                 route=>[fs:=><.>]]@::mem/space/fs;
```
# The Functional URI

<img src="images/fragmented-endogenous-indexing/fig-02.svg" alt="Parallel alternatives in the scheme, authority, machine and data path, a serial lst and a relational query." width="100%">

How many locations does this functional URI (fURI) name? How many
addresses? How many records?

**Location.** A location combines an authority with a machine. At each
of three authorities the path passes through `m1` and branches to `m2`
and `m3.t1`. By convention, `.t1` names a thread of `m3`. The entire
name `m3.t1` occupies one position in the machine path. The point
`{2}` belongs to that alternative alone.

In mtron, `-<` enumerates the six locations without contacting a peer.

```mtron
mtron> <//{1,2,3}::m1::{m2,{2}m3.t1}::>-<
==>//1::m1::m2::
==><//1::m1::m3.t1::{2}>
==>//2::m1::m2::
==><//2::m1::m3.t1::{2}>
==>//3::m1::m2::
==><//3::m1::m3.t1::{2}>
```
**Data.** At each location, `/a/{b,c}/d` names two paths. Both begin
at `a` and end at `d`. Holding the scheme fixed, the placement of braces
among the three machine names determines whether the expression names
six, twelve or eighteen addresses.

```mtron
[== one machine three levels deep ==]
mtron> <ws://{1,2,3}::m1::m2::m3.t1::/a/{b,c}/d>-<.count()
==>6
[== two children of m1 ==]
mtron> <ws://{1,2,3}::m1::{m2,{2}m3.t1}::/a/{b,c}/d>-<.count()
==>12
[== three sibling machines ==]
mtron> <ws://{1,2,3}::{m1,m2,m3.t1}::/a/{b,c}/d>-<.count()
==>18
```
**Scheme.** Each of the twelve addresses in the middle expression admits
two choices of protocol, `ws` and `http`. The opening fURI thus names
$2 \times 3 \times 2 \times 2 = 24$ addresses at six locations.

**Poly and coefficients.** In `[x,{2}y{3}]`, the point `{2}` gives two
copies of `y` at a position and the span `{3}` extends `y` over three
positions. The point `{4,5}` outside the brackets belongs to the enclosing
term. The comma in `{b,c}` separates alternatives. The comma in `{4,5}`
separates the lower and upper bounds of a coefficient.

**Query.** A query groups values by key. The two relations with domain
`k1` can be written separately or factored into a single relation with
range `{v1,v2}`. In mtron, the semicolon separates the members of this
range. The brackets in `[v1,v2]` preserve their order.

```mtron
mtron> <d?k1=v1&k1=v2>.eq(<d?k1=v2;v1>)
==>true
mtron> <d?k1=v1;v2&k2={3}v3>.as(rec::T)>>q
==>[k2=>{3}v3,k1=>{v1,v2}]
mtron> <d?k1=v1;v2>.eq(<d?k1=[v1,v2]>)
==>false
```
**Parallel, serial and relational.** The bottom row of the figure
suggests three questions for a dereferencing algorithm. Which alternatives
can be explored independently? Which positions must retain their order?
Which values belong to the same key? All three occur in a single reference.
For instance, the two paths through `m3.t1` each inherit the point
$2 \times [4,5] = [8,10]$, while the two through `m2` retain $[4,5]$.
The point weights the data reached through a machine. It specifies no
thread count.

In mtron, the first four terms exhibit both weights at a single authority.

```mtron
mtron> <{ws,http}://{1,2,3}::m1::{m2,{2}m3.t1}::/a/{b,c}/d[x,{2}y{3}]{4,5}?k1=v1;v2&k2={3}v3>-<.take(4)
==><ws://1::m1::m2::/a/b/{4,5}d[x,{2}y{3}]?k2={3}v3&k1=v1;v2>
==><ws://1::m1::m2::/a/c/{4,5}d[x,{2}y{3}]?k2={3}v3&k1=v1;v2>
==><ws://1::m1::m3.t1::/a/b/{8,10}d[x,{2}y{3}]?k2={3}v3&k1=v1;v2>
==><ws://1::m1::m3.t1::/a/c/{8,10}d[x,{2}y{3}]?k2={3}v3&k1=v1;v2>
mtron> <{ws,http}://{1,2,3}::m1::{m2,{2}m3.t1}::/a/{b,c}/d[x,{2}y{3}]{4,5}?k1=v1;v2&k2={3}v3>-<.count()
==>24
```
How many records do the 24 addresses yield? Only a read can answer that
question.

## What does a reference capture?

Consider four references to the places loaded in Part I. The first two
name particular records. The last two describe regions of the dataset.

| fURI | What the reference names |
|---|---|
| `/data/g/0` | The record at byte zero. |
| `/data/g/{{1}0,119661}` | The hamlet and the shoe market by their byte offsets. |
| `/data/g/+` | Every key one segment below `/data/g`. |
| `/data/g/#` | The entire branch rooted at `/data/g`, including deeper paths. |

Suppose the hamlet and the market were the only two records. The second
and third references could return precisely the same records. Insert a
third place at another offset and read the two references again. Only
one of them has acquired a new referent.

<aside class="margin-footnote">

A guest list and an invitation to the entire village can describe the
same party. Then somebody moves into town.

</aside>

The distinction matters when a reference is stored inside a record.
Should the hamlet remember the places discovered on a particular walk,
or describe where to look the next time the walk is taken? The algebra of
these expressions is developed in [The Functional URI](./functional-uri.md).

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
cardinalities in the distributed load table in Part I came from the spaces themselves.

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
![Four concentric rectangles enclose one, two, three and six points. Scattered points outside the largest rectangle remain unselected.](images/fragmented-endogenous-indexing/fig-01.svg)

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

# A Fragment of an Index

The largest rectangle contains six places. A second visit to the shoe market
need not begin with a second search of Afghanistan.

**Definition.** Let $D$ map addresses to records. A reference $v$ stored
inside $D(u)$ is an *endogenous index fragment* when it supplies a route
from that record to $D(v)$. The space still has to resolve $v$. What the
record contributes is the choice of $v$.

In mtron, read the two records at their byte offsets. Give the hamlet one
additional field. First inspect the reference, then follow it.

```mtron
[== the market occupies bytes 119661 through 120212 ==]
mtron> *<fs:docs/articles/data/locations.jsonld?mimeq=application/ld+json&partq=119661-120213>.
         as(rec::T).to(places/119661);
mtron> *<fs:docs/articles/data/locations.jsonld>.take(1).as(rec::T).
         plus([nearby=><places/119661>]).to(places/0);
mtron> *places/0/nearby
==>places/119661
mtron> *places/0/nearby.*_>>display_name
==>'shoe market, Jada-i Jaji Ghani, Kunduz, Kunduz District, Kunduz Province, Afghanistan'
```
The reference is complete even if the market has nothing to say about the
hamlet. No other record need have a `nearby` field. Nothing requires the
fragments to form a tree, a table or even a connected graph.

## From a nested record to a hyperedge

The walk from Chahil Dukhtaran to the shoe market crosses a boundary.
Following `address` and then `country_code` descends through the hamlet's
own description. Following `nearby` leaves that description and enters
another. In the first case the next datum is co-located with its parent
by nesting. In the second, a reference provides random access to a
dislocated datum, even when both records happen to reside on one machine.

In property graph terms, the **vertex** is the entire nest rooted at a place
record. Its properties may themselves have arbitrarily nested structure.
The key `nearby` labels an outgoing **edge**. The fURI stored at that key
determines where the edge leads.

At a finer scale each vertex is a pyramid. The root is a JSON document,
the intermediate levels are nested records and lists, and the leaves
are values. A reference anywhere in the pyramid can name another position
within it or a position in a different pyramid. For example, a reference
inside the hamlet can name either `places/0/address/city` or
`places/119661/address/city`. Collapse each pyramid to its root and the
first link becomes a loop. The second becomes an edge between vertices.
The collapse forgets which properties the link connected.

Suppose the same field also names Char Darah. How many edges leave the
hamlet? There is still one field and one reference, but two destinations.

**Definition.** Let $V$ be the set of place records and let $T_D(r)$ be the
set of vertices reached by dereferencing $r$ in $D$. A reference $r$ stored
at property path $p$ of vertex $u$ defines a labeled **directed hyperedge**

$$
e_D(u,p,r) = (\{u\},\,p,\,T_D(r)).
$$

An ordinary directed edge is the case $|T_D(r)|=1$. The set records
incidence alone. It forgets how many times a vertex occurs in the range.

In mtron, Char Darah begins at byte 24,269. The two destinations share
the prefix `places/`. The branch factors that prefix out of the pair.
An explicit unit point on the first offset distinguishes a branch of
two numbers from the bounds of a coefficient.

```mtron
mtron> *<fs:docs/articles/data/locations.jsonld?mimeq=application/ld+json&partq=24269-24750>.
         as(rec::T).to(places/24269);
[== replace the single destination with one branched reference ==]
mtron> *places/0.update([nearby=><places/{{1}119661,24269}>]).to(places/0);
mtron> *places/0/nearby
==><places/{{1}119661,24269}>
mtron> *places/0/nearby.-<.*_>>display_name
==>'shoe market, Jada-i Jaji Ghani, Kunduz, Kunduz District, Kunduz Province, Afghanistan'
==>'Char Darah, Char Dara, Kunduz Province, Afghanistan'
```
A pair of ordinary edges can produce the same two visits. What the
hyperedge retains is the expression that groups the destinations.
Replace the explicit branch with `places/+` and a new place can join
the target set without a single edit to the source record.

### A multi-labeled, weighted property hyperedge

Suppose a walk from the hamlet visits the market twice and Char Darah
once. Both places are nearby and both were visited. A set of destinations
forgets the return visit. A weighted range retains it.

In mtron, the following fURI encodes this hypothetical walk's destinations.
The first expression exposes the properties of the edge. The second
shows what each destination inherits.

```mtron
mtron> <places/{{2}119661,24269}?label=nearby;visited&source=walk>.as(rec::T)>>q
==>[source=>walk,label=>{nearby,visited}]
mtron> <places/{{2}119661,24269}?label=nearby;visited&source=walk>-<
==><places/{2}119661?source=walk&label=nearby;visited>
==><places/24269?source=walk&label=nearby;visited>
```
The **hyperedge** has one source and two targets. The **labels**
`nearby` and `visited` classify the entire edge, as does its **property**
`source=walk`. The **weights** belong to the individual targets. Only
the market carries the point `{2}`. These meanings are conventions of
the example. The query keys acquire their operational meaning from
the space that interprets them.

<aside class="margin-footnote">

Which place was visited first? The weighted range cannot say. A list
of three stops could. The distinction between parallel and serial
structure survives the trip from the syntax of a reference to the
history of a walk.

</aside>

### One edge, several paths

Which city is the shoe market in? Both the hamlet's `address/city` and
the market's `address/city` answer `Kunduz`. Given only that answer,
which record supplied it?

Suppose the hamlet $A$ stores a single reference at `market_city`.
The **primary edge** leads to the market's city $B$. Its address retains
two useful prefixes. One names the market record, the other its address.
Each is a starting point for further navigation.

<img src="images/fragmented-endogenous-indexing/fig-03.svg" alt="The hamlet points to the market&#39;s city, Kunduz. The record prefix leads to the place identifier. The address prefix leads to the shop, state and country." width="100%">

*The solid arrow follows the stored reference. Each dashed arrow
summarizes another path available from one of its prefixes.*

**Auxiliary paths.** A path composes edges in series. At a coarser
resolution the entire path can be drawn as a single edge from $A$ to $B$.
What disappears from view are the places along the way where a traversal
could have taken another turn.

Factor the stored path as $r=p\cdot s$. Retaining $p$ and replacing $s$
with $t$ gives the path $p\cdot t$. At `places/119661` the traversal
can turn toward `place_id` ($C$). One step further, at `address`, it
can turn toward `shop` ($D$), `state` ($E$) or `country` ($F$).
These four destinations are alternatives. Only $r$ is stored in $A$.

In mtron, inspect the reference before following it. The last two
expressions select the first two and first three path segments,
respectively, and append new suffixes.

```mtron
mtron> *places/0.update([market_city=><places/119661/address/city>]).to(places/0);
mtron> *places/0/market_city
==>places/119661/address/city
mtron> *places/0/market_city.*_
==>Kunduz
[== retain the market record and ask for its identifier ==]
mtron> *places/0/market_city.as(lst::T).select([_,_]).as(uri::T).
         mult(place_id).*_
==>63525295
[== retain its address and visit three siblings of city ==]
mtron> *places/0/market_city.as(lst::T).select([_,_,_]).as(uri::T).
         mult(<{shop,state,country}>)-<.*_
==>'shoe market'
==>'Kunduz Province'
==>Afghanistan
```
The city need never be read to construct the path to the province.
The reference preserves where to resume the walk. The schema supplies
the names of the next steps. A city name alone supplies neither.

### From edges to paths, from paths to trees

A reference is an edge when viewed from its endpoints and a path when
viewed through its factors. Multiplication composes the edges of a path.
Factoring the product exposes the steps at which a traversal can turn.

In the figure, let $p$ denote `places/119661` and $a$ denote `address`.
Let $b,c,d,e,f$ denote the final steps to $B,C,D,E,F$, respectively.
The primary reference $r_B=pab$ admits two useful cuts,
$p(ab)=(pa)b$. The first exposes the market, the second its address.

Addition collects the five paths into a single polynomial. Each
monomial remains a complete reference in its own right.

$$
\begin{aligned}
R &= r_B + r_C + r_D + r_E + r_F \\
  &= pab + pc + pad + pae + paf \\
  &= p(ab + c + ad + ae + af) \\
  &= p\big(c + a(b+d+e+f)\big).
\end{aligned}
$$

Read downward, left distributivity factors a family of paths into a
[trie](https://en.wikipedia.org/wiki/Trie). Read upward, it expands the
trie into five independent paths.

<aside class="margin-footnote">

A **trie** (pronounced "try"), also called a **prefix tree**, is a tree data structure that stores strings character by character, so words sharing a prefix share the same path from the root.

</aside>

In a fURI trie, each step consumes one path segment. All five paths
share `places/119661`. Four continue together through `address` before
branching toward `city`, `shop`, `state` and `country`.

In mtron, `-<` exposes the five paths of the factored reference.

```mtron
mtron> <places/119661/{place_id,address/{city,shop,state,country}}>-<
==>places/119661/place_id
==>places/119661/address/city
==>places/119661/address/shop
==>places/119661/address/state
==>places/119661/address/country
```
<aside class="margin-footnote">

Distributivity is a distributed computing optimization.

</aside>

Suppose reaching the market costs a network round trip. Evaluating the
five paths independently can pay that cost five times. A traversal that
shares $p$ can reach the market once and finish all five reads there.
The equality licenses the transformation. The cost of reaching $p$
determines how much it saves.

**NOTES**

- **Discovery and navigation.** A country index can supply the first address.
  Given that address, which subsequent searches can be replaced by a dereference?
- **The algebra of references.** When does factoring a bag of addresses into a
  single fURI preserve the multiplicities of the resulting records?
- **Distributed maintenance.** If a file is rewritten, a byte offset may acquire
  a new referent. Which fragments must change when a place moves?
- **The cost of a question.** How many trips from the hamlet to the market
  repay the cost of discovering and storing the first reference?

# References

1. Bradford, R., [Location data](https://github.com/ronaldbradford/data/tree/7eaad3049431a38cf3927e3ae9acbc0c8144da05/mysql-data/location).
   Data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), ODbL 1.0.
2. Rodriguez, M.A., Dr. Stynx, [Stream Ring Theory](./stream-ring-theory.md).
3. Rodriguez, M.A., Dr. Stynx, [The Functional URI](./functional-uri.md).
4. Rodriguez, M.A., Dr. Stynx, [Ring Theoretic Distributed Computing](./ring-theoretic-distributed-computing.md).