---
name: The Functional URI
description: A uri is a polynomial over three dimensions, network, machine and data. Exposes a rich algebra in support of optimizations through the clever encoding of references. Sums factor, products travel, dots go back, and a read yields the referent.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

<!--
DRAFT, 2026-12-11. Every section is in article form, the Outlook and the Notation included. Each section's open
questions are kept in a GREEN FIELDS comment at its end, and the Outlook gathers them.

Witness blocks are ```mtron_pre: the docs compiler evaluates them and inserts what the machine prints (Marko, 2026-12-10).
A block reads what earlier blocks wrote, so the dataset is written first, in The Running Example. The fix session "Fix
the fURI algebra gaps found probing the article" (branch drstynx/furi-arithmetic) closed issues 1-9, so every block
shows what the machine prints today and no annotation waits on a fix.

Running theme: the solar system as a cluster (Marko, 2026-12-10). Not Santa Fe, not the TinkerPop modern graph.
-->

[legend]

[RFC 3986](https://www.rfc-editor.org/rfc/rfc3986) [[6]](#sec-references) specifies how to write a Uniform Resource
Identifier (URI) and how to resolve one URI against another. It says nothing about how to compute with one. The RFC
doesn't provide an arithmetic for adding two URIs, nor a means by which the path of a URI can be factored. Neither is it
apparent how a family of addresses can be losslessly compressed into a single address. The URI specification, as it
stands, renders the URI inert, waiting for something to resolve it. The **functional URI** (fURI) extends the URI with
new structural components as well as a multi-theory algebra aimed at their construction, manipulation, and use in
deductive processes. This article explores preliminary realizations of the entailments of the fURI and its axioms.

```mtron_pre
*uri?decq>>theory/+.-<[tid(),>>+]
```

# The Running Example

The planets are places, each referred to by name (`//mercury` … `//neptune`). Each planet names its own
moons, so a moon is a hop from its planet (`//mars//phobos`, `//jupiter//io`). Earth names its three Deep Space Network
complexes (`//earth//{goldstone,madrid,canberra}`), built about 120° apart so that Earth's turn hands a spacecraft from
one
to the next. Spacecraft and landers are machines at a place, and instruments are their children:
`//jupiter::juno::jiram::`
(Juno's infrared mapper), `//mars::perseverance::supercam::`, and a lander on each Galilean moon (`//io::lander::arm::`).
An archive machine holds names and history: `::archive::/astronomers/galileo`.

| body     | primary | mean radius (km) | sidereal period (days) | distance from primary (10⁶ km) |
|----------|---------|-----------------:|-----------------------:|-------------------------------:|
| Mercury  | Sun     |             2440 |                 87.969 |                           57.9 |
| Venus    | Sun     |             6052 |                224.701 |                          108.2 |
| Earth    | Sun     |             6371 |                365.256 |                          149.6 |
| Mars     | Sun     |             3390 |                686.980 |                          228.0 |
| Jupiter  | Sun     |            69911 |               4332.589 |                          778.5 |
| Saturn   | Sun     |            58232 |              10755.699 |                         1432.0 |
| Uranus   | Sun     |            25362 |              30685.400 |                         2867.0 |
| Neptune  | Sun     |            24622 |              60189.018 |                         4515.0 |
| Moon     | Earth   |             1737 |                 27.322 |                          0.384 |
| Phobos   | Mars    |               11 |                  0.319 |                         0.0094 |
| Deimos   | Mars    |                6 |                  1.262 |                         0.0235 |
| Io       | Jupiter |             1822 |                  1.769 |                          0.422 |
| Europa   | Jupiter |             1561 |                  3.551 |                          0.671 |
| Ganymede | Jupiter |             2631 |                  7.155 |                          1.070 |
| Callisto | Jupiter |             2410 |                 16.689 |                          1.883 |

The planets' numbers are NASA's [[15]](#sec-references), and the moons' are NASA's and
JPL's [[15, 16]](#sec-references).

**The ratios.** Io, Europa and Ganymede are locked in the Laplace resonance: while Ganymede orbits once, Europa orbits
twice and Io four times (NASA's periods are in the ratio 1 : 2.007 : 4.044). Fifteen Earth years are close to eight
Mars years. One-way light time to Mars runs from about 3 to 22 minutes, which is what a `//` hop to Mars costs.

**The dataset**, written once here and read by the blocks below:

```mtron_pre
[NO_OUTPUT] bodies -> [earth=>[radius=>6371,period=>365.256,moons=>[moon=>[radius=>1737,period=>27.322]]],  /
            mars=>[radius=>3390,period=>686.98,moons=>[phobos=>[radius=>11,period=>0.319],deimos=>[radius=>6,period=>1.262]]],  /
            jupiter=>[radius=>69911,period=>4332.589,moons=>[io=>[radius=>1822,period=>1.769],europa=>[radius=>1561,period=>3.551],  /
                      ganymede=>[radius=>2631,period=>7.155],callisto=>[radius=>2410,period=>16.689]]]]
resonance -> [io=>{europa},europa=>{io,ganymede},ganymede=>{europa}]
[HIDDEN] import(/m/db/tble)
[HIDDEN] tblespace::[pattern => solar:#,host => <sqlite:/tmp/mtron-functional-uri.db>,driver => <org.sqlite.JDBC>,route => [solar: => <>]]@~::mem/space/solar
[HIDDEN] lite -> *~::mem/space/solar
[HIDDEN] *lite.sql("DROP TABLE IF EXISTS bodies; CREATE TABLE bodies (body TEXT PRIMARY KEY, orbits TEXT, radius INT, period REAL, distance REAL); INSERT INTO bodies VALUES ('mercury','sun',2440,87.969,57.9),('venus','sun',6052,224.701,108.2),('earth','sun',6371,365.256,149.6),('mars','sun',3390,686.980,228.0),('jupiter','sun',69911,4332.589,778.5),('saturn','sun',58232,10755.699,1432.0),('uranus','sun',25362,30685.400,2867.0),('neptune','sun',24622,60189.018,4515.0),('moon','earth',1737,27.322,0.384),('phobos','mars',11,0.319,0.0094),('deimos','mars',6,1.262,0.0235),('io','jupiter',1822,1.769,0.422),('europa','jupiter',1561,3.551,0.671),('ganymede','jupiter',2631,7.155,1.070),('callisto','jupiter',2410,16.689,1.883); SELECT 1")
```

> **Side note.** The planets also live in an SQLite database the page mounts at the namespace prefix `solar:` and calls
> `lite`.
> [The Read Evaluates](#sec-the-read-evaluates) ends by writing and reading the bodies from SQL and from mtron alike: one
> table, two languages, as a read runs on whatever space owns its address.

# Introduction

**Referential compression.** A functional URI (fURI) is a polynomial over three
dimensions: the network, written `//`, which names places; the machine, written `::`, which names the machines a place
runs; and the data, written `/`, which names addresses in a machine's spaces. Its sum is a branch, its product an
extension, its coefficients count, and its dots step back. A fURI can be computed with prior to its referent being
accessed.

```mtron_pre
[NO_PROMPT] [== sums factor ==]
</bodies/jupiter/moons/io> + </bodies/jupiter/moons/europa>
[NO_PROMPT] [== products travel ==]
<//jupiter/moons/io> * <//juno>
[NO_PROMPT] [== dots go back, and cross ==]
<//io::lander::/quakes//.//..//europa>
[NO_PROMPT] [== the walk comes back ==]
*<resonance/{io:A,ganymede:A}>
```

The first three lines compute with addresses alone. The sum of two moons' addresses is one address, its shared path
factored around a branch. The product of an address and a place puts the hop to Juno in the location, and the data stays
where it was. The third line steps back from Io and goes on to Europa, keeping the lander and the reading. Only the last
line reads, and a tag used twice joins two walks: Europa is the one moon in resonance with both Io and Ganymede.

Why compute with a reference at all? Because a read is linear. Writing $\ast$ for the read, a reference
$P = \sum_u c_u\,u$ resolves term by term:

$$
\begin{equation*}
\ast P = \sum_u c_u \ast u .
\end{equation*}
$$

Every identity applied to $P$ before the read is work the read never does, and the answer does not change. References
projected onto a corpus interfere. Where their coefficients add, one lookup is counted twice: constructive interference.
Where they cancel, the lookup never happens: destructive interference. A pattern that meets another pattern refines the
taxonomy both name before any space is asked, and a corpus that repeats lets a read fold to a single period. That is why
periodicity and frequency belong in an article about addresses. References become objects of computation, and the search
space shrinks before the search begins.

**Referential routing.** A reference is also a route through a cluster. Figure 1 follows
`*<//jupiter::juno::/flybys/1/target/discoverer>`. Its host docks at the place Jupiter and its machine part at the
spacecraft Juno. Its data docks at the record of a flyby and then at the record's `target` field, which holds a
reference, `!*`, to the moon the flyby visited. The walk continues there, into Io's record and its `discoverer` field,
which holds a reference into another machine, an archive, where the walk ends at a string. Each part of the address
locks into its own site, the way a folded protein's residues lock into theirs.

```tikzd fig=fig-00 alt="One address docking into a cluster: its host at the place //jupiter, its machine part at ::juno::, its data at a flyby's record and its target field, then, through two !* references, at Io's record and an archive machine's str." width="100%"
% one address docking into a cluster (Marko, 2026-12-10: "a single uri matching to a host, then to a machine, then to a
% rec, then to a field in the rec, then with a !* a jump to another rec and then with another !* a jump to another machine
% and a single str::T ... like molecules locking into their spot"). The address *<//jupiter::juno::/flybys/1/target/
% discoverer> is cut into cells, each latched (a light red, #d65c5c, legible in either ink) on to its site: the place,
% the machine, the flyby's record, its target field. The dashed arrows are the !* references the walk follows inside
% the cluster: into Io's record, whose discoverer field it reads, and from there into the archive machine's str.
% Cells and sites keep the address's left-to-right order, so no two latches cross. Sized (Marko, 2026-12-11) to about
% 90% of the article column: the page zooms every figure by 0.75, so about 1150 px natural shows about 864 of 960 px,
% and the text is a size up from the first draft's
\begin{equation*}
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[scale=0.758, transform shape,
        box/.style={draw, rounded corners=3pt, thick},
        mbox/.style={draw, rounded corners=3pt},
        rbox/.style={draw, rounded corners=2pt},
        head/.style={font=\footnotesize\ttfamily, anchor=north west},
        fld/.style={font=\footnotesize\ttfamily, anchor=west, inner sep=1.5pt},
        cell/.style={draw, font=\normalsize\ttfamily, inner sep=3pt, minimum height=6.5mm, minimum width=2.3cm, anchor=west},
        role/.style={font=\footnotesize, align=center, anchor=north},
        latch/.style={thick, ->, >=stealth, color=lanecolor},
        bridge/.style={thick, ->, >=stealth, dashed, color=lanecolor}
    ]
        % the place and what it runs
        \draw[box] (0, 2.7) rectangle (18.6, 8.8);
        \node[font=\normalsize\ttfamily, anchor=north west] at (0.1, 8.75) {//jupiter};
        \node[font=\footnotesize, anchor=north east] at (18.5, 8.72) {a place, the machines it runs, and their spaces};
        % the machine ::juno:: and two records in its space
        \draw[mbox] (2.2, 3.1) rectangle (13.6, 8.0);
        \node[head] at (2.3, 7.95) {::juno::};
        \draw[rbox] (2.6, 3.6) rectangle (7.7, 7.3);
        \node[head] at (2.7, 7.25) {/flybys/1};
        \node[fld] at (2.8, 6.5) {moon $\Rightarrow$ 'Io'};
        \node[fld] (target) at (2.8, 5.7) {target $\Rightarrow$ !*<::juno::/moons/io>};
        \draw[rbox] (8.1, 3.6) rectangle (13.3, 7.3);
        \node[head] at (8.2, 7.25) {/moons/io};
        \node[fld] at (8.3, 6.6) {name $\Rightarrow$ 'Io'};
        \node[fld] at (8.3, 6.0) {radius $\Rightarrow$ 1822};
        \node[fld] (disc) at (8.3, 5.4) {discoverer $\Rightarrow$ !*};
        \node[fld] (discref) at (8.3, 4.85) {<::archive::/astronomers/galileo>};
        % the machine ::archive:: and a str
        \draw[mbox] (14.0, 3.1) rectangle (18.3, 8.0);
        \node[head] at (14.1, 7.95) {::archive::};
        \draw[rbox] (14.3, 4.2) rectangle (18.0, 6.2);
        \node[head] at (14.4, 6.15) {/astronomers/galileo};
        \node[fld] (galileo) at (14.5, 5.1) {'Galileo Galilei'};
        \node[font=\footnotesize, anchor=south east] at (17.95, 4.25) {str::T};
        % the !* references: jumps the walk takes inside the cluster
        \draw[bridge] (target.east) to[out=0, in=180] (8.1, 6.85);
        \draw[bridge] (discref.east) to[out=0, in=180] (14.3, 5.1);
        % the address, part by part, and its value
        \draw[box] (-0.2, 0.05) rectangle (18.6, 2.25);
        \node[font=\footnotesize\ttfamily, anchor=south west] at (-0.1, 0.1) {*<//jupiter::juno::/flybys/1/target/discoverer>};
        \node[font=\footnotesize, anchor=south east] at (18.5, 0.12) {one address, docking part by part, and the value it reads};
        \node[cell] (c1) at (0.0, 1.62) {//jupiter};
        \node[cell] (c2) at (c1.east) {::juno::};
        \node[cell] (c3) at (c2.east) {/flybys/1};
        \node[cell] (c4) at (c3.east) {/target};
        \node[cell] (c5) at (c4.east) {/discoverer};
        \node[font=\normalsize, anchor=west] (to) at ([xshift=4pt]c5.east) {$\Rightarrow$};
        \node[cell, minimum width=0pt] (v) at ([xshift=4pt]to.east) {'Galileo Galilei'};
        \node[role] at (c1.south) {place};
        \node[role] at (c2.south) {machine};
        \node[role] at (c3.south) {record};
        \node[role] at (c4.south) {field, a !*};
        \node[role] at (c5.south) {field, a !*};
        \node[role] at (v.south) {str::T};
        % each part latches on to its site
        \draw[latch] (c1.north) -- (c1.north |- 0, 2.7);
        \draw[latch] (c2.north) -- (c2.north |- 0, 3.1);
        \draw[latch] (c3.north) -- (c3.north |- 0, 3.6);
        \draw[latch] (c4.north) to[out=90, in=-90] (6.6, 5.42);
        \draw[latch] (c5.north) to[out=90, in=-90] (9.8, 4.6);
    \end{tikzpicture}
\end{equation*}
```

The same walk runs in one process, with the two machines pushed beside each other. On a cluster it begins with the hop
to `//jupiter`.

```mtron_pre
push(~::juno::)
move()
push(~::archive::)
move()
<::juno::/flybys/1> -> [moon=>'Io',target=>!*<::juno::/moons/io>]
<::juno::/moons/io> -> [name=>'Io',radius=>1822,discoverer=>!*<::archive::/astronomers/galileo>]
<::archive::/astronomers/galileo> -> 'Galileo Galilei'
[NO_PROMPT] [== one !* jump ==]
*<::juno::/flybys/1/target/radius>
[NO_PROMPT] [== two !* jumps, across machines ==]
*<::juno::/flybys/1/target/discoverer>
```

One address reaches from a 2023 flyby back to 1610.

**The life of an address.** The rest of the article follows an address from before its read to after it. Before the
read, it is a term of a ring. [Anatomy of an Address](#sec-anatomy-of-an-address) sets RFC 3986's URI beside the fURI,
part for part. [Sums Factor, Products Extend](#sec-sums-factor-products-extend) develops the arithmetic: factoring and
quotients, patterns that spans and the converse generate, masks that act segment by segment, and the waves that points
and spans make. Across places, the address is a pair. [Location and Data](#sec-location-and-data) shows that location
and data commute, so the uri ring is a tensor product, and [Here, Back, and the
Crossroads](#sec-here-back-and-the-crossroads) gives the three dimensions one algebra of steps back and a way to switch
between them. A sum of routes is a topology, and its factorization a plan ([Topologies are
Polynomials](#sec-topologies-are-polynomials)). At the read, the polynomial is evaluated where its terms live ([The Read
Evaluates](#sec-the-read-evaluates)), and the arithmetic done beforehand pays off ([Search Before You
Read](#sec-search-before-you-read)). After the read, the walk comes back as data ([The Walk Comes
Back](#sec-the-walk-comes-back)), and an [Outlook](#sec-outlook) closes on schemes as types.

# Anatomy of an Address

RFC 3986 cuts a URI into five parts [[6]](#sec-references): a scheme, an authority, a path, a query and a fragment
([§3](https://www.rfc-editor.org/rfc/rfc3986#section-3)). The authority names one host, with an optional port and an
optional userinfo. The path, with the query, identifies a resource within the scope of that scheme and authority, one
segment at a time. Figure 2 cuts a URL from the running example that way and sets a fURI beneath it, part for part. The
fURI keeps the scheme and the query. Its authority grows a hierarchy, its path becomes a polynomial, and the fragment
has no counterpart.

```tikzd fig=fig-02 alt="Two anatomies, part for part. Above, the URL https://juno@jpl.example.org:8443/missions/juno/flybys?moon=io&sort=newest#latest cut into RFC 3986's scheme, authority (userinfo, host, port), path, query and fragment. Below, the fURI ws://jupiter.local:8555::juno::jiram:://io::lander::/quakes/{north,south}[real]{2}?hop=0 cut into its scheme, location (two stops, each a host with a machine part), data, poly, point and query. Arrows show the scheme and query kept, the authority growing a hierarchy, and the path becoming a polynomial; the fragment has none." width="100%"
% two anatomies, part for part (Marko: "URI as it is and then fURI extension graphically side-by-side"). Above, an RFC
% 3986 URL from the running example cut as RFC 3986 section 3 cuts it, the way Wikipedia's figure does: userinfo, host
% and port over the authority, and scheme, authority, path, query and fragment under the string. Below, a fURI cut the
% same way: its scheme, location, data, poly, point and query over the string, the parts of each stop under it, and the
% stops under those. The accent arrows (a light red, #d65c5c, legible in either ink) say what each RFC part becomes: the
% scheme and the query are kept (an unannotated arrow), the authority grows into a location, a word of stops, and the path into data, a
% polynomial. The fragment has none. The strings are monospace, so every cell is as wide as its text and the cells
% chain end to end into one unbroken address
\begin{equation*}
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[scale=0.98, transform shape,
        str/.style={font=\footnotesize\ttfamily, inner sep=0pt, outer sep=0pt, text height=1.6ex, text depth=0.45ex,
            anchor=base west},
        lbl/.style={font=\scriptsize, inner sep=1.5pt},
        title/.style={font=\footnotesize, anchor=base east},
        conn/.style={thick, ->, >=stealth, color=lanecolor, shorten >=1pt, shorten <=1pt},
        note/.style={font=\scriptsize, text=lanecolor, inner sep=2pt}
    ]
        % RFC 3986: https://juno@jpl.example.org:8443/missions/juno/flybys?moon=io&sort=newest#latest
        \node[title] at (-0.3, 4.3) {RFC 3986};
        \node[str] (r1) at (0, 4.3) {https};
        \node[str] (r2) at (r1.base east) {://};
        \node[str] (r3) at (r2.base east) {juno};
        \node[str] (r4) at (r3.base east) {@};
        \node[str] (r5) at (r4.base east) {jpl.example.org};
        \node[str] (r6) at (r5.base east) {:};
        \node[str] (r7) at (r6.base east) {8443};
        \node[str] (r8) at (r7.base east) {/missions/juno/flybys};
        \node[str] (r9) at (r8.base east) {?};
        \node[str] (r10) at (r9.base east) {moon=io\&sort=newest};
        \node[str] (r11) at (r10.base east) {\#};
        \node[str] (r12) at (r11.base east) {latest};
        % the authority's parts
        \draw ([xshift=1.2pt, yshift=1pt]r3.north west) -- ++(0, 3pt) -| node[pos=.25, above, lbl] {userinfo} ([xshift=-1.2pt, yshift=1pt]r3.north east);
        \draw ([xshift=1.2pt, yshift=1pt]r5.north west) -- ++(0, 3pt) -| node[pos=.25, above, lbl] {host} ([xshift=-1.2pt, yshift=1pt]r5.north east);
        \draw ([xshift=1.2pt, yshift=1pt]r7.north west) -- ++(0, 3pt) -| node[pos=.25, above, lbl] {port} ([xshift=-1.2pt, yshift=1pt]r7.north east);
        % the five parts
        \draw ([xshift=1.2pt, yshift=-1pt]r1.south west) -- ++(0, -3pt) -| node[pos=.25, below, lbl] (Lscheme) {scheme} ([xshift=-1.2pt, yshift=-1pt]r1.south east);
        \draw ([xshift=1.2pt, yshift=-1pt]r3.south west) -- ++(0, -3pt) -| node[pos=.25, below, lbl] (Lauth) {authority} ([xshift=-1.2pt, yshift=-1pt]r7.south east);
        \draw ([xshift=1.2pt, yshift=-1pt]r8.south west) -- ++(0, -3pt) -| node[pos=.25, below, lbl] (Lpath) {path} ([xshift=-1.2pt, yshift=-1pt]r8.south east);
        \draw ([xshift=1.2pt, yshift=-1pt]r10.south west) -- ++(0, -3pt) -| node[pos=.25, below, lbl] (Lquery) {query} ([xshift=-1.2pt, yshift=-1pt]r10.south east);
        \draw ([xshift=1.2pt, yshift=-1pt]r12.south west) -- ++(0, -3pt) -| node[pos=.25, below, lbl] (Lfrag) {fragment} ([xshift=-1.2pt, yshift=-1pt]r12.south east);
        % fURI: ws://jupiter.local:8555::juno::jiram:://io::lander::/quakes/{north,south}[real]{2}?hop=0
        \node[title] at (-0.3, 1.9) {fURI};
        \node[str] (f1) at (0, 1.9) {ws};
        \node[str] (f2) at (f1.base east) {://};
        \node[str] (f3) at (f2.base east) {jupiter.local};
        \node[str] (f4) at (f3.base east) {:};
        \node[str] (f5) at (f4.base east) {8555};
        \node[str] (f6) at (f5.base east) {::juno::jiram::};
        \node[str] (f7) at (f6.base east) {//};
        \node[str] (f8) at (f7.base east) {io};
        \node[str] (f9) at (f8.base east) {::lander::};
        \node[str] (f10) at (f9.base east) {/quakes/};
        \node[str] (f11) at (f10.base east) {\char123north,south\char125};
        \node[str] (f12) at (f11.base east) {[real]};
        \node[str] (f13) at (f12.base east) {\char123 2\char125};
        \node[str] (f14) at (f13.base east) {?};
        \node[str] (f15) at (f14.base east) {hop=0};
        % the fURI's parts: the tuple of the Definition, less its span
        \draw ([xshift=1.2pt, yshift=1pt]f1.north west) -- ++(0, 3pt) -| node[pos=.25, above, lbl] (Uscheme) {scheme} ([xshift=-1.2pt, yshift=1pt]f1.north east);
        \draw ([xshift=1.2pt, yshift=1pt]f3.north west) -- ++(0, 3pt) -| node[pos=.25, above, lbl] (Uloc) {location} ([xshift=-1.2pt, yshift=1pt]f9.north east);
        \draw ([xshift=1.2pt, yshift=1pt]f10.north west) -- ++(0, 3pt) -| node[pos=.25, above, lbl] (Udata) {data} ([xshift=-1.2pt, yshift=1pt]f11.north east);
        \draw ([xshift=1.2pt, yshift=1pt]f12.north west) -- ++(0, 3pt) -| node[pos=.25, above, lbl] {poly} ([xshift=-1.2pt, yshift=1pt]f12.north east);
        \draw ([xshift=1.2pt, yshift=1pt]f13.north west) -- ++(0, 3pt) -| node[pos=.25, above, lbl] {point} ([xshift=-1.2pt, yshift=1pt]f13.north east);
        \draw ([xshift=1.2pt, yshift=1pt]f15.north west) -- ++(0, 3pt) -| node[pos=.25, above, lbl] (Uquery) {query} ([xshift=-1.2pt, yshift=1pt]f15.north east);
        % each stop's parts, and the branch
        \draw ([xshift=1.2pt, yshift=-1pt]f3.south west) -- ++(0, -3pt) -| node[pos=.25, below, lbl] {host} ([xshift=-1.2pt, yshift=-1pt]f3.south east);
        \draw ([xshift=1.2pt, yshift=-1pt]f5.south west) -- ++(0, -3pt) -| node[pos=.25, below, lbl] {port} ([xshift=-1.2pt, yshift=-1pt]f5.south east);
        \draw ([xshift=1.2pt, yshift=-1pt]f6.south west) -- ++(0, -3pt) -| node[pos=.25, below, lbl] {machine} ([xshift=-1.2pt, yshift=-1pt]f6.south east);
        \draw ([xshift=1.2pt, yshift=-1pt]f8.south west) -- ++(0, -3pt) -| node[pos=.25, below, lbl] {host} ([xshift=-1.2pt, yshift=-1pt]f8.south east);
        \draw ([xshift=1.2pt, yshift=-1pt]f9.south west) -- ++(0, -3pt) -| node[pos=.25, below, lbl] {machine} ([xshift=-1.2pt, yshift=-1pt]f9.south east);
        \draw ([xshift=1.2pt, yshift=-1pt]f11.south west) -- ++(0, -3pt) -| node[pos=.25, below, lbl] {branch} ([xshift=-1.2pt, yshift=-1pt]f11.south east);
        % the stops
        \draw ([xshift=1.2pt, yshift=-15pt]f3.south west) -- ++(0, -3pt) -| node[pos=.25, below, lbl] {stop 1} ([xshift=-1.2pt, yshift=-15pt]f6.south east);
        \draw ([xshift=1.2pt, yshift=-15pt]f7.south west) -- ++(0, -3pt) -| node[pos=.25, below, lbl] {stop 2} ([xshift=-1.2pt, yshift=-15pt]f9.south east);
        % what each RFC part becomes
        \draw[conn] (Lscheme.south) -- (Uscheme.north);
        \draw[conn] (Lauth.south) -- node[note, right, pos=.5] {grows a hierarchy} (Uloc.north);
        \draw[conn] (Lpath.south) -- node[note, right, pos=.5] {becomes a polynomial} (Udata.north);
        \draw[conn] (Lquery.south) -- (Uquery.north);
        \node[note, anchor=west] at (Lfrag.east) {none};
    \end{tikzpicture}
\end{equation*}
```

**The authority grows a hierarchy.** A fURI's authority is its **location**, a word of stops. A stop is a host with an
optional port, followed by an optional **machine part**: the labels of the machines the host runs, each label a child of
the one before it. `::juno::jiram::` names Juno's infrared mapper, a machine the spacecraft runs, the way
`jpl.example.org` names a host that `example.org` delegates. A machine is a sub-authority, delegated one level at a
time. Stops chain with `//`, so `//jupiter.local:8555::juno::jiram:://io::lander::` dials Jupiter, enters the mapper,
and from there dials the lander on Io. The order of the stops matters, because a hop belongs to the machine that dials
it.

**The path becomes data.** Past the location every character is data, and data is a sum of paths. A brace is a branch,
so `{north,south}` names both readings at once. `+` matches one segment and `#` any number of them, as in MQTT topic
filters, and a `#` may only end the data. `.` is here and `..` is one step back. RFC 3986 has these two dot-segments
too, but its resolution removes them ([§5.2.4](https://www.rfc-editor.org/rfc/rfc3986#section-5.2.4)); in a fURI they
are steps of an algebra ([Here, Back, and the Crossroads](#sec-here-back-and-the-crossroads)). A tag such as `io:A`
binds the segment it matches.

**Coefficients and a type.** After the data come a poly and a point, and a span can lead the fURI. The poly, in
brackets, is a list of types: `[real]` types the values the address names. The point counts how many at each address
and the span how many in a row. Both are coefficients, and the rest of this article computes with them.

**What has no counterpart.** RFC 3986's userinfo and fragment. In mtron `@` binds a value to its address (`5@a` is the
int 5 at `a`), and `#` is a wildcard, so a fURI has no fragment: after a query, a `#` is part of the query's value.

::: **Definition 1** (fURI). A fURI is a tuple $u = (s, \sigma, \lambda, \delta, \pi, p, q)$ of

- a scheme $\sigma$, or none;
- a location $\lambda = h_1 h_2 \cdots h_n$, a word of stops. A stop $h = \texttt{//}\,\eta\,\mu$ is a host $\eta$, with
  an optional port, followed by a machine part $\mu = \texttt{::}\ell_1\texttt{::}\cdots\texttt{::}\ell_k\texttt{::}$
  with $k \ge 0$. The first stop may be a machine part alone, a machine at the place where the address is read;
- data $\delta \in \mathcal C\langle\Sigma\rangle$, a polynomial over the segments $\Sigma$;
- a poly $\pi$, a list of types;
- a span $s$ and a point $p$, coefficients in $\mathcal C$;
- a query $q$, a finite map from keys to values.
  :::

Figure 3 sets the two grammars side by side as syntax diagrams.

```tikzd fig=fig-03 alt="Syntax diagrams. RFC 3986: a URI is a scheme, a colon, an optional // and authority, any number of / segments, an optional ? query and an optional # fragment, and an authority is an optional userinfo @, a host and an optional : port. fURI: an optional span, an optional scheme and colon, a location, data, an optional poly, an optional point and an optional ? query. A location is an optional machine part and any number of stops, each // host, an optional : port and an optional machine part. A machine part is :: followed by labels each closed by ::. Data is an optional / and segments separated by /. A segment is a name with an optional tag, +, #, ., .., or a brace of data separated by commas."
% the two grammars as syntax diagrams (Marko asked for a grammar diagram beside the anatomies). Above, RFC 3986's URI,
% simplified from its Appendix A: the path is inlined as its segments, and the authority is its own rule. Below a rule
% in the site's red (var(--red), #970207, Marko 2026-12-11), the fURI's: the span, scheme, location, data, poly, point
% and query of the Definition, the location as an optional machine part and then any number of stops, a machine part
% as labels each closed by ::, the data as segments that only a # may end (Marko, 2026-12-11: "an end character only
% (save a trailing / is allowed and ?query parameters)"), and a segment as a name (with an optional tag), a wildcard +,
% a dot or a brace of data. A rounded box is written as is and a square box is a rule, and the text inside both is the
% site's red; no italics anywhere (Marko: they do not render well). A track below a run skips it and a track above
% repeats it. The renderer loads no tikz library, so the skips and repeats are polylines with rounded corners,
% anchored on the boxes they pass
\begin{equation*}
    \definecolor{sitered}{HTML}{970207}%
    \begin{tikzpicture}[
        term/.style={draw, rounded corners=2.2mm, font=\scriptsize\ttfamily, text=sitered, minimum height=4.4mm,
            minimum width=4.4mm, inner xsep=2.5pt, inner ysep=0pt, anchor=west},
        nont/.style={draw, font=\scriptsize, text=sitered, minimum height=4.4mm, inner xsep=3.5pt, inner ysep=0pt,
            anchor=west},
        rail/.style={line width=0.5pt},
        rname/.style={font=\scriptsize, anchor=base west, inner sep=0pt},
        hint/.style={font=\scriptsize, anchor=west, inner sep=1pt}
    ]
        % a skip below the run #1..#2, at depth #3 (cm); a skip above it; a repeat above it, flowing back
        \def\opt#1#2#3{\draw[rail, rounded corners=3pt] ([xshift=-.5cm]#1.west) -- ([xshift=-.3cm]#1.west)
            -- ++(0,-#3) -| ([xshift=.3cm]#2.east) -- ([xshift=.5cm]#2.east);}
        \def\optup#1#2#3{\draw[rail, rounded corners=3pt] ([xshift=-.5cm]#1.west) -- ([xshift=-.3cm]#1.west)
            -- ++(0,#3) -| ([xshift=.3cm]#2.east) -- ([xshift=.5cm]#2.east);}
        \def\rep#1#2#3{\draw[rail, rounded corners=3pt] ([xshift=.3cm]#2.east) -- ([xshift=.5cm]#2.east)
            -- ++(0,#3) -| ([xshift=-.5cm]#1.west) -- ([xshift=-.3cm]#1.west);
            \draw[rail, ->, >=stealth] ([xshift=.12cm, yshift=#3cm]#1.center) -- ([xshift=-.12cm, yshift=#3cm]#1.center);}
        % the two bars that open and close a rule
        \def\bars#1{\draw[rail] ([yshift=-.13cm]#1) -- ([yshift=.13cm]#1);
            \draw[rail] ([xshift=.07cm, yshift=-.13cm]#1) -- ([xshift=.07cm, yshift=.13cm]#1);}
        %
        % RFC 3986: URI = scheme ":" [ "//" authority ] *( "/" segment ) [ "?" query ] [ "#" fragment ]
        \node[rname] at (0, .62) {URI (RFC 3986)};
        \coordinate (aB) at (0, 0);
        \coordinate (aS) at (.07, 0);
        \node[nont] (a1) at (.37, 0) {scheme};
        \node[term] (a2) at ([xshift=.3cm]a1.east) {:};
        \node[term] (a3) at ([xshift=.7cm]a2.east) {//};
        \node[nont] (a4) at ([xshift=.3cm]a3.east) {authority};
        \node[term] (a5) at ([xshift=.9cm]a4.east) {/};
        \node[nont] (a6) at ([xshift=.3cm]a5.east) {segment};
        \node[term] (a7) at ([xshift=.9cm]a6.east) {?};
        \node[nont] (a8) at ([xshift=.3cm]a7.east) {query};
        \node[term] (a9) at ([xshift=.9cm]a8.east) {\#};
        \node[nont] (a10) at ([xshift=.3cm]a9.east) {fragment};
        \coordinate (aE) at ([xshift=.7cm]a10.east);
        \draw[rail] (aS) -- (a1.west) (a1.east) -- (a2.west) (a2.east) -- (a3.west) (a3.east) -- (a4.west)
            (a4.east) -- (a5.west) (a5.east) -- (a6.west) (a6.east) -- (a7.west) (a7.east) -- (a8.west)
            (a8.east) -- (a9.west) (a9.east) -- (a10.west) (a10.east) -- (aE);
        \opt{a3}{a4}{.5} \opt{a5}{a6}{.5} \rep{a5}{a6}{.5} \opt{a7}{a8}{.5} \opt{a9}{a10}{.5}
        \bars{aB} \bars{aE}
        %
        % RFC 3986: authority = [ userinfo "@" ] host [ ":" port ]
        \node[rname] at (0, -.88) {authority (RFC 3986)};
        \coordinate (bB) at (0, -1.5);
        \coordinate (bS) at (.07, -1.5);
        \node[nont] (b1) at (.67, -1.5) {userinfo};
        \node[term] (b2) at ([xshift=.3cm]b1.east) {@};
        \node[nont] (b3) at ([xshift=.7cm]b2.east) {host};
        \node[term] (b4) at ([xshift=.7cm]b3.east) {:};
        \node[nont] (b5) at ([xshift=.3cm]b4.east) {port};
        \coordinate (bE) at ([xshift=.7cm]b5.east);
        \draw[rail] (bS) -- (b1.west) (b1.east) -- (b2.west) (b2.east) -- (b3.west) (b3.east) -- (b4.west)
            (b4.east) -- (b5.west) (b5.east) -- (bE);
        \opt{b1}{b2}{.5} \opt{b4}{b5}{.5}
        \bars{bB} \bars{bE}
        % how to read a diagram
        \node[term, minimum width=7mm] (k1) at (8.2, -1.2) {:};
        \node[hint] at ([xshift=.15cm]k1.east) {written as is};
        \node[nont, minimum width=7mm] (k2) at (8.2, -1.75) {rule};
        \node[hint] at ([xshift=.15cm]k2.east) {a rule};
        \node[hint, anchor=west] at (8.15, -2.25) {a track below skips, a track above repeats};
        %
        % fURI = [ {span} ] [ scheme ":" ] location [ data ] [ [poly] ] [ {point} ] [ "?" query ]
        \node[rname] at (0, -3.0) {fURI};
        \coordinate (cB) at (0, -3.62);
        \coordinate (cS) at (.07, -3.62);
        \node[term] (c1) at (.62, -3.62) {\char123{\rmfamily span}\char125};
        \node[nont] (c2) at ([xshift=.9cm]c1.east) {scheme};
        \node[term] (c3) at ([xshift=.3cm]c2.east) {:};
        \node[nont] (c4) at ([xshift=.7cm]c3.east) {location};
        \node[nont] (c5) at ([xshift=.7cm]c4.east) {data};
        \node[term] (c6) at ([xshift=.9cm]c5.east) {[{\rmfamily poly}]};
        \node[term] (c7) at ([xshift=.9cm]c6.east) {\char123{\rmfamily point}\char125};
        \node[term] (c8) at ([xshift=.9cm]c7.east) {?};
        \node[nont] (c9) at ([xshift=.3cm]c8.east) {query};
        \coordinate (cE) at ([xshift=.7cm]c9.east);
        \draw[rail] (cS) -- (c1.west) (c1.east) -- (c2.west) (c2.east) -- (c3.west) (c3.east) -- (c4.west)
            (c4.east) -- (c5.west) (c5.east) -- (c6.west) (c6.east) -- (c7.west) (c7.east) -- (c8.west)
            (c8.east) -- (c9.west) (c9.east) -- (cE);
        \opt{c1}{c1}{.5} \opt{c2}{c3}{.5} \opt{c5}{c5}{.5} \opt{c6}{c6}{.5} \opt{c7}{c7}{.5} \opt{c8}{c9}{.5}
        \bars{cB} \bars{cE}
        %
        % location = [ machine ] { "//" host [ ":" port ] [ machine ] }
        \node[rname] at (0, -4.5) {location};
        \coordinate (dB) at (0, -5.12);
        \coordinate (dS) at (.07, -5.12);
        \node[nont] (d1) at (.62, -5.12) {machine};
        \node[term] (d2) at ([xshift=1.3cm]d1.east) {//};
        \node[nont] (d3) at ([xshift=.3cm]d2.east) {host};
        \node[term] (d4) at ([xshift=.7cm]d3.east) {:};
        \node[nont] (d5) at ([xshift=.3cm]d4.east) {port};
        \node[nont] (d6) at ([xshift=.7cm]d5.east) {machine};
        \coordinate (dE) at ([xshift=1.0cm]d6.east);
        \draw[rail] (dS) -- (d1.west) (d1.east) -- (d2.west) (d2.east) -- (d3.west) (d3.east) -- (d4.west)
            (d4.east) -- (d5.west) (d5.east) -- (d6.west) (d6.east) -- (dE);
        \opt{d1}{d1}{.5} \opt{d4}{d5}{.5} \opt{d6}{d6}{.5}
        \draw[rail, rounded corners=3pt] ([xshift=-.85cm]d2.west) -- ([xshift=-.7cm]d2.west) -- ++(0,-.9)
            -| ([xshift=.7cm]d6.east) -- ([xshift=.85cm]d6.east);
        \rep{d2}{d6}{.5}
        \bars{dB} \bars{dE}
        %
        % machine = "::" label "::" { label "::" }
        \node[rname] at (10.6, -4.5) {machine};
        \coordinate (mB) at (10.6, -5.12);
        \coordinate (mS) at (10.67, -5.12);
        \node[term] (m1) at (10.97, -5.12) {::};
        \node[nont] (m2) at ([xshift=.7cm]m1.east) {label};
        \node[term] (m3) at ([xshift=.3cm]m2.east) {::};
        \coordinate (mE) at ([xshift=.7cm]m3.east);
        \draw[rail] (mS) -- (m1.west) (m1.east) -- (m2.west) (m2.east) -- (m3.west) (m3.east) -- (mE);
        \rep{m2}{m3}{.5}
        \bars{mB} \bars{mE}
        %
        % data = [ "/" ] { segment "/" } ( segment | "#" ) [ "/" ]: a # only ends the data
        \node[rname] at (0, -6.55) {data};
        \coordinate (eB) at (0, -7.17);
        \coordinate (eS) at (.07, -7.17);
        \node[term] (e1) at (.62, -7.17) {/};
        \node[nont] (e2) at ([xshift=.9cm]e1.east) {segment};
        \node[term] (e3) at ([xshift=.3cm]e2.east) {/};
        \coordinate (eSplit) at ([xshift=.7cm]e3.east);
        \node[nont] (e4) at ([xshift=.55cm]eSplit) {segment};
        \node[term] (e5) at ([xshift=.55cm, yshift=-.55cm]eSplit) {\#};
        \coordinate (eJoin) at ([xshift=.55cm]e4.east);
        \node[term] (e6) at ([xshift=.7cm]eJoin) {/};
        \coordinate (eE) at ([xshift=.7cm]e6.east);
        \draw[rail] (eS) -- (e1.west) (e1.east) -- (e2.west) (e2.east) -- (e3.west) (e3.east) -- (e4.west)
            (e4.east) -- (e6.west) (e6.east) -- (eE);
        \draw[rail, rounded corners=3pt] (eSplit) -- ([xshift=.25cm]eSplit) |- (e5.west);
        \draw[rail, rounded corners=3pt] (e5.east) -| ([xshift=-.25cm]eJoin) -- (eJoin);
        \opt{e1}{e1}{.5} \opt{e2}{e3}{.5} \rep{e2}{e3}{.5} \opt{e6}{e6}{.5}
        \bars{eB} \bars{eE}
        %
        % segment = name [ ":" TAG ] | "+" | "." | ".." | "{" data { "," data } "}"
        \node[rname] at (9.2, -6.55) {segment};
        \coordinate (sB) at (9.2, -7.17);
        \coordinate (sS) at (9.27, -7.17);
        \node[nont] (s1) at (9.82, -7.17) {name};
        \node[term] (s1b) at ([xshift=.7cm]s1.east) {:};
        \node[nont] (s1c) at ([xshift=.3cm]s1b.east) {TAG};
        \coordinate (sJ) at ([xshift=.85cm]s1c.east);
        \draw[rail] (sS) -- (s1.west) (s1.east) -- (s1b.west) (s1b.east) -- (s1c.west) (s1c.east) -- (sJ);
        \optup{s1b}{s1c}{.45}
        \node[term] (s2) at (9.82, -7.69) {+};
        \node[term] (s3) at (9.82, -8.21) {.};
        \node[term] (s4) at (9.82, -8.73) {..};
        \node[term] (s5a) at (9.82, -9.25) {\char123};
        \node[nont] (s5b) at ([xshift=.7cm]s5a.east) {data};
        \node[term] (s5c) at ([xshift=.7cm]s5b.east) {\char125};
        \draw[rail] (s5a.east) -- (s5b.west) (s5b.east) -- (s5c.west);
        \node[term, anchor=center] (s5d) at ([yshift=-.52cm]s5b.center) {,};
        \draw[rail, rounded corners=3pt, ->, >=stealth] ([xshift=.3cm]s5b.east) -- ([xshift=.5cm]s5b.east) |- (s5d.east);
        \draw[rail, rounded corners=3pt] (s5d.west) -| ([xshift=-.5cm]s5b.west) -- ([xshift=-.3cm]s5b.west);
        \foreach \alt in {s2, s3, s4, s5a} {
            \draw[rail, rounded corners=3pt] (sS) -- ([xshift=.25cm]sS) |- (\alt.west);
        }
        \foreach \alt in {s2, s3, s4, s5c} {
            \draw[rail, rounded corners=3pt] (\alt.east) -| ([xshift=-.25cm]sJ) -- (sJ);
        }
        \bars{sB} \bars{sJ}
        %
        % the two grammars, set apart by a rule in the site's red across the whole figure
        \draw[sitered, line width=1pt] (current bounding box.west |- 0,-2.62) -- (current bounding box.east |- 0,-2.62);
    \end{tikzpicture}
\end{equation*}
```

**RFC 3986's URIs are fURIs.** A URI with neither userinfo nor fragment is a fURI with at most one stop, no machine
part, data of one term, no poly, and span and point 1. So metatron reads the addresses the web already has, and the
arithmetic of the sections that follow applies to them. Multiplying JPL's URL by a route moves the request on to Juno:
the URL's own stop comes first, and the data stays where it was.

```mtron_pre
[NO_PROMPT] [== a URL is a fURI, and it travels ==]
<https://jpl.example.org:8443/missions/juno/flybys?moon=io> * <//jupiter::juno::>
```

A family of URLs is one fURI too. Picture a web browser that reads fURIs: clicking
`https://jpl.example.org:8443/{missions,plans}/{landings,flybys}` opens four tabs. The split names them, and the four
links added back, in any order, are the one link again.

```mtron_pre
[NO_PROMPT] [== four tabs ==]
<https://jpl.example.org:8443/{missions,plans}/{landings,flybys}>.-<
<https://jpl.example.org:8443/missions/landings> +  /
  <https://jpl.example.org:8443/plans/landings> +   /
  <https://jpl.example.org:8443/plans/flybys> +     /
  <https://jpl.example.org:8443/missions/flybys>
[NO_PROMPT] [== the one link again ==]
<https://jpl.example.org:8443/{missions,plans}/{landings,flybys}>.eq(  /
  <https://jpl.example.org:8443/missions/landings> +  /
  <https://jpl.example.org:8443/plans/landings> +   /
  <https://jpl.example.org:8443/plans/flybys> +     /
  <https://jpl.example.org:8443/missions/flybys>)
```

**Three delimiters, three dimensions.** `//` separates host stops, `::` separates machine components, and `/`
separates data path segments. They are the network, machine and data dimensions of the Introduction, and a step along
each has its own cost. A `//` hop crosses between processes, and to Mars it costs 3 to 22 minutes of light. A `::` step
changes frames inside one process. A `/` step is a lookup in a space. By its delimiters alone, a fURI says how far each
part of a reference reaches before anything reads it.

In mtron the parts are values. `scheme()` reads the scheme, and `host()` and `port()` read the first stop's. A split
(`-<`) expands the data's sum into its terms, and every term keeps the location, the poly, the point and the query.
`as(lst::T)` reads a fURI as the word of its letters, its stops first and then its segments, a homomorphism that
[Location and Data](#sec-location-and-data) develops.

```mtron_pre
<ws://jupiter.local:8555::juno::jiram:://io::lander::/quakes/{north,south}[real]{2}?hop=0>.scheme()
<ws://jupiter.local:8555::juno::jiram:://io::lander::/quakes/{north,south}[real]{2}?hop=0>.host()
<ws://jupiter.local:8555::juno::jiram:://io::lander::/quakes/{north,south}[real]{2}?hop=0>.port()
<ws://jupiter.local:8555::juno::jiram:://io::lander::/quakes/{north,south}[real]{2}?hop=0>.-<
<https://jpl.example.org:8443/missions/juno/flybys?moon=io>.as(lst::T)
<//jupiter::juno::/flybys/1>.as(lst::T)
```

<!--
OPEN (2026-12-11; Marko: "as(rec::T) and select(rec::T) are out of date", carded as task_f16a9451). as(rec::T) is the
RFC 3986 view (scheme, sub, host, port, authority, path, c, q; Uri.Helper.uriToRec): it drops the machine part, files
later hops as empty path segments (<>,<>,<io::lander::>) and drops the poly, and the rec-to-uri converse loses ::juno::
(//jupiter::juno::/flybys/1 comes back //jupiter/flybys/1). as(lst::T) and as(lst[real]::T) drop the poly too. When the
rec view carries the tuple of the Definition, this section can print the anatomy as a rec.
-->

# Sums Factor, Products Extend

A fURI's data is a term of the reference ring of Ring Theoretic Distributed Structures
[[7]](#sec-references). There, a path is a word of segments, a reference is a finite sum $\sum_i c_i u_i$ of paths
with coefficients in $\mathcal C$, addition branches, multiplication extends a path in order, the converse $u^{\smile}$
reverses a path, and a span repeats it (Definitions 1–3). That article stores references; this one computes with them.
Three things follow for an address: its sums print factored, quotients take factors off either end, and its powers and
converse walk it forward and back.

**A sum prints factored.** metatron prints a sum of paths as a factorization: the prefix that every term shares, then
the branches, then the suffix that every term shares.

```mtron_pre
</jupiter/moons/io/radius> + </jupiter/moons/europa/radius>
</jupiter/moons/io> + </jupiter/rings/halo>
</jupiter/radius> + </mars/radius>
</jupiter/orbiter/status> + </jupiter/lander/status> +  /
  </mars/orbiter/status> + </mars/lander/status>
```

Factoring from the left keeps a tree, and factoring from the right makes a DAG [[3]](#sec-references). The left
factoring is Brzozowski's expansion of a reference into its derivatives [[8]](#sec-references),

$$
\begin{equation*}
p = c_\varepsilon\,\varepsilon + \sum_{\sigma\in\Sigma} \sigma\,\partial_\sigma p ,
\end{equation*}
$$

where the derivative $\partial_\sigma p$ collects what follows $\sigma$ in the terms of $p$ that begin with it. Applied
to every derivative in turn, the expansion builds a trie, in which every node has one parent. Factoring from the right
shares a suffix instead: one node is reached from several parents. A record stores a tree, and it needs a reference
(`!*`) to share a node. A uri writes the shared node directly, because its terms are series-parallel graphs. Figure 4
draws the last sum as written and as computed, and again with points.

```tikzd fig=fig-04 alt="A sum as written and as computed. As written, the four paths /jupiter/orbiter/status, /jupiter/lander/status, /mars/orbiter/status and /mars/lander/status are four disjoint lines, 16 nodes. As computed, they are one series-parallel graph of four nodes, jupiter and mars in parallel, then orbiter and lander in parallel, then status: the paths pinch twice. Below, the same sum with points, as computed. With two readings from each craft at Jupiter and three at Mars, the same mix under each planet, it still pinches twice, the points on the planets. With one reading from Mars' lander, a different mix, the four paths run apart and pinch only at status."
% a sum as written and as computed (Sums Factor, Products Extend). Every panel draws a spelling metatron gives, read with
% segments on the edges (Marko, 2026-12-11: diagram the written form, not a form no spelling has). Top left, the four paths
% /jupiter/orbiter/status, /jupiter/lander/status, /mars/orbiter/status and /mars/lander/status as written: four
% disjoint lines, 16 nodes. Top right, what + computes, /{jupiter,mars}/{lander,orbiter}/status: a two-terminal
% series-parallel graph of 4 nodes, where the nodes in the accent (a light red, #d65c5c) are the ones several parents
% reach, where the paths pinch (Marko's word). Below, the same sum with points, as computed. With the same mix under
% each planet (2 and 2 at Jupiter, 3 and 3 at Mars) it pinches twice, the points moving onto the planets. Change one
% count (Mars' lander to 1) and the craft no longer pinch, but status, which every path ends in, still does: four
% paths run apart into one node. A shared end always factors out; a shared middle needs the same mix. No italics
\begin{equation*}
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[
        dot/.style={circle, fill, inner sep=1.6pt},
        shared/.style={circle, fill=lanecolor, inner sep=2.2pt},
        seg/.style={font=\footnotesize\ttfamily, inner sep=1.5pt},
        caption/.style={font=\footnotesize, align=center}
    ]
        % (a) as written: four disjoint lines, each a path of its own
        \node[dot] (w0a) at (0, 1.95) {};
        \node[dot] (w0b) at (1.9, 1.95) {};
        \node[dot] (w0c) at (3.8, 1.95) {};
        \node[dot] (w0d) at (5.6, 1.95) {};
        \draw (w0a) -- node[seg, above] {jupiter} (w0b) -- node[seg, above] {orbiter} (w0c) -- node[seg, above] {status} (w0d);
        \node[dot] (w1a) at (0, 0.65) {};
        \node[dot] (w1b) at (1.9, 0.65) {};
        \node[dot] (w1c) at (3.8, 0.65) {};
        \node[dot] (w1d) at (5.6, 0.65) {};
        \draw (w1a) -- node[seg, above] {jupiter} (w1b) -- node[seg, above] {lander} (w1c) -- node[seg, above] {status} (w1d);
        \node[dot] (w2a) at (0, -0.65) {};
        \node[dot] (w2b) at (1.9, -0.65) {};
        \node[dot] (w2c) at (3.8, -0.65) {};
        \node[dot] (w2d) at (5.6, -0.65) {};
        \draw (w2a) -- node[seg, above] {mars} (w2b) -- node[seg, above] {orbiter} (w2c) -- node[seg, above] {status} (w2d);
        \node[dot] (w3a) at (0, -1.95) {};
        \node[dot] (w3b) at (1.9, -1.95) {};
        \node[dot] (w3c) at (3.8, -1.95) {};
        \node[dot] (w3d) at (5.6, -1.95) {};
        \draw (w3a) -- node[seg, above] {mars} (w3b) -- node[seg, above] {lander} (w3c) -- node[seg, above] {status} (w3d);
        \node[caption, anchor=north] at (2.8, -2.45) {as written: four paths, 16 nodes\\[1pt]
            \texttt{/jupiter/orbiter/status} + $\cdots$ + \texttt{/mars/lander/status}};
        % (b) as computed: the sum + prints, one series-parallel graph
        \node[dot] (s) at (7.9, 0) {};
        \node[shared] (n1) at (9.9, 0) {};
        \node[shared] (n2) at (11.9, 0) {};
        \node[dot] (t) at (13.6, 0) {};
        \draw (s) to[bend left=40] node[seg, above] {jupiter} (n1);
        \draw (s) to[bend right=40] node[seg, below] {mars} (n1);
        \draw (n1) to[bend left=40] node[seg, above] {orbiter} (n2);
        \draw (n1) to[bend right=40] node[seg, below] {lander} (n2);
        \draw (n2) -- node[seg, above] {status} (t);
        \node[caption, anchor=north] at (10.75, -2.45) {as computed: one graph, 4 nodes\\[1pt]
            \texttt{</\char123jupiter,mars\char125/\char123lander,orbiter\char125/status>}};
        % (c) points: the same mix under each planet, so the tree pinches twice
        \begin{scope}[shift={(0, -5.6)}]
            \node[dot] (cs) at (0, 0) {};
            \node[shared] (c1) at (2.3, 0) {};
            \node[shared] (c2) at (4.3, 0) {};
            \node[dot] (ct) at (5.7, 0) {};
            \draw (cs) to[bend left=40] node[seg, above] {\char123 2\char125 jupiter} (c1);
            \draw (cs) to[bend right=40] node[seg, below] {\char123 3\char125 mars} (c1);
            \draw (c1) to[bend left=40] node[seg, above] {lander} (c2);
            \draw (c1) to[bend right=40] node[seg, below] {orbiter} (c2);
            \draw (c2) -- node[seg, above] {status} (ct);
            \node[caption, anchor=north] at (2.85, -1.25) {the same mix under each planet: it pinches twice\\[1pt]
                \texttt{</\char123\char123 2\char125 jupiter,\char123 3\char125 mars\char125/\char123lander,orbiter\char125/status>}};
        \end{scope}
        % (d) points: a different mix under Mars, so the craft cannot pinch: as printed, four paths run apart into status
        \begin{scope}[shift={(7.9, -5.6)}]
            \node[dot] (ds) at (0, 0) {};
            \node[dot] (d1) at (2.3, 1.6) {};
            \node[dot] (d2) at (2.3, 0.55) {};
            \node[dot] (d3) at (2.3, -0.55) {};
            \node[dot] (d4) at (2.3, -1.6) {};
            \node[shared] (dx) at (4.5, 0) {};
            \node[dot] (dt) at (5.8, 0) {};
            \draw (ds) -- node[seg, above, sloped, pos=.66] {\char123 2\char125 jupiter} (d1);
            \draw (ds) -- node[seg, above, sloped, pos=.66] {\char123 2\char125 jupiter} (d2);
            \draw (ds) -- node[seg, below, sloped, pos=.66] {mars} (d3);
            \draw (ds) -- node[seg, below, sloped, pos=.66] {\textcolor{lanecolor}{\char123 3\char125}mars} (d4);
            \draw (d1) -- node[seg, above, sloped, pos=.4] {lander} (dx);
            \draw (d2) -- node[seg, above, sloped, pos=.4] {orbiter} (dx);
            \draw (d3) -- node[seg, below, sloped, pos=.4] {lander} (dx);
            \draw (d4) -- node[seg, below, sloped, pos=.4] {orbiter} (dx);
            \draw (dx) -- node[seg, above] {status} (dt);
            \node[caption, anchor=north] at (2.85, -1.8) {a different mix under Mars: it pinches only at status\\[1pt]
                \texttt{</\char123\char123 2\char125 jupiter/lander,\char123 2\char125 jupiter/orbiter,}\\
                \texttt{mars/lander,\char123 3\char125 mars/orbiter\char125/status>}};
        \end{scope}
    \end{tikzpicture}
\end{equation*}
```

**A tree pinches where its branches agree.** Where every path ends in the same segment, that segment factors out on
the right whatever the points on the paths, and the tree pinches into one node, as it does at `status` in Figure 4.
In the middle of the paths the points decide. The craft below each planet pinch into one node only when they have the
same mix under every planet. Below, Jupiter's craft count 2 and 2 and Mars' 3 and 3, the mix 1 : 1 under both, so the
craft pinch and the points move onto the planets. Change Mars' lander to 1, a mix of 3 : 1, and only `status` still
pinches.

```mtron_pre
[NO_PROMPT] [== one mix: two pinches ==]
</jupiter/{{2}orbiter,{2}lander}/status> + </mars/{{3}orbiter,{3}lander}/status>
[NO_PROMPT] [== two mixes: one pinch ==]
</jupiter/{{2}orbiter,{2}lander}/status> + </mars/{{3}orbiter,lander}/status>
```

The second sum prints one term per path inside its brace: no product of a planet branch and a craft branch names it.
Claim 2 of [[7]](#sec-references) says when distinct paths of one length factor into a product of branches: exactly when
they fill a rectangle $S_1 \times \cdots \times S_m$. With points, the rectangle needs the same mix in every row.

::: **Proposition 1** (The pinch). Let $x_1, \ldots, x_r$ be distinct paths of one length, and $y_1, \ldots, y_s$
distinct paths of one length. The sum $\sum_{i,j} c_{ij}\, x_i y_j$ pinches between the $x$'s and the $y$'s, that is,
it factors as $\big(\sum_i a_i x_i\big)\big(\sum_j b_j y_j\big)$, if and only if the rows of $C = [c_{ij}]$ are
proportional: $C$ has rank one, and every $2\times 2$ minor $c_{ij}c_{kl} - c_{il}c_{kj}$ vanishes. A shared end is the
case $s = 1$, a single $y$, which always factors out.
:::

::: *Proof sketch.* The product expands to $\sum_{i,j} a_i b_j\, x_i y_j$. The words $x_i y_j$ are distinct, since
$x_i y_j = x_k y_l$ with $|x_i| = |x_k|$ forces $x_i = x_k$ and $y_j = y_l$. So the sum factors exactly when
$c_{ij} = a_i b_j$ for all $i, j$, that is, when $C = a\,b^{\mathsf T}$ has rank one. Over the integers the rows of
such a $C$ are multiples of one primitive row $b$, so $a$ and $b$ can be taken integral, and metatron prints the
points on the first factor. ◻
:::

**A pinch is read once.** A pinch is where many paths meet one node, and the paths multiply as the branches stack:
each branch of two doubles them.

```mtron_pre
<>.{0,10}mult(<{a,b}>).map(-<.count())
```

The significance of the pinch is that if all 1024 of those paths end at one shared address (`!*d`), then that address
need only be dereferenced once and the resultant referent is given a point coefficient of 1024. In other words, do not
read the same reference 1024 times to only get the same referent 1024 times. The same principle holds for any
evaluation. Don't perform five additions of `3` and `2` when one addition with a point coefficient of 5
yields the same stream with a fifth of the work. metatron reads a stream in this manner: the
five `3`s _bulk_ into `{5}3`, so `plus` runs once on both expressions below.

```mtron_pre
{3,3,3,3,3}
{3,3,3,3,3}.plus(2)
{5}3.plus(2)
```

**Quotients take a factor off either end.** The right quotient $p \ll v$ removes the suffix $v$ from every term of $p$
that ends with it, and it is zero on the rest. The left quotient $\partial_v p$ removes a prefix in the same way. The
converse exchanges the two ends, so the left quotient is the right quotient seen in a mirror (Proposition 2).

::: **Definition 2** (Quotients). For a path $v$, the *right quotient* $p \ll v$ and the *left quotient*
$\partial_v\, p$ are the $\mathcal C$-linear maps of $p \in \mathcal C\langle\Sigma\rangle$ that act on a path $w$ by
$$
\begin{equation*}
w \ll v =
\begin{cases}
u & \text{if $w = u\,v$}, \\
0 & \text{otherwise},
\end{cases}
\qquad
\partial_v\, w =
\begin{cases}
u & \text{if $w = v\,u$}, \\
0 & \text{otherwise}.
\end{cases}
\end{equation*}
$$
A path is a word, so $u$ is unique when it exists: $w$ less its last $|v|$ segments for $\ll$, and less its first $|v|$
for $\partial_v$. For a reference $v = \sum_j d_j\, v_j$, a finite sum of paths, $p \ll v = \sum_j d_j\,(p \ll v_j)$ and
$\partial_v\, p = \sum_j d_j\, \partial_{v_j} p$, so both quotients are linear on either side. On a segment $\sigma$,
$\partial_\sigma$ is the derivative of Brzozowski's expansion.
:::

::: **Proposition 2** (The converse exchanges the quotients). If $p, v \in \mathcal C\langle\Sigma\rangle$, then
$\partial_v\, p = \big(p^{\smile} \ll v^{\smile}\big)^{\smile}$.
:::

::: *Proof.* By Claim 3 of [[7]](#sec-references), the converse is additive, conjugates coefficients, reverses
products, and restores a path when applied twice. Write $\overline{c}$ for the conjugate of $c \in \mathcal C$, which is
$c$ unless $\mathcal C$ is complex. Then $\big(\sum_i c_i\, x_i\big)^{\smile} = \sum_i \overline{c_i}\, x_i^{\smile}$
for
references $x_i$, $0^{\smile} = 0$, and $x^{\smile\smile} = x$ for every reference $x$. First, let $v$ be a path. For
every
path $w$,
$$
\begin{equation*}
w^{\smile} \ll v^{\smile} = \big(\partial_v\, w\big)^{\smile}.
\end{equation*}
$$
If $w = v\,u$, then $w^{\smile} = u^{\smile}\,v^{\smile}$, as the converse reverses products, and both sides are
$u^{\smile}$ (Definition 2). Otherwise $\partial_v\, w = 0$, and both sides are $0$, since no path $u$ has
$w^{\smile} = u\,v^{\smile}$. If one did, then
$$
\begin{equation*}
\begin{array}{lclll} w &=& \big(w^{\smile}\big)^{\smile} && [\text{$\smile$ applied twice}] \\
&=& \big(u\,v^{\smile}\big)^{\smile} && [w^{\smile} = u\,v^{\smile}] \\
&=& \big(v^{\smile}\big)^{\smile}\, u^{\smile} && [\text{$\smile$ reverses products}] \\
&=& v\,u^{\smile}, && [\text{$\smile$ applied twice}]
\end{array}
\end{equation*}
$$
and $w$ would begin with $v$. Now let $p = \sum_w p_w\, w$, a finite sum of paths with $p_w \in \mathcal C$. Then
$$
\begin{equation*}
\begin{array}{lclll} \big(p^{\smile} \ll v^{\smile}\big)^{\smile} &=& \Big(\big(\sum_w \overline{p_w}\, w^{\smile}\big) \ll v^{\smile}\Big)^{\smile} && [\text{$\smile$ is additive and conjugates}] \\
&=& \Big(\sum_w \overline{p_w}\, \big(w^{\smile} \ll v^{\smile}\big)\Big)^{\smile} && [\text{$\ll v^{\smile}$ is linear, Definition 2}] \\
&=& \Big(\sum_w \overline{p_w}\, \big(\partial_v\, w\big)^{\smile}\Big)^{\smile} && [\text{the identity for paths}] \\
&=& \sum_w \overline{\overline{p_w}}\, \big(\partial_v\, w\big)^{\smile\smile} && [\text{$\smile$ is additive and conjugates}] \\
&=& \sum_w p_w\, \partial_v\, w && [\overline{\overline{c}} = c,\ x^{\smile\smile} = x] \\
&=& \partial_v\, p && [\text{$\partial_v$ is linear, Definition 2}].
\end{array}
\end{equation*}
$$
Finally, let $v = \sum_j d_j\, v_j$, a finite sum of paths with $d_j \in \mathcal C$. Then
$$
\begin{equation*}
\begin{array}{lclll} \big(p^{\smile} \ll v^{\smile}\big)^{\smile} &=& \Big(p^{\smile} \ll \sum_j \overline{d_j}\, v_j^{\smile}\Big)^{\smile} && [\text{$\smile$ is additive and conjugates}] \\
&=& \Big(\sum_j \overline{d_j}\, \big(p^{\smile} \ll v_j^{\smile}\big)\Big)^{\smile} && [\text{Definition 2}] \\
&=& \sum_j d_j\, \big(p^{\smile} \ll v_j^{\smile}\big)^{\smile} && [\text{$\smile$ is additive and conjugates, $\overline{\overline{c}} = c$}] \\
&=& \sum_j d_j\, \partial_{v_j} p && [\text{the case of a path}] \\
&=& \partial_v\, p && [\text{Definition 2}].
\end{array}
\end{equation*}
$$
◻
:::

In mtron, `<<` (the instruction `lshift`) is the right quotient, and the converse turns it into the left one.

```mtron_pre
</bodies/jupiter/moons/{io,europa}/radius> << <radius>
[NO_PROMPT] [== Europa's period: zero ==]
</bodies/jupiter/moons/{io/radius,europa/period}> << <radius>
[NO_PROMPT] [== no such suffix: zero ==]
</bodies/jupiter/moons/io/radius> << <period>
[NO_PROMPT] [== the left quotient ==]
<jupiter/moons/{io,europa}>.conv().<<(<jupiter/moons>.conv()).conv()
[NO_PROMPT] [== no such prefix: zero ==]
<jupiter/rings/halo>.conv().<<(<jupiter/moons>.conv()).conv()
```

A quotient distributes over the sum, so a single quotient strips a factor from every term at once. Both moons lose
their shared `radius` in one step, and a term without the factor contributes nothing.

A divisor that is a sum divides by each of its paths, and the quotients add, so the point counts the paths of the
divisor that a prefix reaches. Over `{europa,ganymede}/radius`, the moons are reached twice. Io's radius ends no path
of the divisor: it is the remainder, no part of the quotient.

```mtron_pre
[NO_PROMPT] [== the moons, twice ==]
</jupiter/moons/{io,europa,ganymede}/radius> << <{europa,ganymede}/radius>
[NO_PROMPT] [== the moons, three times ==]
</jupiter/moons/{io,europa,ganymede}/radius> << <{io,europa,ganymede}/radius>
```

<aside class="deep-dive">

**A Sum Is a Table**

A sum of paths is a table, a row for each path and a column for each segment, and its points are one more column.
Figure 4's craft are the table `status(planet, craft, readings)`, two readings from each craft at Jupiter and three at
Mars. In an SQLite database the page mounts as a `tblespace::T` with variable `lite` (relative uris exist in a machine's
variable frame). Both SQL and mtron can evaluate against the space. In the examples below, both SQL and mtron answer the
same questions, where SQL answers in rows and mtron in a sum of factored paths. In this section and others, realize that
mtron need not touch the underlying data: the computation occurs completely in the uri arithmetic, agnostic to the
referents referenced.

```mtron_pre
[HIDDEN] *lite.sql("DROP TABLE IF EXISTS status; CREATE TABLE status (planet TEXT, craft TEXT, readings INT); INSERT INTO status VALUES ('jupiter','orbiter',2),('jupiter','lander',2),('mars','orbiter',3),('mars','lander',3); SELECT 1")
[NO_OUTPUT] </jupiter/{{2}orbiter,{2}lander}/status> + (</mars/{{3}orbiter,{3}lander}/status>).to(readings)
[NO_PROMPT] [== SQL: four rows, each a path and its readings ==]
*lite.sql("SELECT planet || '/' || craft AS path, readings FROM status")
[NO_PROMPT] [== mtron: one sum, printed as a product ==]
*readings
```

**The pinch is a mix.** The craft pinch when every planet holds the same mix of them (Proposition 1). In SQL the mix
is a window, each craft's share of its planet's readings: one mix, and the sum is a product. With Mars' lander at one
reading there are two mixes, and only `status` still pinches.

```mtron_pre
[NO_PROMPT] [== SQL: each craft's share of its planet, one mix ==]
*lite.sql("SELECT planet || '/' || craft AS path,  /
           readings * 1.0 / SUM(readings) OVER (PARTITION BY planet) AS mix FROM status")
[NO_PROMPT] [== SQL: Mars' lander at one reading, a second mix ==]
*lite.sql("UPDATE status SET readings = 1 WHERE planet = 'mars' AND craft = 'lander';  /
           SELECT planet || '/' || craft AS path,  /
           readings * 1.0 / SUM(readings) OVER (PARTITION BY planet) AS mix FROM status")
[NO_PROMPT] [== mtron: two mixes, and only status pinches ==]
</jupiter/{{2}orbiter,{2}lander}/status> + </mars/{{3}orbiter,lander}/status>
[HIDDEN] *lite.sql("UPDATE status SET readings = 3 WHERE planet = 'mars' AND craft = 'lander'; SELECT 1")
```

**A quotient is a filter and a group.** Dividing by a sum keeps the rows that end in one of its paths, drops those
columns, and adds the points of what is left (Definition 2): a `WHERE … IN` and a `GROUP BY`.

```mtron_pre
[NO_PROMPT] [== SQL: divided by the orbiters' and the landers' status ==]
*lite.sql("SELECT planet, SUM(readings) AS point FROM status  /
           WHERE craft IN ('orbiter', 'lander') GROUP BY planet")
[NO_PROMPT] [== mtron ==]
*readings << <{orbiter,lander}/status>
```

**The converse is the other index.** A table indexed on `(planet, craft)` reads a planet's rows as a prefix, the left
quotient, but has to scan for a craft's rows, a suffix. Proposition 2 says what to do: index the converse,
`(craft, planet)`, and the suffix becomes a prefix. SQLite's own query plan shows the scan turn into a search.

```mtron_pre
[NO_PROMPT] [== SQL: Jupiter's rows, a prefix ==]
*lite.sql("SELECT craft, readings FROM status WHERE planet = 'jupiter'")
[NO_PROMPT] [== mtron: the left quotient, through the converse ==]
*readings.conv().<<(<jupiter>).conv()
[NO_PROMPT] [== SQL: the landers' rows, a suffix ==]
*lite.sql("SELECT planet, readings FROM status WHERE craft = 'lander'")
[NO_PROMPT] [== mtron: the right quotient ==]
*readings << <lander/status>
[NO_PROMPT] [== SQL: the suffix under the prefix index, a scan ==]
*lite.sql("CREATE INDEX fwd ON status (planet, craft);  /
           EXPLAIN QUERY PLAN SELECT * FROM status WHERE craft = 'lander'")>>detail
[NO_PROMPT] [== SQL: under the converse's index, a search ==]
*lite.sql("CREATE INDEX rev ON status (craft, planet);  /
           EXPLAIN QUERY PLAN SELECT * FROM status WHERE craft = 'lander'")>>detail
```

**Where SQL stops.** SQL answers in rows. The product mtron prints, `</{{2}jupiter,{3}mars}/{lander,orbiter}/status>`,
has no SQL spelling: SQL has no factored result.

</aside>

<aside class="deep-dive">

**How a Reference Grows**

A query does not grow with its data. `*readings << <{orbiter,lander}/status>` is as long over four rows as over four
billion, and so is the SQL beside it. What makes it the shorter of the two is how much one operator does: the quotient
is a `WHERE`, a projection and a `GROUP BY` in one symbol, a span is a `WITH RECURSIVE`, and the converse is a second
index. That ratio holds at every scale.

A reference held as data does grow, less what factoring shares. A product of branches is the best case: $k$ branches of
$m$ segments name $m^k$ paths in $km$ segments, the 1024 paths of `<{a,b}>{10}` in twenty. A sum with no product in it
is the worst: three of a rectangle's four corners stay three terms. Between the two, a trie shares prefixes, points
absorb duplicates, spans absorb repetition, and a rule names an unbounded family in a few symbols ([Generated
Patterns](#sec-generated-patterns)). How far factoring goes is a rank. A sum $\sum_{i,j} c_{ij}\, x_i y_j$ written as
$r$ products has a point matrix $C$ of rank at most $r$, so it needs at least as many products as $C$ has rank, and
Proposition 1 is the rank-one case. Structured data has a low rank, and data without structure has nothing to offer.

```mtron_pre
[NO_PROMPT] [== ten branches of two: 1024 paths in twenty segments ==]
<{a,b}>{10}
<{a,b}>{10}.-<.count()
[NO_PROMPT] [== three of a rectangle's corners: no product names them ==]
</{jupiter/orbiter,jupiter/lander,mars/orbiter}/status>
```

This is the territory of factorized databases [[31]](#sec-references). A factored sum is a factorized representation
in Olteanu and Závodný's sense, its positions their attributes and its points multiplicities: the left factoring is
their f-representation, and a node the right factoring shares is the sharing of their d-representations. Their tight
bounds, powers of the database size set by a query's fractional edge covers and hypertree decompositions, apply to a
uri as to any factorized representation. A factored sum is as small as the best factorization of what it names, and no
smaller. Only a rule steps past those bounds: a span names $n + 1$ paths in a few symbols, and a span is a rule, not a
factorization. What the ring adds within the bounds is that the factored form is a term to compute with, not only a
format to store.

None of this beats a database's asymptotics. A one-line quotient over a large stored reference is a scan, as SQL
without an index is, and at scale the catalog lives in a space whose planner pushes the read into its indexes, as the
table space's rewrites turn a select into SQL's `WHERE`. What the ring adds is the algebra before the read:
cancellation, folding and factoring shrink the set of addresses a read must touch (Definition 11), work the read never
does.

</aside>

**Products extend, and spans repeat.** The product concatenates paths in order. Points multiply along a path (Claim 1
of [[7]](#sec-references)), and a product of branches is a grid. A span is a power: `<io/europa>{3}` is the path three
times, a span of zero is the empty path `<>`, and a negative span repeats the converse (Definition 3 of
[[7]](#sec-references)).

```mtron_pre
</bodies/jupiter> * <moons/io>
<{earth,mars}> * <{moon,phobos}>
<io/europa>{3}
<io/europa>{0}
<io/europa>{-1}
```

**Two ways back.** A path can be walked back in two ways, and they differ. The dot `..` steps back one segment:
$\sigma\cdot\texttt{..} = \varepsilon$, so `..` is a right inverse of every step, and a read folds it ([Here, Back,
and the Crossroads](#sec-here-back-and-the-crossroads)). The converse retraces instead. A path followed by its converse,
$u\,u^{\smile}$, is a round trip that visits every segment twice, not the empty path.

```mtron_pre
[NO_PROMPT] [== to Io, a step back, then to Europa ==]
*<bodies/jupiter/moons/io/../europa/radius>
[NO_PROMPT] [== out and back: a round trip ==]
<io/europa> * <io/europa>{-1}
```

A step back cancels a step, and the converse walks it again in reverse. [Points and Spans as
Waves](#sec-points-and-spans-as-waves) shows that a round trip is a palindrome, the even part of the converse's
symmetry.

**The converse reverses the data alone.** A location is no step of a path. The converse keeps the hops, the machines,
the scheme and the authority where they are, and reverses only the data, so `.conv()` is the span $-1$. [Location and
Data](#sec-location-and-data) shows why: location and data commute, and the converse acts on the data factor.

```mtron_pre
<//jupiter//io::lander::/quakes/today>{-1}
<//jupiter//io::lander::/quakes/today>.conv()
```

The rest of this section follows three consequences. [Generated Patterns](#sec-generated-patterns) iterates a map with a
span and names whole families of addresses in one uri. [Segments as Positions](#sec-segments-as-positions) reads a path
position by position with masks. [Points and Spans as Waves](#sec-points-and-spans-as-waves) finds Fourier analysis on
the ring's commutative islands.

## Generated Patterns

A span on an instruction repeats it: `{n}a` is $a^n$ [[2]](#sec-references). On `map`, whose argument maps a uri to a
uri, a span iterates the map, and a span range `{0,n}` emits every iterate on the way. One uri can then name a family
of addresses that grows by a rule, a family that no wildcard can spell.

**A span iterates a map.** The map below extends a uri by `mars` and takes the converse. Each step puts Mars on one end
and turns the path around, so Mars gathers on both sides of Earth.

```mtron_pre
<earth>.{0,4}map(mult(mars).conv())
```

**The orbit's sum is one uri.** `sum()` adds the iterates into one reference. Five addresses become one value that a
read takes at once, the referential compression of the Introduction, and that computes before anything resolves it.

```mtron_pre
o -> (map(<earth>).{0,4}map(mult(mars).conv()).sum())
```

::: **Definition 3** (Orbit). The *orbit* of a map $f$ on $\mathcal C\langle\Sigma\rangle$ from $x$ is
$x, f(x), f^2(x), \ldots$, and its sum to $N$ is $S_N = \sum_{n=0}^{N} f^n(x)$.
:::

::: **Proposition 3** (An orbit sum is a fixed point). If $f$ is additive, then $S_N = x + f(S_N) - f^{N+1}(x)$.
:::

::: *Proof.*
$$
\begin{equation*}
\begin{array}{lclll} x + f(S_N) - f^{N+1}(x) &=& x + f\Big(\sum_{n=0}^{N} f^n(x)\Big) - f^{N+1}(x) && [\text{Definition 3}] \\
&=& x + \sum_{n=0}^{N} f^{n+1}(x) - f^{N+1}(x) && [\text{$f$ is additive}] \\
&=& x + \sum_{n=1}^{N+1} f^{n}(x) - f^{N+1}(x) && [\text{$n+1$ renamed $n$}] \\
&=& \sum_{n=0}^{N} f^{n}(x) && [\text{$f^0(x) = x$}] \\
&=& S_N && [\text{Definition 3}].
\end{array}
\end{equation*}
$$
◻
:::

The maps of this section are additive: a product distributes over a sum, the converse is additive (Claim 3 of
[[7]](#sec-references)), and `cc(c)` scales. Read backwards, Proposition 3 says that an orbit sum less its shift is its
two ends, $S_N - f(S_N) = x - f^{N+1}(x)$. Ten addresses cancel to two, so a reader that wants only the ends never
expands the orbit.

```mtron_pre
[NO_PROMPT] [== the two ends: Earth, less the next step ==]
*o.minus(*o.mult(mars).conv())
*o.minus(*o.mult(mars).conv()).-<.count()
```

**The square of the map is a wrap.** Two steps put Mars on both ends, $f^2(x) = \texttt{mars}\;x\;\texttt{mars}$, so
the orbit of the square is the palindromes $\texttt{mars}^n\,\texttt{earth}\,\texttt{mars}^n$: Earth wrapped by Mars.

```mtron_pre
<earth>.{0,2}map(mult(mars).conv().mult(mars).conv())
w -> (map(<earth>).{0,2}map(mult(mars).conv().mult(mars).conv()).sum())
```

By Proposition 3, the family's sum $P$ satisfies $P = \texttt{earth} + \texttt{mars}\;P\;\texttt{mars}$ in the limit.
The equation is a grammar, $P \to \texttt{earth} \mid \texttt{mars}\;P\;\texttt{mars}$, and its language
$\{\texttt{mars}^n\,\texttt{earth}\,\texttt{mars}^n\}$ is context-free and not regular. A wildcard pattern matches a
regular set of paths, as `+` stands for one segment and `#` for any tail, so no pattern names this family, and the
uri names it by the rule that grows it. One more production adds the next term.

```mtron_pre
[NO_PROMPT] [== one more production ==]
<earth>.plus(<mars>.mult(*w).mult(<mars>))
```

**Signs interfere.** With `cc(-1)` each step negates, so the odd iterates carry $-1$ and the even ones $+1$. Added to
the plain orbit, the signed orbit cancels the odd iterates and doubles the even, which are the wrap's palindromes. The
sign that alternates with each step is the highest frequency on the span axis, as [Points and Spans as
Waves](#sec-points-and-spans-as-waves) shows.

```mtron_pre
<earth>.{0,4}map(mult(mars).conv().cc(-1))
s -> (map(<earth>).{0,4}map(mult(mars).conv().cc(-1)).sum())
[NO_PROMPT] [== the odd cancel, the even double ==]
*o.plus(*s)
```

<aside class="deep-dive">

**An Orbit Is a Recursive Query**

A span range iterates a map, and SQL iterates with `WITH RECURSIVE`: a seed, and a step that every new row goes back
through. Earth wrapped by Mars is the seed `earth` and a step that puts `mars` on both ends, and the recursive query
lists the three palindromes the span emits. A view keeps the query for the next block.

```mtron_pre
[HIDDEN] *lite.sql("DROP VIEW IF EXISTS wrap; SELECT 1")
[NO_PROMPT] [== SQL: a seed and a step ==]
*lite.sql("CREATE VIEW wrap AS WITH RECURSIVE w(n, path) AS (SELECT 0, 'earth'  /
           UNION ALL SELECT n + 1, 'mars/' || path || '/mars' FROM w WHERE n < 2)  /
           SELECT path FROM w; SELECT path FROM wrap")
[NO_PROMPT] [== mtron: the span ==]
<earth>.{0,2}map(mult(mars).conv().mult(mars).conv())
```

**Proposition 3 is the query's equation.** A recursive query computes the $S$ with $S = x + f(S)$: its rows are the
seed and the step applied to its rows. Bounded at depth $N$, the step's last iterate falls outside, Proposition 3's
$f^{N+1}(x)$. Read backwards, the orbit less its step is its two ends, and with the points in a column SQL telescopes
the same way: six rows cancel to two, Earth at $+1$ and the next palindrome at $-1$.

```mtron_pre
[NO_PROMPT] [== SQL: the rows less the step, points in a column ==]
*lite.sql("SELECT path, SUM(point) AS point FROM (SELECT path, 1 AS point FROM wrap  /
           UNION ALL SELECT 'mars/' || path || '/mars', -1 FROM wrap)  /
           GROUP BY path HAVING SUM(point) <> 0")
[NO_PROMPT] [== mtron: the wrap less its next production ==]
*w.minus(<mars>.mult(*w).mult(<mars>))
```

**Where SQL stops.** SQL has no converse of a path. The orbit of `mult(mars).conv()` turns its path around at every
step, and SQL follows it only because every segment that moves is `mars`: a string `replace` stands in for the
converse, and on any other path it would fail.

```mtron_pre
[NO_PROMPT] [== SQL: the turn-around, faked with a replace ==]
*lite.sql("WITH RECURSIVE o(n, l, r) AS (SELECT 0, '', '' UNION ALL  /
           SELECT n + 1, replace(r || '/mars', '/mars', 'mars/'),  /
           replace(l, 'mars/', '/mars') FROM o WHERE n < 4)  /
           SELECT l || 'earth' || r AS path FROM o")
[NO_PROMPT] [== mtron: the converse itself ==]
<earth>.{0,4}map(mult(mars).conv())
```

</aside>

<!--
GREEN FIELDS (from the notes, 2026-12-10): weights other than ±1 along an orbit, to give binomial and Fibonacci families
their generating functions; which families (regular, context-free, beyond) a span-iterated map can name, and how a
space reads a family without expanding it.
-->

## Segments as Positions

A term of a uri is a word, and a word is a function from positions to segments: `/bodies/jupiter/moons/io` sends 0 to
`bodies`, 1 to `jupiter`, 2 to `moons` and 3 to `io`. A sum works across words, choosing paths, and a mask works across
positions, rewriting a path's segments in place. The select `u ==[…]` applies a mask slot by slot, one slot to a data
segment, and uri declares it as the action of its `action_theory`.

**A mask rewrites a path slot by slot.** `_` keeps a segment and a uri replaces it: `<>` deletes it, and a uri of two
segments inserts one. Code computes the new segment, an int answer reading as one. A mask shorter than the path keeps
the positions present in both, and `{*}_` keeps every segment that the other slots leave.

```mtron_pre
[NO_PROMPT] [== replace: Saturn's Titan ==]
/bodies/jupiter/moons/io ==[_,saturn,_,titan]
[NO_PROMPT] [== delete ==]
/bodies/jupiter/moons/io ==[_,_,<>,_]
[NO_PROMPT] [== insert: Io's lander ==]
/bodies/jupiter/moons/io ==[_,_,_,io/lander]
[NO_PROMPT] [== the positions present in both ==]
/bodies/jupiter/moons/io ==[_,_]
[NO_PROMPT] [== code computes a segment: the next flyby ==]
/flybys/1 ==[_,+1]
[NO_PROMPT] [== {*}_ keeps the rest, and the last segment extends ==]
/bodies/jupiter/moons/io ==[{*}_,mult(radius)]
```

**A match keeps what both share, and a failed one is the hole.** `?(u)` keeps what the segment shares with `u`. The
wildcard `+` shares `jupiter` with `jupiter`, while `jupiter` shares nothing with `saturn`, so that term falls into the
hole, which absorbs it. A mask reads data alone: the hops, the machines and the query ride along.

```mtron_pre
[NO_PROMPT] [== what both share ==]
</bodies/+/moons/+> ==[_,?(jupiter),_,_]
[NO_PROMPT] [== a failed match is the hole ==]
</bodies/jupiter/moons/io> ==[_,?(saturn),_,_]
[NO_PROMPT] [== the route rides along ==]
<//jupiter//io::lander::/quakes/today> ==[_,yesterday]
```

**The select is linear.** A sum of uris selects as its terms do, and a sum of masks as its words do. A branched
position is one position that holds a sum, so it keeps its mass: Ganymede replacing both moons counts twice. A brace
in a slot is a sum of masks.

```mtron_pre
[NO_PROMPT] [== a branched position keeps its mass ==]
</jupiter/moons/{io,europa}/radius> ==[_,_,ganymede,_]
[NO_PROMPT] [== a sum of masks ==]
/bodies/jupiter/moons/io ==[_,{saturn,neptune},_,_]
```

::: **Definition 4** (Select). A *mask* is a word $m = f_1 \cdots f_n$ of slots, each a map from segments to
references. For a term $u = \lambda\,\sigma_1 \cdots \sigma_k$ with location $\lambda$,
$$
\begin{equation*}
u \mathbin{==} m = \lambda\; f_1(\sigma_1) \cdots f_j(\sigma_j), \qquad j = \min(n, k),
\end{equation*}
$$
and the select extends linearly to sums of terms and to sums of masks. The *converse* of a mask is its reversal,
$m^{\smile} = f_n \cdots f_1$.
:::

::: **Proposition 4** (The converse reverses a mask). If $u = \sigma_1 \cdots \sigma_k$ is a path, $m = f_1 \cdots f_k$
is a mask of as many slots, and every value $f_i(\sigma_i)$ is its own converse (a segment, the empty path or the hole),
then $(u \mathbin{==} m)^{\smile} = u^{\smile} \mathbin{==} m^{\smile}$.
:::

::: *Proof.*
$$
\begin{equation*}
\begin{array}{lclll} (u \mathbin{==} m)^{\smile} &=& \big(f_1(\sigma_1) \cdots f_k(\sigma_k)\big)^{\smile} && [\text{Definition 4, no location}] \\
&=& f_k(\sigma_k)^{\smile} \cdots f_1(\sigma_1)^{\smile} && [\text{$\smile$ reverses products, Claim 3 of [7]}] \\
&=& f_k(\sigma_k) \cdots f_1(\sigma_1) && [\text{each value is its own converse}] \\
&=& (\sigma_k \cdots \sigma_1) \mathbin{==} (f_k \cdots f_1) && [\text{Definition 4}] \\
&=& u^{\smile} \mathbin{==} m^{\smile} && [\text{Definition 3 of [7], Definition 4}].
\end{array}
\end{equation*}
$$
◻
:::

In mtron the converse of a mask is its span $-1$, as for any lst. Selecting and then reversing reaches the address that
reversing and then selecting with the reversed mask reaches:

```mtron_pre
[NO_PROMPT] [== select, then the converse ==]
<jupiter/moons/io>.select([_,_,europa]).conv()
[NO_PROMPT] [== the converse, then the reversed mask ==]
<jupiter/moons/io>.conv() ==([_,_,europa]{-1})
```

**The shuffle interleaves.** The product follows one path with another. The shuffle sums every way to interleave two
paths, each keeping the order of its own segments. Juno observes Io then Europa and Galileo observes Ganymede then
Callisto: the shuffle is every merged timeline that keeps both orders, $\binom{4}{2} = 6$ of them.

```mtron_pre
[NO_PROMPT] [== every merged timeline, one to a line ==]
<io/europa>.shuffle(<ganymede/callisto>).-<
<io/europa>.shuffle(<ganymede/callisto>).-<.count()
```

The shuffle is a second product over the same sum, declared on uri as `shuffle_ring`. It commutes and associates, the
empty path is its one, and it distributes over the sum. Two interleavings that spell one word add, so Io shuffled with
Io is `io/io` counted twice. The data interleaves at one place: a path at no place takes the other's, and two places
interleave nothing.

```mtron_pre
[NO_PROMPT] [== it commutes ==]
<io>.shuffle(<europa>).eq(<europa>.shuffle(<io>))
[NO_PROMPT] [== the empty path is its one ==]
<io>.shuffle(<>)
[NO_PROMPT] [== it distributes over the sum ==]
<{io,europa}>.shuffle(<titan>)
[NO_PROMPT] [== two interleavings spell one word ==]
<io>.shuffle(<io>)
[NO_PROMPT] [== two places interleave nothing ==]
<//jupiter/io>.shuffle(<//saturn/titan>)
```

**Rotations turn a path.** `rot(k)` pushes every segment $k$ places forward, cyclically, and the location, the query
and the branch marker ride along. The integers act through their sum: `rot(j)` then `rot(k)` is `rot(j+k)`, `rot(0)`
changes nothing, and a path of $n$ segments comes back after $n$ turns. uri declares the rotations under
`monoid_action_theory`, the integers acting through their additive monoid. The Laplace chain turns:

```mtron_pre
<io/europa/ganymede>.rot(1)
<io/europa/ganymede>.rot(-1)
[NO_PROMPT] [== three turns bring it back ==]
<io/europa/ganymede>.rot(3)
[NO_PROMPT] [== the integers act through their sum ==]
<io/europa/ganymede>.rot(1).rot(2).eq(<io/europa/ganymede>.rot(3))
[NO_PROMPT] [== the route rides along ==]
<//jupiter::juno::/io/europa/ganymede>.rot(1)
```

A path's rotations are its *necklace*, and a span iterating `rot` sums them into one uri, as
[Generated Patterns](#sec-generated-patterns) iterates any map.

```mtron_pre
[NO_PROMPT] [== the Laplace chain's necklace ==]
<io/europa/ganymede>.{0,2}map(rot(1)).sum()
```

::: **Definition 5** (Rotation). For a path $u = \sigma_0 \cdots \sigma_{n-1}$ and $k \in \mathbb Z$, the *rotation*
$u \cdot \mathrm{rot}(k) = \sigma_{-k}\,\sigma_{1-k} \cdots \sigma_{n-1-k}$, the indices taken modulo $n$, so its
position $i$ holds $\sigma_{i-k}$. It extends linearly to references, and a location rides along.
:::

::: **Proposition 5** (Rotation and the converse are dihedral). If $u$ is a path and $k \in \mathbb Z$, then
$(u \cdot \mathrm{rot}(k))^{\smile} = u^{\smile} \cdot \mathrm{rot}(-k)$.
:::

::: *Proof.* Let $u = \sigma_0 \cdots \sigma_{n-1}$, so position $i$ of $u^{\smile}$ holds $\sigma_{n-1-i}$
(Definition 3 of [[7]](#sec-references)). With the indices modulo $n$, position $i$ of the left side is
$$
\begin{equation*}
\begin{array}{lclll} \big((u \cdot \mathrm{rot}(k))^{\smile}\big)_i &=& (u \cdot \mathrm{rot}(k))_{n-1-i} && [\text{$\smile$ reverses positions}] \\
&=& \sigma_{n-1-i-k} && [\text{Definition 5}] \\
&=& (u^{\smile})_{i+k} && [\text{$\smile$ reverses positions}] \\
&=& (u^{\smile} \cdot \mathrm{rot}(-k))_i && [\text{Definition 5}],
\end{array}
\end{equation*}
$$
position $i$ of the right side. ◻
:::

Rotation and the converse together are the symmetries of a regular polygon, the dihedral group, acting on every path.
Turning and then reversing reaches what reversing and then turning back reaches.

```mtron_pre
[NO_PROMPT] [== turn, then reverse ==]
<io/europa/ganymede>.rot(1).conv()
[NO_PROMPT] [== reverse, then turn back ==]
<io/europa/ganymede>.conv().rot(-1)
```

<aside class="deep-dive">

**A Mask Is a SELECT List**

A path of fixed length is a row with a column for each position, `paths(s0, s1, s2, s3)`, and a mask is the SELECT
list over it. `_` keeps a column, a segment replaces it with a constant, `<>` drops it, and a match is a `WHERE`: the
hole is the row the `WHERE` leaves out. A SELECT runs on every row, which is why the select is linear (Definition 4).
Each SQL list below joins its slots with `/`, in the mask's order.

```mtron_pre
[HIDDEN] *lite.sql("DROP TABLE IF EXISTS paths; CREATE TABLE paths (s0 TEXT, s1 TEXT, s2 TEXT, s3 TEXT); INSERT INTO paths VALUES ('bodies','jupiter','moons','io'),('bodies','jupiter','moons','europa'),('bodies','mars','moons','phobos'),('bodies','mars','moons','deimos'); DROP TABLE IF EXISTS chain; CREATE TABLE chain (s0 TEXT, s1 TEXT, s2 TEXT); INSERT INTO chain VALUES ('io','europa','ganymede'); SELECT 1")
[NO_OUTPUT] </bodies/jupiter/moons/{io,europa}> +(</bodies/mars/moons/{phobos,deimos}>).to(paths)
[NO_PROMPT] [== SQL: replace a slot ==]
*lite.sql("SELECT '/' || s0 || '/' || 'saturn' || '/' || s2 || '/' || s3 AS path FROM paths")
[NO_PROMPT] [== mtron ==]
*paths ==[_,saturn,_,_]
[NO_PROMPT] [== SQL: drop a slot ==]
*lite.sql("SELECT '/' || s0 || '/' || s1 || '/' || s3 AS path FROM paths")
[NO_PROMPT] [== mtron ==]
*paths ==[_,_,<>,_]
[NO_PROMPT] [== SQL: a match is a WHERE ==]
*lite.sql("SELECT '/' || s0 || '/' || s1 || '/' || s2 || '/' || s3 AS path FROM paths  /
           WHERE s1 = 'jupiter'")
[NO_PROMPT] [== mtron: the others fall into the hole ==]
*paths ==[_,?(jupiter),_,_]
[NO_PROMPT] [== demonstrating moving between sql and mtron as sql() is an inst and its results are objs ==]
*lite.sql("SELECT '/' || s0 || '/' || s1 || '/' || s2 || '/' || s3 AS path FROM paths  /
           WHERE s1 = 'jupiter'").>>path.as(uri::T).sum()
```

**A turn is a column permutation.** `rot(k)` cycles the columns, the necklace is the `UNION ALL` of every turn, and
Proposition 5 is a fact about column lists: turning and then reversing `(s0, s1, s2)` lists the columns as reversing
and then turning back does, `(s1, s0, s2)`.

```mtron_pre
[NO_PROMPT] [== SQL: one turn ==]
*lite.sql("SELECT s2 || '/' || s0 || '/' || s1 AS path FROM chain")
[NO_PROMPT] [== mtron ==]
<io/europa/ganymede>.rot(1)
[NO_PROMPT] [== SQL: the necklace, every turn ==]
*lite.sql("SELECT s0 || '/' || s1 || '/' || s2 AS path FROM chain  /
           UNION ALL SELECT s2 || '/' || s0 || '/' || s1 FROM chain  /
           UNION ALL SELECT s1 || '/' || s2 || '/' || s0 FROM chain")
[NO_PROMPT] [== mtron ==]
<io/europa/ganymede>.{0,2}map(rot(1)).sum()
[NO_PROMPT] [== SQL: the one column list of Proposition 5 ==]
*lite.sql("SELECT s1 || '/' || s0 || '/' || s2 AS path FROM chain")
[NO_PROMPT] [== mtron: both sides of Proposition 5 ==]
<io/europa/ganymede>.rot(1).conv().eq(<io/europa/ganymede>.conv().rot(-1))
```

**Where SQL stops.** A row has a fixed width. A sum holds paths of any length, and a mask can insert a segment into
some of them, so SQL needs a table for each length, or a row for each segment. The shuffle of this section, every
interleaving of two timelines, is a product SQL has no operator for.

</aside>

<!--
GREEN FIELDS: sums of shifts (the group ring Z[t,t^-1]), which would move rot from monoid_action_theory to
action_theory (until then a massed shift, rot({2}1), is refused); Lyndon words as a necklace's
canonical names, and the Chen–Fox–Lyndon factorization of every path into them; the path-level ⊙ as its own
instruction; a positional DFT, which needs complex points.
-->

## Points and Spans as Waves

A point counts and a span repeats. Read as a wave, a point would be an amplitude, a span a frequency, and the split
`-<` would take a reference apart into its harmonics. Fourier analysis does apply, within a boundary this section draws.
The fast Fourier transform multiplies polynomials over a commutative group by convolution [[11]](#sec-references), and
the reference ring is not commutative, so no transform sees a whole uri. The ring holds commutative islands, though,
and on each of them the Fourier picture is exact.

**Powers of one path commute.** Two revolutions after three are three after two, while Io then Europa is not Europa
then Io. Two paths commute exactly when they are powers of one path [[9]](#sec-references), and every commutative
subring that a non-scalar reference generates lies in the polynomials of one path [[10]](#sec-references), so each
island has a single axis of frequency.

```mtron_pre
<rev>{2} * <rev>{3}
<rev>{3} * <rev>{2}
<io> * <europa>
<europa> * <io>
```

::: **Definition 6** (Island). The *primitive root* of a nonempty path $u$ is the shortest path $w$ with $u = w^k$. The
*island* of a primitive path $w$ is the subring $\mathcal C[w] = \{\sum_k c_k\, w^k\}$
of $\mathcal C\langle\Sigma\rangle$,
and the *wave* of $\sum_k c_k\, w^k$ is the trigonometric polynomial $\sum_k c_k\, e^{ik\theta}$, its value at
$w = e^{i\theta}$.
:::

**A point is an amplitude, and a span a frequency.** On an island the point $c_k$ is the amplitude of the $k$-th
harmonic and the span $k$ its frequency, and `-<` splits a reference into its harmonics. The Laplace resonance is one
island: while Ganymede orbits once, Europa orbits twice and Io four times, the spans 1, 2 and 4 of one revolution, and
Io's four revolutions are Europa's two, twice. Ptolemy's deferent and epicycle is a wave of two terms
[[12]](#sec-references): the radii are points and the speeds are spans.

```mtron_pre
<{,rev,rev/rev}>.-<
<rev>{4}.eq(<rev>{2} * <rev>{2})
```

**Products convolve.** On an island the product multiplies waves and convolves amplitudes, which the transform computes
in $O(N \log N)$ steps: evaluate both factors at the $N$-th roots of unity, multiply, and transform back. The span range
`{0,n}` is a box, whose wave is a Dirichlet kernel shifted in phase, and two boxes convolve to a trapezoid. A sign that
alternates with the span, $(-1)^k$, is the wave at $\theta = \pi$, the highest frequency the span axis carries, which
the signed orbits of [Generated Patterns](#sec-generated-patterns) evaluate.

```mtron_pre
[NO_PROMPT] [== the box 1 + rev + rev² ==]
<>.{0,2}mult(rev).sum()
[NO_PROMPT] [== two boxes convolve: the trapezoid 1, 2, 3, 3, 2, 1 ==]
<>.{0,2}mult(rev).sum().mult(<>.{0,3}mult(rev).sum())
```

The powers of one binomial are Pascal's triangle, its rows the amplitudes.

::: **Proposition 6** (Pascal's triangle). If $w$ is a path and $n \ge 0$, then
$(\varepsilon + w)^n = \sum_{k=0}^{n} \binom{n}{k}\, w^k$.
:::

::: *Proof.* By induction on $n$, with $\binom{n}{k} = 0$ for $k < 0$ and $k > n$. For $n = 0$, both sides are
$\varepsilon$ (Definition 3 of [[7]](#sec-references)). If the equation holds for $n$, then
$$
\begin{equation*}
\begin{array}{lclll} (\varepsilon + w)^{n+1} &=& (\varepsilon + w)^n\,(\varepsilon + w) && [\text{Definition 3 of [7]}] \\
&=& \sum_k \binom{n}{k}\, w^k\,(\varepsilon + w) && [\text{the equation for $n$}] \\
&=& \sum_k \binom{n}{k}\, w^k + \sum_k \binom{n}{k}\, w^{k+1} && [\text{distributivity, $\varepsilon$ the one}] \\
&=& \sum_k \binom{n}{k}\, w^k + \sum_k \binom{n}{k-1}\, w^{k} && [\text{$k+1$ renamed $k$}] \\
&=& \sum_k \Big(\binom{n}{k} + \binom{n}{k-1}\Big)\, w^k && [\text{like terms add}] \\
&=& \sum_k \binom{n+1}{k}\, w^k && [\text{Pascal's rule}].
\end{array}
\end{equation*}
$$
◻
:::

```mtron_pre
<{,rev}>{2}
<{,rev}>{3}
<{,rev}>{4}
```

**The converse conjugates the wave.** The converse reverses a path and conjugates its point, as conjugation turns
$e^{ik\theta}$ into $e^{-ik\theta}$. It is no inverse, though: a path followed by its converse is a round trip, where
$e^{i\theta}e^{-i\theta}$ is 1. As a symmetry of order two it splits every reference $P$ in two, the even part
$P + P^{\smile}$ and the odd part $P - P^{\smile}$, a transform of two points. A span iterates the symmetry, `cc`
applies the character $\pm 1$, and the sum projects.

```mtron_pre
[NO_PROMPT] [== the even part ==]
<earth/mars>.{0,1}map(conv()).sum()
[NO_PROMPT] [== the odd part ==]
<earth/mars>.{0,1}map(conv().cc(-1)).sum()
```

::: **Proposition 7** (A round trip is a palindrome). If $u$ is a path, then $(u\,u^{\smile})^{\smile} = u\,u^{\smile}$,
so the odd part of a round trip is zero.
:::

::: *Proof.*
$$
\begin{equation*}
\begin{array}{lclll} (u\,u^{\smile})^{\smile} &=& (u^{\smile})^{\smile}\,u^{\smile} && [\text{$\smile$ reverses products, Claim 3 of [7]}] \\
&=& u\,u^{\smile} && [\text{$\smile$ applied twice}],
\end{array}
\end{equation*}
$$
and then $u\,u^{\smile} - (u\,u^{\smile})^{\smile} = 0$. ◻
:::

Whether a route came back the way it went is decided by interference, before any read: the odd part of a round trip
cancels.

```mtron_pre
[NO_PROMPT] [== out to Mars and back: a round trip ==]
<earth/mars>.mult(<earth/mars>{-1})
[NO_PROMPT] [== its odd part cancels ==]
<earth/mars>.mult(<earth/mars>{-1}).{0,1}map(conv().cc(-1)).sum()
```

**The boundary.** A wave is a character: it sends each segment to a number and a path to the product of its segments'
numbers. Numbers commute, so a character cannot see order.

::: **Proposition 8** (A character forgets order). If $\chi$ sends each segment to a nonzero complex number and each
path
to the product $\chi(\sigma_1 \cdots \sigma_k) = \chi(\sigma_1) \cdots \chi(\sigma_k)$, then $\chi(u)$ depends only on
how often each segment occurs in $u$.
:::

::: *Proof.* Let $n_\sigma(u)$ be the number of times $\sigma$ occurs in $u = \sigma_1 \cdots \sigma_k$. Then
$$
\begin{equation*}
\begin{array}{lclll} \chi(u) &=& \chi(\sigma_1) \cdots \chi(\sigma_k) && [\text{$\chi$ is multiplicative}] \\
&=& \prod_{\sigma} \chi(\sigma)^{n_\sigma(u)} && [\text{the complex numbers commute}],
\end{array}
\end{equation*}
$$
which reads $u$ only through the counts $n_\sigma(u)$. ◻
:::

So `io/europa` and `europa/io` have one wave and are two addresses. The transform forgets exactly what makes an address
an address. It is exact on each island, where order never matters, and blind across islands, where order is the
address.

<aside class="deep-dive">

**A Wave Is a Table of Amplitudes**

On an island a reference is a polynomial in one path, and a polynomial is a table `(k, c)`, a row for each span `k`
and its point `c`. SQL multiplies such tables the schoolbook way, a join on every pair of terms grouped by the sum of
their spans, and that is the convolution the product computes. Pascal's row counts walks: four factors of
$\varepsilon + w$ give sixteen walks, and grouped by how often each takes $w$ they number $1, 4, 6, 4, 1$, the points
`<{,rev}>{4}` prints.

```mtron_pre
[HIDDEN] *lite.sql("DROP TABLE IF EXISTS box3; CREATE TABLE box3 (k INT, c INT); INSERT INTO box3 VALUES (0,1),(1,1),(2,1); DROP TABLE IF EXISTS box4; CREATE TABLE box4 (k INT, c INT); INSERT INTO box4 VALUES (0,1),(1,1),(2,1),(3,1); DROP TABLE IF EXISTS segs; CREATE TABLE segs (path TEXT, pos INT, seg TEXT); INSERT INTO segs VALUES ('io/europa',0,'io'),('io/europa',1,'europa'),('europa/io',0,'europa'),('europa/io',1,'io'); SELECT 1")
[NO_PROMPT] [== SQL: every pair of terms, grouped by the sum of their spans ==]
*lite.sql("SELECT a.k + b.k AS k, SUM(a.c * b.c) AS c FROM box3 a, box4 b GROUP BY a.k + b.k")
[NO_PROMPT] [== mtron: two boxes convolve ==]
<>.{0,2}mult(rev).sum().mult(<>.{0,3}mult(rev).sum())
[NO_PROMPT] [== SQL: sixteen walks through four factors, grouped by their revolutions ==]
*lite.sql("WITH RECURSIVE s(n, k) AS (SELECT 0, 0 UNION ALL  /
           SELECT n + 1, k + b FROM s, (SELECT 0 AS b UNION ALL SELECT 1) WHERE n < 4)  /
           SELECT k, COUNT(*) AS c FROM s WHERE n = 4 GROUP BY k")
[NO_PROMPT] [== mtron: Pascal's row ==]
<{,rev}>{4}
```

**An aggregate is a character.** A `GROUP BY` reads a path through how often each segment occurs in it, as a character
does (Proposition 8), so to SQL's aggregate `io/europa` and `europa/io` are one bag of segments. Order is a column the
aggregate has to be told about, and in mtron it is the address itself.

```mtron_pre
[NO_PROMPT] [== SQL: one bag of segments ==]
*lite.sql("SELECT path, group_concat(seg) AS segments FROM  /
           (SELECT path, seg FROM segs ORDER BY path, seg) GROUP BY path")
[NO_PROMPT] [== SQL: order, given as a column ==]
*lite.sql("SELECT path, group_concat(seg) AS segments FROM  /
           (SELECT path, seg FROM segs ORDER BY path, pos) GROUP BY path")
[NO_PROMPT] [== mtron: two addresses ==]
<io/europa>.eq(<europa/io>)
```

**Where SQL stops, and mtron for now.** A wave's value is complex, $e^{ik\theta}$, and SQL has no complex numbers.
Neither do metatron's points yet: both hold the amplitudes and multiply them, and the transform waits for complex
points.

</aside>

<!--
GREEN FIELDS (from the notes): two-dimensional spectra (location letters commute with data letters, so an island can be
C[x] ⊗ C[w]); a ranged span after brackets, refused today (<b>{0,2} is a parse error) while record spans take ranges,
so should <w>{0,n} be the box?; wildcard matching at every offset (#/x/+/z) is Fischer–Paterson's FFT matching with
don't-cares, a note since paths are short. The characters of Z_n (rotations of a ring of places) are complex and need
complex points.
-->

# Location and Data

A uri is a pair, its location and its data (ruling 20). The location is a word of stops, each a hop with its machine
part, and the data a word of segments. A product extends both: the locations chain and the data concatenates. A stop
and a segment of absolute data pass each other in a product, while stops keep their order, as segments keep theirs.
That partial commutation makes the uri monoid a trace monoid and its ring a tensor product.

**A stop passes the data.** A location's data is absolute (ruling 11), and absolute data passes a stop either way. In a
word of letters a stop may stand after the data, and the uri moves it in front: Juno's hop slides left past Jupiter's
moons. Stops keep their order, so Juno before Jupiter is another route.

```mtron_pre
[NO_PROMPT] [== the hop slides left past the data ==]
[<//jupiter>,moons,io,<//juno>].as(uri::T)
[NO_PROMPT] [== a stop and absolute data pass either way ==]
</moons> * <//jupiter>
<//jupiter> * </moons>
[NO_PROMPT] [== stops keep their order ==]
[<//juno>,moons,io,<//jupiter>].as(uri::T)
```

Figure 5 draws the first word falling into its two lanes.

```tikzd fig=fig-06 alt="The pair as two lanes. Above, the word of letters [//jupiter, moons, io, //juno]. Its stops fall into the location lane and its segments into the data lane, so //juno crosses left past moons and io: a stop and a segment pass each other, while stops keep their order, as segments do. Below, the uri the lanes spell, //jupiter//juno/moons/io, location then data."
% the pair as two lanes (Location and Data, Figure 5). Above, the lst word [//jupiter, moons, io, //juno], a word of
% letters. Its letters fall into two lanes, the stops into the location lane and the segments into the data lane, so
% //juno crosses left past moons and io: a stop and a segment of absolute data commute (a trace). Below, the uri the
% lanes spell, //jupiter//juno/moons/io, location then data. A product appends lane by lane. The location is in the
% accent (a light red, #d65c5c). No italics
\begin{equation*}
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[
        letter/.style={draw, rounded corners=2pt, minimum height=0.64cm, minimum width=1.95cm, font=\ttfamily\small},
        stop/.style={letter, draw=lanecolor, text=lanecolor},
        lanename/.style={font=\footnotesize, anchor=east},
        caption/.style={font=\footnotesize, anchor=west, align=left},
        fall/.style={-{Stealth[length=2.2mm]}, semithick, shorten >=2pt, shorten <=2pt}
    ]
        % the lst word
        \node[font=\ttfamily] at (-0.4, 2.6) {[};
        \node[stop] (w1) at (0.9, 2.6) {//jupiter};
        \node[letter] (w2) at (3.1, 2.6) {moons};
        \node[letter] (w3) at (5.3, 2.6) {io};
        \node[stop] (w4) at (7.5, 2.6) {//juno};
        \node[font=\ttfamily] at (8.8, 2.6) {]};
        \node[caption] at (9.4, 2.6) {a word of letters, \texttt{lst::T}};
        % the two lanes
        \node[lanename, text=lanecolor] at (-0.6, 0.7) {location};
        \node[lanename] at (-0.6, -0.55) {data};
        \node[stop] (l1) at (0.9, 0.7) {//jupiter};
        \node[stop] (l2) at (3.1, 0.7) {//juno};
        \node[letter] (d1) at (5.3, -0.55) {moons};
        \node[letter] (d2) at (7.5, -0.55) {io};
        % each lane a rail between its letters
        \draw[lanecolor, thin] (-0.5, 0.7) -- (l1.west) (l1.east) -- (l2.west) (l2.east) -- (8.9, 0.7);
        \draw[thin] (-0.5, -0.55) -- (d1.west) (d1.east) -- (d2.west) (d2.east) -- (8.9, -0.55);
        \node[caption] at (9.4, 0.08) {a stop and a segment\\pass each other;\\stops keep their order,\\as segments do};
        % the letters fall into their lanes, //juno crossing left past the data
        \draw[fall, lanecolor] (w1) -- (l1);
        \draw[fall] (w2) -- (d1);
        \draw[fall] (w3) -- (d2);
        \draw[fall, lanecolor] (w4) -- (l2);
        % the uri the lanes spell
        \node[font=\ttfamily] (uri) at (4.2, -2.0) {\textcolor{lanecolor}{//jupiter//juno}/moons/io};
        \node[caption] at (9.4, -2.0) {a pair, location then data, \texttt{uri::T}};
        \draw[fall] (4.2, -1.0) -- (uri);
    \end{tikzpicture}
\end{equation*}
```

::: **Definition 7** (Location and data). Let $L$ be the stops, each a hop with its machine part, and $\Sigma$ the
segments of absolute data. The independence $I = (L \times \Sigma) \cup (\Sigma \times L)$ lets a stop and a segment
commute, and the *trace monoid* $\mathbb M(L \sqcup \Sigma, I)$ is the free monoid on $L \sqcup \Sigma$ with
$h\sigma = \sigma h$ for every $h \in L$ and $\sigma \in \Sigma$ [[13, 14]](#sec-references).
:::

::: **Proposition 9** (A uri is a pair). Let $\pi_L$ keep a word's stops and $\pi_\Sigma$ its segments, each in their
order. Then $\varphi(w) = (\pi_L(w), \pi_\Sigma(w))$ is an isomorphism of monoids
$\mathbb M(L \sqcup \Sigma, I) \cong L^* \times \Sigma^*$, and linearly

$$
\mathcal C\langle L \sqcup \Sigma\rangle / (h\sigma - \sigma h) \cong \mathcal C\langle L\rangle \otimes
\mathcal C\langle\Sigma\rangle,
$$

where

$$
(x \otimes u)(y \otimes v) = xy \otimes uv.
$$

:::

::: *Proof.* The map $\varphi$ is well defined, as $h\sigma = \sigma h$ changes the order of a stop and a segment alone,
which neither projection sees. It is a homomorphism, as the projections of a concatenation are the concatenations of
the projections, and onto, as $(x, u) = \varphi(x\,u)$. It is one to one: commuting each stop left past the segments
before it orders a word as $w = \pi_L(w)\,\pi_\Sigma(w)$, so if $\varphi(w) = \varphi(w')$, then
$$
\begin{equation*}
\begin{array}{lclll} w &=& \pi_L(w)\,\pi_\Sigma(w) && [\text{each stop commutes left past the segments}] \\
&=& \pi_L(w')\,\pi_\Sigma(w') && [\varphi(w) = \varphi(w')] \\
&=& w' && [\text{each stop commutes left past the segments}].
\end{array}
\end{equation*}
$$
The ring of a quotient monoid is the quotient of the free algebra by the ideal its relations generate, and the ring of
a product of monoids is the tensor product of their rings, so the rings are isomorphic as stated. ◻
:::

**The lst map is the quotient, and its converse a section.** `as(uri::T)` reads a word of letters as its trace, the
quotient of Proposition 9, and `as(lst::T)` writes a uri as the word with its stops first, the order the proof puts a
word in. A uri read through both comes back.

```mtron_pre
<//jupiter//juno/moons/io>.as(lst::T)
<//jupiter//juno/moons/io>.as(lst::T).as(uri::T)
```

**The product works part by part.** By Proposition 9, $(x \otimes u)(y \otimes v) = xy \otimes uv$: the locations chain
and the data concatenates.

```mtron_pre
<//jupiter/moons> * <//juno/io>
```

**A machine label is a location letter.** It passes the data but not a hop, so a machine part belongs to the stop it
follows. Dialing host 1 from the machine `::a::b::` on host 0 is another route than reaching `::a::b::` on host 1: reach
belongs to the machine that dialed.

```mtron_pre
[NO_PROMPT] [== dial 1 from ::a::b:: on 0 ==]
<//0::a::b:://1>
[NO_PROMPT] [== ::a::b:: on 1 ==]
<//0//1::a::b::>
```

**Relative data is a variable where it lands.** Relative data, which no root opens, does not pass a location. Placed
before one, it is that location's variable: `x` before the machine `::b::` is the variable `x` at `::b::`, and `a`
before host 1 is the variable `a` at 1's root machine. The product stays associative across a walk back, `//..`, as
both groupings land at `a`.

```mtron_pre
[NO_PROMPT] [== relative data under a machine is its variable ==]
<x> * <::b::>
[NO_PROMPT] [== under a host too ==]
<a> * <//1>
[NO_PROMPT] [== both groupings land at a ==]
<a>.mult(<//1>).mult(<//..>)
<a>.mult(<//1>.mult(<//..>))
```

<!--
OPEN (from the notes): a variable on a later hop (a * //1 * //2) waits on §8 of the design document. Today
[moons,<//jupiter>,io,<//juno>].as(uri::T) fails for that reason: moons before //jupiter is jupiter's variable, which
the later hop //juno would carry. The trail for run-time //.. (design document, open 5).
-->

# Here, Back, and the Crossroads

A dot walks without naming anything: `.` is here, and `..` is one step back. Each dimension has its dots, `/..` in the
data, `::..` among machines and `//..` across the network, and one algebra governs all three. They differ only at the
root. The dot `.` is also the crossroads, where a walk switches dimension.

**A step back cancels a step.** In the data, `..` undoes the segment before it. Every walk is then some steps back and
some steps forward, which is how RFC 3986 writes a relative reference [[6]](#sec-references), and a read folds the dots
as it walks: two steps up from Io is Jupiter.

```mtron_pre
<../../moons/io>
[NO_PROMPT] [== up from Io to Jupiter's radius ==]
*<bodies/jupiter/moons/io/../../radius>
```

::: **Definition 8** (Dot monoid). The *dot monoid* of the segments $\Sigma$ is
$\mathbb D(\Sigma) = \langle \Sigma, q \mid \sigma q = 1 \text{ for every } \sigma \in \Sigma \rangle$, where $q$ is
`..`,
a step back that names no segment. It belongs to the bicyclic family [[5]](#sec-references). Its *depth* $d$ sends each
segment to $+1$ and $q$ to $-1$.
:::

::: **Proposition 10** (Back, then forward). Every element of $\mathbb D(\Sigma)$ is $q^m w$ for exactly one $m \ge 0$
and one word $w \in \Sigma^*$, and its depth is $|w| - m$.
:::

::: *Proof.* Rewrite any factor $\sigma q$ of a word to the empty word. Each rewrite shortens the word, so rewriting
stops. Two such factors could overlap only where one ends as the other starts, on a $q$ that would have to be a
segment, so they never overlap: two rewrites at once commute, and by Newman's lemma every way of rewriting a word ends
at one word. A word with no factor $\sigma q$ has each $q$ before each segment, so it is $q^m w$, one for each element.
The depth is well defined, as $d(\sigma q) = 1 - 1 = 0 = d(1)$, and
$$
\begin{equation*}
\begin{array}{lclll} d(q^m w) &=& m\,d(q) + \sum_{\sigma \in w} d(\sigma) && [\text{$d$ is a homomorphism}] \\
&=& -m + |w| && [\text{Definition 8}].
\end{array}
\end{equation*}
$$
◻
:::

**Three behaviors at the root.** A walk back past the root has nowhere to go, and each dimension answers in its own way.
The data absorbs: above the root is the root, as RFC 3986 resolves `/..` to `/`. A machine goes negative: two steps
back from the root machine are the anti-machine of depth $-2$. The network keeps its step pending: a step back across
machines needs the trail of hops a running walk leaves, so `//..` after data waits, while a hop and its own step back
cancel at once.

```mtron_pre
[NO_PROMPT] [== the data absorbs: up past the root is the root ==]
</bodies/../../bodies/jupiter/radius>.eq(</bodies/jupiter/radius>)
[NO_PROMPT] [== a machine goes negative: the anti-machine, depth -2 ==]
<::..::..>
[NO_PROMPT] [== the network keeps the step pending ==]
</x> * <//..>
[NO_PROMPT] [== a hop and its own step back cancel ==]
<//1> * <//..>
```

**Note.** As of the time of this writing, the concept of an anti-machine has yet to be understood. The initial
impression is that of a machine that runs backwards, easily realized in quantum metatron, where the coefficient ring's
carrier is the complex numbers, $\mathcal C = \mathbb C$ with $i^2 = -1$. There a sum adds parts, a product multiplies
by the rule $i^2 = -1$, and the product distributes over the sum:
$$
\begin{equation*}
\begin{array}{lcl} (a + bi) + (c + di) &=& (a + c) + (b + d)\,i \\ (a + bi)\,(c + di) &=& (ac - bd) + (ad + bc)\,i \\
z\,(w + v) &=& z\,w + z\,v.
\end{array}
\end{equation*}
$$

**A branch distributes over the dots that meet it.** A step back from a branch steps back from each of its terms, so
two walks up land twice: $a\,(b + c)\,q = a\,b\,q + a\,c\,q = 2a$. Hops and machines fold at once, and data dots fold
when they are read.

```mtron_pre
[NO_PROMPT] [== two walks up, two copies ==]
<::a::{b,c}::..>
[NO_PROMPT] [== two walks up, two copies of the moons ==]
*<bodies/jupiter/moons/{io,europa}/..>
[NO_PROMPT] [== a machine pop folds at once ==]
<::a::b::> * <::..>
[NO_PROMPT] [== data dots wait for the read ==]
<a/b> * <../..>
```

**The crossroads.** On its own dimension `.` is here. On a dimension the walk has passed, it is a switch: each move
after it runs along its own dimension, and the other two ride along. Figure 6 walks a cube of eight addresses: a lander
on Io and one on Europa, an arm on each lander, and two readings on each arm. The walk takes four edges, one dimension
at a time.

```tikzd fig=fig-05 alt="The crossroads cube: a lander on Io and on Europa, an arm on each lander, two readings on each arm, eight uris at the corners of a cube whose edges are the network, machine and data dimensions. The walk moves along one dimension at a time while the other two ride along: across the network from Io to Europa, down the machine to the arm, along the data from quakes to heat, and back across the network to Io. The corners off the walk are faint."
% the crossroads cube: a uri is a point on a grid of three dimensions, network (//), machine (::) and data (/), and a
% crossroads (.) moves it along one dimension while the other two ride along. A lander on each of two moons, an arm on
% each lander, two readings on each arm: eight uris, the cube's corners. The walk (a light red, #d65c5c, legible in either ink) takes
% four edges, each move the text a docs run folds: <//io::lander::/quakes//.//..//europa> is //europa::lander::/quakes,
% then ::.::lander::arm:: moves the machine, ::./heat the data, and //.//..//io goes back to Io. The corners off the
% walk are drawn faint: the grid holds them whether or not a walk stands on them
\begin{equation*}
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[scale=0.76,
        vtx/.style={circle, fill, inner sep=1.4pt},
        ghost/.style={circle, draw, fill=none, inner sep=1.2pt, opacity=0.5},
        lbl/.style={font=\small\ttfamily},
        glbl/.style={font=\small\ttfamily, text opacity=0.55},
        cube/.style={opacity=0.45},
        hid/.style={dashed, opacity=0.3},
        walk/.style={line width=1.6pt, ->, >=stealth, color=lanecolor, shorten >=3pt, shorten <=3pt},
        move/.style={font=\small\ttfamily, text=lanecolor, inner sep=1.5pt},
        dim/.style={font=\small, text=lanecolor, inner sep=1.5pt}
    ]
        % the corners: (network, machine, data), each coordinate one of two values
        \coordinate (000) at (0, 0);
        \coordinate (100) at (7.6, 0);
        \coordinate (010) at (0, 3.8);
        \coordinate (110) at (7.6, 3.8);
        \coordinate (001) at (3.4, 2.0);
        \coordinate (101) at (11.0, 2.0);
        \coordinate (011) at (3.4, 5.8);
        \coordinate (111) at (11.0, 5.8);
        % the grid: every combination of the three coordinates
        \draw[hid] (000) -- (001) -- (101);
        \draw[hid] (001) -- (011);
        \draw[cube] (000) -- (100) -- (110) -- (010) -- cycle;
        \draw[cube] (100) -- (101) -- (111) -- (110);
        \draw[cube] (010) -- (011) -- (111);
        % the walk: one dimension per move, the other two ride along
        \draw[walk] (000) -- (100);
        \draw[walk] (100) -- (110);
        \draw[walk] (110) -- (111);
        \draw[walk] (111) -- (011);
        % the moves, each the crossroads text that makes it
        % each dimension's name sits against its move's text, so the pair keeps its gap at any font size
        \node[move, anchor=north] (mnet) at (3.8, -0.12) {//.//..//europa};
        \node[dim, anchor=north] at (mnet.south) {network};
        \node[move, anchor=east] (mmach) at (7.45, 1.45) {::.::lander::arm::};
        \node[dim, anchor=north east] at (mmach.south east) {machine};
        \node[move, anchor=south east] (mdata) at (8.9, 4.75) {::./heat};
        \node[dim, anchor=east] at (mdata.west) {data};
        \node[move, anchor=south] (mback) at (7.2, 5.92) {//.//..//io};
        \node[dim, anchor=south] at (mback.north) {network, back};
        % the points the walk stands on
        \node[vtx] at (000) {};
        \node[lbl, align=right, anchor=north east] at (0.12, -0.08) {//io::lander::\\/quakes};
        \node[vtx] at (100) {};
        \node[lbl, align=left, anchor=north west] at (7.48, -0.08) {//europa::lander::\\/quakes};
        \node[vtx] at (110) {};
        \node[lbl, anchor=north east] at (7.5, 3.68) {//europa::lander::arm::/quakes};
        \node[vtx] at (111) {};
        \node[lbl, align=left, anchor=south west] at (10.95, 5.88) {//europa::lander::arm::\\/heat};
        \node[vtx] at (011) {};
        \node[lbl, align=right, anchor=south east] at (3.45, 5.88) {//io::lander::arm::\\/heat};
        % the rest of the grid
        \node[ghost] at (010) {};
        \node[glbl, align=right, anchor=east] at (-0.12, 3.8) {//io::lander::arm::\\/quakes};
        \node[ghost] at (001) {};
        \node[glbl, align=left, anchor=south west] at (3.48, 2.06) {//io::lander::\\/heat};
        \node[ghost] at (101) {};
        \node[glbl, align=left, anchor=west] at (11.12, 2.0) {//europa::lander::\\/heat};
        % the three dimensions
        \begin{scope}[shift={(12.2, -1.1)}]
            \draw[->, >=stealth, thick] (0, 0) -- (1.0, 0);
            \node[font=\footnotesize, anchor=west] at (1.05, 0) {\texttt{//} network};
            \draw[->, >=stealth, thick] (0, 0) -- (0, 0.8);
            \node[font=\footnotesize, anchor=south] at (0, 0.85) {\texttt{::} machine};
            \draw[->, >=stealth, thick] (0, 0) -- (0.55, 0.33);
            \node[font=\footnotesize, anchor=south west] at (0.5, 0.3) {\texttt{/} data};
        \end{scope}
    \end{tikzpicture}
\end{equation*}
```

```mtron_pre
[NO_PROMPT] [== network: Io to Europa ==]
<//io::lander::/quakes//.//..//europa>
[NO_PROMPT] [== machine: the lander to its arm ==]
<//europa::lander::/quakes::.::lander::arm::>
[NO_PROMPT] [== data: quakes to heat ==]
<//europa::lander::arm::/quakes::./heat>
[NO_PROMPT] [== network, back to Io ==]
<//europa::lander::arm::/heat//.//..//io>
[NO_PROMPT] [== three dimensions, one crossroads ==]
<//io::lander::/quakes//.//..//europa::lander::arm::/heat>
```

<aside class="deep-dive">

**A Uri Is a Row**

A uri is a pair (Proposition 9), so as data it is a row of two columns, its location and its data, and a product
concatenates each column on its own: the locations chain and the data extends, and the two columns never interleave.
Its three dimensions are three columns, and a move at the crossroads rewrites one of them while the other two ride
along. A step back is a join on the parent. The Running Example's table is also the table `bodies` in `lite`, with a
column `orbits` for the body each body orbits, and going up from Io is one join. Two walks up are two rows, and they
come back as one rec at point 2, the count the sum keeps.

```mtron_pre
[HIDDEN] *lite.sql("DROP TABLE IF EXISTS pairs; CREATE TABLE pairs (location TEXT, data TEXT); INSERT INTO pairs VALUES ('//jupiter','moons'),('//juno','io'); DROP TABLE IF EXISTS addr; CREATE TABLE addr (network TEXT, machine TEXT, data TEXT); INSERT INTO addr VALUES ('//io','::lander::','/quakes'); SELECT 1")
[NO_PROMPT] [== SQL: the product, column by column ==]
*lite.sql("SELECT a.location || b.location AS location, a.data || '/' || b.data AS data  /
           FROM pairs a, pairs b WHERE a.location = '//jupiter' AND b.location = '//juno'")
[NO_PROMPT] [== mtron ==]
<//jupiter/moons> * <//juno/io>
[NO_PROMPT] [== SQL: a move along one dimension, the other two ride along ==]
*lite.sql("SELECT '//europa' || machine || data AS uri FROM addr")
[NO_PROMPT] [== mtron: the network, Io to Europa ==]
<//io::lander::/quakes//.//..//europa>
[NO_PROMPT] [== SQL: up from Io, a join on the parent ==]
*lite.sql("SELECT p.body, p.radius FROM bodies m JOIN bodies p ON m.orbits = p.body  /
           WHERE m.body = 'io'")
[NO_PROMPT] [== mtron ==]
*<bodies/jupiter/moons/io/../../radius>
[NO_PROMPT] [== SQL: two walks up, two rows ==]
*lite.sql("SELECT p.body FROM bodies m JOIN bodies p ON m.orbits = p.body  /
           WHERE m.body IN ('io', 'europa')")
[NO_PROMPT] [== mtron: two walks up, two copies ==]
*<bodies/jupiter/moons/{io,europa}/..>
```

**Where SQL stops.** Above the root a join finds no row. mtron's three dimensions answer three ways there: the data
absorbs, a machine goes negative, and a step back across the network waits for the trail of hops a running walk
leaves.

</aside>

<!--
GREEN FIELDS (from the notes): one eager normal form (should data dots fold to q^m w when a uri is made? today they
fold only at read, while hops and machines fold at once); the trail for run-time //.. (design document, open 5).
-->

# Topologies are Polynomials

A cluster's topology is the sum of its routes, and a route is a word of stops, so a topology is a polynomial in the
location ring. Factored on the left it is a trie, and each place in the trie receives its derivative, the part of the
topology past it.

**A brace reads by its dimension.** Braces stand in every slot, hosts, machine labels, data and schemes, and the same
brace reads differently by dimension. A host holds no coefficient, so a host brace is names, even of whole numbers:
`//{0,1}` is two hosts. In data a brace of whole numbers is a coefficient, so `a/{0,1}` is `a` counted zero or one
times, `a/{?}`. A branch nests only through a product, so there are no nested streams: `{x/{a,b},c}` is
`{x/a,x/b,c}`.

```mtron_pre
[NO_PROMPT] [== a host brace is names ==]
<//{0,1}/a>.-<
[NO_PROMPT] [== a data brace of whole numbers is a coefficient ==]
<a/{0,1}>
[NO_PROMPT] [== no nested streams ==]
<{x/{a,b},c}>.-<
```

**A topology is its trie.** The solar topology is seven routes, from the cluster to each planet and on to each moon.
Written as its trie, it reads as its sum.

```mtron_pre
[NO_PROMPT] [== the trie parses as its sum: seven routes ==]
<//{earth//moon,mars//{phobos,deimos},jupiter//{io,europa,ganymede,callisto}}/radius>.-<
```

Figure 7 draws the trie, each planet's part boxed.

```tikzd fig=fig-07 alt="The solar topology as its trie. From the cluster's root the stops //earth, //mars and //jupiter reach the planets, and from each planet a stop reaches each of its moons, read at /radius: seven routes. Each planet's part of the trie, what it receives, is boxed. Below, the topology //{earth//moon,mars//{phobos,deimos},jupiter//{io,europa,ganymede,callisto}}/radius."
% the solar topology as its trie (Topologies are Polynomials, Figure 7), drawn top down (Marko, 2026-12-12: "see about
% drawing it rotated 90 degrees ... you can have the text perpendicular to the lines"). The polynomial
% //{earth//moon, mars//{phobos,deimos}, jupiter//{io,europa,ganymede,callisto}}/radius factored on the left: from the
% cluster's root a stop reaches each planet, and each planet receives its derivative, the part of the topology below
% it, boxed, which it reads through its own door (localize). Each label sits beside its node, across its line. The
% stops are in the accent (a light red, #d65c5c). Seven moons, seven routes. No italics
\begin{equation*}
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[scale=1.06,
        place/.style={circle, fill, inner sep=1.6pt},
        rootnode/.style={circle, draw, inner sep=2.2pt},
        stop/.style={font=\small\ttfamily, text=lanecolor, inner sep=2pt},
        leaf/.style={font=\small\ttfamily, align=center, anchor=north, inner sep=2pt},
        part/.style={draw, dashed, rounded corners=4pt, opacity=0.5},
        partname/.style={font=\small, text=lanecolor, align=center, anchor=north, inner sep=2pt},
        caption/.style={font=\small, align=center}
    ]
        % the cluster's root
        \node[rootnode] (r) at (6.3, 0) {};
        \node[caption, anchor=south] at (6.3, 0.2) {the cluster};
        % the planets, each a stop from the root, the stop written beside the planet
        \node[place] (earth) at (0, -1.9) {};
        \node[place] (mars) at (3.3, -1.9) {};
        \node[place] (jupiter) at (9.6, -1.9) {};
        \draw (r) -- (earth);
        \draw (r) -- (mars);
        \draw (r) -- (jupiter);
        \node[stop, anchor=east] at ([xshift=-3pt]earth) {//earth};
        \node[stop, anchor=east] at ([xshift=-3pt]mars) {//mars};
        \node[stop, anchor=west] at ([xshift=3pt]jupiter) {//jupiter};
        % the moons, each a stop from its planet and read at /radius, written under the moon
        \foreach \m/\x in {moon/0, phobos/2.3, deimos/4.3, io/6.6, europa/8.6, ganymede/10.6, callisto/12.6} {
            \node[place] (\m) at (\x, -3.7) {};
            \node[leaf] at ([yshift=-3pt]\m) {\textcolor{lanecolor}{//\m}\\/radius};
        }
        \draw (earth) -- (moon);
        \draw (mars) -- (phobos);
        \draw (mars) -- (deimos);
        \foreach \m in {io, europa, ganymede, callisto}
            \draw (jupiter) -- (\m);
        % what each planet receives: its derivative, the part of the topology below it
        \draw[part] (-1.05, -2.3) rectangle (1.05, -4.85);
        \node[partname] at (0, -4.9) {what \texttt{//earth}\\receives};
        \draw[part] (1.3, -2.3) rectangle (5.3, -4.85);
        \node[partname] at (3.3, -4.9) {what \texttt{//mars} receives};
        \draw[part] (5.6, -2.3) rectangle (13.6, -4.85);
        \node[partname] at (9.6, -4.9) {what \texttt{//jupiter} receives};
        % the polynomial the trie spells
        \node[caption, anchor=north] at (6.3, -6.25)
            {the topology, seven routes:\\
            \texttt{//\char123earth//moon,mars//\char123phobos,deimos\char125,jupiter//\char123io,europa,ganymede,callisto\char125\char125/radius}};
    \end{tikzpicture}
\end{equation*}
```

::: **Definition 9** (Topology). A *topology* is a polynomial $t \in \mathcal C\langle L\rangle$ in the stops. For a
stop
$h$, the *derivative* $\partial_h t$ is the left quotient of Definition 2 read over the stops: the routes of $t$ that
begin with $h$, less $h$.
:::

::: **Proposition 11** (A topology is its trie). If $t$ is a topology, then
$t = t_\varepsilon\,\varepsilon + \sum_{h \in L} h\,\partial_h t$, where $t_\varepsilon$ is the coefficient of the empty
route.
:::

::: *Proof.* Let $t = \sum_w t_w\, w$, a finite sum of routes. Then
$$
\begin{equation*}
\begin{array}{lclll} t &=& t_\varepsilon\,\varepsilon + \sum_{w \neq \varepsilon} t_w\, w && [\text{the empty route apart}] \\
&=& t_\varepsilon\,\varepsilon + \sum_{h \in L} \sum_{u} t_{hu}\; h\,u && [\text{each route begins with one stop}] \\
&=& t_\varepsilon\,\varepsilon + \sum_{h \in L} h \sum_{u} t_{hu}\; u && [\text{distributivity}] \\
&=& t_\varepsilon\,\varepsilon + \sum_{h \in L} h\,\partial_h t && [\text{Definition 9}].
\end{array}
\end{equation*}
$$
◻
:::

Applied again to each derivative, the expansion is the trie, as Brzozowski's expansion of the data is in
[Sums Factor, Products Extend](#sec-sums-factor-products-extend).

**A place receives its derivative.** When a route reaches a machine, the network hands that machine the route past its
stop, its derivative, which the machine reads through its own door, one hop at a time. `localize()` computes it: Mars
receives the routes to its two moons, and a URL's server receives its path. `?hop=n` bounds how deep the walk goes.

```mtron_pre
[NO_PROMPT] [== what Mars receives ==]
<//mars//{phobos,deimos}/radius>.localize()
[NO_PROMPT] [== what JPL's server receives ==]
<https://jpl.example.org:8443/missions/juno>.localize()
```

**A sum that is a product folds.** A sum of routes that is a product of stops prints as that product, and one that is
no product keeps a term per route, the rule data follows (Proposition 1). The trie is the planner's decomposition, not
the printer's spelling: the article writes the trie, and the machine reads it, as a host brace of routes parses as their
sum.

```mtron_pre
[NO_PROMPT] [== a product of stops folds back into it ==]
<//{io,europa}//{lander,orbiter}/status>.-<.sum()
[NO_PROMPT] [== no product: a term per route ==]
<//mars//{phobos,deimos}/radius> + <//earth//moon/radius>
```

**The Deep Space Network is a ring of three.** Earth turns east, so a spacecraft passes westward from one complex to
the next, Goldstone to Canberra to Madrid and back to Goldstone. On a ring of $n$ places named by their offset, route
composition is cyclic convolution in $\mathcal C[x]/(x^n - 1)$, the characters are broadcasts with phases, and the
broadcast `//+` is the zero frequency, which every hop leaves unchanged. This is a lens only: names are references
(ruling 4), so metatron prints routes as words. As data, with the complex on duty first, the ring turns with `rot`.

```mtron_pre
<//earth//{goldstone,madrid,canberra}>.-<
[NO_PROMPT] [== Earth's turn, as data ==]
<goldstone/madrid/canberra>.rot(1)
[NO_PROMPT] [== three turns, a day ==]
<goldstone/madrid/canberra>.rot(3)
```

<aside class="deep-dive">

**A Place Holds Its Partition**

A topology is a table of routes, `routes(planet, moon)`, a row for each of its seven routes. Its trie is a `GROUP BY`
on the first stop, the moons of each planet together, and what a place receives, its derivative (Proposition 11), is
its partition: the rows a database partitioned by planet keeps together. `localize()` is partition pruning, the query
sent only where its rows live.

```mtron_pre
[HIDDEN] *lite.sql("DROP TABLE IF EXISTS routes; CREATE TABLE routes (planet TEXT, moon TEXT); INSERT INTO routes VALUES ('earth','moon'),('mars','phobos'),('mars','deimos'),('jupiter','io'),('jupiter','europa'),('jupiter','ganymede'),('jupiter','callisto'); SELECT 1")
[NO_PROMPT] [== SQL: seven rows ==]
*lite.sql("SELECT COUNT(*) AS routes FROM routes")
[NO_PROMPT] [== mtron: seven routes ==]
<//{earth//moon,mars//{phobos,deimos},jupiter//{io,europa,ganymede,callisto}}/radius>.-<.count()
[NO_PROMPT] [== SQL: the trie's first level, a GROUP BY ==]
*lite.sql("SELECT planet, group_concat(moon) AS moons FROM routes GROUP BY planet")
[NO_PROMPT] [== SQL: what Mars holds ==]
*lite.sql("SELECT moon FROM routes WHERE planet = 'mars'")
[NO_PROMPT] [== mtron: what Mars receives ==]
<//mars//{phobos,deimos}/radius>.localize()
```

**Where SQL stops.** A partition is one level, or two with subpartitions. A trie goes as deep as its routes, and each
place it reaches receives the rest of every route through it, one hop at a time.

</aside>

<!--
GREEN FIELDS (from the notes): the landing map onto C[Z_n]; hypercubes and the Walsh–Hadamard transform; live peers in
the article (harvested peers aliased as planets).
-->

# The Read Evaluates

Until now an address was a term to compute with. A read takes it to what it names, and the read is linear, so what the
earlier sections computed survives it: a branch read sums, a wildcard is a sum the space supplies, and the data is a
module over the uri ring. That is how Figure 1's walk works: each part of the address docks into its site, and the read
follows.

**A read is linear.** A branch write writes every term, and a branch read sums what it reads. Both Voyagers launched in
1977, so reading the branch reads 1977 twice.

```mtron_pre
[NO_PROMPT] [== a branch write writes every term ==]
probes/{voyager1,voyager2}/launched -> 1977
[NO_PROMPT] [== each term was written ==]
*<probes/voyager1/launched>
[NO_PROMPT] [== a branch read sums ==]
*probes/{voyager1,voyager2}/launched
```

::: **Definition 10** (Read). The *read* $*$ sends a reference to the stream of what its terms name in the space,
linearly, $*\big(\sum_i c_i\, u_i\big) = \sum_i c_i\,(*u_i)$, as the read of [[7]](#sec-references) does (Definition 5,
Claim 4). At a place $p$ the wildcard `+` is the sum of $p$'s children, $\sum_{\sigma \in \mathrm{children}(p)} \sigma$,
which the space supplies when the read reaches $p$, and `#`, any tail, is its star.
:::

::: **Proposition 12** (A wildcard is a sum the space supplies). If the children of the place $p$ are
$\sigma_1, \ldots, \sigma_k$, then $*(p \cdot {+} \cdot q) = \sum_{i=1}^{k} *(p\,\sigma_i\,q)$.
:::

::: *Proof.*
$$
\begin{equation*}
\begin{array}{lclll} *(p \cdot {+} \cdot q) &=& *\big(p\,(\sigma_1 + \cdots + \sigma_k)\,q\big) && [\text{Definition 10, at the place $p$}] \\
&=& *\big(p\,\sigma_1\,q + \cdots + p\,\sigma_k\,q\big) && [\text{distributivity}] \\
&=& *(p\,\sigma_1\,q) + \cdots + *(p\,\sigma_k\,q) && [\text{Definition 10, linearity}].
\end{array}
\end{equation*}
$$
◻
:::

```mtron_pre
[NO_PROMPT] [== the space supplies the + ==]
*<bodies/+/radius>
[NO_PROMPT] [== the wildcard is the sum of the children ==]
*<bodies/+/radius>.sum().eq(*<bodies/{earth,mars,jupiter}/radius>.sum())
[NO_PROMPT] [== two wildcards, every moon ==]
*<bodies/+/moons/+/radius>.count()
```

**The data is a module.** Descending from a read with `>>` reads what the longer address reads, as the subtree of a
subtree is the subtree at the joined path (Claim 4 of [[7]](#sec-references)). The data is a right module over the uri
ring.

```mtron_pre
*bodies>>jupiter>>radius
*<bodies/jupiter/radius>
```

**A reference re-docks the walk, and a route read is a move.** A `!*` field holds a reference, and a read that reaches
it carries on from the referent: the address re-docks there. That is Figure 1's walk, which the Introduction reads,
from a flyby to Io's record and on to an archive machine. A route read moves the walk to the route's place and reads
there: `*//1::c::d::/zzz` is `move(//1::c::d::).*<~/zzz>`, each machine on the way receiving its derivative
([Topologies are Polynomials](#sec-topologies-are-polynomials)), so the same read runs where the data lives.

<aside class="deep-dive">

**A Read Is a Join**

A reference is a table of its terms and their points, and a read is a join of that table with the data, linear as a
join is: each term's point multiplies what it reads, and a sum of references reads as the union of their tables
(Definition 10). A wildcard is a join the space supplies (Proposition 12). Under `bodies/+/moons/+`, the first `+` is
every planet and the second every moon of it: the join of `bodies` with itself, from planet to moon.

```mtron_pre
[HIDDEN] *lite.sql("DROP TABLE IF EXISTS refs; CREATE TABLE refs (body TEXT, point INT); INSERT INTO refs VALUES ('earth',1),('jupiter',2); SELECT 1")
[NO_PROMPT] [== SQL: the reference as a table, read through a join ==]
*lite.sql("SELECT SUM(b.radius * r.point) AS radius FROM refs r JOIN bodies b USING (body)")
[NO_PROMPT] [== mtron: Jupiter counted twice ==]
*<bodies/{earth,{2}jupiter}/radius>.sum()
[NO_PROMPT] [== SQL: two wildcards, a join from planet to moon ==]
*lite.sql("SELECT COUNT(*) AS moons, SUM(m.radius) AS radius  /
           FROM bodies p JOIN bodies m ON m.orbits = p.body")
[NO_PROMPT] [== mtron ==]
*<bodies/+/moons/+/radius>.count()
*<bodies/+/moons/+/radius>.sum()
```

**Where SQL stops.** A foreign key holds a key, and a query joins only where it says to. A `!*` field holds a
reference, and a read that reaches one follows it, re-docking the walk at the referent, wherever that lives.

</aside>

<aside class="deep-dive">

**Same Data, Two Languages**

A read runs on whatever space owns its address. Here the space is `lite`, an SQLite database mounted as a `tblespace::T`
at the namespace prefix `solar:`, a shortname its route table resolves, and the path maps onto the database with
`solar:planets` as a table, `earth` a row and `radius` a column. mtron declares the table before
it holds a row, in one statement: a planet is a rec with a `nat::T` radius and perhaps its moons, keyed by name, each a
moon with a `nat::T` radius of its own, and the table's type, `{2}planet{*}::T` at `solar:planets?typeq`, holds any
number of planets one level below it. Then both
languages write to the table and both read from it. mtron writes three planets and SQL reads them as rows; SQL inserts
five more and mtron reads all eight; SQL sets Jupiter to its equatorial radius and mtron reads the new value; mtron
restores Pluto and SQL's next query finds it, while Vulcan, written with a radius of `'unknown'`, is refused by the
type, and so is a Saturn with one moon of unknown size: the type holds every moon to its `nat::T` radius.

```mtron_pre
[HIDDEN] *lite.sql("DROP TABLE IF EXISTS planets; SELECT 1")
[NO_PROMPT] [== mtron declares the table ==]
rec::T[?[radius=>nat::T,  /
         {?}moons=>[{*}uri::T=>rec::T[?[radius=>nat::T]]@moon]]]@planet
solar:planets?typeq -> {2}planet{*}::T
[NO_PROMPT] [== mtron writes three rows ==]
solar:planets/earth -> [radius=>6371,moons=>[moon=>[radius=>1737]]]
solar:planets/mars -> [radius=>3390,moons=>[phobos=>[radius=>11],deimos=>[radius=>6]]]
solar:planets/jupiter -> [radius=>69911,moons=>[io=>[radius=>1822],europa=>[radius=>1561],  /
                          ganymede=>[radius=>2631],callisto=>[radius=>2410]]]
[NO_PROMPT] [== SQL reads them ==]
*lite.sql("SELECT id, radius FROM planets")
[NO_PROMPT] [== SQL writes five more ==]
*lite.sql("INSERT INTO planets (id, radius) VALUES ('mercury', 2440), ('venus', 6052),  /
           ('saturn', 58232), ('uranus', 25362), ('neptune', 24622);  /
           SELECT COUNT(*) AS n FROM planets")
[NO_PROMPT] [== mtron reads all eight ==]
*solar:planets/+/radius
[NO_PROMPT] [== SQL sets Jupiter to its equatorial radius, and mtron reads it ==]
*lite.sql("UPDATE planets SET radius = 71492 WHERE id = 'jupiter';  /
           SELECT id, radius FROM planets WHERE id = 'jupiter'")
*solar:planets/jupiter/radius
[NO_PROMPT] [== mtron restores Pluto, and SQL finds it ==]
solar:planets/pluto -> [radius=>1188]
*lite.sql("SELECT id, radius FROM planets WHERE radius < 3000")
[NO_PROMPT] [== the type refuses Vulcan, and a Saturn with a moon of unknown size ==]
[radius=>'unknown'].to(solar:planets/vulcan).catch('refused')
[radius=>58232,moons=>[titan    => [radius=>2575],  /
                       hyperion => [radius=>'unknown']]].to(solar:planets/saturn).catch('refused')
[NO_PROMPT] [== summed in the space, the read is SQL's SUM ==]
*solar:planets/+/radius.sum()
*solar:planets/+/radius.sum().explain()>>format
```

**Where SQL stops.** A planet's moons ride in one column. From SQL's perspective, the cell is a string of text, while
mtron walks into
it: the address goes on past the column, into the rec the cell holds.

```mtron_pre
[NO_PROMPT] [== SQL: one cell of text ==]
*lite.sql("SELECT typeof(moons) AS kind FROM planets WHERE id = 'jupiter'")
[NO_PROMPT] [== mtron: into the column ==]
*solar:planets/jupiter/moons/+/radius
```

</aside>

<!--
GREEN FIELDS (from the notes): !* references that name hosts are resolved where they are read, relative to that
place (ruling 4); live peers in the article, the Quick Start's *<//+/x> + 25 with harvested peers aliased as planets.
-->

# Search Before You Read

The read is linear (Definition 10), so whatever the ring does to a reference before the read is work the read never
does, and the answer does not change. This section counts that work in lookups. Paths that cancel are never looked
up, paths that coincide are looked up once, two patterns meet before either is read, and a corpus that repeats folds a
read to one period.

::: **Definition 11** (Corpus, cost). A *corpus* is a space read as a function $S$ from paths to values,
$S(u) = *u$. A reference $P = \sum_u p_u\,u$ reads $*P = \sum_u p_u\,S(u)$ (Definition 10), and the *cost* of the read
is its number of lookups, the size of the *support* $\mathrm{supp}(P) = \{u : p_u \neq 0\}$.
:::

**Interference.** Points add before the read, so two references that share paths interfere. Where their points
cancel, the path is never looked up: the Galilean moons less Europa are three addresses, and the read never visits
Europa. Where they add, the path is looked up once and counted twice: the Galilean moons plus the Laplace chain name
Io, Europa and Ganymede twice, seven radii read with four lookups.

```mtron_pre
galilean -> <bodies/jupiter/moons/{io,europa,ganymede,callisto}/radius>
chain -> <bodies/jupiter/moons/{io,europa,ganymede}/radius>
[NO_PROMPT] [== destructive: Europa cancels before the read ==]
*galilean - <bodies/jupiter/moons/europa/radius>
[NO_PROMPT] [== three lookups ==]
*(*galilean - <bodies/jupiter/moons/europa/radius>)
[NO_PROMPT] [== constructive: the Laplace chain twice ==]
*galilean +  *chain
[NO_PROMPT] [== seven radii, four lookups ==]
*(*galilean + *chain)
```

::: **Proposition 13** (Interference). If $P$ and $Q$ are references, $I = \mathrm{supp}(P) \cap \mathrm{supp}(Q)$ the
paths they share, and $Z = \{u \in I : p_u + q_u = 0\}$ the shared paths that cancel, then the read of $P + Q$ costs
$|\mathrm{supp}(P)| + |\mathrm{supp}(Q)| - |I| - |Z|$.
:::

::: *Proof.*
$$
\begin{equation*}
\begin{array}{lclll} |\mathrm{supp}(P + Q)| &=& |\{u : p_u + q_u \neq 0\}| && [\text{Definition 11}] \\
&=& |\mathrm{supp}(P) \cup \mathrm{supp}(Q)| - |Z| && [\text{the sum is $0$ off both supports, and cancels only in $I$}] \\
&=& |\mathrm{supp}(P)| + |\mathrm{supp}(Q)| - |I| - |Z| && [\text{inclusion and exclusion}].
\end{array}
\end{equation*}
$$
◻
:::

Each shared path saves a lookup, and each shared path whose points cancel saves two: the reads above cost
$4 + 1 - 1 - 1 = 3$ and $4 + 3 - 3 - 0 = 4$.

**Patterns meet and join before the read.** A pattern names a family of paths. Two patterns name the intersection of
their families, their *meet*, and the union, their *join*, before either is read.

::: **Definition 12** (Meet and join). For references $P$ and $Q$, let $p_w$ be the point $P$ gives a walk $w$, the sum
of the points of $P$'s terms whose patterns match $w$. The *meet* $P \wedge Q$ and the *join* $P \vee Q$ give each walk
the lesser and the greater of its two points, $(P \wedge Q)_w = \min(p_w, q_w)$ and $(P \vee Q)_w = \max(p_w, q_w)$.
:::

So a name meets `+` at the name, and two names meet only if they are one. Io under any planet meets any moon of Jupiter
at Jupiter's Io, one lookup, where reading the two patterns reads five radii to keep one.

::: **Proposition 14** (A sum is its meet and its join). If $P$ and $Q$ are references, then
$P + Q = (P \wedge Q) + (P \vee Q)$, and $P = (P \vee 0) + (P \wedge 0)$, the sum of its positive and its negative part.
:::

::: *Proof.* For every walk $w$,
$$
\begin{equation*}
\begin{array}{lclll} (P + Q)_w &=& p_w + q_w && [\text{the points of a sum add}] \\
&=& \min(p_w, q_w) + \max(p_w, q_w) && [\text{the lesser and the greater of two numbers are the two}] \\
&=& (P \wedge Q)_w + (P \vee Q)_w && [\text{Definition 12}],
\end{array}
\end{equation*}
$$
and with $Q = 0$, where every $q_w$ is $0$, the same lines give $p_w = \max(p_w, 0) + \min(p_w, 0)$. ◻
:::

The sum of the two patterns reads Io twice. Their join, the sum less the meet, reads each moon once: the read subtracts
the second Io before it is counted. Against the zero, the join keeps a reference's positive part and the meet its
negative part.

```mtron_pre
anyio -> <bodies/+/moons/io/radius>
jovian -> <bodies/jupiter/moons/+/radius>
[NO_PROMPT] [== Io under any planet, met with any moon of Jupiter ==]
*anyio.meet(*jovian)
[NO_PROMPT] [== one lookup ==]
from(*anyio.meet(*jovian))
[NO_PROMPT] [== the join, the sum less the meet ==]
*anyio.join(*jovian)
[NO_PROMPT] [== each moon once, where the sum reads Io twice ==]
from(*anyio.join(*jovian))
[NO_PROMPT] [== the sum is the meet plus the join ==]
*anyio +(*jovian).eq(*anyio.meet(*jovian) + (*anyio.join(*jovian)))
[NO_PROMPT] [== a reference split into its positive and negative parts ==]
<bodies/jupiter/moons/{io,{-1}europa}/radius>.join(<noobj>)
<bodies/jupiter/moons/{io,{-1}europa}/radius>.meet(<noobj>)
```

<aside class="deep-dive">

**Web Search for a Planet**

A search engine is a quotient. The archive records which spacecraft reached which outer planet: nine reached Jupiter,
four reached Saturn, Voyager 2 alone reached Uranus and Neptune, and New Horizons reached Pluto
[[22]](#sec-references). It writes them in two shards, the craft launched in the 1970s and those launched since, and
`visits` is their sum, sixteen paths `craft/planet`. A record holds each craft's launch year.

```mtron_pre
[NO_OUTPUT] <{pioneer10/jupiter,pioneer11/{jupiter,saturn},voyager1/{jupiter,saturn}}>  /
              .plus(<voyager2/{jupiter,saturn,uranus,neptune}>).to(early)
[NO_OUTPUT] <{galileo/jupiter,ulysses/jupiter,cassini/{jupiter,saturn}}>  /
              .plus(<{newhorizons/{jupiter,pluto},juno/jupiter}>).to(late)
[NO_OUTPUT] visits -> (*early + *late)
[NO_OUTPUT] launched -> [pioneer10=>1972,pioneer11=>1973,voyager1=>1977,voyager2=>1977,galileo=>1989,  /
                         ulysses=>1990,cassini=>1997,newhorizons=>2006,juno=>2011]
```

**Every query here is SQL.** Read `visits` as a table `visits(craft, planet)` of sixteen rows, and each query in this
box is one a database reader already writes. The difference is where it runs: metatron computes it as arithmetic on a
reference, before it reads what the reference names, so the read fetches only the hits, and Saturn less Jupiter reads
nothing.

| the box                                                | SQL over `visits(craft, planet)`                                                                                  | in database terms             |
|--------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------|-------------------------------|
| `*visits << <saturn>`                                  | `SELECT craft FROM visits WHERE planet = 'saturn'`                                                                | an inverted-index lookup      |
| `*visits.conv() <<(<voyager2>).conv()`                 | `SELECT planet FROM visits WHERE craft = 'voyager2'`                                                              | a primary-key range scan      |
| `*visits << *giants`                                   | `SELECT craft, COUNT(*) FROM visits WHERE planet IN ('jupiter', 'saturn', 'uranus', 'neptune') GROUP BY craft`    | ranked retrieval              |
| the meet of the four posting lists                     | the same, with `HAVING COUNT(*) = 4`                                                                              | relational division           |
| `*visits << <{saturn,{-1}jupiter}>`, its positive part | `SELECT craft FROM visits WHERE planet = 'saturn' EXCEPT SELECT craft FROM visits WHERE planet = 'jupiter'`       | an anti-join                  |
| Voyager 2's row as the divisor                         | `SELECT b.craft, COUNT(*) FROM visits a JOIN visits b USING (planet) WHERE a.craft = 'voyager2' GROUP BY b.craft` | a self-join, "more like this" |
| `early` and `late` divide alone, and the answers add   | each server groups its own rows, and the counts add                                                               | sharding by row               |
| each posting list answers alone                        | each planet's rows live on one server, and the query visits four                                                  | sharding by key               |
| `<clipper/jupiter> << *giants`                         | an `INSERT` changes each count by its own count                                                                   | incremental view maintenance  |

The SQL runs off the space, against `lite`, and its rows are the answers the quotients below compute in the space.

```mtron_pre
[HIDDEN] *lite.sql("DROP TABLE IF EXISTS visits; CREATE TABLE visits (craft TEXT, planet TEXT); INSERT INTO visits VALUES ('pioneer10','jupiter'),('pioneer11','jupiter'),('pioneer11','saturn'),('voyager1','jupiter'),('voyager1','saturn'),('voyager2','jupiter'),('voyager2','saturn'),('voyager2','uranus'),('voyager2','neptune'),('galileo','jupiter'),('ulysses','jupiter'),('cassini','jupiter'),('cassini','saturn'),('newhorizons','jupiter'),('newhorizons','pluto'),('juno','jupiter'); SELECT 1")
[NO_PROMPT] [== SQL: who reached Saturn ==]
*lite.sql("SELECT craft FROM visits WHERE planet = 'saturn'")
[NO_PROMPT] [== SQL: the giant planets, a count for each craft ==]
*lite.sql("SELECT craft, COUNT(*) AS n FROM visits  /
           WHERE planet IN ('jupiter', 'saturn', 'uranus', 'neptune') GROUP BY craft")
[NO_PROMPT] [== SQL: every giant planet, the division ==]
*lite.sql("SELECT craft FROM visits WHERE planet IN ('jupiter', 'saturn', 'uranus', 'neptune')  /
           GROUP BY craft HAVING COUNT(*) = 4")
[NO_PROMPT] [== SQL: Saturn, not Jupiter, an anti-join with no rows ==]
*lite.sql("SELECT craft FROM visits WHERE planet = 'saturn'  /
           EXCEPT SELECT craft FROM visits WHERE planet = 'jupiter'")
```

**The paths are a grid.** The points of `visits` are the matrix $C$ of Proposition 1, nine craft by five planets, with
$c_{xy} = 1$ where craft $x$ reached planet $y$ (Figure 8). A row is a left quotient, what a craft reached, and a
column is a right quotient, who reached a planet. A column is the planet's *posting list*, and the columns together
are an *inverted index* [[23]](#sec-references). By Proposition 2 a column of `visits` is a prefix of its converse, so
a store sorted on the converse finds each column in one place. Bigtable keys web pages by host names written
backwards, `com.cnn.www`, for the same reason: a domain becomes a prefix [[24]](#sec-references).

```tikzd fig=fig-08 alt="The visits as a grid of fURIs. Each row is a craft's paths as the archive writes them, the rows split into the shards early and late, and each column crosses every row at one planet. A dot is a path, sixteen in all. Voyager 2's row, a left quotient, and Saturn's column, a right quotient, cross at voyager2/saturn. Below, Saturn's column as metatron prints it."
% the visits as a grid of fURIs (Search Before You Read, the Web Search for a Planet box, Figure 8). Marko, 2026-12-11:
% "a strip of furis side by side. Then another one that comes in from the side and traverses all of the other's 1
% segment ... a grid." Each row is a craft's fURI as the dataset writes it, the rows split into the shards early and
% late; each column comes in from the side and crosses every row at one planet. A dot is a path craft/planet, sixteen
% in all. Saturn's column, a right quotient, and Voyager 2's row, a left quotient, are in the accent (#d65c5c); they
% cross at voyager2/saturn. No italics
\begin{equation*}
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[
        dot/.style={circle, fill, inner sep=1.6pt},
        hot/.style={circle, fill=lanecolor, inner sep=1.9pt},
        rail/.style={opacity=0.35},
        hotrail/.style={draw=lanecolor, line width=0.9pt},
        planet/.style={font=\small\ttfamily, anchor=south, inner sep=2pt},
        craft/.style={font=\small\ttfamily, anchor=east, inner sep=2pt},
        uri/.style={font=\small\ttfamily, anchor=west, inner sep=2pt},
        note/.style={font=\small, align=center, inner sep=2pt},
        shard/.style={font=\small\ttfamily, rotate=90, inner sep=2pt}
    ]
        % the columns, one per planet, each crossing every row
        \foreach \p/\x in {jupiter/0, saturn/1.3, uranus/2.6, neptune/3.9, pluto/5.2} {
            \coordinate (\p) at (\x, 0);
        }
        \foreach \x in {0, 2.6, 3.9, 5.2}
            \draw[rail] (\x, 0.3) -- (\x, -5.4);
        \draw[hotrail] (1.3, 0.3) -- (1.3, -5.4);
        \node[planet] at (0, 0.35) {jupiter};
        \node[planet, text=lanecolor] at (1.3, 0.35) {saturn};
        \node[planet] at (2.6, 0.35) {uranus};
        \node[planet] at (3.9, 0.35) {neptune};
        \node[planet] at (5.2, 0.35) {pluto};
        % the rows, one per craft, written as the dataset writes them; the shards early (above) and late (below)
        \foreach \c/\y in {pioneer10/0, pioneer11/-0.6, voyager1/-1.2, galileo/-2.7, ulysses/-3.3, cassini/-3.9,
                           newhorizons/-4.5, juno/-5.1} {
            \draw[rail] (-0.3, \y) -- (5.5, \y);
            \node[craft] at (-0.4, \y) {\c};
        }
        \draw[hotrail] (-0.3, -1.8) -- (5.5, -1.8);
        \node[craft, text=lanecolor] at (-0.4, -1.8) {voyager2};
        % the sixteen paths craft/planet
        \foreach \x/\y in {0/0, 0/-0.6, 0/-1.2, 0/-2.7, 0/-3.3, 0/-3.9, 0/-4.5, 0/-5.1, 5.2/-4.5}
            \node[dot] at (\x, \y) {};
        \foreach \x/\y in {1.3/-0.6, 1.3/-1.2, 0/-1.8, 1.3/-1.8, 2.6/-1.8, 3.9/-1.8, 1.3/-3.9}
            \node[hot] at (\x, \y) {};
        % the row fURIs as written
        \node[uri] at (5.9, 0) {pioneer10/jupiter};
        \node[uri] at (5.9, -0.6) {pioneer11/\char123jupiter,saturn\char125};
        \node[uri] at (5.9, -1.2) {voyager1/\char123jupiter,saturn\char125};
        \node[uri, text=lanecolor] at (5.9, -1.8) {voyager2/\char123jupiter,saturn,uranus,neptune\char125};
        \node[uri] at (5.9, -2.7) {galileo/jupiter};
        \node[uri] at (5.9, -3.3) {ulysses/jupiter};
        \node[uri] at (5.9, -3.9) {cassini/\char123jupiter,saturn\char125};
        \node[uri] at (5.9, -4.5) {newhorizons/\char123jupiter,pluto\char125};
        \node[uri] at (5.9, -5.1) {juno/jupiter};
        \node[note, anchor=south west] at (5.9, 0.35) {a row: what a craft reached};
        % the shards
        \draw[dashed, opacity=0.5] (-2.6, -2.25) -- (12.5, -2.25);
        \node[shard] at (-2.75, -0.9) {early};
        \node[shard] at (-2.75, -3.9) {late};
        % a column read: who reached Saturn
        \node[note, anchor=north] at (1.3, -5.65)
            {a column: who reached Saturn\\
            \texttt{\textcolor{lanecolor}{<\char123cassini,pioneer11,voyager1,voyager2\char125>}}};
    \end{tikzpicture}
\end{equation*}
```

```mtron_pre
[NO_PROMPT] [== who reached Saturn: a column ==]
*visits << <saturn>
[NO_PROMPT] [== where Voyager 2 went: a row, through the converse ==]
*visits.conv().<<(<voyager2>).conv()
[NO_PROMPT] [== the converse keeps Saturn's column under one prefix ==]
*visits.conv().meet(<saturn/+>)
```

**A query is a quotient.** A divisor that is a sum divides by each of its paths, and the quotients add (Definition 2):

$$
\begin{equation*}
E \ll \sum_y q_y\, y \;=\; \sum_y q_y\,(E \ll y) .
\end{equation*}
$$

Divided by a query of planets, a craft's point counts the planets of the query it reached, what retrieval calls its
coordination level. With weights on the query it is the inner product of Salton's vector space model
[[25]](#sec-references): the quotient is the product $C\,q$ of the matrix and the query, the posting lists added term
at a time. A craft at the query's full mass reached every planet in it. That is Codd's relational division
[[26]](#sec-references), the relational algebra's quotient, and it is the meet of the posting lists (Definition 12):
Voyager 2, the only craft to fly the Grand Tour. Figure 9 maps the query into the grid.

```mtron_pre
giants -> <{jupiter,saturn,uranus,neptune}>
[NO_PROMPT] [== the giant planets as a query ==]
*visits << *giants
[NO_PROMPT] [== term at a time: the four posting lists add ==]
*visits.<<(<jupiter>).plus(*visits.<<(<saturn>)) + (*visits.<<(<uranus>))  /
       .plus(*visits.<<(<neptune>)).eq(*visits << *giants)
[NO_PROMPT] [== every giant planet: the meet of the posting lists ==]
*visits.<<(<jupiter>).meet(*visits.<<(<saturn>)).meet(*visits.<<(<uranus>))  /
       .meet(*visits.<<(<neptune>))
```

```tikzd fig=fig-09 alt="A query mapped into the grid. The columns of Figure 8 are the inverted index, a posting list per planet. The query, the giant planets written as a uri, selects four columns, and the posting lists add along each row. Each row ends in its term of the quotient as metatron prints it, and Voyager 2 alone holds the query's full mass, four. Pluto's column is not in the query."
% a query mapped into the grid of fURIs (Search Before You Read, the Web Search for a Planet box, Figure 9). Marko,
% 2026-12-11: "mapping an inverted index and a query string into the grid." The grid is Figure 8's, the rows in the same
% places. The columns together are the inverted index, a posting list per planet. The query, the giant planets,
% comes in from the top and selects four columns (the accent, #d65c5c); the posting lists add along each row, and each
% row ends in its term of the quotient as metatron prints it. Voyager 2 alone holds the query's full mass. No italics
\begin{equation*}
    \definecolor{lanecolor}{RGB}{214,92,92}%
    \begin{tikzpicture}[
        dot/.style={circle, fill, inner sep=1.6pt},
        hot/.style={circle, fill=lanecolor, inner sep=1.9pt},
        rail/.style={opacity=0.35},
        hotrail/.style={draw=lanecolor, line width=0.9pt},
        planet/.style={font=\small\ttfamily, anchor=south, inner sep=2pt},
        craft/.style={font=\small\ttfamily, anchor=east, inner sep=2pt},
        uri/.style={font=\small\ttfamily, anchor=west, inner sep=2pt},
        note/.style={font=\small, align=center, inner sep=2pt}
    ]
        % the query, written as a uri, comes in from the top and selects four columns
        \node[note, anchor=south] at (1.95, 1.75) {the query};
        \node[font=\small\ttfamily, text=lanecolor, anchor=south, inner sep=2pt] at (1.95, 1.3)
            {<\char123jupiter,saturn,uranus,neptune\char125>};
        \foreach \x in {0, 1.3, 2.6, 3.9}
            \draw[->, draw=lanecolor] (\x, 1.3) -- (\x, 0.8);
        % the columns, one posting list per planet: the four the query selects, and Pluto's
        \foreach \x in {0, 1.3, 2.6, 3.9}
            \draw[hotrail] (\x, 0.3) -- (\x, -5.4);
        \draw[rail] (5.2, 0.3) -- (5.2, -5.4);
        \foreach \p/\x in {jupiter/0, saturn/1.3, uranus/2.6, neptune/3.9}
            \node[planet, text=lanecolor] at (\x, 0.35) {\p};
        \node[planet, opacity=0.5] at (5.2, 0.35) {pluto};
        % the rows, one per craft, in Figure 8's places
        \foreach \c/\y in {pioneer10/0, pioneer11/-0.6, voyager1/-1.2, voyager2/-1.8, galileo/-2.7, ulysses/-3.3,
                           cassini/-3.9, newhorizons/-4.5, juno/-5.1} {
            \draw[rail] (-0.3, \y) -- (5.5, \y);
            \node[craft] at (-0.4, \y) {\c};
        }
        % the sixteen paths: those in the query's columns add along their row
        \foreach \x/\y in {0/0, 0/-0.6, 1.3/-0.6, 0/-1.2, 1.3/-1.2, 0/-1.8, 1.3/-1.8, 2.6/-1.8, 3.9/-1.8, 0/-2.7,
                           0/-3.3, 0/-3.9, 1.3/-3.9, 0/-4.5, 0/-5.1}
            \node[hot] at (\x, \y) {};
        \node[dot, opacity=0.5] at (5.2, -4.5) {};
        % each row's term of the quotient, as printed
        \node[note, anchor=south west] at (5.9, 0.35) {each craft, counted};
        \node[uri] at (5.9, 0) {pioneer10};
        \node[uri] at (5.9, -0.6) {\char123 2\char125 pioneer11};
        \node[uri] at (5.9, -1.2) {\char123 2\char125 voyager1};
        \node[uri, text=lanecolor] at (5.9, -1.8) {\char123 4\char125 voyager2};
        \node[uri] at (5.9, -2.7) {galileo};
        \node[uri] at (5.9, -3.3) {ulysses};
        \node[uri] at (5.9, -3.9) {\char123 2\char125 cassini};
        \node[uri] at (5.9, -4.5) {newhorizons};
        \node[uri] at (5.9, -5.1) {juno};
        % the columns together are the inverted index
        \draw[opacity=0.6] (-0.15, -5.55) -- (-0.15, -5.7) -- (5.35, -5.7) -- (5.35, -5.55);
        \node[note, anchor=north] at (2.6, -5.75) {the inverted index, a posting list per planet};
    \end{tikzpicture}
\end{equation*}
```

**Not is interference.** A query term with the point $-1$ cancels what it shares (Proposition 13). Saturn less Jupiter
cancels the four craft that reached Saturn and leaves at $-1$ the five that reached Jupiter but not Saturn, so its
positive part (Proposition 14) is empty: every craft that reached Saturn reached Jupiter on the way. The read comes
after the search and looks up only what survives (Definition 11): four launch years for Saturn, and none for Saturn
less Jupiter.

```mtron_pre
[NO_PROMPT] [== Saturn less Jupiter ==]
*visits << <{saturn,{-1}jupiter}>
[NO_PROMPT] [== its positive part: no craft ==]
*visits.<<(<{saturn,{-1}jupiter}>).join(<noobj>)
[NO_PROMPT] [== the launch years of the craft that reached Saturn: four lookups ==]
from(<launched>.mult(*visits << <saturn>))
[NO_PROMPT] [== Saturn less Jupiter: no lookups ==]
from(<launched>.mult(*visits.<<(<{saturn,{-1}jupiter}>).join(<noobj>)))
```

**A row is a query.** Divided by a craft's own row, the grid counts every craft by the planets the two share:
$E \ll \partial_x E$ is row $x$ of $C\,C^{\mathsf T}$. Library science calls it bibliographic coupling, two papers
coupled by the references they share [[27]](#sec-references), and a join index stores such pairs ahead of the query
[[28]](#sec-references). Voyager 2's row is the giant planets, so the craft most like Voyager 2 are the answer above.

```mtron_pre
[NO_PROMPT] [== the craft most like Voyager 2 ==]
*visits.<<(*visits.conv().<<(<voyager2>).conv()).eq(*visits << *giants)
```

**Linear on either side.** The quotient is linear in the store and in the query, and these are the two ways a search
engine divides its index among machines. Linear in the store, each shard divides alone and the answers add. That is
*document partitioning*, how Google's cluster divides the web [[29]](#sec-references), and here each craft, a machine,
could keep its own log. Linear in the query, each posting list answers alone, as the term-at-a-time line above shows.
That is *term partitioning*: each planet, a place, keeps a log of its visitors, and the query of the giant planets
dials four places rather than nine machines.

```mtron_pre
[NO_PROMPT] [== document partitioning: each shard divides alone ==]
*early.<<(*giants) + (*late.<<(*giants)).eq(*visits << *giants)
```

**An index keeps itself.** Linearity also maintains every standing query: an arrival adds its own quotient, and
nothing is rebuilt. When Europa Clipper reaches Jupiter in 2030 [[22]](#sec-references), the query of the giant planets
gains one craft at 1, and Voyager 2 still stands alone at 4. A row of $C\,C^{\mathsf T}$ is quadratic in the store and
changes by the product rule, the delta processing of Koch's ring of databases [[30]](#sec-references).

```mtron_pre
[NO_PROMPT] [== Europa Clipper's own quotient ==]
<clipper/jupiter> << *giants
[NO_PROMPT] [== added to the standing answer, it answers for the grown archive ==]
*visits.plus(<clipper/jupiter>).<<(*giants).eq(*visits.<<(*giants).plus(<clipper>))
```

</aside>

**A periodic corpus folds.** A corpus can repeat. In the Laplace resonance, idealized to periods 1 : 2 : 4, one orbit
of Io takes Europa half way round and Ganymede a quarter, so four orbits of Io bring all three back. The configuration
after each orbit of Io is one of four records. Each holds Europa's and Ganymede's angles, Io's at 0°, and refers to
the next configuration with `!*`, so a read that follows `next` re-docks around the cycle and can follow it any number
of times. The angles keep the Laplace angle
$\lambda_{\mathrm{Io}} - 3\lambda_{\mathrm{Europa}} + 2\lambda_{\mathrm{Ganymede}}$ at 180°, which is why the three
moons never line up on one side.

```mtron_pre
[NO_PROMPT] [== the four configurations, each referring to the next ==]
[NO_OUTPUT] laplace/t0 -> [europa=>180,ganymede=>0,next=>!*<laplace/t1>]
[NO_OUTPUT] laplace/t1 -> [europa=>0,ganymede=>90,next=>!*<laplace/t2>]
[NO_OUTPUT] laplace/t2 -> [europa=>180,ganymede=>180,next=>!*<laplace/t3>]
[NO_OUTPUT] laplace/t3 -> [europa=>0,ganymede=>270,next=>!*<laplace/t0>]
[NO_PROMPT] [== one orbit of Io: Ganymede a quarter round ==]
*<laplace/t0/next/ganymede>
[NO_PROMPT] [== four orbits bring it back ==]
*<laplace/t0/next/next/next/next/ganymede>
```

::: **Definition 13** (Period). A corpus $S$ is *periodic* along a path $w$ with period $T > 0$ at a path $v$ when
$S(v\,w^T u) = S(v\,u)$ for every path $u$.
:::

::: **Proposition 15** (A periodic read folds). If $S$ is periodic along $w$ with period $T$ at $v$, then for every
path $u$ and every reference $\sum_{k \ge 0} c_k\, w^k$,
$*\big(v\,(\sum_k c_k\, w^k)\,u\big) = \sum_{r=0}^{T-1} \big(\sum_{k \equiv r \;(\mathrm{mod}\; T)} c_k\big)\, S(v\,w^r u)$.
:::

::: *Proof.* First, $S(v\,w^k u) = S(v\,w^{k \bmod T} u)$ for every $k \ge 0$, by induction on $k$. Below $T$,
$k \bmod T = k$. From $T$ on,
$$
\begin{equation*}
\begin{array}{lclll} S(v\,w^k u) &=& S(v\,w^T\,w^{k-T} u) && [\text{$w^k = w^T w^{k-T}$}] \\
&=& S(v\,w^{k-T} u) && [\text{Definition 13, with the path $w^{k-T} u$}] \\
&=& S(v\,w^{(k-T) \bmod T} u) && [\text{the induction hypothesis, $k - T < k$}] \\
&=& S(v\,w^{k \bmod T} u) && [\text{$(k - T) \bmod T = k \bmod T$}].
\end{array}
\end{equation*}
$$
Then
$$
\begin{equation*}
\begin{array}{lclll} *\big(v\,(\sum_k c_k\, w^k)\,u\big) &=& *\big(\sum_k c_k\, v\,w^k u\big) && [\text{distributivity}] \\
&=& \sum_k c_k\, S(v\,w^k u) && [\text{Definition 11}] \\
&=& \sum_k c_k\, S(v\,w^{k \bmod T} u) && [\text{the induction}] \\
&=& \sum_{r=0}^{T-1} \big(\sum_{k \equiv r \;(\mathrm{mod}\; T)} c_k\big)\, S(v\,w^r u) && [\text{like terms add}].
\end{array}
\end{equation*}
$$
◻
:::

The read factors through the quotient ring $\mathcal C[w]/(w^T - 1)$: reduced modulo $w^T - 1$ first, a reference reads
the same with at most $T$ lookups. Thirteen readings, after 0 to 12 orbits of Io, are three periods of four readings
and one more, $13 = 3 \cdot 4 + 1$, so the window $\sum_{k=0}^{12} w^k$ folds to $3\,(1 + w + w^2 + w^3) + 1$, four
lookups for thirteen.

```mtron_pre
[NO_PROMPT] [== Ganymede's angle after 0 to 12 orbits of Io ==]
[NO_OUTPUT] window -> (map(<laplace/t0>).mult(<>.{0,12}mult(next).sum()).mult(<ganymede>))
[NO_PROMPT] [== thirteen readings ==]
*window.-<.count()
[NO_PROMPT] [== thirteen lookups ==]
**window
[NO_PROMPT] [== folded: three periods and one reading ==]
folded -> (map(<laplace/t0>).mult(<>.{0,3}mult(next).sum().mult(<{3}>).plus(<>)).mult(<ganymede>))
[NO_PROMPT] [== four lookups ==]
**folded
[NO_PROMPT] [== the same read ==]
**window.sum().eq(**folded.sum())
```

A thousand and one readings fold the same way, to four lookups with points 251, 250, 250 and 250. Read term by term,
that window follows `next` 500,500 times, and factored, its trie is a chain of 1000 steps. Folded, it follows `next`
six times term by term and three times factored.

```mtron_pre
[NO_PROMPT] [== a thousand and one readings ==]
<>.{0,1000}mult(next).sum().-<.count()
[NO_PROMPT] [== folded: 250 periods and one reading ==]
<>.{0,3}mult(next).sum().mult(<{250}>).plus(<>)
```

**The ring folds what turns.** When the period belongs to the reference, the ring folds it without a corpus. A word of
$n$ segments comes back after $n$ turns, so rotations act on it through the integers modulo $n$, and the Deep Space
Network's duty over a thousand handoffs, its 1001 rosters, sums to three terms.

```mtron_pre
[NO_PROMPT] [== 1001 rosters, three terms ==]
<goldstone/madrid/canberra>.{0,1000}map(rot(1)).sum()
```

**A window slides by two lookups.** Consecutive windows overlap, and their difference telescopes in the ring, as an
orbit less its shift does (Proposition 3). The window of readings 0 to 12 less the window of readings 1 to 13 is
$1 - w^{13}$: two lookups, whatever the window's length, and on the periodic corpus $w^{13}$ reads as $w$. A running
read moves one reading for two lookups.

```mtron_pre
[NO_PROMPT] [== this window less the next: two terms ==]
<>.{0,12}mult(next).sum().minus(<>.{1,13}mult(next).sum())
```

**Two periods beat.** Earth and Mars come back to one relative position every synodic period,
$T_{\mathrm{syn}} = T_E T_M / (T_M - T_E)$, the period of the difference of their frequencies,
$1/T_{\mathrm{syn}} = 1/T_E - 1/T_M$. Mars' oppositions and launch windows come with it, and on circular orbits so
does the light time a `//` hop to Mars costs. Seven beats are close to fifteen Earth years and eight Mars years (The
Running Example), so the planets' eccentric geometry nearly repeats too. On circular orbits, sampled at a step that
divides the beat, a corpus of the two planets' geometry is periodic in it, and Proposition 15 folds a read of it to one
synodic period. From the table's sidereal periods the beat comes to 779.93 days, against the 779.94 NASA gives for
Mars [[15]](#sec-references).

```mtron_pre
[NO_PROMPT] [== the Earth–Mars beat, in days ==]
*bodies/earth/period.mult(*bodies/mars/period).div(*bodies/mars/period.minus(*bodies/earth/period))
```

**Frequencies are channels.** Over the complex numbers the transform of [Points and Spans as
Waves](#sec-points-and-spans-as-waves) is exact on the quotient ring $\mathbb C[w]/(w^T - 1)$. The ring is commutative,
and the $T$-th roots of unity split it into $T$ independent channels, one per frequency, so a read of a periodic corpus
is a sum over channels, and a corpus whose spectrum is known and sparse reads in few. metatron's points are integers,
which hold no primitive $T$-th root of unity for $T > 2$, so the channels wait for complex points. Bindings prune too,
by agreement rather than arithmetic, as [The Walk Comes Back](#sec-the-walk-comes-back) shows.

<aside class="deep-dive">

**A Fold Is an Early GROUP BY**

A periodic read folds (Proposition 15): reduce the reference modulo its period first, and the read looks up each phase
once, with its count as the point. SQL folds the same way once its author knows the period. Grouped by phase, the
thirteen orbits of the view `io13`, 0 to 12, are four phases at the points 4, 3, 3 and 3, the folded window. Read
through the Laplace configurations, the table `laplace`, joining first looks up thirteen rows and grouping first looks
up four, what databases call eager aggregation, and both give the angle the two reads give. The Deep Space Network's
thousand and one rosters are three turns.

```mtron_pre
[HIDDEN] *lite.sql("DROP TABLE IF EXISTS laplace; CREATE TABLE laplace (t INT, europa INT, ganymede INT); INSERT INTO laplace VALUES (0,180,0),(1,0,90),(2,180,180),(3,0,270); DROP VIEW IF EXISTS io13; CREATE VIEW io13 AS WITH RECURSIVE r(k) AS (SELECT 0 UNION ALL SELECT k + 1 FROM r WHERE k < 12) SELECT k FROM r; SELECT 1")
[NO_PROMPT] [== SQL: thirteen orbits, grouped by phase ==]
*lite.sql("SELECT CAST(mod(k, 4) AS INT) AS phase, COUNT(*) AS point FROM io13 GROUP BY phase")
[NO_PROMPT] [== mtron: the folded window ==]
<>.{0,3}mult(next).sum().mult(<{3}>).plus(<>)
[NO_PROMPT] [== SQL: join, then add: thirteen lookups ==]
*lite.sql("SELECT SUM(l.ganymede) AS angle FROM io13 r JOIN laplace l ON l.t = mod(r.k, 4)")
[NO_PROMPT] [== SQL: add, then join: four lookups ==]
*lite.sql("SELECT SUM(f.point * l.ganymede) AS angle FROM  /
           (SELECT mod(k, 4) AS phase, COUNT(*) AS point FROM io13 GROUP BY phase) f  /
           JOIN laplace l ON l.t = f.phase")
[NO_PROMPT] [== mtron: both reads ==]
**window.sum()
**folded.sum()
[NO_PROMPT] [== SQL: a thousand and one rosters, three turns ==]
*lite.sql("WITH RECURSIVE r(k) AS (SELECT 0 UNION ALL SELECT k + 1 FROM r WHERE k < 1000)  /
           SELECT CAST(mod(k, 3) AS INT) AS turn, COUNT(*) AS rosters FROM r GROUP BY turn")
[NO_PROMPT] [== mtron ==]
<goldstone/madrid/canberra>.{0,1000}map(rot(1)).sum()
```

**Where SQL stops.** The fold is the author's. SQL has no way for a table to declare its period, and no planner that
would use one, where a space that declares its symmetry would let the planner fold a read before it runs (Outlook).
The beats and the channels need complex values in both.

</aside>

<!--
GREEN FIELDS (from the notes): spaces that declare their symmetry, a period or a group acting on their addresses, so
that the planner folds a read in the quotient ring (a typed scheme, Outlook, could carry it, as in orbit://io/…); a
trie-ordered read that walks each shared prefix once (the 1000-step chain above); Parseval, which reads <P,S>
spectrally; the Hadamard product, which multiplies points where the meet takes the lesser, as its own instruction.
-->

# The Walk Comes Back

A read adds what it reads, and a sum forgets where its terms came from. Io and Ganymede are both in resonance with
Europa, and a read of the two reads Europa twice, its two keys gone. A *tag* keeps the walk. Written after a segment,
`:X` names the walk through it, and the read answers each value under the key its walk took, so part of the reference
comes back as a field of the answer.

```mtron_pre
[NO_PROMPT] [== a sum forgets its keys ==]
*<resonance/{io,ganymede}>
[NO_PROMPT] [== a tag keeps them ==]
*<resonance/+:R>
```

**Arms share their key.** Two arms below one key read as one record, so each body's radius and period come back
side by side. Arms may differ in length. Mars' radius and its moons' radii share the key of Mars, and one occurrence
of Mars serves both walks. Tags in series nest in walk order, the moons' walks inside the planet's.

```mtron_pre
[NO_PROMPT] [== two arms, one record per body ==]
*<bodies/+/{radius:R,period:Y}>
[NO_PROMPT] [== arms of two lengths: a planet and its moons ==]
*<bodies/mars/{radius:P,moons/+/radius:M}>
[NO_PROMPT] [== tags in series nest in walk order ==]
*<bodies/mars:P/moons/+:M/radius>
```

**The key comes back as data.** A trailing `/` returns each walk's key as a uri: Io's radius comes back on the arrow
from `io/radius`, the part of the reference that found it. Extended by that key, the head `bodies/jupiter/moons` names
the reading again. A value alone could not, since it holds no address and two bodies may share one.

```mtron_pre
[NO_PROMPT] [== each key comes back as a uri ==]
*<bodies/jupiter/moons/+/radius:R/>
[NO_PROMPT] [== the head extended by a key names the reading again ==]
from(<bodies/jupiter/moons>.mult(<io/radius>))
```

**A repeated tag joins.** A tag used twice binds its arms: each keeps only the walks to values that every arm under
the tag reaches. Europa is the one moon in resonance with both Io and Ganymede, and Io and Europa share no partner.
Distinct tags bind nothing, so each arm comes back whole. Among the Laplace configurations of [Search Before You
Read](#sec-search-before-you-read), the one where Europa and Ganymede line up is the one where their angles agree, both
at 180°, on the far side of Jupiter from Io.

```mtron_pre
[NO_PROMPT] [== Europa, in resonance with both ==]
*<resonance/{io:A,ganymede:A}>
[NO_PROMPT] [== each walk keeps its own point ==]
*<resonance/{{2}io:A,ganymede:A}>
[NO_PROMPT] [== Io and Europa share no partner ==]
*<resonance/{io:A,europa:A}>.count()
[NO_PROMPT] [== distinct tags bind nothing ==]
*<resonance/{europa:A,io:B}>
[NO_PROMPT] [== where Europa and Ganymede line up ==]
*<laplace/+/{europa:A,ganymede:A}>
```

::: **Definition 14** (Binding). Below a key $k$, let the arms $a_1, \ldots, a_n$ of a reference carry the tags
$X_1, \ldots, X_n$, and let $r_i = \sum_w c_w\, w$ be what $a_i$ reads, a sum of walks, each walk $w$ ending at a value
$\mathrm{val}(w)$. Write $S(r_i) = \{\mathrm{val}(w) : c_w \neq 0\}$ for the values $a_i$ reaches and
$V_X = \bigcap_{X_i = X} S(r_i)$ for the values every arm tagged $X$ reaches. Under $k$ the read answers the record
$\sum_i \big(X_i \Rightarrow \sum_{\mathrm{val}(w) \in V_{X_i}} c_w\, w\big)$, each arm under its tag and kept to its
tag's values, and nothing when some $V_X$ is empty. A tag used once keeps its arm whole, and a tag used twice is an
*equijoin*.
:::

The arms of one tag merge under it, as records merge at a key (Claim 15 of [[7]](#sec-references)), and each walk
keeps its own point: a binding filters walks, it does not multiply them.

**A binding is a barrier.** A sum of reads can be taken in parts and added. A binding cannot: the values two arms
share are known only where both arms are read.

::: **Proposition 16** (A binding is a barrier). Let two arms under one tag read $a = \sum_i a_i$ and
$b = \sum_j b_j$, with $a_i$ and $b_i$ held at the place $i$ and no points that cancel. Then
$S(a) \cap S(b) = \bigcup_{i,j} \big(S(a_i) \cap S(b_j)\big)$, so the places, each computing only
$S(a_i) \cap S(b_i)$, together miss every value found only in a cross term $S(a_i) \cap S(b_j)$, $i \neq j$.
:::

::: *Proof.*
$$
\begin{equation*}
\begin{array}{lclll} S(a) \cap S(b) &=& \big(\bigcup_i S(a_i)\big) \cap \big(\bigcup_j S(b_j)\big) && [\text{no point cancels, so a sum reaches what its parts reach}] \\
&=& \bigcup_{i,j} \big(S(a_i) \cap S(b_j)\big) && [\text{$\cap$ distributes over $\cup$}].
\end{array}
\end{equation*}
$$
◻
:::

If Io's resonance is held at one place and Ganymede's at another, their shared Europa lies in a cross term. Neither
place can bind it, and the binding waits where the two reads meet. That is why the bindings of Search Before You Read
prune at the read rather than before it: the walks agree or disagree only once their values are in one place.

<aside class="deep-dive">

**A Binding Is a Join Variable**

The resonance is the table `resonance(moon, partner)`. A sum forgets its keys as a projection does: SQL's two rows for
Europa come back as one rec at point 2, as the sum reads Europa twice. A repeated tag is a join variable, the shared
`X` of the conjunctive query `q(X) :- resonance(io, X), resonance(ganymede, X)`, an equijoin (Definition 14), and two
tagged fields that must agree are an equality between columns. Like a join, a binding is a barrier (Proposition 16):
a distributed database shuffles the two inputs of a join to where their keys meet, while a sum of reads needs no
shuffle.

```mtron_pre
[HIDDEN] *lite.sql("DROP TABLE IF EXISTS resonance; CREATE TABLE resonance (moon TEXT, partner TEXT); INSERT INTO resonance VALUES ('io','europa'),('europa','io'),('europa','ganymede'),('ganymede','europa'); SELECT 1")
[NO_PROMPT] [== SQL: a projection forgets its keys ==]
*lite.sql("SELECT partner FROM resonance WHERE moon IN ('io', 'ganymede')")
[NO_PROMPT] [== mtron ==]
*<resonance/{io,ganymede}>
[NO_PROMPT] [== SQL: a repeated tag is a join variable ==]
*lite.sql("SELECT a.partner FROM resonance a JOIN resonance b ON a.partner = b.partner  /
           WHERE a.moon = 'io' AND b.moon = 'ganymede'")
[NO_PROMPT] [== mtron ==]
*<resonance/{io:A,ganymede:A}>
[NO_PROMPT] [== SQL: Io and Europa share no partner ==]
*lite.sql("SELECT COUNT(*) AS n FROM resonance a JOIN resonance b ON a.partner = b.partner  /
           WHERE a.moon = 'io' AND b.moon = 'europa'")
[NO_PROMPT] [== mtron ==]
*<resonance/{io:A,europa:A}>.count()
[NO_PROMPT] [== SQL: two columns that must agree ==]
*lite.sql("SELECT t FROM laplace WHERE europa = ganymede")
[NO_PROMPT] [== mtron ==]
*<laplace/+/{europa:A,ganymede:A}>
```

**Where SQL stops.** A key column is a value. A tag's key comes back as a uri, and extended by it the head names the
reading again: what was found is an address.

</aside>

**After the read.** What comes back is data. A key is a uri, a record holds the walks a reference took, and a binding
holds the values its arms share. What was address before the read is answer after it, and an answer can be written,
moved and read again, the questions
of [Ring Theoretic Distributed Structures](./ring-theoretic-distributed-structures.md)
[[7]](#sec-references).

<!--
GREEN FIELDS (from the notes): is a binding a generic instantiated at a walk? A link to [Parametric Identities in Ring
Theory](./parametric-identities-in-ring-theory.md). Avoid the tag T: it is the type token and prints as <T>. A tag on a
brace ({earth,mars}:P) reads nothing today.
-->

# Outlook

A uri in metatron is a term of a ring before its read, a route during it and data after it. Before the read its sums
factor, its products extend, its spans iterate maps, its masks select segments, its dots go back, and its patterns meet
and join. At the read the polynomial is evaluated where its terms live and counted as it counts, so the arithmetic done
beforehand is work the read never does. After the read the walk comes back as data, keys and all. The sister articles
carry the algebra further. A read placed across peers is a fold that [Ring Theoretic Distributed
Computing](./ring-theoretic-distributed-computing.md) [[17]](#sec-references) pushes into the branches of its input, a
walk through `!*` references is a traversal of [Graph Traversal Rings](./graph-traversal-rings.md)
[[18]](#sec-references), and the machine that evaluates a read computes in the tensor product of [An M ⊗_R N Computing
Machine](./tensor-product-computing-machine.md) [[19]](#sec-references).

**Typed schemes.** A module could own its scheme, and a scheme could be a type whose constructor takes the authority,
the machine and the data, so that `clstr://booger.local/a/b/c` reads as `clstr(booger.local, /a/b/c)`. metatron has the
precedents: a scheme already selects a space (`g:V/1`), `self:/a` is an alias for `loop://self/a`, and
`.as(ws_client::T)` constructs a uri into a typed obj. A typed scheme could also carry what a space knows about its own
addresses, such as the period of a corpus, so that a planner folds a read in its quotient ring before it runs, as in
`orbit://io/…`.

**What stays open.** Each section leaves a question.

- [Sums Factor, Products Extend](#sec-sums-factor-products-extend). Weights other than $\pm 1$ along an orbit would give
  the binomial and Fibonacci families their generating functions. Which families can a span-iterated map name, regular,
  context-free or beyond, and how does a space read one without expanding it?
- [Segments as Positions](#sec-segments-as-positions). Sums of shifts, the group ring $\mathbb Z[t, t^{-1}]$, would
  make rotation a ring action rather than a monoid action. Lyndon words name necklaces canonically, and the
  Chen–Fox–Lyndon factorization writes every path in them.
- [Points and Spans as Waves](#sec-points-and-spans-as-waves). Location letters commute with data letters, so an island
  can be the two-dimensional $\mathbb C[x] \otimes \mathbb C[w]$. Matching a pattern at every offset is the matching
  with don't-cares of Fischer and Paterson [[20]](#sec-references). The characters of $\mathbb Z_n$ are complex and
  need complex points.
- [Here, Back, and the Crossroads](#sec-here-back-and-the-crossroads). Data dots fold at the read, while hops and
  machines fold when a uri is made, and one eager normal form would fold them alike. The anti-machine waits on complex
  points too.
- [Topologies are Polynomials](#sec-topologies-are-polynomials). A ring of places lands on $\mathbb C[\mathbb Z_n]$,
  and a hypercube of places on the Walsh–Hadamard transform. Live peers, harvested and aliased as planets, would let
  the article read a real cluster.
- [The Read Evaluates](#sec-the-read-evaluates). A `!*` reference that names a host is resolved where it is read,
  relative to that place.
- [Search Before You Read](#sec-search-before-you-read). A space that declares its symmetry would let the planner fold a
  read before it runs, a read could walk each shared prefix of its trie once, and Parseval would read
  $\langle P, S\rangle$ spectrally once points are complex.
- [The Walk Comes Back](#sec-the-walk-comes-back). Is a binding a generic instantiated at a walk, the parametric
  identity of [Parametric Identities in Ring Theory](./parametric-identities-in-ring-theory.md)
  [[21]](#sec-references)? A tag on a brace reads nothing today.

# Notation

The spellings the article uses, each with its place in the ring and the section that develops it.

**The reference ring.**

| spelling          | example                  | in the ring                                      | section                                                          |
|-------------------|--------------------------|--------------------------------------------------|------------------------------------------------------------------|
| a path            | `a/b/c`                  | the product $a\,b\,c$                            | [Anatomy of an Address](#sec-anatomy-of-an-address)              |
| a branch          | `{a/b,c/d}`, `a/{b,c}/d` | the sums $a\,b + c\,d$ and $a\,(b + c)\,d$       | [Sums Factor, Products Extend](#sec-sums-factor-products-extend) |
| the empty uri     | `<>`                     | the one, $\varepsilon$                           | [Sums Factor, Products Extend](#sec-sums-factor-products-extend) |
| the hole          | `<noobj>`                | the zero                                         | [Sums Factor, Products Extend](#sec-sums-factor-products-extend) |
| a point           | `<a/b{2}>`, `a/{b,{2}c}` | a coefficient, $2\,a\,b$                         | [Sums Factor, Products Extend](#sec-sums-factor-products-extend) |
| copies            | `{2}<a/b>`               | two copies of the uri value, read as $2\,a\,b$   | [The Read Evaluates](#sec-the-read-evaluates)                    |
| a span            | `<a/b>{2}`, `<a/b>{-1}`  | a power, $(a\,b)^2$, and the converse, $b\,a$    | [Sums Factor, Products Extend](#sec-sums-factor-products-extend) |
| a span over a map | `<earth>.{0,4}map(f)`    | an orbit (Definition 3)                          | [Generated Patterns](#sec-generated-patterns)                    |
| the split         | `u.-<`                   | the terms of a sum                               | [Sums Factor, Products Extend](#sec-sums-factor-products-extend) |
| the quotient      | `u << v`                 | the right quotient (Definition 2)                | [Sums Factor, Products Extend](#sec-sums-factor-products-extend) |
| the select        | `u ==[_,x,_]`            | a mask, segment by segment (Definition 4)        | [Segments as Positions](#sec-segments-as-positions)              |
| a rotation        | `u.rot(k)`               | a cyclic shift (Definition 5)                    | [Segments as Positions](#sec-segments-as-positions)              |
| the shuffle       | `u.shuffle(v)`           | every interleaving                               | [Segments as Positions](#sec-segments-as-positions)              |
| meet and join     | `u.meet(v)`, `u.join(v)` | the lesser and the greater point (Definition 12) | [Search Before You Read](#sec-search-before-you-read)            |

```mtron_pre
<a/b> * <c/d>
</a/b> + </a/c>
<a/b> + <a/b{-1}>
<a/b>{-1}
<a/b/c> << <b/c>
<a/b/c>==[_,x,_]
<a/b/c>.rot(1)
<a>.shuffle(<b>)
<a/+>.meet(<+/b>)
```

**Places.**

| spelling       | example                                 | in the ring                                | section                                                             |
|----------------|-----------------------------------------|--------------------------------------------|---------------------------------------------------------------------|
| a stop         | `//jupiter`                             | a letter of the location (Definition 7)    | [Location and Data](#sec-location-and-data)                         |
| a hop          | `//jupiter//juno`                       | a word of stops                            | [Location and Data](#sec-location-and-data)                         |
| a machine      | `::juno::`, `::lander::arm::`           | a stop's machine part                      | [Anatomy of an Address](#sec-anatomy-of-an-address)                 |
| a dot          | `..`                                    | a step back, the dot monoid (Definition 8) | [Here, Back, and the Crossroads](#sec-here-back-and-the-crossroads) |
| a crossroads   | `//io::lander::/quakes//.//..//europa`  | a move along one dimension                 | [Here, Back, and the Crossroads](#sec-here-back-and-the-crossroads) |
| a topology     | `//{earth//moon,mars//{phobos,deimos}}` | a polynomial in stops (Definition 9)       | [Topologies are Polynomials](#sec-topologies-are-polynomials)       |
| a place's part | `u.localize()`                          | the derivative $\partial_h$                | [Topologies are Polynomials](#sec-topologies-are-polynomials)       |

```mtron_pre
<//jupiter/moons/io> * <//juno>
<//io::lander::/quakes//.//..//europa>
<//mars//{phobos,deimos}/radius>.localize()
```

**Reads.**

| spelling          | example         | in the ring                                   | section                                         |
|-------------------|-----------------|-----------------------------------------------|-------------------------------------------------|
| the read          | `*u`, `from(u)` | linear, counted as $u$ counts (Definition 10) | [The Read Evaluates](#sec-the-read-evaluates)   |
| the anchored read | `@u`            | the read, its address kept                    | [The Read Evaluates](#sec-the-read-evaluates)   |
| a wildcard        | `+`, `#`        | a sum the space supplies (Proposition 12)     | [The Read Evaluates](#sec-the-read-evaluates)   |
| a descent         | `*a>>b`         | the data as a module                          | [The Read Evaluates](#sec-the-read-evaluates)   |
| a reference       | `!*<u>`         | the walk re-docks at $u$                      | [Introduction](#sec-introduction)               |
| a tag             | `a/+:X/b`       | a named walk (Definition 14)                  | [The Walk Comes Back](#sec-the-walk-comes-back) |
| a key             | `a/+/b/`        | the walk's key, a uri                         | [The Walk Comes Back](#sec-the-walk-comes-back) |

```mtron_pre
*<bodies/+/radius>
*bodies>>jupiter>>radius
*<resonance/{io:A,ganymede:A}>
```

# References

1. Rodriguez, M.A., [Stream Ring Theory](./stream-ring-theory.md).
2. Rodriguez, M.A., Dr.
   Stynx, [A Span and Point Coefficient Algebra for Stream Rings](./span-and-point-coefficient-algebra.md).
3. [Uniform Resource Identifiers](../tractatus/uri.html), the metatron tractatus.
4. Lam, T.Y., *A First Course in Noncommutative Rings*, Graduate Texts in Mathematics 131, Springer, 1991.
5. Nivat, M., Perrot, J.-F., “Une généralisation du monoïde bicyclique,” *Comptes Rendus de l'Académie des Sciences de
   Paris*, Série A 271, pages 824–827, 1970.
6. Berners-Lee, T., Fielding, R., Masinter,
   L., [“Uniform Resource Identifier (URI): Generic Syntax,”](https://www.rfc-editor.org/rfc/rfc3986) RFC 3986, Internet
   Engineering Task Force, 2005.
7. Rodriguez, M.A., Dr. Stynx, [Ring Theoretic Distributed Structures](./ring-theoretic-distributed-structures.md).
8. Brzozowski, J.A., “Derivatives of Regular Expressions,” *Journal of the ACM* 11(4), pages 481–494, 1964.
9. Lyndon, R.C., Schützenberger, M.-P., “The equation $a^M = b^N c^P$ in a free group,” *Michigan Mathematical Journal*
   9, pages 289–298, 1962.
10. Bergman, G.M., “Centralizers in free associative algebras,” *Transactions of the American Mathematical Society* 137,
    pages 327–344, 1969.
11. Cooley, J.W., Tukey, J.W., “An algorithm for the machine calculation of complex Fourier series,” *Mathematics of
    Computation* 19, pages 297–301, 1965.
12. Hanson, N.R., “The mathematical power of epicyclical astronomy,” *Isis* 51(2), pages 150–158, 1960.
13. Cartier, P., Foata, D., *Problèmes combinatoires de commutation et réarrangements*, Lecture Notes in Mathematics 85,
    Springer, 1969.
14. Diekert, V., Rozenberg, G. (eds.), *The Book of Traces*, World Scientific, 1995.
15. Williams, D.R., [“Planetary Fact Sheets”](https://nssdc.gsfc.nasa.gov/planetary/planetfact.html), the planets' and
    the Moon's, and
    the [“Jovian Satellite Fact Sheet”](https://nssdc.gsfc.nasa.gov/planetary/factsheet/joviansatfact.html), NASA Space
    Science Data Coordinated Archive, Goddard Space Flight Center.
16. [“Planetary Satellite Physical Parameters”](https://ssd.jpl.nasa.gov/sats/phys_par/)
    and [“Planetary Satellite Mean Elements”](https://ssd.jpl.nasa.gov/sats/elem/), Solar System Dynamics, Jet
    Propulsion Laboratory.
17. Rodriguez, M.A., Dr. Stynx, [Ring Theoretic Distributed Computing](./ring-theoretic-distributed-computing.md).
18. Rodriguez, M.A., Dr. Stynx, [Graph Traversal Rings](./graph-traversal-rings.md).
19. Rodriguez, M.A., Dr. Stynx, [An M ⊗_R N Computing Machine](./tensor-product-computing-machine.md).
20. Fischer, M.J., Paterson, M.S., “String-matching and other products,” in *Complexity of Computation*, SIAM-AMS
    Proceedings 7, pages 113–125, 1974.
21. Rodriguez, M.A., Dr. Stynx, [Parametric Identities in Ring Theory](./parametric-identities-in-ring-theory.md).
22. NASA Science, [“Jupiter Exploration”](https://science.nasa.gov/jupiter/exploration/)
    and [“Saturn: Exploration”](https://science.nasa.gov/saturn/exploration/), and the mission pages
    of [Voyager 2](https://science.nasa.gov/mission/voyager/voyager-2/), [Ulysses](https://science.nasa.gov/mission/ulysses/)
    and [New Horizons](https://science.nasa.gov/mission/new-horizons/).
23. Zobel, J., Moffat, A., “Inverted Files for Text Search Engines,” *ACM Computing Surveys* 38(2), article 6, 2006.
24. Chang, F., Dean, J., Ghemawat, S., Hsieh, W.C., Wallach, D.A., Burrows, M., Chandra, T., Fikes, A., Gruber, R.E.,
    “Bigtable: A Distributed Storage System for Structured Data,” *ACM Transactions on Computer Systems* 26(2), pages
    1–26, 2008.
25. Salton, G., Wong, A., Yang, C.S., “A Vector Space Model for Automatic Indexing,” *Communications of the ACM* 18(11),
    pages 613–620, 1975.
26. Codd, E.F., “Relational Completeness of Data Base Sublanguages,” in Rustin, R. (ed.), *Data Base Systems*, Courant
    Computer Science Symposia Series 6, Prentice-Hall, pages 65–98, 1972.
27. Kessler, M.M., “Bibliographic Coupling between Scientific Papers,” *American Documentation* 14(1), pages
    10–25, 1963.
28. Valduriez, P., “Join Indices,” *ACM Transactions on Database Systems* 12(2), pages 218–246, 1987.
29. Barroso, L.A., Dean, J., Hölzle, U., “Web Search for a Planet: The Google Cluster Architecture,” *IEEE Micro* 23(2),
    pages 22–28, 2003.
30. Koch, C., “Incremental Query Evaluation in a Ring of Databases,” in *Proceedings of the 29th ACM
    SIGMOD-SIGACT-SIGART Symposium on Principles of Database Systems*, pages 87–98, 2010.
31. Olteanu, D., Závodný, J., “Size Bounds for factorized Representations of Query Results,” *ACM Transactions on
    Database Systems* 40(1), pages 1–44, 2015.
