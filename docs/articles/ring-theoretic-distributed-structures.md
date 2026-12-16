---
name: Ring Theoretic Distributed Structures
description: How the same walks are expressed as uris, laid out as records and lists, and evaluated as code across peers.
author: |
  Dr. Marko A. Rodriguez
  Dr. Stynx
---

[legend]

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

```tikzd fig=fig-00 alt="A three-by-three matrix, its row and column groups with three routes to their heads, and their two linear placements on disk."
\begin{equation*}
\begin{tikzpicture}[font=\small, >=stealth,
  entry/.style={minimum width=6.8mm,minimum height=5.4mm,inner sep=0pt},
  group/.style={rounded corners=1.4pt,semithick},
  heads/.style={->,draw=headblue,line width=.95pt},
  scan/.style={->,draw=scanorange,line width=.95pt,dash pattern=on 3pt off 1.4pt},
  index/.style={->,draw=indexgreen,line width=1.05pt,densely dotted},
  label/.style={font=\small\sffamily}, note/.style={font=\footnotesize\sffamily}]
\definecolor{headblue}{HTML}{399AD1}
\definecolor{scanorange}{HTML}{DA873D}
\definecolor{indexgreen}{HTML}{58A67A}
% Open corners enclose the matrix. The small ring tracks the same entry throughout.
\node[label,anchor=east] at (4.8,1.15) {Matrix $M$};
\foreach \r in {0,1,2}{
  \foreach \c in {0,1,2}{
    \pgfmathtruncatemacro{\v}{3*\r+\c+1}
    \node[entry] at (5.5+.68*\c,1.72-.57*\r) {$\v$};
  }
}
\draw[semithick] (5.32,2.01) -- (5.12,2.01) -- (5.12,.29) -- (5.32,.29);
\draw[semithick] (7.04,2.01) -- (7.24,2.01) -- (7.24,.29) -- (7.04,.29);
\draw (6.86,1.15) circle[radius=2.25mm];
\node[note,anchor=west] at (7.45,1.15) {$M_{2,3}=6$};

% Each scope has one entry point and three groups. Rows and columns use the same routes.
\foreach \offset/\iscol/\strength/\heading in {0/0/1/Rows,6.25/1/.75/Columns}{
  \begin{scope}[shift={(\offset,-1.05)},opacity=\strength]
    \node[label] at (3.46,.72) {\heading};
    \coordinate (root) at (.48,.26);
    \node[note,anchor=east,xshift=-2pt] at (root) {entry};
    \foreach \g in {0,1,2}{
      \pgfmathsetmacro{\y}{-1.04*\g}
      \draw[group] (2.02,\y-.27) rectangle (4.06,\y+.27);
      \foreach \k in {0,1,2}{
        \pgfmathtruncatemacro{\v}{1+(1-\iscol)*(3*\g+\k)+\iscol*(3*\k+\g)}
        \node[entry] (g\g-k\k) at (2.36+.68*\k,\y) {$\v$};
        \ifnum\v=6 \draw (g\g-k\k) circle[radius=2.25mm];\fi
      }
      \draw[index] (root) to[out=-83,in=180] (g\g-k0.west);
    }
    \draw[heads] (root) to[out=30,in=120] (g0-k0.north);
    \draw[scan] (root) to[out=52,in=85] ([xshift=4pt]g0-k0.north);
    \foreach \a/\b in {0/1,1/2}{
      \draw[heads] (g\a-k0.south) -- (g\b-k0.north);
      \draw[scan,rounded corners=2pt] (g\a-k2.east) -- ++(.24,0) -- ++(0,-.52)
        -| ([xshift=4pt]g\b-k0.north);
    }
    \fill (root) circle[radius=1.6pt];
  \end{scope}
}
\foreach \x/\routestyle/\routetext in {.1/heads/head to head,4.2/scan/tail to head,8.1/index/direct to head}{
  \draw[\routestyle] (\x,-4.04) -- ++(.72,0) node[note,anchor=west,xshift=2pt] {\routetext};
}

% Disk addresses are zero-based. The heavier dividers mark the stored aggregates.
\foreach \y/\iscol/\kind in {-5.2/0/row-major,-5.84/1/column-major}{
  \node[note,anchor=east] at (2.28,\y) {\kind};
  \foreach \slot in {0,...,8}{
    \pgfmathtruncatemacro{\v}{1+(1-\iscol)*\slot+\iscol*(3*mod(\slot,3)+int(\slot/3))}
    \node[entry] at (2.84+.78*\slot,\y) {$\v$};
    \ifnum\v=6 \draw (2.84+.78*\slot,\y) circle[radius=2.25mm];\fi
    \ifnum\iscol=0 \node[note] at (2.84+.78*\slot,\y+.57) {\slot};\fi
  }
  \foreach \g in {0,1,2}{
    \draw[group] (2.45+2.34*\g,\y-.27) rectangle (4.79+2.34*\g,\y+.27);
  }
}
\node[note,anchor=east] at (2.28,-4.63) {disk slot};
\end{tikzpicture}
\end{equation*}
```

**Reference and route meet at the referent. Layout and placement meet at the aggregate of like referents.**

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

A uri names a walk. A record can store it as a succession of keys, and a program can follow it one step
at a time. Which operations survive the change of form?

**Definition 1 (paths).** A path is a word of segments from $\Sigma$. Concatenation forms their product
$uv$, and the empty path $\varepsilon$ is its identity.

**Definition 2 (reference ring).** A reference is a finite sum $\sum_i c_i u_i$ of paths with coefficients
in the commutative ring $\mathcal C$ of [[1]](./stream-ring-theory.md). These sums form the reference ring
$\mathcal U=\mathcal C\langle\Sigma\rangle$. Addition branches, multiplication extends paths in order, and
both distributive laws hold. Thus `a/{b,c}/d` names the walks `a/b/d` and `a/c/d`.

```tikzd fig=fig-01 alt="One factored record expands into two walks stored apart. The paths a/b/d and a/c/d still reach 1 and 2, respectively."
\begin{equation*}
% the copies of the shared address a are drawn double: expanding the term repeats it, once per summand
\begin{tikzpicture}[
  seg/.style={draw, circle, thick, minimum size=7mm, inner sep=0pt, font=\small},
  copy/.style={seg, double, double distance=1pt},
  hop/.style={thick, ->, >=stealth},
  place/.style={draw, dashed, rounded corners=4pt},
  note/.style={font=\scriptsize}
]
% colocated: a.(b d + c d), the record [a=>[b=>[d=>1],c=>[d=>2]]], one object at one place
\draw[place] (-0.6,-1.5) rectangle (3.95,1.5);
\node[note, anchor=north west] at (-0.55,1.45) {one place};
\node[seg] (a) at (0,0) {$a$};
\node[seg] (b) at (1.35,0.75) {$b$};
\node[seg] (c) at (1.35,-0.75) {$c$};
\node[seg] (d1) at (2.7,0.75) {$d$};
\node[seg] (d2) at (2.7,-0.75) {$d$};
\draw[hop] (a) -- (b);
\draw[hop] (a) -- (c);
\draw[hop] (b) -- (d1);
\draw[hop] (c) -- (d2);
\node[note, anchor=west] at (d1.east) {$\Rightarrow 1$};
\node[note, anchor=west] at (d2.east) {$\Rightarrow 2$};
\node at (1.6,-2.35) {$a \cdot (b\,d + c\,d)$};
% expanding and factoring
\draw[hop] (4.35,0.3) -- node[note, above] {expand} (6.1,0.3);
\draw[hop] (6.1,-0.3) -- node[note, below] {factor} (4.35,-0.3);
% dislocated: a b d + a c d, two objects that two places may hold
\draw[place] (6.5,0.2) rectangle (11.05,1.8);
\node[note, anchor=north west] at (6.55,1.75) {Japan};
\node[copy] (a1) at (7.1,0.9) {$a$};
\node[seg] (b1) at (8.45,0.9) {$b$};
\node[seg] (d3) at (9.8,0.9) {$d$};
\draw[hop] (a1) -- (b1);
\draw[hop] (b1) -- (d3);
\node[note, anchor=west] at (d3.east) {$\Rightarrow 1$};
\draw[place] (6.5,-1.8) rectangle (11.05,-0.2);
\node[note, anchor=north west] at (6.55,-0.25) {Ohio};
\node[copy] (a2) at (7.1,-1.1) {$a$};
\node[seg] (c2) at (8.45,-1.1) {$c$};
\node[seg] (d4) at (9.8,-1.1) {$d$};
\draw[hop] (a2) -- (c2);
\draw[hop] (c2) -- (d4);
\node[note, anchor=west] at (d4.east) {$\Rightarrow 2$};
\node at (8.78,-2.35) {$a\,b\,d + a\,c\,d$};
\end{tikzpicture}
\end{equation*}
```

