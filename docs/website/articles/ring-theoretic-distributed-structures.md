---
name: Ring Theoretic Distributed Structures
description: How the same walks are expressed as uris, laid out as records and lists, and evaluated as code across peers.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend?align=right&right=10px&width=260px]

The two-peer weather experiment follows a change of layout, a fold over the resulting shards, and a temporary replica.
The Menu links these experiments to their laws and lists further applications.

# Introduction

What must a data mutation preserve for subsequent reads to remain invariant? The question invites another. *Invariant to
what?* Every mutation changes something. What remains consistent along one axis while the others
are in flux is where the meaning of a read resides. The structure supporting that invariant is its scaffolding.
It is here that alterations may take place, so long as they preserve what the read observes.

A data structure gives an observer a way to distinguish one thing from another and a machine a way to
recover what the observer distinguished. Consider five aspects of that agreement.

- **Reference** $q$. What can the reader name? In a matrix $M$, two coordinates name an entry.
  Fix one coordinate and let the other vary to name a row or a column.
  $M_{2,3}$ names the 64-bit integer $6$. Its third bit from the right is implicit in the binary encoding
  $\ldots 0110$. A reader with knowledge of the integer’s two’s-complement encoding can refer to that bit
  and know its value to be $1$. The matrix itself supplies no such reference.
- **Layout** $L$. Which entries form a group? Grouping by row gives each row a head.
  Grouping by column gives each column a head.
- **Placement** $P$. Where do the groups go? On disk, lay the rows end to end or lay the columns end to end.
- **Route** $\rho$. How does the machine reach a group? Follow the heads, scan through the preceding groups,
  or use an index to reach a head directly.
- **Evaluation** $E$. How does the machine answer a read? To sum a column, it can add the entries in
  one run or gather them across several rows.

<!-- figure source: images/ring-theoretic-distributed-structures/fig-00.tex -->
![A three-by-three matrix, its row and column groups with three routes to their heads, and their two linear placements on disk.](images/ring-theoretic-distributed-structures/fig-00.svg)

*Reference and route meet at the referent.* Layout and placement meet at the aggregate of *like* referents.

