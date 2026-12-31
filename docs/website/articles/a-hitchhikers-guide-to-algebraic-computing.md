---
name: A Hitchhiker's Guide to Algebraic Computing
description: How much of a file must a machine acquire to count its records? A trip through the algebras of structure, process and language.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend]

**DRAFT**

# How Many?

Five minutes into counting the locations on a map, I stopped the job. I had been willing to wait
for the machine to tell me how many places there were. It occurred to me that the machine might
be spending its evening learning the name of every one of them.

I took two records from the beginning of each third of the file. Here is the extent of our travels
through Afghanistan, France and Poland. The first line gives the directory containing the six
records a name.

```mtron
mtron> fsspace::[pattern=>sample:#,q=>[mimeq::[=>],partq::[=>]],route=>[sample:=><docs/articles/data>]]@::mem/space/sample;
mtron> *<sample:places.jsonld>.count()
==>6
```
Suppose I ask you how many people are on a bus. You can count heads. You can also ask the driver
how many people got on and how many got off. Somewhere between the two answers is a theory of
computing.

What must I know about a computation in order to do less of it?

# Point and Span

How many twos are there in `2{3}`?

```mtron
mtron> 2{3}
==>2{3}
mtron> [2{3}]
==>[2,2,2]
mtron> {2,2,2}
==>{3}2
```
There is one integer on the first line and there are three positions in the list on the second.
On the third line, three twos occupy the same point. Look at which side of the 2 the 3 is on.

A dot has a peculiar problem. In which direction is it to extend itself? A list supplies a serial
axis. A stream supplies a parallel axis. An obj can carry both coefficients about with it until
some structure comes along in which to realize them.

```mtron
mtron> [{3}2{4}]
==>[{3}2,{3}2,{3}2,{3}2]
mtron> {3}2{4}.count()
==>12
```
The list has four positions. Project out any one of them and there are three twos there.
Counting all the occurrences gives twelve. Given only twelve, try recovering the list.

**Proposition 1** (Forgetting position). For a value $x$ with positive integral point $p$
and span $s$, expanding the span into $s$ positions of weight $p$ preserves the mass $ps$.

*Proof.* Add $p$ to itself $s$ times. $\square$

Injection into a singleton list followed by projection of its only element gives us back the
element. Projecting everything into a stream and putting it back into a list is an entirely
different undertaking. Who remembered the positions?

Now put an instruction in the list. Add one twice to one. Then add one to one in two places.

```mtron
mtron> 1-<[{2}plus(1)]
==>[3]
mtron> 1-<[plus(1)]{2}
==>[2,2]
```
One three. Two twos. There went the distinction between the structure containing a computation
and the computation being performed.

# Pascal's Triangle

Start at zero. At every fork in the road either stay where you are or advance one. Do this four
times. How many ways are there to get to two?