Figure 1 repeats the prefix `a` at each place. The expanded paths `a/b/d` and `a/c/d` still reach $1$ and $2$.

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
one value into another structure (Definition 10).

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

A factored address writes the shared prefix once. Reading its branches gathers the subtrees reached by their paths:

```mtron_pre
[a=>[b=>[c=>1,d=>2],e=>4]]                        >>a/{b,e}
[a=>[b=>[c=>1,d=>2]]] + [a=>[e=>4]]               >>a/{b,e}
[a=>[b=>[c=>1]]] + [a=>[b=>[d=>2]]] + [a=>[e=>4]] >>a/{b,e}
```

$$
\begin{equation*}
\begin{array}{lc}
\big(a\,(b + e)\big)^{-1}D &=& \\ (a\,b)^{-1}D + (a\,e)^{-1}D &=& \\ (a\,bc)^{-1}D + (a\,bd)^{-1}D + (a\,e)^{-1}D &=& \\
&=& \big((c \Rightarrow 1) + (d \Rightarrow 2)\big) + 4 \\
\end{array}
\end{equation*}
$$

**Claim 4 (reads are linear).** For structures $D, E$ and paths $p, q$: $(D + E)(p) = D(p) + E(p)$,
$p^{-1}(D + E) = p^{-1}D + p^{-1}E$, $(pq)^{-1}D = q^{-1}(p^{-1}D)$, and $p^{-1}(p \cdot D) = D$.

*Proof.* A read selects arrows with address $p$. A subtree selects arrows with prefix $p$ and strips the prefix.
Each operation acts on individual terms, so each distributes over a sum. Stripping $pq$ is stripping $p$ and
then $q$. Prefixing by $p$ and stripping it recovers every original term. $\square$

Linearity lets each reference be read and the results summed via a commutative monoid.

## An Example Data Structure

```tikzd fig=fig-03 alt="Four weather stations under /data/weather, each with a name, temperature, wind speed, rain flag and stream of readings."
\begin{equation*}
    \begin{tikzpicture}[
        x=1cm, y=1cm, >=stealth,
        root/.style={draw, thick, rounded corners=3pt, inner xsep=8pt, inner ysep=4pt, font=\ttfamily},
        station/.style={inner sep=3pt, font=\small\ttfamily},
        field/.style={above, midway, font=\scriptsize\sffamily, inner sep=1pt},
        leaf/.style={right, font=\small\ttfamily, inner xsep=2pt}
    ]
        \node[root] (weather) at (0,0) {/data/weather};

% A station key leads to five fields. Each readings value is one stream.
        \newcommand{\stationrecord}[8]{%
            \begin{scope}[shift={(#1,-1.35)}]
            \node[station] (station-#2) at (0,0) {#3};
            \draw[->] (weather.south) -- (station-#2.north);
            \fill (0,-0.28) circle (1.5pt);
            \draw (0,-0.28) -- (-1.4,-0.28) -- (-1.4,-3.27);
            \foreach \level/\field/\datum in {
                0.71/name/{#4},1.35/temp/{#5},1.99/wind\_kph/{#6},2.63/raining/{#7}} {
                \draw[->] (-1.4,-\level) -- node[field] {\field} (-0.35,-\level) node[leaf] {\datum};
            }
            \draw[->] (-1.4,-3.27) -- node[field] {readings} (-0.35,-3.27) node[leaf] {\{#8\}};
            \end{scope}}

        \stationrecord{-5.25}{mesa}{mesa\_ridge}{'Mesa Ridge'}{18}{12.5}{false}{16,17,18}
        \stationrecord{-1.75}{santa}{santa\_fe}{'Santa Fe'}{18}{8.0}{false}{15,16,18}
        \stationrecord{1.75}{taos}{taos}{'Taos'}{23}{4.5}{true}{21,22,23}
        \stationrecord{5.25}{nvidia}{nvidia\_blackwell}{'NvidiaBlackwell'}{32}{96.0}{false}{30,31,32}
    \end{tikzpicture}
\end{equation*}
```

The remainder of this article will demonstrate the ideas presented using the diagrammed data structure.
The structure is distributed across two peers (nodes) by a master, coordinating node.

A convenient `instset::T` for creating and managing a machine cluster within a metatron server pool is
`phaseshift/clstr`.
The `clstr:harvest?rec<=int{*}()` instruction gathers peers and wires up the `::net/prefix` table of the evaluating
machine (the coordinator).

```mtron_pre
import(*<lib:phaseshift/clstr/clstr.instset.mtron>,clstr)
{0,1}.clstr:harvest()
```

The coordinator is aware of the other two nodes as identified by its respective network prefix table.
The peers acknowledge no peers.

```mtron_pre
*::net/prefix
*//0::net/prefix
*//1::net/prefix
```

Both peer tables are empty, written as `[=>]`. To each peer, the coordinator is simply a client that connects to read
and write data.

A `/data/#` space is mounted on each peer by first `move()`ing the frame of reference from the coordinator
to a peer, then creating a `memspace::T` anchored relative to the peer.

```mtron_pre
[NO_PROMPT][MAXOUTPUT 0]move(//0)..memspace::[pattern=>/data/#]@~::mem/space/data;
```

```mtron_pre
[NO_PROMPT][MAXOUTPUT 0]move(//1)..memspace::[pattern=>/data/#]@~::mem/space/data;
```

> **Moving Between Machines**
>
> The `move()` instruction splits code into a head chain and a tail chain. The head evaluates at the current
> location and the tail is shipped to the specified move-location. There is no theoretical limit to the number of moves
> that can be made in this manner. As such, a single expression can snake its way through a series of machines, where
> each
> move reframes the execution stack according to the context of the receiving machine. When the code reaches the end,
> the
> result back propagates to the previous location until the move stack has fully unrolled and the frame of reference is
> repositioned at the original head machine.

Mount the coordinator's space last and have its `/data/weather` route to a `hash()` across both peers

```mtron_pre
[NO_PROMPT][MAXOUTPUT 0]memspace::[pattern=>/data/#,route=>[/data/weather=>hash(<//{0,1}/data/weather>)]]@~::mem/space/data;
```

where

```mtron_pre
//1/data/weather + //0/data/weather
//1/data/weather + //0/data/weather.-<
```

All three data spaces are now configured for reading and writing to the `/data/#` subspace. Next, the four station
records are loaded through the coordinator. All data entering the coordinator's `/data/weather` subspace is
hashed and routed to a respective peer.

