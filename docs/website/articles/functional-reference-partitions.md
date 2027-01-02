---
name: Functional Partition References
description: A machine can partition a dataset it never acquires. A functional partition reference (fURIp) names a part, and a part admits the same arithmetic as the whole.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend]

**DRAFT** — The mtron examples read a file in parts and compute with hot references. The typed partition map and
its use across four protocols are proposed here.

How does one divide a file in two without opening it? Ask whoever holds the file for its length. If the file is
1,291,400 bytes long, give one reader the interval $[0,645700)$ and the other $[645700,1291400)$. Give both
the address of the file. Now, what if the file is a graph and byte 645,700 is
inside an edge?

There are two questions here. *Where do I cut?* and *who gets the edge I cut through?* The first can be answered
by a machine that has never seen the graph. The second requires knowing something about how the graph is written.

[The Functional URI](./functional-uri.md) [[1]](#sec-references) develops an arithmetic of references. A reference
can be added to another, extended, factored and, at the end of all that, read. This article develops one particular
arithmetic on the query of a functional URI (fURI). A **functional partition reference** (fURIp) names an interval
of the referent. Give a machine the reference and it can give each of its children a reference of the same kind.
How many machines will read the graph? The machine holding the graph need never answer that question.

# A Partition Is a Reference

The gene network is in `src/test/resources/output.mtron`. Its first eight edges go from 0 to the vertices 1 through 8.
For a moment, keep only their heads. The third through sixth heads occupy the interval $[2,6)$, counting from zero.

In mtron, what is the type of the eight heads? What is the type of four of them?

```mtron
mtron> heads -> {1,2,3,4,5,6,7,8}
==>1
==>2
==>3
==>4
==>5
==>6
==>7
==>8
mtron> *heads.type()
==>int{8}::T
mtron> *heads.skip(2).take(4)
==>3
==>4
==>5
==>6
mtron> *heads.skip(2).take(4).type()
==>int{4}::T
```
The coefficient of `int` went from 8 to 4. A client speaking mtron receives an obj in either case. Once it has
the first obj, its type identifier already gives the 8. There is a catch. To find out how many heads there are
by inspecting that obj, the client has already acquired all eight. What should it ask for if it wants to give
four of them to somebody else?

# The Extent of a Referent

Ask for *one* partition. This would seem to be the least interesting partition of a graph. It is the one that
tells us where the graph begins and ends.

In mtron, mount the directory containing the graph and ask the space for one part, then two.

```mtron
mtron> fsspace::[pattern=>edges:#,q=>[partq::[=>]],route=>[edges:=><src/test/resources>]]@::mem/space/edges;
mtron> *<edges:output.mtron?partq=1>
==>[1=>*<edges:output.mtron?partq=1-1291398>]
mtron> *<edges:output.mtron?partq=2>
==>[1=>*<edges:output.mtron?partq=1-645708>,
    2=>*<edges:output.mtron?partq=645708-1291398>]
```
The first answer is a rec with one entry. Its value is a uri. Read the query of that uri. Both ends matter. The
opening brace of the bag is at byte 0, its closing brace at 1,291,398, and a newline follows it. The members of
the bag occupy $[1,1291398)$. The length of the file and the extent of its members differ by three bytes.

A source can do considerable work to answer `?partq=1`. The present file reader scans the bag. What the caller
gets back is small even when that scan is expensive. If the source keeps the extent with the graph, a second
caller can be told the same two numbers without a second scan, provided the graph hasn't changed.

# An Arithmetic of Partitions

Number the occurrences of the edges in the order in which they were written. Two occurrences of the same edge
have two numbers. Each number belongs to exactly one side of a cut.

::: **Definition 1** (Functional partition reference). Fix a reference $u$ to a stable, ordered family
$(x_i)_{i=0}^{n-1}$ and a nondecreasing coordinate function $s$ on its occurrences. A partition reference
$u_{[a,b)}$, $a\leq b$, has extent $\ell(u_{[a,b)})=b-a$ and read

$$
u_{[a,b)} = \sum_{i\,:\,a\leq s(i)<b} x_i .
$$

The coefficient of an occurrence in this sum is one. Equal values add their coefficients.
:::

Take $s(i)=i$ and the extent counts member positions. Take $s(i)$ to be the starting byte of the $i$th edge
and the extent counts bytes. In the latter case a nonempty interval can read empty. A rather long edge can
occupy the entire interval and have started in the preceding one.

::: **Proposition 1** (The cut). For $a\leq k\leq b$,
$$
u_{[a,b)} = * u_{[a,k)} + * u_{[k,b)} .
$$
:::

::: *Proof.* Every $s(i)$ in $[a,b)$ is either less than $k$ or at least $k$. The two index sets are disjoint
and exhaust the index set on the left. In particular, the occurrence starting at $k$ goes to the right. $\square$
:::

In mtron, cut the eight heads just before the fifth. Add the counts. Then make the last head on both sides 4 and ask how
many times that value was read.

```mtron
mtron> *heads.skip(0).take(4).count().plus(*heads.skip(4).take(4).count())
==>8
mtron> {1,2,3,4,5,6,7,4}.is(eq(4)).count()
==>2
```
There are eight occurrences in the first computation and two occurrences of 4 in the second. Each occurrence has its own
position, even when the heads agree.

Read the identity from right to left and two adjacent parts coalesce. Intersect $[a,b)$ with $[c,d)$ by
taking the larger left endpoint and the smaller right endpoint. If the endpoints cross, the intersection is
empty. Remove the intersection and at most two parts remain. All three operations require that the references
name the same ordered data in the same coordinates.

For $r$ children of positive weights $w_1,\ldots,w_r$, put $W_j=\sum_{i=1}^j w_i$ and $W_0=0$. The endpoints
$$
k_j=a+\left\lfloor (b-a)\frac{W_j}{W_r}\right\rfloor
$$
give child $j$ the interval $[k_{j-1},k_j)$. Rounding a shared endpoint once leaves neither a gap nor an
overlap. Two children can receive the same endpoint. One of them may have no work to do.

# A Partition of a Partition

Suppose a machine receives the third through sixth heads. It gives the middle two of those four to its child.
At the child, where did the numbering begin?

::: **Proposition 2** (Relative coordinates). For an additive coordinate measured from the left endpoint and
$0\leq c\leq d\leq b-a$,
$$
\left(u_{[a,b)}\right)_{[c,d)}=u_{[a+c,a+d)} .
$$
:::

::: *Proof.* An occurrence at $s(i)$ has coordinate $s(i)-a$ in the part. Adding $a$ to all three terms of
$c\leq s(i)-a<d$ gives the interval on the right. $\square$
:::

In mtron, take four heads, then two of the four. Take the same two directly.

```mtron
mtron> *heads.skip(2).take(4).skip(1).take(2)
==>4
==>5
mtron> *heads.skip(3).take(2)
==>4
==>5
```
Both computations return 4 and 5. A child can do the addition $2+1$ on the reference and send the original
source one request. The source has no use for the history of the additions.

There is a distinction between translating an interval and dividing it again. Cut the first eight heads into
thirds by the rule above. The endpoints are $0,2,5,8$. Bisect the middle part and its new cut is at 3.
Cut the whole into sixths and the middle cut is at 4. Both trees conserve the eight heads. Rounding at each
generation can change which machine gets the fourth.

# The Partition Tree and the Computing Tree

One machine takes the first four heads. Another takes the last four and gives two to each of its children. The
first machine has finished dividing. Its sibling has only begun. How much of this tree must the parent know?

::: **Proposition 3** (The leaves). Let $T$ be a finite rooted tree of partition references with root $P$.
At each internal vertex let the child intervals form an ordered, disjoint cover of the parent's interval.
Then
$$
*P=\sum_{\lambda\in\operatorname{leaves}(T)} *P_\lambda .
$$
:::

::: *Proof.* A tree consisting of its root reads itself. Successive applications of Proposition 1 replace the
read of an internal vertex by the sum of its children's reads. Apply the same substitution to each child until
only leaves remain. $\square$
:::

In mtron, the three leaves count their edges independently.

```mtron
mtron> *heads.skip(0).take(4).count().plus(*heads.skip(4).take(2).count()).plus(*heads.skip(6).take(2).count())
==>8
```
Here one leaf contributes as much as its two cousins together. The identity counts occurrences. To reproduce
the file in order, concatenate the answers in interval order. The order in which machines finish their reads
says nothing about the order in which the edges were written.

# Hot References

What does a machine hand its children? Hand them the first four heads and it has already read the heads.
Hand them the address of the heads and they must know to read it. There is a third possibility. Put the read
itself in a field of a rec.

In mtron, `!*a` is an `auto_from`, a *hot reference*. Write three heads at `a` and a rec at `x`. Read the second
field first.

```mtron
mtron> a -> {1,2,3}
==>1
==>2
==>3
mtron> [part1=>!*a,part2=>{4,5,6,7}]@x
==>[part1=>!*a,part2=>{4,5,6,7}]@x
mtron> *x/part2
==>4
==>5
==>6
==>7
mtron> *x/part1
==>1
==>2
==>3
```
The second read of a field reaches `!*a` and continues at `a`. How much did the machine that delivered the rec
have to know about `a`? It could have delivered the rec before the three heads were written.

Here is the same computation with two references into the edge file. The first four edges end just before
`0=>5` at byte 29. The next four end just before `0=>9` at byte 57.

```mtron
mtron> [left=>!*<edges:output.mtron?partq=1-29>,right=>!*<edges:output.mtron?partq=29-57>]@cuts
==>[left=>!*<edges:output.mtron?partq=1-29>,
    right=>!*<edges:output.mtron?partq=29-57>]@cuts
mtron> *cuts/right
==>0=>5
==>0=>6
==>0=>7
==>0=>8
mtron> *cuts/left
==>0=>1
==>0=>2
==>0=>3
==>0=>4
```
Read the rec as printed and then read its two fields. The rec carries two instructions. The fields yield
eight edges between them. A distributor must be able to take the rec apart while leaving those instructions
alone. Following a field to find out what to send would perform the very read it means to send.

The proposed type `partitionq::T` gives such a rec a name. The query processor is `partq::T`. The answer
`partitionq::[left=>!*<//archive/edges?partq=0-4>,right=>!*<//archive/edges?partq=4-8>]` uses member
coordinates at `//archive`. A receiver can recognize the answer by its type. A user is free to have a rec with
fields named `left` and `right`, and a partition map is free to contain a materialized part beside a hot one.

# Two Topologies

Let `//archive` hold the graph. Give `//west` the first four heads and `//east` the last four. East sends the
fifth and sixth to `//north` and the seventh and eighth to `//south`. Where did the seventh head go?

| Interval | Route taken by the assignment | Reader's address of the data  |
|----------|-------------------------------|-------------------------------|
| $[0,4)$  | `//west`                      | `<//archive/edges?partq=0-4>` |
| $[4,6)$  | `//east//north`               | `<//archive/edges?partq=4-6>` |
| $[6,8)$  | `//east//south`               | `<//archive/edges?partq=6-8>` |

The reference to the seventh head went through East. The seventh head went from the archive to South.
This assumes that South can resolve `//archive` to the same source its parent meant. A name is resolved by
the machine that uses it [[1]](#sec-references). If South knows the archive only through East, the address
must give the route through East and the data will travel that route too.

Suppose North finishes early. South can give North the reference to the eighth head if South still owns
that work and relinquishes it. Copying the reference is inexpensive. Giving both machines credit for the
eighth head would count it twice.

<!-- Figure proposal. Above, follow the assignment through East to South. Below, align //archive, /edges
and ?partq=6-8 with the server, the stored graph and the two occurrences. Draw the reply directly to South. -->

# The Representation of a Coordinate

The file has 108,818 edges and 4,413 distinct vertex identifiers. Half the edges is 54,409 edges. Edge 54,410
begins at byte 641,809. Half the bytes of the bag's interior puts the cut at byte 645,699. By then another
324 edges have begun. The scanner advances to the next delimiter and the second part begins at 645,708,
in the white space preceding `536=>542`.

In mtron, count the edges on each side of the cut returned by `?partq=2`.

```mtron
mtron> *<edges:output.mtron?partq=1-645708>.count()
==>54734
mtron> *<edges:output.mtron?partq=645708-1291398>.count()
==>54084
```
The first part has 54,734 edges, the second 54,084. The two counts add to 108,818. A third way to divide a graph would
be to give each child the same number of
vertices. The first eight edges alone tell us why this is a different problem. Their tails are all 0.

**Who gets the edge?** For member positions, every integer between the endpoints is a permissible cut. For the
serialized bag, a comma in a string and a comma between edges have quite different consequences. The current
reader finds the delimiters before handing out the addresses. A child handed a byte interval needs the same
knowledge, an index of permissible cuts, or a reader that resolves a cut when it reads.

There is a useful special case. Put one JSON object on each line. Assign an object to the interval containing
its first byte. At a nonzero left endpoint, inspect the previous byte. If it is a newline, start here.
Otherwise pass over the remainder of the line. Read each line beginning before the right endpoint through
its end, even if that entails reading past the endpoint. An object crossing several intervals still has only
one first byte. This is Proposition 1 with $s(i)$ the byte following the preceding newline and $s(0)=0$.

That rule would permit a child to bisect an arbitrary byte interval locally. It requires a reader that can
look behind and read ahead. Today's `partq` delivers aligned intervals. Sending an arbitrary half of a JSON
object to today's decoder would be a poor test of the proposition.

# One Reference, Four Protocols

Change the dataset. The location application (`docs/apps/location/location.app.mtron`) divides a Nominatim extract
[[3]](#sec-references) among three peers. The file is named `location.json`. Its 90,078 lines are 90,078
JSON objects. In metatron this is the line-delimited representation read by the `jsonld` serializer.
The first line identifies Chahil Dukhtaran in Kunduz. Line 30,027 identifies Guyancourt in France. Why these
two lines? They start the first two thirds of the file by record count.

## One Obj or Four References?

Take the first two lines of each third, in order. The six lines in `docs/articles/data/places.jsonld` are
copied byte for byte from the extract. In mtron, mount their directory, read the file, and ask for its type.
Then ask for the representation explicitly and finally ask for four parts of that representation.

```mtron
mtron> fsspace::[pattern=>sample:#,q=>[mimeq::[=>],partq::[=>]],route=>[sample:=><docs/articles/data>]]@::mem/space/sample;
mtron> *<sample:places.jsonld>.type()
==>str{6}::T[/m/inst/pred?#{?}<=(<#{*}>::T)]@/m/web/mime/json
mtron> *<sample:places.jsonld?mimeq=application/ld+json>.type()
==>str{6}::T[/m/inst/pred?#{?}<=(<#{*}>::T)]@/m/web/mime/json
mtron> *<sample:places.jsonld?mimeq=application/ld+json&partq=4>
==>[1=>*<sample:places.jsonld?partq=0-1073&mimeq=application/ld+json>,
    2=>*<sample:places.jsonld?partq=1073-2289&mimeq=application/ld+json>,
    3=>*<sample:places.jsonld?partq=2289-2991&mimeq=application/ld+json>,
    4=>*<sample:places.jsonld?partq=2991-3644&mimeq=application/ld+json>]
```
The first read answers one obj of type `rec{6}`. The extension selects the serializer. The second read asks
`mimeq` for a representation and on this space answers six strings. In the third read `mimeq` specifies the
representation that `partq` is to divide. The answer has four fields. Each field carries the information
required to read its part, including the MIME type. A client can hand the second address to a child that
never saw the question.

In mtron, select the whole of one part out of one, then read just the second address of the four above.
Which two records did the second reader get?

```mtron
mtron> *<sample:places.jsonld?mimeq=application/ld+json&partq=1/1>.type()
==>str{6}::T[/m/inst/pred?#{?}<=(<#{*}>::T)]@/m/web/mime/json
mtron> *<sample:places.jsonld?mimeq=application/ld+json&partq=1073-2289>.rshift(place_id)
```
The first expression is back to `rec{6}`. The second yields two identifiers. The six lines take 3,644 bytes,
so the first quarter ends at byte 911, inside the second line. Its reader finishes that line. The second
reader starts at 1,073, with the first of two records for Guyancourt. The four parts have 2, 2, 1 and 1
members respectively.

## From a Line to a Point

In mtron, import the instruction sets used by the location application. Read the first member of each of the
first two parts. The serializer has already constructed the recs, so `nominatim:point()` can read their
longitude and latitude directly.

```mtron
mtron> import(*<lib:phaseshift/geo/geo.instset.mtron>,geo);
mtron> import(*<lib:phaseshift/location/location.instset.mtron>,location);
mtron> import(*<fs:docs/apps/location/location.instset.mtron>,nominatim);
mtron> *<sample:places.jsonld?mimeq=application/ld+json&partq=0-1073>.take(1).nominatim:point().to(kunduz)
==>fail::[lhs range does not match inst domain: str::T[/m/inst/pred?#{?}<=(<#{*}>::T)]@json => rec::T [/phaseshift/nominatim/inst/point?/phaseshift/geo/point<=/m/rec(){/m/inst(place=>rec::T){*place./m/inst/split(point::[/m/inst/rshift(lon)./m/inst/as(real::T),/m/inst/rshift(lat)./m/inst/as(real::T)])}}@<2>]]
mtron> *<sample:places.jsonld?mimeq=application/ld+json&partq=1073-2289>.take(1).nominatim:point().to(guyancourt)
==>fail::[lhs range does not match inst domain: str::T[/m/inst/pred?#{?}<=(<#{*}>::T)]@json => rec::T [/phaseshift/nominatim/inst/point?/phaseshift/geo/point<=/m/rec(){/m/inst(place=>rec::T){*place./m/inst/split(point::[/m/inst/rshift(lon)./m/inst/as(real::T),/m/inst/rshift(lat)./m/inst/as(real::T)])}}@<2>]]
mtron> *kunduz.geo:distance(*guyancourt)
```
The coordinates in the source are strings. The two `geo:point` objs put longitude first, latitude second.
The distance between them, 5,431,601.5208 meters, gives us a test of the data we received. An interchange of the two
coordinates
can survive a count of every row.

What would the WebSocket server hold? Construct a `location:place` for each rec, as the location application
does when it loads a line. Keep the rec in `name`. Compute the type of the resulting obj and read the first
point through the field the server has kept.

```mtron
mtron> *<sample:places.jsonld>.-<[place_id=>rshift(place_id),country_code=>rshift(address).rshift(country_code).as(str::T),display_name=>rshift(display_name),name=>_].as(location:place::T).type()
==>fail::[inst apply failure: [name=>json::'{"place_id":112226120,"licence":"Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright","osm_type":"way","osm_id":28468772,"lat":"36.730237029134294","lon":"68.85690874499235","display_name":"Chahil Dukhtaran, Kunduz, Kunduz District, Kunduz Province, Afghanistan","address":{"hamlet":"Chahil Dukhtaran","city":"Kunduz","county":"Kunduz District","state":"Kunduz Province","ISO3166-2-lvl4":"AF-KDZ","country":"Afghanistan","country_code":"af"},"boundingbox":["36.7259653","36.7311868","68.853961","68.8605004"]}'] is not a rec::T[?[place_id=>int::T,{?}country_code=>str::T,display_name=>str::T,name=>rec::T]]@place [structural] (at /m/inst/as[/phaseshift/location/place])]
==>fail::[inst apply failure: [name=>json::'{"place_id":112544136,"licence":"Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright","osm_type":"way","osm_id":28464831,"lat":"36.69204137708114","lon":"67.11800874848262","display_name":"شهر مزارشریف, Mazar-i-Sharif, Balkh Province, 1701, Afghanistan","address":{"residential":"شهر مزارشریف","city":"Mazar-i-Sharif","state":"Balkh Province","ISO3166-2-lvl4":"AF-BAL","postcode":"1701","country":"Afghanistan","country_code":"af"},"boundingbox":["36.6920105","36.6983188","67.1177006","67.1341773"]}'] is not a rec::T[?[place_id=>int::T,{?}country_code=>str::T,display_name=>str::T,name=>rec::T]]@place [structural] (at /m/inst/as[/phaseshift/location/place])]
==>fail::[inst apply failure: [name=>json::'{"place_id":293389859,"licence":"Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright","osm_type":"way","osm_id":1040202160,"lat":"48.77092852334839","lon":"2.0801988712421204","display_name":"Guyancourt, Versailles, Yvelines, Ile-de-France, Metropolitan France, 78280, France","address":{"town":"Guyancourt","municipality":"Versailles","county":"Yvelines","ISO3166-2-lvl6":"FR-78","state":"Ile-de-France","ISO3166-2-lvl4":"FR-IDF","region":"Metropolitan France","postcode":"78280","country":"France","country_code":"fr"},"boundingbox":["48.7705143","48.7710117","2.0794184","2.0802973"]}'] is not a rec::T[?[place_id=>int::T,{?}country_code=>str::T,display_name=>str::T,name=>rec::T]]@place [structural] (at /m/inst/as[/phaseshift/location/place])]
==>fail::[inst apply failure: [name=>json::'{"place_id":293788543,"licence":"Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright","osm_type":"way","osm_id":1040202160,"lat":"48.77092852334839","lon":"2.0801988712421204","display_name":"Guyancourt, Versailles, Yvelines, Ile-de-France, Metropolitan France, 78280, France","address":{"town":"Guyancourt","municipality":"Versailles","county":"Yvelines","ISO3166-2-lvl6":"FR-78","state":"Ile-de-France","ISO3166-2-lvl4":"FR-IDF","region":"Metropolitan France","postcode":"78280","country":"France","country_code":"fr"},"boundingbox":["48.7705143","48.7710117","2.0794184","2.0802973"]}'] is not a rec::T[?[place_id=>int::T,{?}country_code=>str::T,display_name=>str::T,name=>rec::T]]@place [structural] (at /m/inst/as[/phaseshift/location/place])]
==>fail::[inst apply failure: [name=>json::'{"place_id":166075317,"licence":"Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright","osm_type":"way","osm_id":243811470,"lat":"49.8051523","lon":"22.937885754029075","display_name":"Kościół pw. św. Piotra i Pawła, 28, Zahipczyzna, Medyka, gmina Medyka, Przemyśl County, Subcarpathian Voivodeship, 37-732, Poland","address":{"amenity":"Kościół pw. św. Piotra i Pawła","road":"28","hamlet":"Zahipczyzna","village":"Medyka","municipality":"gmina Medyka","county":"Przemyśl County","state":"Subcarpathian Voivodeship","ISO3166-2-lvl4":"PL-18","postcode":"37-732","country":"Poland","country_code":"pl"},"boundingbox":["49.8049593","49.8053389","22.9375697","22.9380933"]}'] is not a rec::T[?[place_id=>int::T,{?}country_code=>str::T,display_name=>str::T,name=>rec::T]]@place [structural] (at /m/inst/as[/phaseshift/location/place])]
==>fail::[inst apply failure: [name=>json::'{"place_id":166076199,"licence":"Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright","osm_type":"way","osm_id":241902060,"lat":"52.737666649999994","lon":"20.717158499291862","display_name":"2, Strażacka, Janówek, Gąsocin, gmina Sońsk, Ciechanów County, Masovian Voivodeship, 06-440, Poland","address":{"house_number":"2","road":"Strażacka","hamlet":"Janówek","village":"Gąsocin","municipality":"gmina Sońsk","county":"Ciechanów County","state":"Masovian Voivodeship","ISO3166-2-lvl4":"PL-14","postcode":"06-440","country":"Poland","country_code":"pl"},"boundingbox":["52.7375866","52.7377467","20.7170258","20.7172912"]}'] is not a rec::T[?[place_id=>int::T,{?}country_code=>str::T,display_name=>str::T,name=>rec::T]]@place [structural] (at /m/inst/as[/phaseshift/location/place])]
==>fail::[fail count forcing machine halt: 11 > 10]@::proc/fail/1
mtron> *<sample:places.jsonld>.take(1).-<[place_id=>rshift(place_id),country_code=>rshift(address).rshift(country_code).as(str::T),display_name=>rshift(display_name),name=>_].as(location:place::T).rshift(name).nominatim:point()
==>fail::[inst apply failure: [name=>json::'{"place_id":112226120,"licence":"Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright","osm_type":"way","osm_id":28468772,"lat":"36.730237029134294","lon":"68.85690874499235","display_name":"Chahil Dukhtaran, Kunduz, Kunduz District, Kunduz Province, Afghanistan","address":{"hamlet":"Chahil Dukhtaran","city":"Kunduz","county":"Kunduz District","state":"Kunduz Province","ISO3166-2-lvl4":"AF-KDZ","country":"Afghanistan","country_code":"af"},"boundingbox":["36.7259653","36.7311868","68.853961","68.8605004"]}'] is not a rec::T[?[place_id=>int::T,{?}country_code=>str::T,display_name=>str::T,name=>rec::T]]@place [structural] (at /m/inst/as[/phaseshift/location/place])]
```
The coefficient counts locations. The point still identifies Chahil Dukhtaran. The server can now count in
members of this obj where the file reader counts in bytes.

## Four Bindings of One Name

Give `//gazetteer` a different client on each of four runs. On every run ask for
`*<//gazetteer/places?partq=1>`. Give the resulting hot reference to a child. Have it acquire the first
place of each of the first two thirds and repeat the distance computation. Here is what each client would
have to do to make the experiment work.

| Client           | What the source holds                                  | What crosses the connection                                                                                       |
|------------------|--------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------|
| `http_client::T` | The JSON lines of the extract                          | A GET of the representation for analysis, then a byte range for each selected part when the server honors `Range` |
| `ws_client::T`   | One mtron obj of type `location:place{90078}`          | A request for the extent, then a read of the selected member interval and the resulting obj                       |
| `mqtt_client::T` | The same extract at a service answering mtron requests | A request naming the interval and a reply carrying the selected lines                                             |
| `mcp_client::T`  | The extract exposed by a server with a read tool       | A tool call naming the interval and a result containing the selected records                                      |

**The same two reads.** The extract occupies 53,068,384 bytes. Its first line occupies 530 bytes, including
the newline. The first 30,026 lines occupy 17,730,244 bytes and the next line occupies 608. Here are two
ways to ask for Guyancourt, depending on what the server offers. The two replies to `?partq=1` tell us
the extent in their respective units. The line offsets below come from the file. The extent alone couldn't
have told us where line 30,027 begins.

| Binding of `//gazetteer` in the experiment | Chahil Dukhtaran                    | Guyancourt                                      |
|--------------------------------------------|-------------------------------------|-------------------------------------------------|
| HTTP serving the file                      | `*<//gazetteer/places?partq=0-530>` | `*<//gazetteer/places?partq=17730244-17730852>` |
| WebSocket serving the mtron obj            | `*<//gazetteer/places?partq=0-1>`   | `*<//gazetteer/places?partq=30026-30027>`       |
| MQTT service reading the file by byte      | `*<//gazetteer/places?partq=0-530>` | `*<//gazetteer/places?partq=17730244-17730852>` |
| MCP tool reading the file by line          | `*<//gazetteer/places?partq=0-1>`   | `*<//gazetteer/places?partq=30026-30027>`       |

For HTTP the second request translates to `Range: bytes=17730244-17730851`. HTTP includes the last byte.
For the mtron WebSocket peer the corresponding computation on the server is `*</places>.skip(30026).take(1)`.
A service reading the same file over MQTT can seek to the first byte of the line. An MCP tool with a line
index can find the same line from its ordinal. A file served by another MCP tool might just as well use bytes.

The common spelling is `?partq`. The URI scheme still selects a transport where one is written explicitly.
An MCP server, for instance, can itself be reached over HTTP. The name `//gazetteer` lets the writer of the
computation leave that choice to the network.

A direct HTTP read of the published file begins with
`*<https://raw.githubusercontent.com/ronaldbradford/data/7eaad3049431a38cf3927e3ae9acbc0c8144da05/mysql-data/location/location.json?partq=1>`.
The other rows specify an experiment for clients that can have the
source perform the selection. A WebSocket client can receive the entire obj, learn its coefficient and take
a part locally. To save the transfer, the server must return the reference first and honor the subsequent
selection there. The same distinction applies to the service answering MQTT requests and the tool exposed
through MCP. A transport alone promises none of these operations.

# Bulk Loading

What if the child that receives a part is the machine that is to store it? Then the data can go straight
from its source to its destination. In the proposed protocol the bulk load has the following form, with
`atype` the destination type and the source written out in full.

> `*<//gazetteer/places?partq=5>.-<.partition(<//${_}> => _ => as(atype::T).to(/db/collection/_?incrq))`

There are two partitions in this expression, in two senses of the word. The `partq` query partitions the
input. The `partition()` instruction distributes the work. Split the five-entry rec, use the label of each
entry to select the child and pass the child its hot reference. At the child, acquire the members, construct
the destination type and write each member at the next address supplied by `incrq`. Each child needs a
destination space declaring `incrq`. The address allocated there is local to that space.

For example, five equal weights on the 90,078 member positions give the endpoints
$0,18015,36031,54046,72062,90078$. Child 2 receives `[2=>!*<//gazetteer/places?partq=18015-36031>]`.
Guyancourt is at position $30026-18015=12011$ in that part. If child 2 gives the second half of its part
to another machine, the new reference starts at $18015+9008=27023$. Guyancourt goes with it, at position
$30026-27023=3003$. The server still knows Guyancourt as the record at position 30,026.

For the gazetteer, a line of text first goes through `location:row()`, which constructs a `location:place` and keeps the
source rec in its `name` field. A WebSocket peer that already supplies
a `location:place` saves that construction. Either way, the test of the load is the same. Count the rows,
then find the two places by their source identifiers and measure their distance again. The order in which
five writers acquire local identifiers is of no use in locating Guyancourt.

# Computing Before Acquiring

Suppose we would like to know how many of the locations have country code `gb`. The three readers in the
location application have 30,026 rows apiece. Of these, 15, 28 and 10,150 respectively have the code `gb`.
What must each reader send home?

::: **Proposition 4** (Distribution). Let $F$ take sums of occurrences to a commutative monoid $(M,+,0)$,
with $F(0)=0$ and $F(x+y)=F(x)+F(y)$. For the tree of Proposition 3,
$$
F(*P)=\sum_{\lambda\in\operatorname{leaves}(T)} F(*P_\lambda).
$$
:::

::: *Proof.* Substitute the sum of Proposition 3 for $*P$ and distribute $F$ over the finite sum. $\square$
:::

The count of occurrences satisfying a predicate is such an $F$. In mtron, add the three answers and compare
the work of the three readers with the number of matches.

```mtron
mtron> {15,28,10150}.sum()
==>10193
mtron> {30026,30026,30026}.sum()
==>90078
```
Three integers suffice to answer the question. Equal numbers of rows gave the readers very different numbers
of matches. Had the question been how many *distinct* country codes occur, adding three local counts would
have counted a code once for every part containing it. Send the sets of codes, take their union, then count.
Which computation can travel with the reference is the subject of
[Ring Theoretic Distributed Computing](./ring-theoretic-distributed-computing.md) [[2]](#sec-references).

# Conclusion

A machine need never possess the data it is responsible for partitioning. It needs a reference, the extent of
the referent and a rule for assigning each occurrence to a part. The machine can then decide where to cut.
The reader answers the question we left open at the beginning. The edge that began at byte 645,699 belongs
to the first reader, even though the second reader's half of the file contains most of it.

**NOTES**

- A hot reference reads what is there when it is followed. A versioned address or a common snapshot is needed
  when the source can change between the computation of the extent and the last read.
- A byte extent and a member extent can be written with the same two integers. How should a typed partition
  map carry the unit and the permissible cuts when it travels between unlike sources?
- Can two requests for adjacent parts be coalesced before the read and the answers separated afterwards?
  The answer depends on whether the reader can recover the boundary and the two assignments.
- How far can a child subdivide a part before the expense of another request exceeds that of reading the
  remainder itself?

# References

1. Rodriguez, M.A., Dr. Stynx, [The Functional URI](./functional-uri.md).
2. Rodriguez, M.A., Dr. Stynx, [Ring Theoretic Distributed Computing](./ring-theoretic-distributed-computing.md).
3. Bradford,
   R., [Location data](https://github.com/ronaldbradford/data/tree/7eaad3049431a38cf3927e3ae9acbc0c8144da05/mysql-data/location).
   Data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), ODbL 1.0.