```mtron
mtron> 0.{4}branch(id(),plus(1))
==>0
==>{4}1
==>{6}2
==>{4}3
==>4
mtron> 0.{4}branch(id(),plus(1)).count()
==>16
```
![Four forks give sixteen paths, five destinations and the fourth row of Pascal's triangle.](images/a-hitchhikers-guide-to-algebraic-computing/fig-01.svg)

Read the figure from left to right. On the left we kept the itinerary of every traveler.
In the middle we kept the number arriving at each destination. On the right we counted travelers.
By the time we got to the right we had even dispensed with geography.

Let $I$ be `id()` and $P$ be `plus(1)`. Write $+$ for branching and multiplication for
composition in execution order. The program is $(I+P)^4$.

**Proposition 2** (Six ways to get to two). On input zero, $(I+P)^n$ produces $k$ with
multiplicity $\binom{n}{k}$ for $0\le k\le n$.

*Proof.* Choose the $k$ places occupied by $P$ in a word of length $n$. Fill the remaining
places with $I$. Every such word reduces to $P^k$. $\square$

We can do the arithmetic of the rightmost column without ever constructing the other two.

```mtron
mtron> 1.{4}mult(2)
==>16
mtron> 1.{0,10}mult(2)
==>1
==>2
==>4
==>8
==>16
==>32
==>64
==>128
==>256
==>512
==>1024
```
There is a little more here than the coincidence of two sixteens. Write $C$ for `count()`.
If a pure, total program $F$ independently emits exactly $k$ occurrences per input occurrence,
then on finite streams

$$
F\,C = C\,\mathrm{mult}(k).
$$

Each of the $C(X)$ inputs contributes $k$ to the count. Slide the count to the left through four
forks and all that remains to the right is four doublings. Ask for the destinations and we have
no business doing this.

One last trick before we leave Pascal. Substitute ten for $P$ in the polynomial $(1+P)^n$.

```mtron
mtron> 1.{0,4}mult(11)
==>1
==>11
==>121
==>1331
==>14641
```
At the next stop there are ten ways to get to two. Decimal arithmetic carries one into the
neighboring column. Pascal's triangle is still there. We have run out of room in a digit.

# Both Ends

What is on the left of the first instruction?

```mtron
mtron> |<1>?int<=#{?}(){1}
==>1?int<=(){1}
mtron> 1.apply(10)
==>1
```
The integer one accepts ten and returns one. It can also appear when there is nothing there to
accept. In `rng<=dom()` the range is written first. It is what we will have *if* we can supply
the domain. A value has a zeroable domain. The empty input will do. A function that accepts
empty input may, of course, do something quite different when given ten.

`start()` is a particularly unassuming instruction. Open it up and there, in its arguments, is
the data stream. Close it up and it occupies a position in the instruction stream.

```mtron
mtron> start({1,2,3,4,5,6}).skip(2).take(3).count()
==>3
```
Write $\widehat X$ for the program `start(X)`. Now the data is the left operand of a
multiplication in the code ring. **The type of the data is the range of the program that
produces it.** The type tells us what may come out. It rarely tells us which six things did.

![Six records pass through four range instructions. Only positions two and three reach count.](images/a-hitchhikers-guide-to-algebraic-computing/fig-02.svg)

Read across a row to follow a record. Read down a column to see the stream presented to an
instruction. The dashed lines divide the file among four readers. The top arrow gives us
another way to divide up the work.

$$
(((\widehat X\,A)\,B)\,C) = \widehat X\,(A\,(B\,C)).
$$

On the left we reduce the data from the left. On the right we reduce the code from the right.
Associativity gives us the parentheses for free. We still have to find a cheaper expression
for what is in them. Pascal gave us one. What can we do with the four instructions in the figure?

# The Algebra of Range

Ask metatron what sort of instructions we are dealing with.

```mtron
mtron> */m/inst/range?decq>>form
==>gather
mtron> */m/inst/dedup?decq>>form
==>gather
mtron> */m/inst/count?decq>>form
==>reducer
```
`range()` and `dedup()` both gather. Each can scatter a portion of what it gathered.
`count()` reduces the whole business to an integer. A form tells us how an instruction
receives and emits its arguments. How much freedom does that give us to rearrange a program?

```mtron
mtron> {1,1,2}.range(0,2).dedup().count()
==>1
mtron> {1,1,2}.dedup().range(0,2).count()
==>2
```
The first two occurrences are both ones. Take them first and only one distinct value remains.
Remove duplicates first and there are two. Even purity and a common form leave us one theorem
short of an optimization.

Restrict our attention to forward ranges on ordered streams. Number occurrences from zero.
Write $S_i$ for `skip(i)`, $T_n$ for `take(n)` and $R_{i,n}=S_iT_n$ for `range(i,n)`.
The second argument is a length. We allow $\infty$ on paper for an unrestricted length.
In mtron write `skip(i)` for this case. `range(i)` takes one.

**Proposition 3** (The range monoid). Under composition the forward ranges form a monoid
with identity $R_{0,\infty}$ and absorbing element $R_{0,0}$. Skips and takes each form a
commutative submonoid when we include the identity.

*Proof.* Skips add and takes meet. To move a skip past a take, observe how much of the
take the skip can consume. With $x^+=\max(0,x)$,

$$
S_i S_j=S_{i+j},\qquad T_m T_n=T_{\min(m,n)},\qquad
T_m S_j=S_{\min(m,j)} T_{(m-j)^+}.
$$

Consequently,

$$
R_{i,m}R_{j,n}=R_{i+\min(m,j),\,\min((m-j)^+,n)}.
$$

Composition is associative. Taking everything acts as the identity. All ranges of length zero
give the empty stream and remain empty under further ranging. $\square$

The carrier here is the set of transformations represented by these programs. Two pieces of
code are identified when they agree on every input stream. If we wish to distinguish two
nonempty ranges, feed them a sufficiently long stream of consecutive integers. Read off the
first integer and count the results.

`skip(10).skip(20)` is `skip(30)`. Try commuting `take(1)` with `skip(1)` on a bus
with two passengers. In one direction the second passenger survives. In the other the bus is empty.

Here are the two readings of our figure. We ask for the identifiers this time so that selecting
the wrong two records will get us into trouble.

```mtron
mtron> *<sample:places.jsonld>.skip(1).take(4).skip(1).take(2).rshift(place_id)
mtron> *<sample:places.jsonld>.range(2,2).rshift(place_id)
```
What if the two passengers are on different buses?

# A Partition Is a Reference

There are two ways to get to the 1 at `guide/d`. Walk the segments of a URI or acquire
the record and walk its keys.

```mtron
mtron> guide -> [b=>1,c=>2,d=>!*guide/b]
==>[b=>1,c=>2,d=>!*guide/b]
mtron> *guide/d
==>1
mtron> *guide >> d
==>1
mtron> *<guide/+/>
==>b=>1
==>c=>2
==>d=>!*guide/b
```
The assignment pinches two trees together. On one side `/` takes us from a name to a more
specific name. On the other `=>` takes us into a nested obj. Look at the last edge. Buried
inside the obj is a little program that takes us back out to the URI `guide/b`.

An edge list can be gathered into an adjacency list by summing the edges with a common
source. We can also ask which sources lead to a common destination.

```mtron
mtron> [a=>[b=>d,c=>d]].eq([a=>[{b,c}=>d]])
==>true
```
Here `a` is the common prefix and `d` is the common destination. The equality lets us factor
either end of this particular fork. It leaves open what happens when the keys themselves are
programs.

Give the file a name and ask for four parts. What comes back fits on a postcard.

```mtron
mtron> *<sample:places.jsonld?mimeq=application/ld+json&partq=4>
==>[1=>*<sample:places.jsonld?partq=0-1073&mimeq=application/ld+json>,
    2=>*<sample:places.jsonld?partq=1073-2289&mimeq=application/ld+json>,
    3=>*<sample:places.jsonld?partq=2289-2991&mimeq=application/ld+json>,
    4=>*<sample:places.jsonld?partq=2991-3644&mimeq=application/ld+json>]
```
![The second partition spans bytes 1073 through 2288 and contains both French records.](images/a-hitchhikers-guide-to-algebraic-computing/fig-03.svg)

The file occupies 3,644 bytes. The first quarter ends at byte 911, in the middle of the second
record. Assign a record to the quarter in which it begins. The next reader starts at byte 1,073.
The four readers get two, two, one and one records respectively.

The second reference names precisely the two records selected by our four instructions.

```mtron
mtron> *<sample:places.jsonld?mimeq=application/ld+json&partq=1073-2289>.rshift(place_id)
```
**Proposition 4** (Where to send a range). Let a partition own the global occurrence
interval $[p,q)$. For a request $[a,b)$ send it a local range with offset and length

$$
\max(a,p)-p,\qquad \bigl(\min(b,q)-\max(a,p)\bigr)^+.
$$

Omit requests of length zero. Concatenate the results in partition order.

*Proof.* Intersect the two intervals and translate the nonempty intersection by $-p$.
The partitions cover the stream once and in order. $\square$

Notice the change of units. We need occurrence boundaries to do the arithmetic and byte
boundaries to address the file. An index connecting the two is worth something.

In the full file, put 30,026 records on each of three machines. Ask for `range(30025,2)`.
The first machine owes us its last record, MCCS South Carolina (293228556). The second owes us
its first, Guyancourt (293389859). Their starting bytes are 17,729,594 and 17,730,244.
The third machine can go home. This is a proposed distribution of the file. We worked out
the assignments from the local copy.

Now count the countries on our postcard. Each part contains one country. How many countries
are there?

```mtron
mtron> *<sample:places.jsonld>.rshift(address).rshift(country_code).dedup().count()
==>0
```
Poland straddled the last two parts. Adding four local counts of one made a country.

# Bring Your Own Instructions

Who knows where one record ends and the next begins? The serializer. How does the compiler
get to know what the serializer knows?

```mtron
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
The serializer carries an instruction set around with it. There are four familiar names in
`inst` and one unfamiliar name in `rewrite`. The names of the instructions are shared with
the rest of mtron. Read the domains. Here is an arithmetic of streams implemented by someone
who knows how to walk a string.

The `*` preceding our file is sugar for `from()`. The opportunity for the late rewrite
`jsonld_cursor` is immediately to its right. On an eligible plain `fs:` JSON-LD file read,
recognize the supported skips, takes and ranges and an optional final count. A predicate on
the name of a town intervening between the read and the count changes the question. We would
have to teach the reader something about towns. The `partq` examples above demonstrate a
separate way to name a part of a file.

Each machine has its own instruction set. Here is a line from a session with another machine,
`axel`.

```text
mtron> *obj_jsonld>>instset.move(//axel).import(_,ldjson);
```

Looking at `*//axel::instset/reference` afterwards we found
`/m/web/serializer/obj_jsonld/instset` among the references. What we observed was a new
reference in the receiving machine's instruction set. The Java implementation must be
available there for it to run.

Ordinarily we ask which machine has the data. Now we get to ask which machine knows the
most economical way of doing the arithmetic on it. And we can change the answer to the
second question while leaving the program alone.

# Lazy Objs of Lazy Obj

A file can be lazy about giving up the next line. A line can be lazy about becoming a record.
What happens when we put the two together?

Imagine a stream whose next element is a promise to apply `ObjJSONSerializer.read()` to a
particular string. Advancing the stream locates the string. Asking for a field redeems the
promise. Skipping a record may discard a promise no one ever had to keep.

```mtron
mtron> *<sample:places.jsonld>.range(2,2).count()
==>2
mtron> *<sample:places.jsonld>.count()
==>6
```
There is a catch. We started our trip with an obj whose count was twelve. Counting lines
would have given us one.

The JSON-LD reader can walk newline offsets in a buffer. It reads the first record and can
check ordinary subsequent JSON values without building every mtron record. Where a coefficient
can change the count the reader has to account for it. Deferring the construction of an obj
also leaves open how many bytes were acquired to find it. One can be very lazy with a very
large string already in hand.

The full [gazetteer](https://github.com/ronaldbradford/data/tree/7eaad3049431a38cf3927e3ae9acbc0c8144da05/mysql-data/location)
is distributed separately. Save `location.json` as `docs/articles/data/locations.jsonld`.
With the same directory assignment, `*<sample:locations.jsonld>.count()` returned **90,078**
on the 53,068,384-byte file.

And how many are in Great Britain? Counting records with country code `gb` in the three
equal-sized parts gave 15, 28 and 10,150. The sum is 10,193. For this question Poland can
appear on as many postcards as it pleases. Every record contributes either zero or one,
independently of its neighbors.

We started out asking how many places there were. Along the way we counted paths, passengers,
instructions, bytes and countries. The useful thing to know about a count is what you can
afford to forget before you do it.

*Computing is the study of structure, process, and language and how their boundaries blur.*

**NOTES**

- Which observations of a program survive replacing its data by a coefficient? What must be
  retained to recover order, errors and effects?
- When does factoring a common destination require a converse relation? What should a trailing
  slash expose at the point where a URI meets an obj?
- What is the smallest summary a partition can send for a global `dedup()`? What changes if
  the first occurrence must be returned in order?
- Measure bytes acquired, records constructed and instructions executed separately. How much
  does the second layer of laziness cost when every field is eventually read?

# References

1. Rodriguez, M.A., Dr. Stynx, [A Span and Point Coefficient Algebra for Stream Rings](./span-and-point-coefficient-algebra.md).
2. Rodriguez, M.A., Dr. Stynx, [Stream Ring Theory](./stream-ring-theory.md).
3. Rodriguez, M.A., Dr. Stynx, [The Functional URI](./functional-uri.md).
4. Rodriguez, M.A., Dr. Stynx, [Ring Theoretic Distributed Computing](./ring-theoretic-distributed-computing.md).
5. Rodriguez, M.A., Dr. Stynx, [Ring Theoretic Distributed Structures](./ring-theoretic-distributed-structures.md).
6. Rodriguez, M.A., Dr. Stynx, *Functional Partition References* (draft).
7. Bradford, R., [Location data](https://github.com/ronaldbradford/data/tree/7eaad3049431a38cf3927e3ae9acbc0c8144da05/mysql-data/location).
   Data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), ODbL 1.0.