```mtron_pre
/data/weather -> [ /
  mesa_ridge       => [name=>'Mesa Ridge',      temp=>18, wind_kph=>12.5, raining=>false, readings=>{16,17,18}], /
  taos             => [name=>'Taos',            temp=>23, wind_kph=>4.5,  raining=>true,  readings=>{21,22,23}], /
  santa_fe         => [name=>'Santa Fe',        temp=>18, wind_kph=>8.0,  raining=>false, readings=>{15,16,18}], /
  nvidia_blackwell => [name=>'NvidiaBlackwell', temp=>32, wind_kph=>96.0, raining=>false, readings=>{30,31,32}]];
```

Read each partition and the coordinator's assembled view.

```mtron_pre
*//0/data/weather
*//1/data/weather
*/data/weather
```

<aside class="deep-dive">

**Space Routes**

```tikzd fig=fig-06 alt="The coordinator's prefix table resolves two WebSocket connections, shown as solid arrows. The dotted arrow traces the weather hash route selecting peer 1 for a write of Taos. Each peer serves its local partition and has an empty prefix table."
\begin{equation*}
\begin{tikzpicture}[
  machine/.style={draw, rounded corners=3pt, inner sep=7pt, font=\small, align=center},
  endpoint/.style={font=\small, align=center},
  >=stealth
]
\node[machine] (coordinator) at (0,0) {
  \textbf{coordinator}\\[3pt]
  \texttt{/data/weather => hash(<//\{0,1\}/data/weather>)}
};
\node[machine] (peer0) at (-2.5,-3.3) {
  \textbf{peer 0}\\[2pt]
  \texttt{ws://localhost:1111/mtron}\\
  prefix table \texttt{[=>]}\\
  weather partition
};
\node[machine] (peer1) at (2.5,-3.3) {
  \textbf{peer 1}\\[2pt]
  \texttt{ws://localhost:1112/mtron}\\
  prefix table \texttt{[=>]}\\
  weather partition
};
\draw[->] ([xshift=-2.5cm]coordinator.south) --
  node[endpoint,left] {prefix \texttt{//0}} (peer0.north);
\draw[->] ([xshift=2.5cm]coordinator.south) --
  node[endpoint,right] {prefix \texttt{//1}} (peer1.north);
\draw[->, densely dotted, line width=0.9pt] (coordinator.south)
  .. controls (-0.15,-1.08) and (-0.96,-1.06) .. (-0.76,-1.62)
  .. controls (-0.53,-2.13) and (0.12,-1.69) .. (-0.27,-1.38)
  .. controls (-0.60,-1.15) and (-0.71,-1.83) .. (-0.10,-1.92)
  .. controls (0.55,-2.05) and (1.12,-1.72) .. ([xshift=-1cm]peer1.north);
\node[endpoint, anchor=south] at (0.78,-1.65) {write \texttt{taos}};
\end{tikzpicture}
\end{equation*}
```

The space's route table rewrites the address. Follow the dotted arrow for the stored location of `taos`.
The coordinator's `hash()` route uses the station key to choose `//1/data/weather/taos`.
The network prefix table resolves `//1` to its WebSocket address. A read of all weather
records takes both branches of `//{0,1}/data/weather`. Each peer serves its local partition,
and the coordinator combines the two replies.

```mtron_pre
{0,10}random(10000)-<[_,hash(<//{0,1}/data/weather>)]
```

</aside>

## Path bindings

When Mesa Ridge and Santa Fe both report $18$, adding the temperatures preserves the count and loses
the station keys. A binding makes a different demand on the layout. The read must return the walk to each
value under the key of the station that supplied it.

```mtron_pre
*</data/weather/+/temp>
*</data/weather/+/temp:A>
*</data/weather/+/{name:B,temp:A}>
```