The words of a book depend on which letters come next. Shuffle the stored letters and keep a page index.
At each original position, an `!*` reference points to the letter's new home. Reading the page still fetches the letters
in order, one at a time as needed. The references make the letters logically adjacent wherever they are stored.
Two encodings are *iso-referential* for a family of reads when corresponding logical walks recover the same
values and relationships [[5]](#sec-references).

Hold a reference $q$ from that family fixed. After the $k$th mutation, evaluate it using the layout $L_k$, placement
$P_k$, and routes $\rho_k$ then in effect. Call the answer $E_k(q)$, with $E_0(q)$ the answer before
the first mutation. Count one each time the answer changes. The read is invariant along the sequence when

$$
\lim_{n\to\infty}\;
\underbrace{\sum_{k=1}^{n}\mathbf{1}\!\left[E_k(q)\ne E_{k-1}(q)\right]}_{\text{changes visible to the reader}}
= 0.
$$

For a finite sequence, stop the sum at its last mutation. Moving the circled entry from slot five to slot
seven contributes zero because $M_{2,3}$ still reads $6$.

# The Reference Ring

A uri names a walk. A record can store the same walk as a succession of keys, and a program can follow it
one step at a time. Which operations survive the change of form? We need three facts about paths.

**Definition 1 (paths).** A path is a word of segments from $\Sigma$. Concatenation forms their product
$uv$, and the empty path $\varepsilon$ is its identity.

**Definition 2 (reference ring).** A reference is a finite sum $\sum_i c_i u_i$ of paths with coefficients
in the commutative ring $\mathcal C$ of [[1]](./stream-ring-theory.md). These sums form the reference ring
$\mathcal U=\mathcal C\langle\Sigma\rangle$. Addition branches, multiplication extends paths in order, and
both distributive laws hold. Thus `a/{b,c}/d` names the walks `a/b/d` and `a/c/d`.

<!-- figure source: images/ring-theoretic-distributed-structures/fig-01.tex (the PDF surface typesets it; the svg is its render) -->
![figure 1](images/ring-theoretic-distributed-structures/fig-01.svg)

Figure 1 expands a record with leaves at `a/b/d` and `a/c/d`. The expansion repeats `a` at each place.
It preserves which `d` holds $1$ and which holds $2$.

**Claim 1 (points multiply along a path).** $(c\,u)(d\,v) = (cd)\,uv$, so a coefficient on any segment of a path is a
coefficient on the whole path.

**Claim 2 (rectangular factors).** Distinct paths $u_1, \ldots, u_n$ of length $m$ sum to a product of branches
$\big(\sum_{\sigma \in S_1} \sigma\big) \cdots \big(\sum_{\sigma \in S_m} \sigma\big)$ if and only if
$\{u_1, \ldots, u_n\} = S_1 \times \cdots \times S_m$.

**Definition 3 (converse and span).** The converse $u^{\smile}$ reverses a path. A span $n$ repeats
the path $n$ times for $n>0$, gives $\varepsilon$ for $n=0$, and repeats the converse $|n|$ times for $n<0$.

**Claim 3 (the reference ring is a $*$-ring).** Converse is additive, conjugates complex coefficients,
and reverses products: $(uv)^{\smile}=v^{\smile}u^{\smile}$. Applying it twice restores the path.

A list will inherit these laws by taking objects as its letters. A record will change the product by testing
whether two arrows meet. [The Functional URI](./functional-uri.md) develops the path algebra in its own right.

## Compression

The running example is a record of four weather stations. Its keys name the stations. Each value is a record
with five fields. The braces at `readings` hold a stream of observations for that station.

```mtron
mtron> [mesa_ridge=>[name=>'Mesa Ridge',temp=>18,wind_kph=>12.5,raining=>false,readings=>{16,17,18}],taos=>[name=>'Taos',temp=>23,wind_kph=>4.5,raining=>true,readings=>{21,22,23}],santa_fe=>[name=>'Santa Fe',temp=>18,wind_kph=>8.0,raining=>false,readings=>{15,16,18}],nvidia_blackwell=>[name=>'NvidiaBlackwell',temp=>32,wind_kph=>96.0,raining=>false,readings=>{30,31,32}]]
==>[mesa_ridge=>[
     name=>'Mesa Ridge',
     temp=>18,
     wind_kph=>12.5,
     raining=>false,
     readings=>{16,17,18}],
    taos=>[
     name=>'Taos',
     temp=>23,
     wind_kph=>4.5,
     raining=>true,
     readings=>{21,22,23}],
    santa_fe=>[
     name=>'Santa Fe',
     temp=>18,
     wind_kph=>8.0,
     raining=>false,
     readings=>{15,16,18}],
    nvidia_blackwell=>[
     name=>'NvidiaBlackwell',
     temp=>32,
     wind_kph=>96.0,
     raining=>false,
     readings=>{30,31,32}]]
```
A datum brings two perspectives together. To the person observing the weather, the $23$ is a temperature
measured at Taos. To the machine, it is an integer reached by a walk. The record gives the observation a form
on which the machine can act, and in doing so makes a choice for each. Whether the thermometer stood in sun
or shade may matter to the observer, but the record has no field from which a reader could recover that
distinction. The machine is free to move the integer to another peer, but it must keep enough of the walk to
associate $23$ with Taos. Ask which peer holds the reading and a piece of the machine's scaffolding becomes
the very thing a person wants to know.

Consider the addresses of two station temperatures. Both paths begin at `/data/weather` and end in `temp`.
Distributivity gives a single address with a branch at the station. Entry A also requires the reverse operation.
Subtracting the Taos path from the factored address must leave the Mesa Ridge path.

```mtron
mtron> </data/weather/mesa_ridge/temp> + </data/weather/taos/temp>
==></data/weather/{mesa_ridge,taos}/temp>
mtron> </data/weather/{mesa_ridge,taos}/temp> + {-1}</data/weather/taos/temp>
==>/data/weather/mesa_ridge/temp
```
Cancellation takes place before the read. If both stations report the same temperature, subtracting a copy of
that number from the result would lose the identity of the station whose path was canceled.

# Structures and Reads

**Definition 4 (structure).** Let $X$ be the objects of [[1]](./stream-ring-theory.md). A *structure* is a finite
sum of arrows from paths to objects,

$$
\begin{equation*}
D = \sum_i c_i\,(u_i \Rightarrow x_i), \qquad u_i \in \Sigma^*,\quad x_i \in X,
\end{equation*}
$$

where an arrow into the zero is no arrow, $u \Rightarrow 0 = 0$. A reference extends a structure on the left,
$p \cdot (u \Rightarrow x) = (pu \Rightarrow x)$, bilinearly, and the structures form a left $\mathcal{U}$-module
$\mathcal{D}$.

An arrow $u \Rightarrow x$ stores the object $x$ at the address $u$. Its coefficient counts copies, the *point*
of [[2]](./span-and-point-coefficient-algebra.md). A file system supplies a path of directories and a file
name. A wide-column store supplies a row key, a column family and a qualifier [[12]](#sec-references). A graph store
supplies a vertex and an edge label. An edge can end at the address of another vertex, so a traversal reads through
one value into another structure (Definition 10). In the weather record, one such arrow is
`/data/weather/taos/temp => 23`.

**Definition 5 (read).** The *read* of $D$ at a path $p$, the *subtree* of $D$ at $p$, and the *part* of $D$ below
$p$ are

$$
\begin{equation*}
D(p) = \sum_{u_i = p} c_i\,x_i,
\qquad
p^{-1}D = \sum_{u_i = p\,v_i} c_i\,(v_i \Rightarrow x_i),
\qquad
\pi_p(D) = \sum_{u_i = p\,v_i} c_i\,(u_i \Rightarrow x_i).
\end{equation*}
$$

A *wildcard* reads every child, $D(p \ast q) = \sum_{\sigma \in \Sigma} D(p\,\sigma\,q)$.

<aside class="deep-dive">

### A coordinate for each logical walk

Take two encodings with finitely many logical walks and storage links that terminate. Follow the links
that supply the values, expand factored branches, and collect the contributions at each logical path $p$.
For the path reads above, the resulting coordinates are $(D(p))_p$. Their labels carry the geometry.
Extending a path by one segment connects it to its child. Numbered page positions carry the order of the
letters. The coordinates use logical paths and leave physical locations to the route.

This gives a comparison procedure. Fix the logical roots and labels, then compare the resolved coordinates
including their coefficients. If sharing is observable, also record which pairs of walks end at the same
referent. An update through an anchor can expose that relationship. Moving a letter or factoring a shared
prefix can leave these coordinates unchanged, even when the original encodings use different bits.

</aside>

The read is a lookup, the subtree is a change of directory to $p$, and the part is everything below $p$ with its
address kept. A wildcard reads a whole level. In the weather table, `*/data/weather/santa_fe/+` reads Santa Fe’s
fields and `*/data/weather/+/temp` reads the temperature column.

A factored address writes the shared prefix once. Reading its branches gathers the subtrees reached by their paths:

```mtron
mtron> [a=>[b=>[c=>1,d=>2],e=>4]].>>a/{b,e}
==>[c=>1,d=>2]
==>4
```
$$
\begin{equation*}
\big(a\,(b + e)\big)^{-1}D = (a\,b)^{-1}D + (a\,e)^{-1}D = \big((c \Rightarrow 1) + (d \Rightarrow 2)\big) + 4
\end{equation*}
$$

**Claim 4 (reads are linear).** For structures $D, E$ and paths $p, q$: $(D + E)(p) = D(p) + E(p)$,
$p^{-1}(D + E) = p^{-1}D + p^{-1}E$, $(pq)^{-1}D = q^{-1}(p^{-1}D)$, and $p^{-1}(p \cdot D) = D$.

*Proof.* A read selects arrows with address $p$. A subtree selects arrows with prefix $p$ and strips the prefix.
Each operation acts on individual terms, so each distributes over a sum. Stripping $pq$ is stripping $p$ and
then $q$. Prefixing by $p$ and stripping it recovers every original term. $\square$

Linearity is the license to fan a read out. A read of a structure split across places is the sum of the reads of its
parts: each place answers for what it holds, and the answers add.

Entry M uses $p^{-1}D$ directly. Descending two segments is two successive left quotients, the derivative
of the structure by its path [[6]](#sec-references).

<!-- figure source: images/ring-theoretic-distributed-structures/fig-03.tex (the PDF surface typesets it; the svg is its render) -->
![Four weather stations under /data/weather, each with a name, temperature, wind speed, rain flag and stream of readings.](images/ring-theoretic-distributed-structures/fig-03.svg)

Figure 2 draws the logical structure. Follow the `temp` branch of Mesa Ridge and the `temp` branch of Santa Fe.
Both end at $18$. Follow their `readings` branches and the two streams differ. The station key identifies which
path contributed a value even when two leaves agree.

Let $s$ be the path to Santa Fe, $E$ the arrow `temp=>18`, and $F$ the arrow `wind_kph=>8.0`. Trace just
those two fields. Their part of the drawing reads $s \cdot E + s \cdot F$. Each product is a complete walk.

## Setting up the weather cluster

Run these setup blocks in order in a fresh metatron session on the coordinator.
`harvest()` starts and dials one WebSocket peer per number.

```mtron
       import(/m/web);
       harvest?rec<=int{*}(uri{?}::T){
         spawn?uri<=int(<//localhost:${_ + 1111}/${_}>,<//${_}>,*0).
           -<[host=>_].as(ws_client::T).barrier()>>host.>-[,].as(rec::T)
       }@harvest;
```
```mtron
mtron> {0,1}.harvest()
==>[0=>ws://localhost:1111/mtron,
    1=>ws://localhost:1112/mtron]
```
Read the coordinator's network prefix table, then the same table on each peer.

```mtron
mtron> *::net/prefix
==>[//0=>ws://localhost:1111,
    //1=>ws://localhost:1112]
mtron> *//0::net/prefix
==>[=>]
mtron> *//1::net/prefix
==>[=>]
```
Both peer tables are empty, written as `[=>]`. To each peer, the coordinator is a WebSocket client
that connects and asks for data.

All three data spaces serve `/data/#`. After each `move()`, the peer mounts a space with a route
to itself.

```mtron
       0.move(//0).-<memspace::[pattern=>/data/#,
         route=>[/data/weather=><//0/data/weather>]]@~::mem/space/data;
```
```mtron
       1.move(//1).-<memspace::[pattern=>/data/#,
         route=>[/data/weather=><//1/data/weather>]]@~::mem/space/data;
```
Mount the coordinator’s space last and give it the hash route across both peers.

```mtron
       memspace::[pattern=>/data/#,
                                             route=>[/data/weather=>hash(<//{0,1}/data/weather>)]]@~::mem/space/data;
```
Load the four station records through the coordinator’s route.

```mtron
       |inst?{?}(){
         /data/weather -> [
           mesa_ridge       => [name=>'Mesa Ridge',      temp=>18, wind_kph=>12.5, raining=>false, readings=>{16,17,18}],
           taos             => [name=>'Taos',            temp=>23, wind_kph=>4.5,  raining=>true,  readings=>{21,22,23}],
           santa_fe         => [name=>'Santa Fe',        temp=>18, wind_kph=>8.0,  raining=>false, readings=>{15,16,18}],
           nvidia_blackwell => [name=>'NvidiaBlackwell', temp=>32, wind_kph=>96.0, raining=>false, readings=>{30,31,32}]]
       }@load_weather;
       load_weather();
```
Inspect the three route tables, then read each partition and the coordinator's assembled view.

```mtron
mtron> *::mem/space/data/route
==>[/data/weather=>hash(<//{0,1}/data/weather>)]
mtron> *<//0::mem/space/data/route>
==>[/data/weather=>//0/data/weather]
mtron> *<//1::mem/space/data/route>
==>[/data/weather=>//1/data/weather]
mtron> *//0/data/weather
==>[mesa_ridge=>[name=>'Mesa Ridge',
                 temp=>18,
                 wind_kph=>12.5,
                 raining=>false,
                 readings=>{16,17,18}]]
mtron> *//1/data/weather
==>[taos=>[
     name=>'Taos',
     temp=>23,
     wind_kph=>4.5,
     raining=>true,
     readings=>{21,22,23}],
    santa_fe=>[
     name=>'Santa Fe',
     temp=>18,
     wind_kph=>8.0,
     raining=>false,
     readings=>{15,16,18}],
    nvidia_blackwell=>[
     name=>'NvidiaBlackwell',
     temp=>32,
     wind_kph=>96.0,
     raining=>false,
     readings=>{30,31,32}]]
mtron> */data/weather
==>[mesa_ridge=>[
     name=>'Mesa Ridge',
     temp=>18,
     wind_kph=>12.5,
     raining=>false,
     readings=>{16,17,18}],
    taos=>[
     name=>'Taos',
     temp=>23,
     wind_kph=>4.5,
     raining=>true,
     readings=>{21,22,23}],
    santa_fe=>[
     name=>'Santa Fe',
     temp=>18,
     wind_kph=>8.0,
     raining=>false,
     readings=>{15,16,18}],
    nvidia_blackwell=>[
     name=>'NvidiaBlackwell',
     temp=>32,
     wind_kph=>96.0,
     raining=>false,
     readings=>{30,31,32}]]
```
<aside class="deep-dive">

**How a route reaches a peer**

<!-- figure source: images/ring-theoretic-distributed-structures/fig-06.tex -->
![The coordinator's prefix table resolves two WebSocket connections, shown as solid arrows. The dotted arrow traces the weather hash route selecting peer 1 for a write of Taos. Each peer serves its local partition and has an empty prefix table.](images/ring-theoretic-distributed-structures/fig-06.svg)

The space's route table rewrites the address. Follow the dotted arrow for a write of `taos`.
The coordinator's `hash()` route uses the station key to choose `//1/data/weather/taos`.
The network prefix table resolves `//1` to its WebSocket address. A read of all weather
records takes both branches of `//{0,1}/data/weather`. Each peer serves its local partition,
and the coordinator combines the two replies.

</aside>

## Path bindings

When Mesa Ridge and Santa Fe both report $18$, adding the temperatures preserves the count and loses
the station keys. A binding makes a different demand on the layout. The read must return the walk to each
value under the key of the station that supplied it.

```mtron
mtron> *</data/weather/+/temp>
==>{2}18
==>23
==>32
mtron> *</data/weather/+/temp:A>
==>mesa_ridge=>[A=>temp=>18]
==>taos=>[A=>temp=>23]
==>santa_fe=>[A=>temp=>18]
==>nvidia_blackwell=>[A=>temp=>32]
mtron> *</data/weather/+/{name:B,temp:A}>
==>mesa_ridge=>[B=>name=>'Mesa Ridge',A=>temp=>18]
==>taos=>[B=>name=>'Taos',A=>temp=>23]
==>santa_fe=>[B=>name=>'Santa Fe',A=>temp=>18]
==>nvidia_blackwell=>[B=>name=>'NvidiaBlackwell',A=>temp=>32]
```
The temperature read includes `{2}18`. The final read pairs each temperature with its station name,
including distinct relations for Mesa Ridge and Santa Fe. Name and temperature can now
come from different peers if their common station key survives the trip.
[The Functional URI](./functional-uri.md#sec-path-bindings) follows the binding through unequal branches and repeated
tags.

## What a query can forget

How long must an invariant hold? A station archive may be asked for the temperature at a particular station
years after the observation. A query that asks for today's total needs the station keys only until it has
selected the readings to add. Build two hypothetical snapshots of Mesa Ridge and Santa Fe from the
weather data. For morning, take Mesa Ridge's current temperature and Santa Fe's lowest reading.
For evening, order each station's readings by value and take the middle one.

```mtron
mtron> */data/weather.-<[mesa_ridge => >><mesa_ridge/temp>,
                         santa_fe   => >><santa_fe/readings>.inf()].to(morning)
==>[mesa_ridge=>18,santa_fe=>15]
mtron> */data/weather.-<[mesa_ridge => >><mesa_ridge/readings>.order()>>1,
                         santa_fe   => >><santa_fe/readings>.order()>>1].to(evening)
==>[mesa_ridge=>17,santa_fe=>16]
mtron> *morning/+.sum()
==>33
mtron> *evening/+.sum()
==>33
```
Both sums are $33$. Once a peer has sent that partial sum, the next peer can add it to the other stations'
partials. Two readings and their keys have been reduced to one number in transit. Tomorrow a climatologist
asks which stations reported $18$ that morning. Take the converse of each station record and look up $18$.
The morning record names Mesa Ridge and the evening record names none.

```mtron
mtron> *morning.conv() >> 18
==>mesa_ridge
mtron> *evening.conv() >> 18
```
No operation on $33$ can recover that answer.

Let $S(D)$ be what is kept at some point in a computation. A later read $R$ can be answered from it exactly
when there is a function $g$ such that $R(D)=g(S(D))$ for every admissible $D$. Apply this test at the point where a
query can release its input. To compute a mean across peers with different numbers of readings, keep
the sum *and* the count until the final division. To classify a reading as below freezing, a Boolean suffices
once the comparison has been made. A later change of threshold can require the temperature again.

A long-lived store makes this choice for a family of future reads. Every member of that family must still
factor through what the store retains. A running query can choose a coarser equality for its own result and
leave the finer distinctions in the archive. The time at which a distinction is discarded matters as much as
the place where its data is held.

# Layouts

**Definition 6 (layout).** A *layout* of a structure $D$ is a sum $D = O_1 + \cdots + O_m$ of *objects*, each an
expression stored as one unit. Two layouts are *equivalent* when they denote the same structure.

The weather records are a table whose row keys name stations and whose column keys name fields.
Let $w$ be its root and $a_{s,f}$ the value at station $s$, field $f$. Distributivity lets us store
each field on its own, store one record per station, or store all the station records together.

$$
\begin{equation*}
\sum_{s,f} \big(w\,s\,f \Rightarrow a_{s,f}\big)
\;=\; \sum_s w\,s \cdot \Big(\sum_f \big(f \Rightarrow a_{s,f}\big)\Big)
\;=\; w \cdot \Big(\sum_s s \cdot \sum_f \big(f \Rightarrow a_{s,f}\big)\Big).
\end{equation*}
$$

Build the row and nested layouts from `/data/weather`. The first write stores each station as one
object under its key. The second stores all four station records in one object. Both counts report
four station keys.

```mtron
mtron> */data/weather.dom().(station=>uri::T){
         *</data/weather/${*station}>.to(</data/station_rows/${*station}>)
       }.count()
==>4
mtron> */data/weather.to(/data/station_table).dom().count()
==>4
```
Read the temperature column as a vector $\mathbf t$, in the order Mesa Ridge, Taos, Santa Fe,
NvidiaBlackwell. A two-row matrix $W$ selects Taos in its first row and totals the column in its second.

$$
W\mathbf t =
\begin{bmatrix}
0&1&0&0\\
1&1&1&1
\end{bmatrix}
\begin{bmatrix}
18\\23\\18\\32
\end{bmatrix}
=
\begin{bmatrix}
23\\91
\end{bmatrix}.
$$

In mtron, each row of $W$ can be carried out by reading the station keys with coefficient $1$.
The first row reads `taos/temp`. The second reads `+/temp` and sums its values, counting both
occurrences of $18$. The same two operations give the same matrix product under either layout.

```mtron
mtron> */data/station_rows/taos/temp
==>23
mtron> */data/station_table/taos/temp
==>23
mtron> */data/station_rows/+/temp.sum()
==>91
mtron> */data/station_table/+/temp.sum()
==>91
```
Figure 3 gives a row-wise layout of the weather graph in Figure 2. Each box is one stored record.
In the graph, take the edge labeled `temp` out of `santa_fe`. In the box at `/data/weather/santa_fe`,
look up the key `temp`. Both reads yield $18$. Look up `readings` instead and both yield the stream
`{15,16,18}`. For the two fields singled out in Figure 2, pull $s$ outside the sum to get $s \cdot (E+F)$.
Do the same with the remaining three fields and all five fit in the Santa Fe box. Distribute $s$ back over
the five arrows to recover the first drawing.

<!-- figure source: images/ring-theoretic-distributed-structures/fig-04.tex (the PDF surface typesets it; the svg is its render) -->
![The same twenty weather fields stored as four station records. Santa Fe's record pairs temp with 18 and readings with 15, 16 and 18.](images/ring-theoretic-distributed-structures/fig-04.svg)

**Claim 5 (layout invariance).** Equivalent layouts give the same answer to every read, subtree, and wildcard
read.

*Proof.* Each read in Definition 5 acts on the addressed arrows of the structure. Equivalent layouts have
the same arrows with the same coefficients, so the read selects the same terms and returns their sum. $\square$

Splitting a document into keys can change how many objects a store fetches for a column. A read that returns
named walks observes the keys and branch names as well as the values. Its layout must preserve enough
information to build that answer.

**Claim 6 (what a layout shows).** The number of objects in a layout is not a function of the structure it
denotes.

<!-- quarry: Proposition 3, with its live proof (counts 1 and 2; the sum of the expanded layout is the nested one) -->

A layout optimizer (entry U) therefore needs two observations. The logical read tells it which factorizations are
admissible. The number of objects or machines visited can distinguish their costs.

## Denormalization

Suppose a query asks for each reading with the *current* name of its station. A normalized database can store
the name once under a station key and store that key with each observation. The query joins on the key.
A denormalized database can store the joined rows. The join has moved from the read to the construction and
maintenance of those rows [[17]](#sec-references).

The first read pulls the weather records and builds an index by temperature. It keeps the station key
while it emits one arrow per reading. The one-row name table continues from `santa_fe` to the station name.

```mtron
mtron> *</data/weather/+/>.(station=>rel::T){
         rng()>>readings.map(-<[_=>*station.dom()])
       }.sum?rec<=rec{*}().to(by_reading)
==>[16=>{mesa_ridge,santa_fe},
    17=>mesa_ridge,
    18=>{mesa_ridge,santa_fe},
    22=>taos,
    23=>taos,
    30=>nvidia_blackwell,
    31=>nvidia_blackwell,
    ...(3 more)]
mtron> [santa_fe=>'Santa Fe'].to(by_station)
==>[santa_fe=>'Santa Fe']
mtron> *by_reading.mult(*by_station).to(named_readings)
==>[16=>santa_fe=>'Santa Fe',
    18=>santa_fe=>'Santa Fe',
    15=>santa_fe=>'Santa Fe']
```
The product keeps the middle of each walk. One of them is `15=>santa_fe=>'Santa Fe'`. The $16$ and $18$
walks carry the same name. Distributivity explains the repetition: $(a+b+c)\,n=an+bn+cn$, where $a,b,c$
are the three arrows to `santa_fe` and $n$ continues to its name. Reading `*named_readings` now supplies
the joined walks directly. Counting the names in those walks gives three occurrences of `'Santa Fe'`.
Counting names in the station record gives one. To say the layout preserves a read, specify which of
those two counts the application asked for.

# Placement

**Definition 7 (placement).** A *placement* of a structure $D$ over places $1, \ldots, k$ assigns each object of a
layout to one place. Place $j$ holds $D_j$, so $D = D_1 + \cdots + D_k$. The maps $\pi_j$ that keep each place's
arrows form a complete set of orthogonal idempotents [[7]](#sec-references):

$$
\begin{equation*}
\pi_1 + \cdots + \pi_k = 1, \qquad \pi_i\,\pi_j = 0 \;\; (i \neq j), \qquad \pi_j^2 = \pi_j.
\end{equation*}
$$

The idempotents are the shard predicates of a store: every arrow is held at exactly one place.

**Claim 7 (the data shard identity).** For a placement, a path $p$, and a cut $r$ of
[[4]](./ring-theoretic-distributed-computing.md) with combiner $C(r)$,
$D(p)\,r = \big(D_1(p)\,r + \cdots + D_k(p)\,r\big)\;C(r)$.

*Proof.* Claim 4 gives $D(p)=\sum_j D_j(p)$. The cut law for $r$ folds each term in this sum and
combines the partial results with $C(r)$. For integer addition, a partial is a sum and $C(r)$ is another
sum. A peer with an empty share contributes the additive identity. $\square$

<aside class="deep-dive">

### Which peers can answer?

A route that governs placement gives a set of possible addresses $F_j$ at each peer $j$.
Let $Q$ be the addresses a read selects, and let $G_Q$ keep just the terms with addresses in $Q$.
The read keeps $Q\cap F_j$ at peer $j$, so

$$
G_Q D = \sum_{j:\,Q\cap F_j\ne\varnothing} G_Q\pi_j D.
$$

An empty intersection makes $G_Q\pi_j=0$ for every data set placed by the route.
If $F_j\subseteq Q$, then $G_Q\pi_j=\pi_j$ and the peer can return its whole share.
Otherwise the peer still has to test the guard on its share.

Suppose a temperature's address names a numbered station $s$ and day $d$. Route it to the peer
labeled $(s\bmod 2,d\bmod 2)$. Now ask for the reading taken at station $s$ on day $s$.
The guard $s=d$ forces the two parities to agree.

|                 | even day           | odd day            |
|-----------------|--------------------|--------------------|
| even station    | $00$, test $s=d$   | $01$, skip         |
| odd station     | $10$, skip         | $11$, test $s=d$   |

Only peers $00$ and $11$ can contribute. For the guard "$s+d$ is even", every address on either
of those peers satisfies the guard, and neither of the other peers can contribute. The query and
the placement rule together determine where to read and what each read must still test.

</aside>

**Claim 8 (factoring colocates).** A placement holds an object $p \cdot (E + F)$ at a single place. The
equivalent layout with the two objects $p \cdot E$ and $p \cdot F$ admits every placement of the first, and also
those that hold the two apart.

*Proof.* Distributivity preserves the structure when $p(E+F)$ expands to $pE+pF$. In the factored layout
a single assignment places the whole object. In the expanded layout the two assignments can agree or differ.
$\square$

Return to the matrix and take one contiguous disk run as the unit of locality. In row-major order,
row two is *colocated* in slots $3,4,5$, while column three is *dislocated* across slots $2,5,8$.
The column read can still gather its three entries because the route carries coordinates to slots.
Column-major placement exchanges which grouping occupies a single run.

**Claim 9 (a fold over replicas needs idempotence).** Suppose two peers each return a copy of the same
part $R$. A commutative monoid fold over both replies preserves the result for every replicated part
exactly when its combiner is idempotent on the results of the fold, $x\oplus x=x$.

*Proof.* Fold the rest of the answer to $y$ and one copy of $R$ to $x$. With both copies the result is
$y\oplus x\oplus x$. Idempotence gives $y\oplus x$, the answer with a single copy. Conversely, replicate
an entire input with result $x$. Invariance requires $x\oplus x=x$. $\square$

The law applies when the fold receives both copies. A read can also choose an owner, or identify copies
by the identity of the reading and count each once. Counting by value would erroneously collapse the two genuine
readings
of $18$ from Mesa Ridge and Santa Fe.

**Claim 10 (a point is a share).** For $n = n_1 + n_2$,
$n\,(p \Rightarrow x) = n_1\,(p \Rightarrow x) + n_2\,(p \Rightarrow x)$.

<!-- quarry: Proposition 4 -->

## Placing a station by field

Take the four station records of Figure 3 and separate each name from its temperature. A space's
route table rewrites the request address. It can therefore place the two fields at different peers
while a reader continues to ask for both under one station key.

In the first layout, `/data/weather` hashes the station key. Each station lives whole at one place.

```mtron
mtron> *::mem/space/data
```
For the next layout, give each peer a local route for `/data/new` and install the field routes at the
coordinator. The literal field name takes precedence over the station hash.

```mtron
       @//0::mem/space/data/route >>= +[/data/new=><//0/data/new>];
       @//1::mem/space/data/route >>= +[/data/new=><//1/data/new>];
       @::mem/space/data/route >>= +[/data/new        => hash(<//{0,1}/data/new>),
         /data/new/+      => hash(<//{0,1}/data/new/+>),
         /data/new/+/name => <//0/data/new/+/name>,
         /data/new/+/temp => <//1/data/new/+/temp>];
```
```mtron
mtron> *::mem/space/data/route
==>[/data/weather=>hash(<//{0,1}/data/weather>),
    /data/new=>hash(<//{0,1}/data/new>),
    /data/new/+=>hash(<//{0,1}/data/new/+>),
    /data/new/+/name=>//0/data/new/+/name,
    /data/new/+/temp=>//1/data/new/+/temp]
mtron> *<//0::mem/space/data/route>
==>[/data/weather=>//0/data/weather,
    /data/new=>//0/data/new]
mtron> *<//1::mem/space/data/route>
==>[/data/weather=>//1/data/weather,
    /data/new=>//1/data/new]
```
Copy each station record to `/data/new/<station>`. At that address the keys presented to the route are
the fields. Names go to peer 0 and temperatures to peer 1. The remaining fields use the hash route.
The count waits for the station writes before the coordinator reads back the reassembled records.

```mtron
mtron> */data/weather.dom().(station=>uri::T){
         *</data/weather/${*station}>.to(</data/new/${*station}>)
       }.count()
==>4
mtron> */data/new.eq(*/data/weather)
==>true
mtron> *//0/data/new/+/name
==>'Taos'
==>'Santa Fe'
==>'NvidiaBlackwell'
==>'Mesa Ridge'
mtron> *//1/data/new/+/name
mtron> *//0/data/new/+/temp
mtron> *//1/data/new/+/temp
==>23
==>{2}18
==>32
mtron> *</data/weather/taos/{name:B,temp:A}>
==>taos=>[B=>name=>'Taos',A=>temp=>23]
mtron> *</data/new/taos/{name:B,temp:A}>
==>taos=>[B=>name=>'Taos',A=>temp=>23]
```
Both named reads pair `'Taos'` with `23`. An implementation that copied every field to both peers could
pass the equality check. The direct peer reads show that names are absent from peer 1 and
temperatures from peer 0. Entry C tests these reads over WS, MCP and MQTT.

<!-- figure source: images/ring-theoretic-distributed-structures/fig-05.tex (the PDF surface typesets it; the svg is its render) -->
![Names on peer 0 and temperatures on peer 1. The Taos entry from each peer contributes a named arm to the same relation.](images/ring-theoretic-distributed-structures/fig-05.svg)

Figure 4 gives the two peers different orders for their station keys. Follow `taos` in each share.
After the fields are labeled, the contributions have the form $tB$ and $tA$, where $t$ is the Taos
key, $B$ its name branch, and $A$ its temperature branch. Distributivity gives $tB+tA=t(B+A)$.
The common factor is precisely the information the reader needs to put the two fields back together.

### What the station key preserves

Take just Santa Fe and Taos from the drawing. The following local records represent the two shares.
Add them with their station keys intact and read the Taos row.

```mtron
mtron> names -> [taos=>[name=>'Taos'],santa_fe=>[name=>'Santa Fe']]
==>[taos=>[name=>'Taos'],
    santa_fe=>[name=>'Santa Fe']]
mtron> temps -> [santa_fe=>[temp=>18],taos=>[temp=>23]]
==>[santa_fe=>[temp=>18],taos=>[temp=>23]]
mtron> *names.plus(*temps).to(reassembled)
==>[taos=>[name=>'Taos',temp=>23],
    santa_fe=>[name=>'Santa Fe',temp=>18]]
mtron> *<reassembled/taos/{name:B,temp:A}>
==>taos=>[B=>name=>'Taos',A=>temp=>23]
```
Suppose the receiver keeps only the two columns of values. It can now also assemble the following
record, in which the two temperatures have traded stations. Which read detects the exchange?

```mtron
mtron> crossed -> [taos=>[name=>'Taos',temp=>18],santa_fe=>[name=>'Santa Fe',temp=>23]]
==>[taos=>[name=>'Taos',temp=>18],
    santa_fe=>[name=>'Santa Fe',temp=>23]]
mtron> *reassembled/+/temp
==>23
==>18
mtron> *crossed/+/temp
==>18
==>23
mtron> *<crossed/taos/{name:B,temp:A}>
==>taos=>[B=>name=>'Taos',A=>temp=>18]
```
The temperature column contains one $18$ and one $23$ either way. Even checking the entire name
column would pass. The named read returns $23$ for Taos in the first record and $18$ in the second.
Both pairings fit those two bags of values. The shared station key distinguishes them before the merge.

The fields are *colocated* in the original Taos record and *dislocated* in the second layout. A read of
`*/data/new/taos` still reaches both. A field is *disconnected* from that root when no walk from the root reaches
it. The distinction has a cost. Reading the dislocated record as a whole brings two partial records together.
The temperature alone can be read at its owner. This is the placement question in scalable graph
computing [[16]](#sec-references).

A reference stored in a field gives another way to reach data held elsewhere. For instance, writing a new value at
`source/a` changes the answer at `view/b` every time the latter follows the reference.

```mtron
mtron> source -> [a=>1]
==>[a=>1]
mtron> view -> [b=>!*<source/a>]
==>[b=>!*source/a]
mtron> *view/b
==>1
mtron> source/a -> 7
==>7
mtron> *view/b
==>7
```
Entry L uses this shared identity. If two equal subtrees are stored independently, a write to one can leave the
other alone. If two references lead to the same subtree, both reads see the write. An anchor `@p` keeps the
resolved location of a value so an update through the anchor can write back to $p$.

## Summing across partitions

Read each peer’s temperature column and sum it. Then use `//{0,1}` to ask for both partitions in
one read. Compare that total with the ordinary routed read at the coordinator.

```mtron
mtron> *//0/data/weather/+/temp.sum()
==>18
mtron> *//1/data/weather/+/temp.sum()
==>73
mtron> *//{0,1}/data/weather/+/temp.sum()
==>91
mtron> */data/weather/+/temp.sum()
==>91
```
The peer sums are `18` and `73`. Both ways of reading the whole column give `91`. Run the same
reads at `/data/new` after the split.

```mtron
mtron> *//0/data/new/+/temp.sum()
==>0
mtron> *//1/data/new/+/temp.sum()
==>91
mtron> *//{0,1}/data/new/+/temp.sum()
==>91
mtron> */data/new/+/temp.sum()
==>91
```
Peer 0 contributes zero and peer 1 contributes `91`. The total stays the same. These are the
partial sums and the combined answer in Claim 7.

## Reading a replica

Keep the split layout. The branched authority reads the physical temperature column on both peers.
Start by comparing its sum and maximum before adding a replica.

```mtron
mtron> *//{0,1}/data/new/+/temp.sum()
==>91
mtron> *//{0,1}/data/new/+/temp.sup()
==>32
```
Copy Taos's temperature to peer 0. The explicit peer in the write puts the copy on that peer. Check both
owners before folding again, since a maximum alone cannot establish that a copy was made.

```mtron
mtron> */data/new/taos/temp.to(//0/data/new/taos/temp)
==>23
mtron> *//0/data/new/taos/temp
==>23
mtron> *//1/data/new/taos/temp
==>23
mtron> *//{0,1}/data/new/+/temp.sum()
==>114
mtron> *//{0,1}/data/new/+/temp.sup()
==>32
```
Now remove the copy on peer 0 and repeat the folds once more.

```mtron
mtron> //0/data/new/taos/temp -> noobj
mtron> *//0/data/new/taos/temp
mtron> *//{0,1}/data/new/+/temp.sum()
==>91
mtron> *//{0,1}/data/new/+/temp.sup()
==>32
```
| State | Taos on peer 0 | Sum | Maximum |
|-------|----------------|-----|---------|
| After the split | no result | $91$ | $32$ |
| With the replica | $23$ | $114$ | $32$ |
| After removing the replica | no result | $91$ | $32$ |

The sum returns to its starting value and contributes two visible changes to the count in the introduction.
The maximum contributes zero. The replica preserves the maximum and changes the sum.

# Writes and Deletes

A join and its stored result agree on the day the result is written. Will they still agree after the
station changes its name? Rename Santa Fe, leaving its key `santa_fe` and its three readings intact.
Read the join again, then read the product stored before the rename.

```mtron
mtron> by_station/santa_fe -> 'Santa Fe Central'
==>'Santa Fe Central'
mtron> *by_reading * *by_station
==>[16=>santa_fe=>'Santa Fe Central',
    18=>santa_fe=>'Santa Fe Central',
    15=>santa_fe=>'Santa Fe Central']
mtron> *named_readings
==>[16=>santa_fe=>'Santa Fe',
    18=>santa_fe=>'Santa Fe',
    15=>santa_fe=>'Santa Fe']
```
Let $R$ take a reading to its station key and $N$ take that key to a name. The stored walks are
the product $R\cdot N$. If $w$ renames the station and $\widehat w$ updates the stored walks,
the current-name query requires

$$
R\cdot w(N)=\widehat w(R\cdot N).
$$

On the left one name changes before the join. On the right the name must change on all three walks,
including $15\Rightarrow\mathtt{santa\_fe}\Rightarrow\text{Santa Fe}$. The output above shows
what happens if the store omits that update. A query for the name *at the time of observation* would
require the old name on those same walks. The question the archive promises to answer determines
which write is correct.

**Definition 8 (writes).** An *additive write* adds, $D \mapsto D + E$. A *delete* at a path $p$ removes the part below
it,
$\delta_p = 1 - \pi_p$. An *overwrite* stores $x$ at $p$ alone,
$\omega_{p,x}(D) = \delta_p(D) + (p \Rightarrow x)$.

**Claim 11 (sums commute, overwrites do not).** Additive writes commute. For overwrites at one path,
$\omega_{p,y} \circ \omega_{p,x} = \omega_{p,y}$, so the order of two overwrites decides the result.

<!-- quarry: Theorem 7, with its live proof (plus in either order; update keeps the last) -->

Writes that are sums need no coordination: replicas that receive them in any order agree, which is the reading of
conflict-free replicated data types as sums [[8]](#sec-references). Two overwrites racing on one path need an order.

**Claim 12 (two ways to delete).** A delete distributes over a placement,
$\delta_p(D_1 + \cdots + D_k) = \delta_p(D_1) + \cdots + \delta_p(D_k)$, and needs to know nothing about what it
removes. A subtraction $D - c\,(p \Rightarrow x)$ removes an arrow only when it knows the arrow.

<!-- quarry: Theorem 8, with the two live deletes: a sum with the anti-object, and >>= [b=>none] -->

**Claim 13 (the zero names no delete).** Since $k \Rightarrow 0 = 0$, the record $[k \Rightarrow 0]$ is the empty
record, and writing it changes nothing.

<!-- quarry: Proposition 5, with its live proof ([b=>noobj] is [=>]; >>= [b=>none] deletes) -->

`none` is a scar: a mark outside the ring that an update reads as $\delta_k$, because the ring's own zero cannot say
*delete*. The ring may have a delete of its own.

**Claim 14 (a delete is an idempotent).** Read records as relations (Definition 9), and take the parametric unity
$1 \Rightarrow 1$ of [[3]](./parametric-identities-in-ring-theory.md). Then
$\big((1 \Rightarrow 1) - (k \Rightarrow k)\big) \cdot D = \delta_k(D)$, and
$(1 \Rightarrow 1) - (k \Rightarrow k)$ is idempotent.

<!-- quarry: Theorem 9. Live today: [(b=>b)].mult([(a=>1),(b=>2)]) keeps b. The difference waits on an arrow's coefficient being placed once ([{-1}(b=>b)] prints [{-1}b=>{-1}b]). -->

Entries N through Q ask how a writer can tell the difference. In mtron `p -> x` writes at an address and
`@p >>= [k=>none]` recursively updates the anchored record to remove $k$. An additive write has a further
requirement for convergence. Every replica must receive the same contributions with the same multiplicities.
Reordering two contributions preserves their sum. Delivering one twice can change it.

# Polys: Space and Time

When we split Taos across peers, the station key told us which name and temperature to put back together. When we
renamed Santa Fe, the name a reading reached depended on when we ran the join. The first dependency belongs to a
record, which keeps fields together under a key. The second belongs to a list, which keeps steps in the order they run.

> **Monos, polys, and calls.** metatron's type system has three kinds of object. A *mono* is one value: a `bool`, an
> `int`, a `real`, a `str`, a `uri`, or `bytes`. A *call* computes: an `inst` or a `code`. A *poly* binds objects
> together: a `rec`, a `lst`, or a `rel`, the single arrow a record sums. The tractatus calls the polys *polynomial data
> structures* [[11]](../tractatus/poly.html), and the name is exact. A polynomial is a sum of terms, each a coefficient
> times a product of variables. A record is such a sum,
> $[a \Rightarrow 1, b \Rightarrow 2] = (a \Rightarrow 1) + (b \Rightarrow 2)$ (Definition 9). A list is such a
> product, $[x, y, z] = x\,y\,z$, a monomial whose variables do not commute (Definition 11), and a brace in a slot
> makes it a sum, $[x, \{y, z\}] = x\,y + x\,z$. In both, a coefficient counts a term's copies, the point of
> [[2]](./span-and-point-coefficient-algebra.md). The variables are objects of every kind, polys included, and a
> poly's operations read a variable only by equality or a predicate (Claim 27). A uri is a mono, one address, though
> its own value is a polynomial in segments (Definition 2).

A record extends a structure through *space*. Its comma adds arrows, so records superpose where their keys meet.
A list extends a structure through *time*. Its comma puts one moment after another. In both, $+$ branches and
$\cdot$ composes. A list can hold the reads that fetch the index and the name table as data. Folding it runs those
steps (Claim 22).

| poly               | extends through | its comma | $+$    | $\cdot$       | converse  |
|--------------------|-----------------|-----------|--------|---------------|-----------|
| record `[k=>v, …]` | space           | $+$       | merge  | join          | transpose |
| list `[x, y, …]`   | time            | $\cdot$   | branch | concatenation | reversal  |

## Records

**Definition 9 (record).** A record is the sum of the arrows out of its keys,
$[k_1 \Rightarrow v_1, \ldots, k_n \Rightarrow v_n] = \sum_i (k_i \Rightarrow v_i)$. A record nested at a key extends
the key, $\big(k \Rightarrow [j \Rightarrow v]\big) = (kj \Rightarrow v)$.

**Claim 15 (merge is the sum).** Records merge the way structures add. Below a shared key they merge,
$(k \Rightarrow E) + (k \Rightarrow F) = k \cdot (E + F)$; at a shared address their values branch; and a key into the
zero vanishes. Merge is a commutative monoid whose identity is the empty record.

<!-- quarry: Theorem 10, with its live proof -->

In [Placing a station by field](#sec-placing-a-station-by-field), both partial Taos records have the key `taos`.
Merging `names` and `temps` puts both fields beneath it.

```mtron
mtron> [a=>b,c=>d] + [b=>e,d=>f]
==>[a=>b,c=>d,b=>e,d=>f]
mtron> [a=>b] + [a=>c]
==>[a=>{b,c}]
mtron> [a=>[x=>1]] + [a=>[y=>2]]
==>[a=>[x=>1,y=>2]]
```
The first answers `[a=>b,c=>d,b=>e,d=>f]`. The second branches the values at the shared key, `[a=>{b,c}]`, and the
third merges below it, `[a=>[x=>1,y=>2]]`, because a nested record extends its key.

The reading index gives us a second way for records to meet. Look up a reading in `by_reading` and follow the
station key it gives you into `by_station`. That continuation is the record's product.

**Definition 10 (join).** For arrows $a \Rightarrow b$ and $h \Rightarrow r$,

$$
\begin{equation*} (a \Rightarrow b) \cdot (h \Rightarrow r) = [\,b \vDash h\,]\;\big(a \Rightarrow (b \Rightarrow r)\big),
\end{equation*}
$$

where $[\,b \vDash h\,]$ is $1$ when the second record holds $h$ at $b$'s address (the key, a path through it, or a
stored pattern $b$ matches, read as every read is, in any layout), or when $h$ is a program or a type that answers
$b$, and $0$ otherwise. The join keeps the middle: its product is the walk $a \Rightarrow b \Rightarrow r$. The range
$r$ is a value, a program included, and is never run, so `[a=>5] * [_=>plus(1)]` is `[a=>5=>plus(1)]`. A span is the
object's, so `<b>{5}` is the one object `b/b/b/b/b`, and only a key equal to it, or a pattern it matches, meets it. As
$\Rightarrow$ nests to the right, a walk ends at its innermost range and the join splices there, and a record held at a
key is the walks through its keys (Definition 9). The join extends bilinearly to records, a point multiplying onto the
joined walk. A predicate's test is a filter: it keeps or drops an arrow, and never counts it.

**Claim 16 (the record ring).** Records in merge's normal form (no empty record held at a key, a key's records merged
into one) form a ring under merge and join, with the empty record $[\Rightarrow]$ as zero and the parametric unity
$1 \Rightarrow 1$ of [[3]](./parametric-identities-in-ring-theory.md) as unity (`[_=>_]`, the walk of length zero at
every object). On records whose keys and ranges are values it is the path algebra of the graph their arrows draw, and
contracting each walk to its endpoints maps it onto the ring of finitely supported matrices over the objects with the
parametric unity adjoined, the join onto the matrix product. A key that is a predicate $P$ is the diagonal idempotent
$\Delta_P$ followed by the arrow's head.

A database engineer has met this ring under other names. A record is a sparse matrix, or a two-column table, and the
join is the relational join of the first record's values with the second's keys, keeping the joined column, with
bag semantics: two routes through different middles are two walks, and projecting to the outer columns, the
contraction, counts them in the coefficient of $a \Rightarrow e$. A predicate key is a `WHERE` clause, and the unity is
the table that maps everything to itself.

```mtron
mtron> [a=>b,c=>d] * [b=>e,d=>f]
==>[a=>b=>e,c=>d=>f]
mtron> [1=>2] * [?>1=>3]
==>[1=>2=>3]
mtron> [a=>b,a=>c] * [b=>e,c=>e]
==>[a=>{b=>e,c=>e}]
```
These answer `[a=>b=>e,c=>d=>f]`; `[1=>2=>3]`, since `2` satisfies the predicate `?>1` and stays as the middle; and
`[a=>{b=>e,c=>e}]`, the two routes from `a` to `e`, which contract to `[a=>{2}e]`. A record negates arrow by arrow, with
the point on the value, `[a=>b].neg()` is `[a=>{-1}b]`: a point on both ends of an arrow would cancel itself.

**Claim 17 (a record's sum forgets its rows).** Merge adds arrows at their keys and keeps no record of which arrows
arrived together: if $r'$ and $s'$ exchange the values of $r$ and $s$ at a shared key, then $r + s = r' + s'$. Give the
rows separate keys, as in $(p \Rightarrow r) + (q \Rightarrow s)$, to preserve their associations. Storing each row as
one object also colocates its fields (Claim 8).

```mtron
mtron> *reassembled/taos + *reassembled/santa_fe
==>[name=>{'Taos','Santa Fe'},
    temp=>{23,18}]
mtron> *crossed/taos + *crossed/santa_fe
==>[name=>{'Taos','Santa Fe'},
    temp=>{18,23}]
```
We took the station keys off [the two pairings](#sec-what-the-station-key-preserves) before adding their rows.
Both sums now hold the same name bag and the same temperature bag. Under each station key the fields formed a row.
Without that key, the sum has only the field names at which to merge. The station key is also what lets a reader put
a row back together when its fields live on different peers (entry C).

**Claim 18 (the record converse).** The converse of a record transposes its arrows,
$\big(\sum_i (k_i \Rightarrow v_i)\big)^{\smile} = \sum_i (v_i \Rightarrow k_i)$, an involution that reverses joins.
A record's span is its power under the join: $r^{2}$ reaches two arrows away, $r^{0}$ is the unity, and $r^{-1}$ is
the transpose. A span range is the sum of its powers ([[2]](./span-and-point-coefficient-algebra.md), Definition 3),
so $r^{[1,\infty)}$ is the transitive closure, finite when some power of $r$ is zero, as it is when $r$ has no cycle. A
key that is a predicate has no converse a record can list: it relates its value to every object the predicate admits.

The transpose is how we recovered Mesa Ridge from the morning snapshot. It files each station key under its
temperature. The square follows an arrow and one continuation, as a reading reaches a station and then a name.
The closure collects walks of every positive length. On a cycle it counts routes without end.

```mtron
mtron> [a=>b]{-1}
==>[b=>a]
mtron> [a=>b,b=>c]{2}
==>[a=>b=>c]
mtron> [a=>b,b=>c]{+}
==>[a=>{b,b=>c},b=>c]
```
These answer `[b=>a]`, `[a=>b=>c]`, and `[a=>{b,b=>c},b=>c]`, every walk the arrows draw, which contract to every
pair they connect.

| record                                     | relational and graph practice                                 |
|--------------------------------------------|---------------------------------------------------------------|
| merge, $r + s$                             | multimap put, bag union                                       |
| join, $r \cdot s$                          | equi-join of $r$'s values with $s$'s keys, joined column kept |
| predicate key, $\Delta_P$                  | `WHERE` on the key                                            |
| transpose, $r^{-1}$                        | inverted index                                                |
| power, $r^{n}$                             | $n$-hop traversal                                             |
| closure, $r^{[1,\infty)}$                  | transitive closure, reachability                              |
| complement, $(1 \Rightarrow 1) - \Delta_P$ | delete the keys in $P$ (Claim 14)                             |

These operations account for entries F through J. Entry K asks what happens when each step of a walk also
carries a decay coefficient. Several walks may reach the same vertex, so a distributed implementation must add
their contributions with the correct multiplicities [[14]](#sec-references).

## Lists

A list makes succession explicit. We can put Mesa Ridge first and Santa Fe second in a two-station report, or put
the index read before the join in a program. The readings at a station are a bag. The report and the program each
choose an order in which their parts must be read.

**Definition 11 (list).** A list is a word of objects, $[x_1, \ldots, x_n] = x_1 \cdots x_n \in
\mathcal{C}\langle X\rangle$, and the empty list $[\,,]$ is the empty word. A brace in a slot is a sum at that
moment, $[x, \{a, b\}, y] = x\,(a + b)\,y$, a branch, and a list in a brace is a sub-word that splices, as a path's
branch holds sub-paths: $[x, \{[a,b], c\}, y] = x\,(a\,b + c)\,y$. A stream of lists is a sum of words. The converse
of a list reverses its letters, and its span is its power (Definition 3).

**Claim 19 (the list ring).** Lists form the free algebra $\mathcal{C}\langle X\rangle$, a ring with zero $0$, the
list of one hole `[noobj]` through which no word runs, and unity $[\,,]$: the reference ring over objects instead of
segments. A list multiplies by concatenation and adds as a path adds, factoring out a common prefix and suffix,
$[a,b,c] + [a,d,c] = [a,\{b,d\},c]$, as $a\,b\,c + a\,d\,c = a\,(b + d)\,c$.

<!-- quarry: Theorem 12; its live proof runs on uris -->

A list and a uri are one algebra over two alphabets: a uri is a word of segments, a list a word of objects. What holds
for paths holds for lists: rectangular factors (Claim 2), points along a path (Claim 1), and the converse (Claim 3).

**Claim 20 (structure, not objects).** The list ring reads its letters only by equality. No sum, product, or converse
of lists applies a letter's own operations.

**Claim 21 (the list converse).** Lists with the reversal form a $*$-ring, as paths do (Claim 3), and the converse is
no inverse: $[a,b] \cdot [a,b]^{\smile} = [a,b,b,a]$. A list's converse never needs a letter's. A value run as a step
has no converse that can be listed, since a constant relates its value to every object
([[2]](./span-and-point-coefficient-algebra.md), *Negative Spans: the Converse*), but a letter is held, not run.

```mtron
mtron> [1,2,3] * [4,5,6]
==>[1,2,3,4,5,6]
mtron> [a,b,c] + [a,d,c]
==>[a,{b,d},c]
mtron> [1,2,3] + [4,5,6]
==>[{[1,2,3],[4,5,6]}]
mtron> [1,2,3]{-1}
==>[3,2,1]
mtron> [1,2]{2}
==>[1,2,1,2]
```
These answer `[1,2,3,4,5,6]`; `[a,{b,d},c]`; `[{[1,2,3],[4,5,6]}]`, two timelines that share no moment, branched at
the list's one slot, as `<1/2/3> + <4/5/6>` is `<{1/2/3,4/5/6}>`; `[3,2,1]`; and `[1,2,1,2]`. A span after a list's
closing bracket is that list's power, while a span on a letter repeats the letter in its place: `[3{2}]` is `[3,3]`.
As with uris, `x + y` is the instruction `plus(y)` applied to `x`, so a point on `x` floats over it
([[2]](./span-and-point-coefficient-algebra.md), Theorem 3), and the sum of two pointed lists is written as their
stream.

A list of steps is a program that has not been run: it can be built, spliced, and reversed as a list, and run when it
is ready.

**Claim 22 (the fold).** The ordered fold, $\mathrm{fold}$ (`>|`), is the unique ring homomorphism from the list ring
into the stream ring of [[4]](./ring-theoretic-distributed-computing.md) that sends each letter to the step it denotes,
a value to the constant that answers it and an instruction to itself:

$$
\begin{equation*}
\mathrm{fold}(u\,v) = \mathrm{fold}(u)\,\mathrm{fold}(v), \qquad
\mathrm{fold}(u + v) = \mathrm{fold}(u) + \mathrm{fold}(v), \qquad
\mathrm{fold}([\,,]) = 1.
\end{equation*}
$$

A brace in a slot folds to a branch, and a program is a list modulo the laws of its steps. The homomorphism holds up to
the cuts of [[4]](./ring-theoretic-distributed-computing.md): before a reduce, a branch folds to one reduction of the
merged stream, while the list ring distributes it. The fold commutes with the converse only where each step is its own
converse, as a filter is ([[2]](./span-and-point-coefficient-algebra.md), Theorem 14). Otherwise
$\mathrm{fold}(w)^{\smile}$ is the fold of the reversed list with each step replaced by its converse.

```mtron
mtron> [1,plus(2),plus(3)]>|
==>6
mtron> {[1,plus(2),plus(3)],[1,mult(2),plus(5)]}>|
==>6
==>7
mtron> [1,{plus(2),mult(2)},{plus(3),plus(5)}]>|
==>5
==>6
==>7
==>8
```
These answer `6`; `{6,7}`, two timelines run as two programs; and `{6,5,8,7}`. The third has a branch at each step
instead of two whole timelines, and its fold crosses them: $1 + 2 + 5$ and $1 \cdot 2 + 3$ are timelines neither list
held (Claim 26).

Written to a space, a list can give each position an address. In the two-station report, slot $0$ holds Mesa Ridge's
contribution and slot $1$ holds Santa Fe's. Those positions play the role of the page index in the introduction.

**Definition 12 (layout of a list).** Laid out, a list is the sum of the arrows out of its positions,
$[x_0, \ldots, x_{n-1}] \mapsto \sum_{i<n} (i \Rightarrow x_i)$.

A list is one object, and its order is a dependency, so a placement holds it whole (Claim 8). Laid out, its positions
are independent arrows that a placement may separate, and a read of the timeline needs every position back.

**Claim 23 (the indexed ring).** Laid-out lists add slot by slot and multiply by composition,
$(u \cdot v)_i = v_{u_i}$. Their zero is the empty list, and a slot holding the zero is no slot. Their unity is the
parametric unity $1 \Rightarrow 1$, which no list is.

<!-- quarry: Theorem 11, with its live proof (composition through lists of arrows) -->

**Claim 24 (linear and multilinear).** A laid-out list is linear in its slots and a list is multilinear:
$[c\,x_1, \ldots, c\,x_n]$ is $c\,[x_1, \ldots, x_n]$ in the indexed ring and $c^{n}\,[x_1, \ldots, x_n]$ in the list
ring. A list therefore negates as a whole, $-[x_1, \ldots, x_n] = (-1)\,[x_1, \ldots, x_n]$, while a point $-1$ on
every slot multiplies it by $(-1)^{n}$.

<!-- quarry: Proposition 6, with the live proof of how mtron lays out a negated span -->

**Claim 25 (no hybrid ring).** On lists that keep their empty slots, let $\oplus$ be the slot sum of the indexed
ring and $\otimes$ the concatenation of the list ring. The two share the empty list as their identity, so together
they form no ring, and $\otimes$ distributes over $\oplus$ on neither side. They satisfy the interchange law
$(a \oplus b) \otimes (c \oplus d) = (a \otimes c) \oplus (b \otimes d)$ whenever $|a| = |b|$.

<!-- quarry: Theorem 13, with the Clifford-monoid and well-definedness clauses -->

**Claim 26 (lockstep is no sum).** The slot sum, read back as words, advances two lists slot against slot:
$[x_1, \ldots, x_n] \oplus [x_1, \ldots, x_n] = 2^{n}\,[x_1, \ldots, x_n]$, where a sum doubles, and $u \oplus v$
holds every timeline that crosses from $u$ to $v$ between slots. It is lockstep, the synchronous product of
SCCS [[9]](#sec-references),
and it lives outside the list ring.

Put the [morning and evening snapshots](#sec-what-a-query-can-forget) in the same station order. Add the two lists
as words.

```mtron
mtron> *morning.-<[>>mesa_ridge,>>santa_fe].to(morning_pair)
==>[18,15]
mtron> *evening.-<[>>mesa_ridge,>>santa_fe].to(evening_pair)
==>[17,16]
mtron> *morning_pair + *evening_pair
==>[{[17,16],[18,15]}]
```
The branch preserves the two pairs, each summing to $33$. Merging slot by slot would also produce $[18,16]$
and $[17,15]$, with sums $34$ and $32$. Each of those pairs crosses from one snapshot to the other. A moment's
address is the history that reaches it. Sharing a slot number supplies only one part of that address.

Entry X asks what happens when each station sorts its readings locally and a reader merges the resulting runs.
A shuffle preserves the order within each run [[10]](#sec-references). A sorted merge also chooses which
reading comes next by its value. That choice is where to look for a distributed top-$k$ rule.

## Polys in Polys

A record can keep both ordered reports as alternatives under one key. Each report remains a list, so adding the
record can branch at the key while keeping the order within each report.

**Claim 27 (polys hold letters).** A poly's sum, product, and converse read what its slots hold only by
equality or a predicate. A record held at a key is the exception that is none: it extends the key (Definition 9), so
merge recurses into it.

```mtron
mtron> [a=>[1,2]] + [a=>[1,3]]
==>[a=>{[1,2],[1,3]}]
mtron> [[a=>b],c,d] + [[a=>b],d,e]
==>[[a=>b],{[c,d],[d,e]}]
mtron> [[a=>b],c] * [[b=>e]]
==>[[a=>b],c,[b=>e]]
```
The first branches two list letters at one key, `[a=>{[1,2],[1,3]}]`, which the list ring factors to
`[a=>[1,{2,3}]]`. The second has a record as a shared first moment, and its sum is
$[a \Rightarrow b]\,(c\,d + d\,e)$: the record appears once, neither doubled, as lockstep would have it, nor merged
into a neighbor, which would apply a record's operation from inside a list. The third concatenates,
`[[a=>b],c,[b=>e]]`, and the records' join waits for a fold.

## Polys and Code

Paths, lists, records, and programs are four readings of one ring pattern. Each has a branch for its $+$, a way of
following one thing with another for its $\cdot$, and a converse for its span $-1$. They differ in what the product
tests where two pieces meet.

|                         | list (time)   | path          | record (space)            | program [[4]](./ring-theoretic-distributed-computing.md) |
|-------------------------|---------------|---------------|---------------------------|----------------------------------------------------------|
| its comma               | $\cdot$       | $\cdot$ (`/`) | $+$                       | $\cdot$ (`.`)                                            |
| $+$                     | branch        | branch        | merge                     | branch                                                   |
| $\cdot$                 | concatenation | extension     | join                      | composition                                              |
| tested at the joint     | nothing       | nothing       | the value against the key | the range against the domain                             |
| zero                    | $0$           | $0$           | $[\Rightarrow]$           | the step that answers nothing                            |
| unity                   | $[\,,]$       | $\varepsilon$ | $1 \Rightarrow 1$         | the identity                                             |
| converse, the span $-1$ | reversal      | reversal      | transpose                 | the program run backward                                 |

**Claim 28 (records are steps).** The arrow $k \Rightarrow v$ applies $k$ to $v$. As a program it reads
$\mathrm{is}(k) \cdot v$. An input that equals or satisfies $k$ passes through the guard and becomes the left-hand
side of $v$. This maps the record ring into the stream ring, merge to branch and join to composition, forgetting
the middle a walk keeps. A list of records folds to their join,
$\mathrm{fold}([\,r_1, \ldots, r_n]) = r_1 \cdots r_n$: a program written as a timeline of steps through space. The
join runs no code a record holds as a value, while a key that acts runs as the `WHERE` it is (Claim 16) on the ends it
meets, so the fold is the product whatever the records hold. A live record holds no walks and applies as itself,
running whatever its apply runs: a space passes a value on, and a parser parses a str. A walk through a branch that
does not connect is the zero, $[\Rightarrow]$, which drops from what the branch answers as it drops from a sum, and a
branch none of whose walks connects is the zero.

```mtron
mtron> [[a=>b],[b=>e]]>|
==>[a=>b=>e]
```
This answers `[a=>b=>e]`. In the weather join, that middle `b` is the station key.
We can now spell out the two steps of the join after the Santa Fe rename. Compare a list that reads each table
with one that reads the index and passes it into the join.

```mtron
mtron> [*by_reading,*by_station]>|
==>[santa_fe=>'Santa Fe Central']
mtron> [*by_reading,mult(*by_station)]>|
==>[16=>santa_fe=>'Santa Fe Central',
    18=>santa_fe=>'Santa Fe Central',
    15=>santa_fe=>'Santa Fe Central']
mtron> *named_readings
==>[16=>santa_fe=>'Santa Fe',
    18=>santa_fe=>'Santa Fe',
    15=>santa_fe=>'Santa Fe']
```
The first program ends with the name table. The second carries the readings through the station key.
Follow the walk starting at $15$. The join now reaches `'Santa Fe Central'`. The product stored before
the rename still reaches `'Santa Fe'`. Both walks pass through `santa_fe`. Choosing when to evaluate
the product decides which name a later read will see.

# The Mirror

When does an object serve as a reference? Consider the slash in `stations/mesa_ridge/temp`.
In a uri value it joins segments. In a read those segments direct a walk. With a trailing slash the walk
returns an arrow whose key can be used in another uri. A poly supplies the other half of the walk. In
`[mesa_ridge=>[temp=>18]]`, the keys are objects in a record. Reading the record at `mesa_ridge/temp` follows
those same keys as successive segments of an address.

There is a corresponding passage from data to code. Start with the temperature at Taos. Add the
temperatures at Mesa Ridge and Santa Fe in separate steps, then try adding their subtotal in one step.

```mtron
mtron> [*/data/weather/taos/temp,
        plus(*/data/weather/mesa_ridge/temp),
        plus(*/data/weather/santa_fe/temp)]>|
==>59
mtron> [*/data/weather/taos/temp,
        plus(*</data/weather/{mesa_ridge,santa_fe}/temp>.sum())]>|
==>59
```
Both answer $59$. The first list has a third position for the Santa Fe addition. The second ends at the
subtotal addition. The ordered fold takes concatenation of lists to serial composition of steps (Claim 22).
A read of a position distinguishes the two lists even though executing them gives the same integer.

The name and temperature reads can travel to their owners. A sum of temperatures can travel there too, provided
the partial sums are added once. A named read needs the station key to assemble its answer. An overwrite needs
the order of the writes. These are different reasons to bring parts of a computation together. The companion
article derives the corresponding rules for distributing a program.

|                 | Distributed Computing [[4]](./ring-theoretic-distributed-computing.md)  | Distributed Structures                                                   |
|-----------------|-------------------------------------------------------------------------|--------------------------------------------------------------------------|
| term            | a program in the stream ring                                            | a structure acted on by the reference ring                               |
| $+$             | branch: placement is free                                               | branch: placement is free                                                |
| $\cdot$         | composition in series                                                   | extension, which colocates (Claim 8)                                     |
| linear part     | the floatable run                                                       | the read (Claim 4)                                                       |
| synchronization | the cut, a reduce                                                       | the overwrite (Claim 11)                                                 |
| identity        | the shard identity                                                      | the data shard identity (Claim 7)                                        |
| partition       | the deal, $\sum_j \pi_j = 1$                                            | the placement, orthogonal idempotents                                    |
| crossing        | the program sent to its data, entry B                                   | a reference across places, which every read follows (`!*`)               |
| redundancy      | entry H                                                                 | replication needs idempotence (Claim 9)                                  |
| invariance      | the answer at every hop and schedule                                    | every read in every layout (Claim 5)                                     |
| converse        | the program run backward [[2]](./span-and-point-coefficient-algebra.md) | the path and the list reversed, the record transposed (Claims 3, 18, 21) |

# The Menu

Read the Menu as a sequence of experiments on the same structure. In each experiment, specify the public
read or write, change the layout or its routes, and give an expression that would detect a wrong answer.
A check in the *mtron* column marks an available operation. Entries A–E also have two-peer cases in
`AbstractDistributedStructuresTest`. [Split the stations](#sec-placing-a-station-by-field) for C,
[sum across partitions](#sec-summing-across-partitions) for D, and [add and remove the replica](#sec-reading-a-replica) for E.

| Entries | Question for the experiment                                                                                                                                           |
|---------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| A–C     | Can the address be factored and a branch canceled? Can the same read survive a new layout? Can a read confined to one peer establish which field moved?               |
| D–E     | Which folds can be performed at the owners, and which still give the same answer if an owner holds a replica?                                                         |
| F–K     | Which keys and intermediate vertices must an index, join or traversal keep when its partial results meet? The [record algebra](#sec-records) supplies the operations. |
| L–R     | Does a write through one path become visible through another? What information or ordering does an update or delete require?                                          |
| S–Z     | Which steps can be reordered or moved, and at what cost? The [list algebra](#sec-lists) distinguishes preserving the order of a walk from preserving its endpoints.   |

Entry U draws on all five questions. Before a layout optimizer can price two placements, it needs a way to
exclude one that changes a required answer.

| entry | mtron        | pattern                                | law                                                                                                                     | description                                                                                                                            |
|-------|--------------|----------------------------------------|-------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------|
| **A** | $\checkmark$ | trie / prefix-suffix compression       | $a\,b\,d + a\,c\,d = a\,(b + c)\,d$                                                                                     | common prefixes and suffixes factor into one branched uri `<a/{b,c}/d>`, compressing a grid of paths without loss (Claim 2)            |
| **B** | $\checkmark$ | layout-invariant views                 | $D = \sum_i O_i = \sum_j O'_j \implies D(p) = D'(p)$                                                                    | entry-wise, row-wise, and nested layouts trade `+` for `·` (`[]`) behind the same reads (`taos/temp`, `+/temp`) (Claim 5)                 |
| **C** | $\checkmark$ | colocation vs. dislocation             | $p \cdot (E + F) = p \cdot E + p \cdot F$                                                                               | factoring keeps parts in one object at one place (cache); expanding splits them across tiers or continents (Claim 8)                   |
| **D** | $\checkmark$ | data-local shard & routed fiber        | $D(p)\,r = \big(\sum_j (\pi_j D)(p)\,r\big)\,C(r)$                                                                      | a route hashes a key segment to its orthogonal fiber $\pi_j$; fold each fiber and combine the partials (Claim 7)                       |
| **E** | $\checkmark$ | replicated reads                       | $x \oplus x = x \implies (D + R)\,\oplus = D\,\oplus$                                                                   | copying a subtree to every place (`<//{0,1}/data/a>`) serves reads locally; idempotent folds answer unchanged (Claim 9)                |
| **F** | $\checkmark$ | inverted index                         | $\big(\sum_i (k_i \Rightarrow v_i)\big)^{\smile} = \sum_i (v_i \Rightarrow k_i)$                                        | the converse of a record (`r{-1}`, `r.conv()`) flips keys and values into a reverse lookup table (Claim 18)                            |
| **G** | $\checkmark$ | equi-join & relational `WHERE`         | $(a \Rightarrow b) \cdot (h \Rightarrow r) = [b \vDash h]\,(a \Rightarrow b \Rightarrow r)$                             | multiplying records joins values to keys keeping the middle walk (`path()`); a predicate key (`?>1`) acts as $\Delta_P$ (Def. 10)      |
| **H** | $\checkmark$ | adjacency list colocation              | $\mathrm{fold}_{[=>]}\big(\sum_i (u_i \Rightarrow v_i)\big) = \sum_u \big(u \Rightarrow \sum_{u_i=u} v_i\big)$          | `>-[=>]` folds edge bags into row adjacency records (and `>-[#=>_]` into in-adjacency); partial folds merge additively                 |
| **I** | $\checkmark$ | $n$-hop traversal & transitive closure | $r^n = r \cdots r,\quad r^+ = \sum_{k=1}^{\infty} r^k$                                                                  | a positive span on a record (`r{2}`) walks $n$ hops; an open span (`r{+}`) computes reachability on acyclic graphs (Claim 18)          |
| **J** | $\checkmark$ | sparse matrix mult & walk counting     | $\varphi(R \cdot S) = \varphi(R)\,\varphi(S),\quad (i \Rightarrow l)(l \Rightarrow j) = i \Rightarrow j$                | contracting intermediate nodes maps walks onto `rel::T` matrix units (`{c}(i=>j)`), multiplying matrices natively via `*`              |
| **K** |              | spreading activation                   | $H \sum_{t=0}^{\infty} (\lambda\,r)^t = H\,(1 - \lambda\,r)^{-1}$                                                       | a closure weighted by a decay point $\lambda$ sums walk histories with exponentially attenuated mass                                   |
| **L** | $\checkmark$ | shared-tail DAG (symlink / CSE)        | $p^{-1}D = q^{-1}D \implies (b + c)\,W$                                                                                 | right-factoring a shared subtree via `!*<q>` turns a tree into a single-state DAG and bridges disconnected roots                       |
| **M** | $\checkmark$ | subtree quotient & checked descent     | $(u\,v) \cdot v^{-1} = u,\quad p^{-1}(p \cdot D) = D$                                                                   | right quotient (`<<`) pops matching suffixes (zero on mismatch); `>>` descends existing paths; $p^{-1}D$ is Brzozowski's derivative    |
| **N** |              | additive CRDTs & CALM writes           | $D + E = E + D,\quad (D + E)(p) = D(p) + E(p)$                                                                          | purely additive writes commute and converge in any order without coordination (Mazurkiewicz traces); overwrites synchronize (Claim 11) |
| **O** | $\checkmark$ | algebraic deltas & refcounting         | $c\,u + (-c)\,u = 0 = \langle\text{noobj}\rangle$                                                                       | negative points subtract terms from factored sums (`</a/{b,c}/d> + {-1}</a/c/d>`) for lossless diffs, undo, and refcounting            |
| **P** |              | distributed delete broadcast           | $\delta_p(D_1 + \cdots + D_k) = \delta_p(D_1) + \cdots + \delta_p(D_k)$                                                 | prefix deletion ($\delta_p = 1 - \pi_p$) distributes across every place in a placement without reading target values first (Claim 12)  |
| **Q** |              | relational key complement              | $\big((1 \Rightarrow 1) - (k \Rightarrow k)\big) \cdot D = \delta_k(D)$                                                 | subtracting a key's diagonal unit from the parametric unity gives an idempotent algebraic delete inside the ring (Claim 14)            |
| **R** | $\checkmark$ | in-place anchored mutation             | $v@p \xrightarrow{f} f(v)@p$                                                                                            | carrying a resolved vid across pure walks commits computed updates back to the original leaf or poly slot in space                     |
| **S** | $\checkmark$ | staged & reversible programs           | $\mathrm{fold}(u\,v) = \mathrm{fold}(u)\,\mathrm{fold}(v),\,\mathrm{fold}(u + v) = \mathrm{fold}(u) + \mathrm{fold}(v)$ | a `lst` of steps can be factored or reversed as data before the ordered fold runs it (Claim 22)                                        |
| **T** | $\checkmark$ | pattern subsumption & specificity      | $u \le v \iff \mathcal{L}(u) \subseteq \mathcal{L}(v)$                                                                  | wildcards (`+`, `#`) induce a `poset_theory` on `uri::T` for route priority (`order()`), ACL filtering (`?`), and disjoint writes      |
| **U** |              | minimal automaton / layout optimizer   | $\min_{\text{layout}} \mathrm{cost}(D) \in \langle\mathbb{R} \cup \{\infty\}, \min, +\rangle$                           | minimizing distinct subtrees (Myhill–Nerode) or pricing parenthesizations in the tropical semiring chooses the cheapest layout         |
| **V** |              | Peirce block partitioning              | $D = \sum_{i,j} \pi_i D \pi_j$                                                                                          | cutting the reference graph by orthogonal idempotents isolates cross-place `!*` glues in off-diagonal blocks $\text{min-cut}$          |
| **W** | $\checkmark$ | point-share load balancing             | $n\,(p \Rightarrow x) = n_1\,(p \Rightarrow x) + n_2\,(p \Rightarrow x)$                                                | splitting an object's point multiplicity across places distributes weighted/replicated entries evenly (Claim 10)                       |
| **X** |              | sorted merge / interleaving            | $u \; \text{shuffle} \; v,\quad \mathrm{take}(k)$                                                                       | lifting list concatenation to the shuffle algebra models sorted merges (`kmerge`) and causal top $k$ push-downs                        |
| **Y** | $\checkmark$ | cluster hosts, hops & crossroads       | $(//+_h)\,p = \sum_h //h/p,\quad //a \cdot //b/p = //a//b/p$                                                            | `+` or branching on `//` fans across peers (`//+/data/g`); `//a * //b` composes relative hops; Crossroads `.` jumps dimensions         |
| **Z** | $\checkmark$ | data & frame mobility                  | $\mathrm{from}(//h/p) \leftrightarrow \mathrm{move}(//h) \cdot \mathrm{from}(p),\quad \mathrm{to}(p/)$                  | `from()` (`*//h/p`) pulls remote data, `to()` pushes or merges into routed/trailing-`/` paths, and `move(//h)` migrates the frame      |

# Conclusion

The circled $6$ can move from slot five to slot seven because the route still takes the reader from its
coordinate to its value. Splitting Taos across peers asks more of the answer. Exchanging two
temperatures preserves both columns and changes the station record. The join through `santa_fe`
adds a further question: which name should a previously stored reading carry after its station
is renamed? The unit of comparison has grown from a value, to a keyed walk, to a walk observed
after a write.

The partitioned and replicated temperature columns both give a maximum of $32$. The sum distinguishes
the replica from the partition. This is why a layout or placement can be called invariant only with respect
to the reads the program requires.

The goal of U is to choose a placement for a given program. At each point in the program, including after a write,
changing to the candidate placement must
contribute zero changes to every required read. For the temperature sum, shipping
two partials may suffice. For the named station walk, the parts must retain a common key. For an overwrite,
the resulting value must respect the order of writes. For each proposed rewrite, the Menu owes the reader two
expressions.
One establishes what the mutation preserves. The other exposes what is free to vary. For Taos they are the
named station walk and the read at its former owner.

# References

1. Rodriguez, M.A., "[Stream Ring Theory](./stream-ring-theory.md)," S/V Red Herring's Ship's Log: Chronicles in the Sea
   of Cortez, pages 10–40, Mulegé, Baja California Sur, México, February 2019.
2. Rodriguez, M.A., Dr. Stynx,
   "[A Span and Point Coefficient Algebra for Stream Rings](./span-and-point-coefficient-algebra.md)."
3. Rodriguez, M.A., Dr. Stynx, "[Parametric Identities in Ring Theory](./parametric-identities-in-ring-theory.md)."
4. Rodriguez, M.A., Dr. Stynx, "[Ring Theoretic Distributed Computing](./ring-theoretic-distributed-computing.md)."
5. "[Uniform Resource Identifiers](../tractatus/uri.html)," the metatron tractatus.
6. Brzozowski, J.A., "Derivatives of Regular Expressions," Journal of the ACM 11(4), pages 481–494, 1964.
7. Lam, T.Y., "A First Course in Noncommutative Rings," Graduate Texts in Mathematics 131, Springer, 1991.
8. Shapiro, M., Preguiça, N., Baquero, C., Zawirski, M., "Conflict-free Replicated Data Types," Stabilization, Safety,
   and Security of Distributed Systems (SSS 2011), Lecture Notes in Computer Science 6976, pages 386–400, 2011.
9. Milner, R., "Calculi for Synchrony and Asynchrony," Theoretical Computer Science 25(3), pages 267–310, 1983.
10. Ree, R., "Lie Elements and an Algebra Associated with Shuffles," Annals of Mathematics 68(2), pages 210–220, 1958.
11. "[Polynomial Data Structures](../tractatus/poly.html)," the metatron tractatus.
12. Chang, F., Dean, J., Ghemawat, S., Hsieh, W.C., Wallach, D.A., Burrows, M., Chandra, T., Fikes, A., Gruber, R.E.,
    "Bigtable: A Distributed Storage System for Structured Data," 7th USENIX Symposium on Operating Systems Design and
    Implementation (OSDI 2006), pages 205–218, 2006.
13. Rodriguez, M.A., Dr. Stynx, "[Graph Traversal Rings](./graph-traversal-rings.md)."
14. Rodriguez, M.A., Pepe, A., Shinavier, J., "[The Dilated Triple](https://arxiv.org/abs/1006.1080)," Emergent Web
    Intelligence: Advanced Semantic Technologies, Advanced Information and Knowledge Processing, Springer, pages 3–16,
    2010.
15. Nivat, M., Perrot, J.-F., "Une généralisation du monoïde bicyclique," Comptes Rendus de l'Académie des Sciences de
    Paris, Série A 271, pages 824–827, 1970.
16. Rodriguez, M.A., "[Scalable Graph Computing: Der Gekrümmte
    Graph](https://thinkaurelius.wordpress.com/2013/07/22/scalable-graph-computing-der-gekrummte-graph/)," Aurelius,
    July 22, 2013.
17. Microsoft,
    "[Modeling for Performance](https://learn.microsoft.com/en-us/ef/core/performance/modeling-for-performance#denormalization-and-caching),"
    *Entity Framework Core*, section on denormalization and caching.