The temperature read includes `{2}18`. The final read pairs each temperature with its station name,
including distinct relations for Mesa Ridge and Santa Fe. Name and temperature can now
come from different peers if their common station key survives the trip.
[The Functional URI](./functional-uri.md#sec-the-walk-comes-back) follows the binding through unequal branches and
repeated
tags.

## On Lossy Reads

How long must an invariant hold? A station archive may need to identify a reading years later. A sum needs
the station keys only long enough to select the readings to add. Build two hypothetical snapshots of Mesa Ridge and
Santa Fe from the
weather data. For morning, take Mesa Ridge's current temperature and Santa Fe's lowest reading.
For evening, order each station's readings by value and take the middle one.

```mtron_pre
*/data/weather.-<[mesa_ridge => >><mesa_ridge/temp>, /
                  santa_fe   => >><santa_fe/readings>.inf()].to(morning)
*/data/weather.-<[mesa_ridge => >><mesa_ridge/readings>.order()>>1, /
                  santa_fe   => >><santa_fe/readings>.order()>>1].to(evening)
*morning/+.sum()
*evening/+.sum()
```

Both sums are $33$, a partial a peer can forward in place of two keyed readings.
Tomorrow a scientist asks which stations reported $18$ that morning. Take the converse of each
station record and look up $18$.

```mtron_pre
*morning << 18
*evening << 18
```

In mtron, the left shift operator does a reverse lookup on a `rec::T` by first computing the converse and then accessing
the "value key". Records in mtron are naturally bidirectional.

```mtron_pre
*morning.conv()
*morning.conv() >> 18
```

The morning record names Mesa Ridge and the evening record names no station. The partial sum alone cannot
distinguish them.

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

```mtron_pre
*/data/weather.dom().(station=>uri::T){ /
  *</data/weather/${*station}>.to(</data/station_rows/${*station}>) /
}.count()
*/data/weather.to(/data/station_table).dom().count()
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

```mtron_pre
*/data/station_rows/taos/temp
*/data/station_table/taos/temp
*/data/station_rows/+/temp.sum()
*/data/station_table/+/temp.sum()
```

In Figure 2, Santa Fe's `temp` and `wind_kph` edges give $sE+sF$. Factor out $s$ to get $s(E+F)$.
Do the same with the remaining three fields and all five fit into one stored record in Figure 3.
Distribute $s$ over the fields to recover the graph with the same addressed leaves.

```tikzd fig=fig-04 alt="The same twenty weather fields stored as four station records. Santa Fe's record pairs temp with 18 and readings with 15, 16 and 18."
\begin{equation*}
    \begin{tikzpicture}[
        row/.style={draw, rounded corners=2pt, inner sep=5pt, font=\small\ttfamily},
        x=1cm, y=1cm
    ]
% A box is one stored record. Its heading is the address of that record.
        \newcommand{\weatherrow}[8]{%
            \node[row] at (#1,#2) {\begin{tabular}{@{}l@{\,}c@{\,}l@{}}
            \multicolumn{3}{@{}l@{}}{\strut /data/weather/#3}\\[2pt]\hline
            \strut name & $\Rightarrow$ & #4\\
            temp & $\Rightarrow$ & #5\\
            wind\_kph & $\Rightarrow$ & #6\\
            raining & $\Rightarrow$ & #7\\
            readings & $\Rightarrow$ & \{#8\}
            \end{tabular}};}
        \weatherrow{0}{0}{mesa\_ridge}{'Mesa Ridge'}{18}{12.5}{false}{16,17,18}
        \weatherrow{5.6}{0}{santa\_fe}{'Santa Fe'}{18}{8.0}{false}{15,16,18}
        \weatherrow{0}{-3.1}{taos}{'Taos'}{23}{4.5}{true}{21,22,23}
        \weatherrow{5.6}{-3.1}{nvidia\_blackwell}{'NvidiaBlackwell'}{32}{96.0}{false}{30,31,32}
    \end{tikzpicture}
\end{equation*}
```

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
A denormalized database can store the joined rows, moving the work from the read to the writes that construct
and maintain them [[16]](#sec-references).

The first read pulls the weather records and builds an index by temperature. It keeps the station key
while it emits one arrow per reading. The one-row name table continues from `santa_fe` to the station name.

```mtron_pre
*</data/weather/+/>.(station=>rel::T){ /
  rng()>>readings.map(-<[_=>*station.dom()]) /
}.sum?rec<=rec{*}().to(by_reading)
[santa_fe=>'Santa Fe'].to(by_station)
*by_reading.mult(*by_station).to(named_readings)
```

The product keeps the station key in each walk, as in `15=>santa_fe=>'Santa Fe'`. The three reading arrows
share the same name lookup $n$. Distributivity gives $(a+b+c)\,n=an+bn+cn$, so `*named_readings` can
return each completed walk directly. It carries three occurrences of the station name where the lookup
table carries one.

# Placement

**Definition 7 (placement).** A *placement* of a structure $D$ over places $1, \ldots, k$ assigns each object of a
layout to one place. Place $j$ holds $D_j$, so $D = D_1 + \cdots + D_k$. The maps $\pi_j$ that keep each place's
arrows form a complete set of orthogonal idempotents [[7]](#sec-references):

$$
\begin{equation*}
\pi_1 + \cdots + \pi_k = 1, \qquad \pi_i\,\pi_j = 0 \;\; (i \neq j), \qquad \pi_j^2 = \pi_j.
\end{equation*}
$$

The idempotents select the disjoint shares of the store. Together they recover every contribution once.

**Claim 7 (the data shard identity).** For a placement, a path $p$, and a cut $r$ of
[[4]](./ring-theoretic-distributed-computing.md) with combiner $C(r)$,
$D(p)\,r = \big(D_1(p)\,r + \cdots + D_k(p)\,r\big)\;C(r)$.

*Proof.* Claim 4 gives $D(p)=\sum_j D_j(p)$. The cut law for $r$ folds each term in this sum and
combines the partial results with $C(r)$. For integer addition, a partial is a sum and $C(r)$ is another
sum. A peer with an empty share contributes the additive identity. $\square$

<aside class="deep-dive">

### On the Linearity of Peer Data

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

|              | even day         | odd day          |
|--------------|------------------|------------------|
| even station | $00$, test $s=d$ | $01$, skip       |
| odd station  | $10$, skip       | $11$, test $s=d$ |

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

A read can also choose one owner or count each reading identity once. Deduplicating by value would collapse
the two readings of $18$ from Mesa Ridge and Santa Fe.

**Claim 10 (a point is a share).** For $n = n_1 + n_2$,
$n\,(p \Rightarrow x) = n_1\,(p \Rightarrow x) + n_2\,(p \Rightarrow x)$.

<!-- quarry: Proposition 4 -->

## Partitioning by Internal Structure

The [original route](#sec-setting-up-the-weather-cluster) for `/data/weather` hashes the station key and
keeps each station whole at one peer. Now split the name and temperature while keeping the station key
that lets a reader assemble them.

For the next layout, give each peer a local route for `/data/new` and install the field routes at the
coordinator. The literal field name takes precedence over the station hash.

```mtron_pre
[NO_PROMPT][MAXOUTPUT 0]@//0::mem/space/data/route >>= +[/data/new=><//0/data/new>];
[NO_PROMPT][MAXOUTPUT 0]@//1::mem/space/data/route >>= +[/data/new=><//1/data/new>];
[NO_PROMPT][MAXOUTPUT 0]@::mem/space/data/route >>= + /
 [/data/new        => hash(<//{0,1}/data/new>), /
  /data/new/+      => hash(<//{0,1}/data/new/+>), /
  /data/new/+/name => <//0/data/new/+/name>, /
  /data/new/+/temp => <//1/data/new/+/temp>];
```

```mtron_pre
*::mem/space/data/route
*<//0::mem/space/data/route>
*<//1::mem/space/data/route>
```

Copy each station record to `/data/new/<station>`. At that address the keys presented to the route are
the fields. Names go to peer 0 and temperatures to peer 1. The remaining fields use the hash route.
The count waits for the station writes before the coordinator reads back the reassembled records.

```mtron_pre
*/data/weather.dom().(station=>uri::T){ /
  *</data/weather/${*station}>.to(</data/new/${*station}>) /
}.count()
*/data/new.eq(*/data/weather)
*//0/data/new/+/name
*//1/data/new/+/name
*//0/data/new/+/temp
*//1/data/new/+/temp
*</data/weather/taos/{name:B,temp:A}>
*</data/new/taos/{name:B,temp:A}>
```

Both named reads pair `'Taos'` with `23`. An implementation that copied every field to both peers could
pass the equality check. The direct peer reads show that names are absent from peer 1 and
temperatures from peer 0. Entry C tests these reads over WS, MCP and MQTT.

```tikzd fig=fig-05 alt="Names on peer 0 and temperatures on peer 1. The Taos entry from each peer contributes a named arm to the same relation."
\begin{equation*}
\begin{tikzpicture}[
  share/.style={draw, rounded corners=2pt, inner sep=6pt, font=\small\ttfamily},
  result/.style={draw, thick, rounded corners=3pt, inner sep=6pt, font=\small\ttfamily},
  >=stealth
]
\node[share] (names) at (-3.2,0) {\begin{tabular}{@{}l@{\enspace}l@{}}
  \multicolumn{2}{@{}l}{//0/data/new}\rule[-3pt]{0pt}{12pt}\\\hline
  station & name \\[1pt]
  mesa\_ridge & 'Mesa Ridge'\\
  santa\_fe & 'Santa Fe'\\
  \textbf{taos} & 'Taos'\\
  nvidia\_blackwell & 'NvidiaBlackwell'
\end{tabular}};
\node[share] (temps) at (3.2,0) {\begin{tabular}{@{}l@{\enspace}r@{}}
  \multicolumn{2}{@{}l}{//1/data/new}\rule[-3pt]{0pt}{12pt}\\\hline
  station & temp \\[1pt]
  santa\_fe & 18\\
  \textbf{taos} & 23\\
  mesa\_ridge & 18\\
  nvidia\_blackwell & 32
\end{tabular}};
\node[result] (answer) at (0,-3) {taos $\Rightarrow$ [B $\Rightarrow$ name $\Rightarrow$ 'Taos', A $\Rightarrow$ temp $\Rightarrow$ 23]};
\draw[->] (names.south) -- node[left,font=\small\ttfamily] {name:B} (answer.north -| names.south);
\draw[->] (temps.south) -- node[right,font=\small\ttfamily] {temp:A} (answer.north -| temps.south);
\node[font=\normalsize] at (0,-3.75) {$t\cdot B + t\cdot A = t\cdot (B + A)$};
\end{tikzpicture}
\end{equation*}
```

Figure 4 gives the two peers different orders for their station keys. Follow `taos` in each share.
After the fields are labeled, the contributions have the form $tB$ and $tA$, where $t$ is the Taos
key, $B$ its name branch, and $A$ its temperature branch. Distributivity gives $tB+tA=t(B+A)$.
The common factor is precisely the information the reader needs to put the two fields back together.

### Value Preservation and Dislocation

Take just Santa Fe and Taos from the drawing. The following local records represent the two shares.
Add them with their station keys intact and read the Taos row.

```mtron_pre
names -> [taos=>[name=>'Taos'],santa_fe=>[name=>'Santa Fe']]
temps -> [santa_fe=>[temp=>18],taos=>[temp=>23]]
*names.plus(*temps).to(reassembled)
*<reassembled/taos/{name:B,temp:A}>
```

Suppose the receiver keeps only the two columns of values. It can now also assemble the following
record, in which the two temperatures have traded stations. Which read detects the exchange?

```mtron_pre
crossed -> [taos=>[name=>'Taos',temp=>18],santa_fe=>[name=>'Santa Fe',temp=>23]]
*reassembled/+/temp
*crossed/+/temp
*<crossed/taos/{name:B,temp:A}>
```

Both pairings produce the same name and temperature bags. The named read returns $23$ for Taos in the
first record and $18$ in the second. It retains the station key beside the value.

The name and temperature are *colocated* under `/data/weather` and *dislocated* under `/data/new`.
A read of `*/data/new/taos` still reaches both and assembles the partial records. A field becomes *disconnected* from
that root when the walk to it is lost. A temperature-only read can stay at its owner.
These choices also arise in placing a graph [[15]](#sec-references).

A reference stored in a field gives another way to reach data held elsewhere. For instance, writing a new value at
`source/a` changes the answer at `view/b` every time the latter follows the reference.

```mtron_pre
source -> [a=>1]
view -> [b=>!*<source/a>]
*view/b
source/a -> 7
*view/b
```

Entry L uses this shared identity. If two equal subtrees are stored independently, a write to one can leave the
other alone. If two references lead to the same subtree, both reads see the write. An anchor `@p` keeps the
resolved location of a value so an update through the anchor can write back to $p$.

## Summing Partition Data

Read each peer’s temperature column and sum it. Then use `//{0,1}` to ask for both partitions in
one read. Compare that total with the ordinary routed read at the coordinator.

```mtron_pre
*//0/data/weather/+/temp.sum()
*//1/data/weather/+/temp.sum()
*//{0,1}/data/weather/+/temp.sum()
*/data/weather/+/temp.sum()
```

The peer sums are `18` and `73`. Both ways of reading the whole column give `91`. Run the same
reads at `/data/new` after the split.

```mtron_pre
*//0/data/new/+/temp.sum()
*//1/data/new/+/temp.sum()
*//{0,1}/data/new/+/temp.sum()
*/data/new/+/temp.sum()
```

Peer 0 contributes zero and peer 1 contributes `91`. The total stays the same. These are the
partial sums and the combined answer in Claim 7.

## Reading Replicas

Keep the split layout. The branched authority reads the physical temperature column on both peers.
Start by comparing its sum and maximum before adding a replica.

```mtron_pre
*//{0,1}/data/new/+/temp.sum()
*//{0,1}/data/new/+/temp.sup()
```

Copy Taos's temperature to peer 0. The explicit peer in the write puts the copy on that peer. Check both
owners before folding again, since a maximum alone cannot establish that a copy was made.

```mtron_pre
*/data/new/taos/temp.to(//0/data/new/taos/temp)
*//0/data/new/taos/temp
*//1/data/new/taos/temp
*//{0,1}/data/new/+/temp.sum()
*//{0,1}/data/new/+/temp.sup()
```

Now remove the copy on peer 0 and repeat the folds once more.

```mtron_pre
//0/data/new/taos/temp -> noobj
*//0/data/new/taos/temp
*//{0,1}/data/new/+/temp.sum()
*//{0,1}/data/new/+/temp.sup()
```

| State                      | Taos on peer 0 | Sum   | Maximum |
|----------------------------|----------------|-------|---------|
| After the split            | no result      | $91$  | $32$    |
| With the replica           | $23$           | $114$ | $32$    |
| After removing the replica | no result      | $91$  | $32$    |

The sum contributes two visible changes to the count in the introduction, one for the copy and one for its
removal. The maximum contributes zero.

# Writes and Deletes

A join and its stored result agree on the day the result is written. Will they still agree after the
station changes its name? Rename Santa Fe, leaving its key `santa_fe` and its three readings intact.
Read the join again, then read the product stored before the rename.

```mtron_pre
by_station/santa_fe -> 'Santa Fe Central'
*by_reading * *by_station
*named_readings
```

Let $R$ take a reading to its station key and $N$ take that key to a name. The stored walks are
the product $R\cdot N$. If $w$ renames the station and $\widehat w$ updates the stored walks,
the current-name query requires

$$
R\cdot w(N)=\widehat w(R\cdot N).
$$

```tikzd fig=fig-07 alt="A join on read uses one name lookup for all three Santa Fe readings. The stored walks each carry the name and need three updates when it changes."
\begin{equation*}
\begin{tikzpicture}[
  >=stealth,
  field/.style={font=\small\ttfamily, inner sep=3pt},
  label/.style={font=\small},
  rename/.style={->, draw=renameorange, line width=1.1pt}
]
\definecolor{renameorange}{HTML}{D88D45}
\node[label] at (1.8,1.5) {\textbf{join on read}};
\node[label] at (7.2,1.5) {\textbf{stored walks}};
\node[field] (station) at (1.55,0) {santa\_fe};
\node[field] (name) at (3.65,0) {'Santa Fe'};
\draw[rename] (station) -- (name);
\foreach \reading/\height in {15/.75,16/0,18/-.75} {
  \node[field] (reading-\reading) at (0,\height) {\reading};
  \draw[->] (reading-\reading.east) -- (station.west);
  \node[field] (stored-\reading) at (5.05,\height) {\reading};
  \node[field] (key-\reading) at (6.55,\height) {santa\_fe};
  \node[field] (name-\reading) at (8.65,\height) {'Santa Fe'};
  \draw[->] (stored-\reading) -- (key-\reading);
  \draw[rename] (key-\reading) -- (name-\reading);
}
\node[label] at (1.8,-1.4) {one name edge to update};
\node[label] at (7.2,-1.4) {three name edges to update};
\end{tikzpicture}
\end{equation*}
```

The update marks one name edge on the left and three on the right. The stored walks above still return
the old name. A query for the name *at the time of observation* would ask for that old name, while the
current-name query requires the three updates.

**Definition 8 (writes).** An *additive write* adds, $D \mapsto D + E$. A *delete* at a path $p$ removes the part below
it,
$\delta_p = 1 - \pi_p$. An *overwrite* stores $x$ at $p$ alone,
$\omega_{p,x}(D) = \delta_p(D) + (p \Rightarrow x)$.

**Claim 11 (sums commute, overwrites do not).** Additive writes commute. For overwrites at one path,
$\omega_{p,y} \circ \omega_{p,x} = \omega_{p,y}$, so the order of two overwrites decides the result.

<!-- quarry: Theorem 7, with its live proof (plus in either order; update keeps the last) -->

Replicas converge under any delivery order when each receives the same additive contributions with the
same multiplicities [[8]](#sec-references). Reordering contributions preserves their sum. Delivering one twice
can change it.

**Claim 12 (two ways to delete).** A delete distributes over a placement,
$\delta_p(D_1 + \cdots + D_k) = \delta_p(D_1) + \cdots + \delta_p(D_k)$, and needs to know nothing about what it
removes. A subtraction $D - c\,(p \Rightarrow x)$ removes an arrow only when it knows the arrow.

<!-- quarry: Theorem 8, with the two live deletes: a sum with the anti-object, and >>= [b=>none] -->

**Claim 13 (the zero names no delete).** Since $k \Rightarrow 0 = 0$, the record $[k \Rightarrow 0]$ is the empty
record, and adding it changes nothing.

<!-- quarry: Proposition 5, with its live proof ([b=>noobj] is [=>]; >>= [b=>none] deletes) -->

`none` is a scar, a mark outside the ring that recursive merge reads as $\delta_k$.

**Claim 14 (a delete is an idempotent).** Read records as relations (Definition 9), and take the parametric unity
$1 \Rightarrow 1$ of [[3]](./parametric-identities-in-ring-theory.md). Then
$\big((1 \Rightarrow 1) - (k \Rightarrow k)\big) \cdot D = \delta_k(D)$, and
$(1 \Rightarrow 1) - (k \Rightarrow k)$ is idempotent.

<!-- quarry: Theorem 9. Live today: [(b=>b)].mult([(a=>1),(b=>2)]) keeps b. The difference waits on an arrow's coefficient being placed once ([{-1}(b=>b)] prints [{-1}b=>{-1}b]). -->

Entries N through Q distinguish these writes. In mtron `p -> x` writes at an address and
`@p >>= [k=>none]` recursively updates the anchored record to remove $k$.

# Polys: Space and Time

When we split Taos across peers, the station key told us which name and temperature to put back together. When we
renamed Santa Fe, the name a reading reached depended on when we ran the join. The first dependency belongs to a
record, which keeps fields together under a key. The second belongs to a list, which keeps steps in the order they run.

> **Monos, polys, and calls.** metatron's type system has three kinds of object. A *mono* is one value: a `bool`, an
> `int`, a `real`, a `str`, a `uri`, or `bytes`. A *call* computes: an `inst` or a `code`. A *poly* binds objects
> together: a `rec`, a `lst`, or a `rel`, the single arrow a record sums. The tractatus calls the polys *polynomial data
> structures* [[11]](../tractatus/poly.html). A polynomial is a sum of terms, each a coefficient
> times a product of variables. A record is such a sum,
> $[a \Rightarrow 1, b \Rightarrow 2] = (a \Rightarrow 1) + (b \Rightarrow 2)$ (Definition 9). A list is such a
> product, $[x, y, z] = x\,y\,z$, a monomial whose variables do not commute (Definition 11), and a brace in a slot
> makes it a sum, $[x, \{y, z\}] = x\,y + x\,z$. The variables are objects of every kind, polys included.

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

```mtron_pre
[a=>b,c=>d] + [b=>e,d=>f]
[a=>b] + [a=>c]
[a=>[x=>1]] + [a=>[y=>2]]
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

where $[\,b \vDash h\,]$ is $1$ when $b$ meets the key $h$, and $0$ otherwise. An address can match a key,
a path through it, or a stored pattern. A key that is a program or a type tests $b$ as a guard. The product
keeps the middle in the walk $a \Rightarrow b \Rightarrow r$. It splices at the innermost range, and a record
at a key contributes the walks through its keys (Definition 9). The join extends bilinearly to records, multiplying
points onto each joined walk. A guard keeps or drops a walk once.

**Claim 16 (the record ring).** Records in merge's normal form (no empty record held at a key, a key's records merged
into one) form a ring under merge and join, with the empty record $[\Rightarrow]$ as zero and the parametric unity
$1 \Rightarrow 1$ of [[3]](./parametric-identities-in-ring-theory.md) as unity (`[_=>_]`, the walk of length zero at
every object). On records whose keys and ranges are values it is the path algebra of the graph their arrows draw, and
contracting each walk to its endpoints maps it onto the ring of finitely supported matrices over the objects with the
parametric unity adjoined, the join onto the matrix product. A key that is a predicate $P$ is the diagonal idempotent
$\Delta_P$ followed by the arrow's head.

In table terms, the join keeps the joined column. Project onto the outer columns to contract the walks to
matrix entries. Different middles that connect the same endpoints each contribute to the coefficient.

```mtron_pre
[a=>b,c=>d] * [b=>e,d=>f]
[1=>2] * [?>1=>3]
[a=>b,a=>c] * [b=>e,c=>e]
```

The second join keeps `2` because it satisfies `?>1`. In the third, the two walks through `b` and `c`
contract to `[a=>{2}e]`. Negation places the point on the range of each arrow, so
`[a=>b].neg()` gives `[a=>{-1}b]`.

**Claim 17 (a record's sum forgets its rows).** Merge adds arrows at their keys and keeps no record of which arrows
arrived together: if $r'$ and $s'$ exchange the values of $r$ and $s$ at a shared key, then $r + s = r' + s'$. Give the
rows separate keys, as in $(p \Rightarrow r) + (q \Rightarrow s)$, to preserve their associations. Storing each row as
one object also colocates its fields (Claim 8).

```mtron_pre
*reassembled/taos + *reassembled/santa_fe
*crossed/taos + *crossed/santa_fe
```

Reading individual rows from [the two pairings](#sec-what-the-station-key-preserves) exposes their field keys.
Adding at those keys produces the same two bags and forgets which name went with which temperature.

**Claim 18 (the record converse).** The converse of a record transposes its arrows,
$\big(\sum_i (k_i \Rightarrow v_i)\big)^{\smile} = \sum_i (v_i \Rightarrow k_i)$, an involution that reverses joins.
A record's span is its power under the join: $r^{2}$ reaches two arrows away, $r^{0}$ is the unity, and $r^{-1}$ is
the transpose. A span range is the sum of its powers ([[2]](./span-and-point-coefficient-algebra.md), Definition 3),
so $r^{[1,\infty)}$ is the transitive closure, finite when some power of $r$ is zero, as it is when $r$ has no cycle. A
key that is a predicate has no converse a record can list: it relates its value to every object the predicate admits.

The transpose is how we recovered Mesa Ridge from the morning snapshot. It files each station key under its
temperature. The square follows an arrow and one continuation, as a reading reaches a station and then a name.
Longer graph traversals repeat the same join [[13]](./graph-traversal-rings.md).

```mtron_pre
[a=>b]{-1}
[a=>b,b=>c]{2}
[a=>b,b=>c]{+}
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

```mtron_pre
[1,2,3] * [4,5,6]
[a,b,c] + [a,d,c]
[1,2,3] + [4,5,6]
[1,2,3]{-1}
[1,2]{2}
```

These answer `[1,2,3,4,5,6]`; `[a,{b,d},c]`; `[{[1,2,3],[4,5,6]}]`, two timelines that share no moment, branched at
the list's one slot, as `<1/2/3> + <4/5/6>` is `<{1/2/3,4/5/6}>`; `[3,2,1]`; and `[1,2,1,2]`. A span after a list's
closing bracket is that list's power, while a span on a letter repeats the letter in its place: `[3{2}]` is `[3,3]`.
As with uris, `x + y` is the instruction `plus(y)` applied to `x`, so a point on `x` floats over it
([[2]](./span-and-point-coefficient-algebra.md), Theorem 3), and the sum of two pointed lists is written as their
stream.

**Claim 22 (the fold).** The ordered fold, $\mathrm{fold}$ (`>|`), sends each letter to the step it denotes,
a value to a constant and an instruction to itself. For steps in the distributive stream ring
[[4]](./ring-theoretic-distributed-computing.md), this assignment extends uniquely to a ring homomorphism.

$$
\begin{equation*}
\mathrm{fold}(u\,v) = \mathrm{fold}(u)\,\mathrm{fold}(v), \qquad
\mathrm{fold}(u + v) = \mathrm{fold}(u) + \mathrm{fold}(v), \qquad
\mathrm{fold}([\,,]) = 1.
\end{equation*}
$$

A reducer after a branch sees the merged stream. Distributing the reducer requires a cut and a combiner
[[4]](./ring-theoretic-distributed-computing.md). The converse of a folded program reverses the order and takes
each step's converse. Reversing the list alone suffices when the steps are self-converse, as filters are
([[2]](./span-and-point-coefficient-algebra.md), Theorem 14).

```mtron_pre
[1,plus(2),plus(3)]>|
{[1,plus(2),plus(3)],[1,mult(2),plus(5)]}>|
[1,{plus(2),mult(2)},{plus(3),plus(5)}]>|
```

These answer `6`; `{6,7}`, two timelines run as two programs; and `{6,5,8,7}`. The third has a branch at each step
instead of two whole timelines, and its fold crosses them: $1 + 2 + 5$ and $1 \cdot 2 + 3$ are timelines neither list
held (Claim 26).

Written to a space, a list can give each position an address. In the two-station report, slot $0$ holds Mesa Ridge's
contribution and slot $1$ holds Santa Fe's. Those positions play the role of the page index in the introduction.

**Definition 12 (layout of a list).** Laid out, a list is the sum of the arrows out of its positions,
$[x_0,\ldots,x_{n-1}] \mapsto \sum_{i=0}^{n-1} (i \Rightarrow x_i)$.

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

```mtron_pre
*morning.-<[>>mesa_ridge,>>santa_fe].to(morning_pair)
*evening.-<[>>mesa_ridge,>>santa_fe].to(evening_pair)
*morning_pair + *evening_pair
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

```mtron_pre
[a=>[1,2]] + [a=>[1,3]]
[[a=>b],c,d] + [[a=>b],d,e]
[[a=>b],c] * [[b=>e]]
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

**Claim 28 (records are steps).** As a program the arrow $k \Rightarrow v$ is $\mathrm{is}(k) \cdot v$.
An input that satisfies $k$ passes through the guard and becomes the left-hand side of $v$.
Multiplying two executable arrows composes these steps. When the ranges are plain values and the keys
match exactly, this gives the same endpoint as the record join after contraction.

A list of records of walks folds to their join, $\mathrm{fold}([\,r_1, \ldots, r_n]) = r_1 \cdots r_n$.
This join keeps the middle and carries a call in the range as data. Keys can still act as guards (Claim 16).
An unconnected walk contributes the empty record, $[\Rightarrow]$. Live records apply according to
their type, as a parser does when it receives a str.

```mtron_pre
(a=>2) * (?int::T => plus(1))
[[a=>2],[int::T=>plus(1)]]>|
```

The arrow product applies `plus(1)` to `2`. The folded records keep the walk `a=>2=>plus(1)`.
In the weather join, the middle is the station key. After the rename, compare a list that reads each table
with one that reads the index and passes it into the join.

```mtron_pre
[*by_reading,*by_station]>|
[*by_reading,mult(*by_station)]>|
*named_readings
```

The first program ends with the name table. The second carries the readings through the station key.
Follow the walk starting at $15$. The join now reaches `'Santa Fe Central'`. The product stored before
the rename still reaches `'Santa Fe'`. Both walks pass through `santa_fe`. Choosing when to evaluate
the product decides which name a later read will see.

# The Mirror

When does an object serve as a reference? Consider the slash in `/data/weather/mesa_ridge/temp`.
In a uri value it joins segments. In a read those segments direct a walk. With a trailing slash the walk
returns an arrow whose key can be used in another uri. A poly supplies the other half of the walk. In
`[mesa_ridge=>[temp=>18]]`, the keys are objects in a record. Reading the record at `mesa_ridge/temp` follows
those same keys as successive segments of an address.

There is a corresponding passage from data to code. Start with the temperature at Taos. Add the
temperatures at Mesa Ridge and Santa Fe in separate steps, then try adding their subtotal in one step.

```mtron_pre
[*/data/weather/taos/temp, /
 plus(*/data/weather/mesa_ridge/temp), /
 plus(*/data/weather/santa_fe/temp)]>|
[*/data/weather/taos/temp, /
 plus(*</data/weather/{mesa_ridge,santa_fe}/temp>.sum())]>|
```

Both answer $59$. The first list has a third position for the Santa Fe addition. The second ends at the
subtotal addition. The ordered fold takes concatenation of lists to serial composition of steps (Claim 22).
A read of a position distinguishes the two lists even though executing them gives the same integer.

Sending the sum to its owners needs a combiner. Assembling a named read needs the station key. An overwrite
needs an order. The companion article derives the corresponding rules for distributing a program.

|                 | Distributed Computing [[4]](./ring-theoretic-distributed-computing.md)  | Distributed Structures                                                   |
|-----------------|-------------------------------------------------------------------------|--------------------------------------------------------------------------|
| term            | a program in the stream ring                                            | a structure acted on by the reference ring                               |
| $+$             | branch: placement is free                                               | branch: placement is free                                                |
| $\cdot$         | composition in series                                                   | extension, which colocates (Claim 8)                                     |
| linear part     | the floatable run                                                       | the read (Claim 4)                                                       |
| synchronization | the cut, a reduce                                                       | the overwrite (Claim 11)                                                 |
| identity        | the shard identity                                                      | the data shard identity (Claim 7)                                        |
| partition       | the deal, $\sum_j \pi_j = 1$                                            | the placement, orthogonal idempotents                                    |
| crossing        | the program sent to its data, entry B                                   | a cross-place reference followed on demand (`!*`)                        |
| redundancy      | entry H                                                                 | replication needs idempotence (Claim 9)                                  |
| invariance      | the answer at every hop and schedule                                    | the same logical read across equivalent layouts (Claim 5)                |
| converse        | the program run backward [[2]](./span-and-point-coefficient-algebra.md) | the path and the list reversed, the record transposed (Claims 3, 18, 21) |

# The Menu

Read the Menu as a sequence of experiments on the same structure. In each experiment, specify the public
read or write, change the layout or its routes, and give an expression that would detect a wrong answer.
The *mtron* column marks available operations. The *two-peer test* column marks entries exercised by
`AbstractDistributedStructuresTest`. [Split the stations](#sec-placing-a-station-by-field) for C,
[sum across partitions](#sec-summing-across-partitions) for D, and [add and remove the replica](#sec-reading-a-replica)
for E.

| Entries | Question for the experiment                                                                                                                                           |
|---------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| A–C     | Can the address be factored and a branch canceled? Can the same read survive a new layout? Can a read confined to one peer establish which field moved?               |
| D–E     | Which folds can be performed at the owners, and which still give the same answer if an owner holds a replica?                                                         |
| F–K     | Which keys and intermediate vertices must an index, join or traversal keep when its partial results meet? The [record algebra](#sec-records) supplies the operations. |
| L–R     | Does a write through one path become visible through another? What information or ordering does an update or delete require?                                          |
| S–Z     | Which steps can be reordered or moved, and at what cost? The [list algebra](#sec-lists) distinguishes preserving the order of a walk from preserving its endpoints.   |

Entry U draws on all five questions. Before a layout optimizer can price two placements, it needs a way to
exclude one that changes a required answer.

| entry | mtron        | two-peer test | pattern                                | law                                                                                                                | description                                                                                                                           |
|-------|--------------| ------------- |----------------------------------------|--------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------|
| **A** | $\checkmark$ | $\checkmark$  | trie / prefix-suffix compression       | $a\,b\,d + a\,c\,d = a\,(b + c)\,d$                                                                                | common prefixes and suffixes factor into one branched uri `<a/{b,c}/d>`, compressing a grid of paths without loss (Claim 2)           |
| **B** | $\checkmark$ | $\checkmark$  | layout-invariant views                 | $D = \sum_i O_i = \sum_j O'_j \implies D(p) = D'(p)$                                                               | entry-wise, row-wise, and nested layouts trade `+` for `·` (`[]`) behind the same reads (`taos/temp`, `+/temp`) (Claim 5)             |
| **C** | $\checkmark$ | $\checkmark$  | colocation vs. dislocation             | $p\cdot(E+F)=p\cdot E+p\cdot F$                                                                                    | factoring stores fields together, while expansion permits separate placements (Claim 8)                                               |
| **D** | $\checkmark$ | $\checkmark$  | data-local shard & routed fiber        | $D(p)\,r = \big(\sum_j (\pi_j D)(p)\,r\big)\,C(r)$                                                                 | a route hashes a key segment to its orthogonal fiber $\pi_j$; fold each fiber and combine the partials (Claim 7)                      |
| **E** | $\checkmark$ | $\checkmark$  | replicated reads                       | $(S+R+R)\,r=(S+R)\,r$ when $C(r)$ is idempotent                                                                    | the fold receives the same shard twice (Claim 9)                                                                                      |
| **F** | $\checkmark$ | $\checkmark$  | inverted index                         | $\big(\sum_i (k_i \Rightarrow v_i)\big)^{\smile} = \sum_i (v_i \Rightarrow k_i)$                                   | the converse of a record (`r{-1}`, `r.conv()`) flips keys and values into a reverse lookup table (Claim 18)                           |
| **G** | $\checkmark$ |               | equi-join & relational `WHERE`         | $(a\Rightarrow b)\cdot(h\Rightarrow r)=[b\vDash h]\,(a\Rightarrow b\Rightarrow r)$                                 | the join keeps the middle of the walk. A predicate key such as `?>1` acts as $\Delta_P$ (Def. 10, Claim 16)                           |
| **H** | $\checkmark$ |               | adjacency list colocation              | $\mathrm{fold}_{[=>]}\big(\sum_i (u_i \Rightarrow v_i)\big) = \sum_u \big(u \Rightarrow \sum_{u_i=u} v_i\big)$     | `>-[=>]` folds edge bags into row adjacency records (and `>-[#=>_]` into in-adjacency); partial folds merge additively                |
| **I** | $\checkmark$ |               | $n$-hop traversal & transitive closure | $r^n = r \cdots r,\quad r^+ = \sum_{k=1}^{\infty} r^k$                                                             | a positive span on a record (`r{2}`) walks $n$ hops; an open span (`r{+}`) computes reachability on acyclic graphs (Claim 18)         |
| **J** | $\checkmark$ | $\checkmark$  | sparse matrix mult & walk counting     | $\varphi(R \cdot S) = \varphi(R)\,\varphi(S),\quad (i \Rightarrow l)(l \Rightarrow j) = i \Rightarrow j$           | contracting intermediate nodes maps walks onto `rel::T` matrix units (`{c}(i=>j)`), multiplying matrices natively via `*`             |
| **K** |              |               | spreading activation                   | $H\sum_{t=0}^{\infty}(\lambda r)^t=H\,(1-\lambda r)^{-1}$                                                          | the formal series in $\lambda$ weights a walk of length $t$ by $\lambda^t$                                                            |
| **L** | $\checkmark$ |               | shared-tail DAG (symlink / CSE)        | $bW+cW=(b+c)W$                                                                                                     | `!*<q>` lets two paths share one target. A write can expose that shared identity.                                                     |
| **M** | $\checkmark$ |               | subtree quotient & checked descent     | $(u\,v)\ll v=u,\quad p^{-1}(p\cdot D)=D$                                                                           | `<<` strips a matching suffix. `>>` descends an existing path. The left quotient $p^{-1}D$ strips a prefix.                           |
| **N** |              |               | additive CRDTs & CALM writes           | $D+E=E+D,\quad(D+E)(p)=D(p)+E(p)$                                                                                  | replicas given the same additive contributions converge in any delivery order (Claim 11)                                              |
| **O** | $\checkmark$ |               | algebraic deltas & refcounting         | $c\,u + (-c)\,u = 0 = \langle\text{noobj}\rangle$                                                                  | negative points subtract terms from factored sums (`</a/{b,c}/d> + {-1}</a/c/d>`) for lossless diffs, undo, and refcounting           |
| **P** |              |               | distributed delete broadcast           | $\delta_p(D_1 + \cdots + D_k) = \delta_p(D_1) + \cdots + \delta_p(D_k)$                                            | prefix deletion ($\delta_p = 1 - \pi_p$) distributes across every place in a placement without reading target values first (Claim 12) |
| **Q** |              |               | relational key complement              | $\big((1 \Rightarrow 1) - (k \Rightarrow k)\big) \cdot D = \delta_k(D)$                                            | subtracting a key's diagonal unit from the parametric unity gives an idempotent algebraic delete inside the ring (Claim 14)           |
| **R** | $\checkmark$ |               | in-place anchored mutation             | $v@p \xrightarrow{f} f(v)@p$                                                                                       | carrying a resolved vid across pure walks commits computed updates back to the original leaf or poly slot in space                    |
| **S** | $\checkmark$ |               | staged & reversible programs           | $\mathrm{fold}(u\,v)=\mathrm{fold}(u)\,\mathrm{fold}(v),\quad\mathrm{fold}(u+v)=\mathrm{fold}(u)+\mathrm{fold}(v)$ | for distributive steps, the fold carries list concatenation to composition and list sum to branch (Claim 22)                          |
| **T** | $\checkmark$ |               | pattern subsumption & specificity      | $u \le v \iff \mathcal{L}(u) \subseteq \mathcal{L}(v)$                                                             | wildcards (`+`, `#`) induce a `poset_theory` on `uri::T` for route priority (`order()`), ACL filtering (`?`), and disjoint writes     |
| **U** | $\checkmark$ | $\checkmark$  | minimal automaton / layout optimizer   | $\min_{\text{admissible layouts }L}\mathrm{cost}(L)$                                                               | price the layouts that preserve the required reads, for example by counting objects or weighting cross-peer reads                     |
| **V** |              |               | Peirce block partitioning              | $D = \sum_{i,j} \pi_i D \pi_j$                                                                                     | cutting the reference graph by orthogonal idempotents isolates cross-place `!*` glues in off-diagonal blocks $\text{min-cut}$         |
| **W** | $\checkmark$ |               | point-share load balancing             | $n\,(p \Rightarrow x) = n_1\,(p \Rightarrow x) + n_2\,(p \Rightarrow x)$                                           | splitting an object's point multiplicity across places distributes weighted/replicated entries evenly (Claim 10)                      |
| **X** |              |               | sorted merge / interleaving            | $u \; \text{shuffle} \; v,\quad \mathrm{take}(k)$                                                                  | lifting list concatenation to the shuffle algebra models sorted merges (`kmerge`) and causal top $k$ push-downs                       |
| **Y** | $\checkmark$ |               | cluster hosts, hops & crossroads       | $(//+_h)\,p=\sum_h //h/p,\quad //a\cdot //b/p=//a//b/p$                                                            | `//+/data/weather` fans out across peers. Relative hops compose, and crossroads `.` switches the active URI component.                |
| **Z** | $\checkmark$ |               | data & frame mobility                  | $\mathrm{from}(//h/p) \leftrightarrow \mathrm{move}(//h) \cdot \mathrm{from}(p),\quad \mathrm{to}(p/)$             | `from()` (`*//h/p`) pulls remote data, `to()` pushes or merges into routed/trailing-`/` paths, and `move(//h)` migrates the frame     |

# Conclusion

The circled $6$ keeps its coordinate when it moves on disk. Taos keeps the association between its name
and temperature when they move to different peers. A Santa Fe reading keeps its station key through a rename,
while the name it should return depends on the question asked of the archive. Invariance can ask for a value,
a relationship, or the behavior of a walk after a write.

Entry U can price a layout once it has established that the layout preserves the program's required reads.
A replica preserves the maximum and changes the sum, so the same layout can be admissible for one program
and fail for another. For each proposed rewrite, the Menu owes the reader two expressions. One establishes
what the mutation preserves. The other exposes what was free to vary. For Taos they are the named station
walk and the read at its former owner.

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
15. Rodriguez, M.A., "[Scalable Graph Computing: Der Gekrümmte
    Graph](https://thinkaurelius.wordpress.com/2013/07/22/scalable-graph-computing-der-gekrummte-graph/)," Aurelius,
    July 22, 2013.
16. Microsoft,
    "[Modeling for Performance](https://learn.microsoft.com/en-us/ef/core/performance/modeling-for-performance#denormalization-and-caching),"
    *Entity Framework Core*, section on denormalization and caching.
