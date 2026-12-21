---
name: distributed-computing-motifs
description: |
  The motifs of distributed computing in mtron.
---

# distributed computing motifs

```mtron
$ bin/metatron "[boot=><boot/boot.mtron>,log=>info]"
                            PhaseShift Studio Presents
 ___      ___   _______  ___________   __  ___________  _______     ______    _____  ___
|"  \    /"  | /"     "|("     _   ") /""\("     _   ")/"      \   /    " \  (\"   \|"  \
 \   \  //   |(: ______) )__/  \\__/ /    \)__/  \\__/|:        | // ____  \ |.\\   \    |
 /\\  \/.    | \/    |      \\_ /   /' /\  \  \\_ /   |_____/   )/  /    ) :)|: \.   \\  |
|: \.        | // ___)_     |.  |  //  __'  \ |.  |    //      /(: (____/ // |.  \    \. |
|.  \    /:  |(:      "|    \:  | /   /  \\  \\:  |   |:  __   \ \        /  |    \    \ |
|___|\__/|___| \_______)     \__|(___/    \___)\__|   |__|  \___) \"_____/    \___|\____\)
                                                                          version 0.1-alpha
   :help for console features

[boot=><boot/boot.mtron>,log=>info,web=>[http/origin=><http://0.0.0.0:8777>,ws/origin=><ws://0.0.0.0:8555>],typer/check=>[inst_dom=>false,inst_rng=>false,type_pred=>true,obj_write=>true,code_re
solve=>false],local=>booger]

mounting boot/usr/# to /usr/# (count:noobj)
[INFO ] [boot] processed boot input: boot/boot.mtron [out: 12]
[INFO ] [boot] 	 END: evaluating provided boot loader: boot/boot.mtron

[INFO ] [boot] meTaTRoN successfully booted
mtron> 
```

```mtron_pre
import(*<fs:lib/phaseshift/clstr/clstr.instset.mtron>,clstr)
{0,1,2}.harvest(*<fs:lib/phaseshift/clstr/clstr.instset.mtron>)
{0,1,2}.move(<//{0,1,2}>).harvest()
1.topology({//0,//1,//2},<::>)
```

```tikzd width="52%" fig=fig-01 alt="the roster, peer and prefix links from //local to //0, //1 and //2, and both ways among the three nodes"
\begin{equation*}
% a strand per listing: the roster is gray and dashed, a peer is the ink, a prefix is mred
\begin{tikzpicture}[
  >={Stealth[length=3.4mm, width=2.5mm]},
  machine/.style={draw, thick, rounded corners=3pt, minimum width=25mm, minimum height=11mm, font=\small\ttfamily},
  roster link/.style={very thick, dashed, color=linkcolor},
  peer link/.style={very thick},
  prefix link/.style={very thick, color=mred},
  relname/.style={font=\small\ttfamily, inner sep=1pt},
  flow/.pic={\draw[very thick, ->] (-0.5mm,0) -- (0.5mm,0);},
  midway flow/.style={pos=0.65, sloped, allow upside down},
  both ways/.style={thick, <->}
]
\node[machine] (L)  at (0,5)    {//local};
\node[machine] (n0) at (-6.7,0) {//0};
\node[machine] (n1) at (0,0)    {//1};
\node[machine] (n2) at (6.7,0)  {//2};
% //local to each node, one way: an arrow along each strand and one at its end; the roster
% bends right, the peer runs straight, the prefix bends left, and a bundle's ends sit 4.5 mm apart
\draw[roster link, ->] (L) to[bend right=12] pic[midway flow, color=linkcolor] {flow} node[relname, anchor=south east, color=linkcolor] {roster} ([xshift=-1mm]n0.north);
\draw[peer link, ->]   (L) -- pic[midway flow] {flow} ([xshift=3.5mm]n0.north);
\draw[prefix link, ->] (L) to[bend left=12] pic[midway flow, color=mred] {flow} ([xshift=8mm]n0.north);
\draw[roster link, ->] (L) to[bend right=24] pic[midway flow, color=linkcolor] {flow} ([xshift=-4.5mm]n1.north);
\path (L) -- node[relname] (peername) {peer} pic[midway flow] {flow} (n1);
\draw[peer link]       (L) -- (peername);
\draw[peer link, ->]   (peername) -- (n1);
\draw[prefix link, ->] (L) to[bend left=24] pic[midway flow, color=mred] {flow} ([xshift=4.5mm]n1.north);
\draw[roster link, ->] (L) to[bend right=12] pic[midway flow, color=linkcolor] {flow} ([xshift=-8mm]n2.north);
\draw[peer link, ->]   (L) -- pic[midway flow] {flow} ([xshift=-3.5mm]n2.north);
\draw[prefix link, ->] (L) to[bend left=12] pic[midway flow, color=mred] {flow} node[relname, anchor=south west, color=mred] {prefix} ([xshift=1mm]n2.north);
% the nodes to each other, both ways, under the row; the outer arcs are overlays (their control
% points would stretch the bounding box), so a path marks how deep they reach
\draw[roster link, both ways, overlay] ([xshift=-10.5mm]n0.south) to[out=-90, in=-90, looseness=0.504] ([xshift=10.5mm]n2.south);
\draw[peer link, both ways, overlay]   ([xshift=-7mm]n0.south) to[out=-90, in=-90, looseness=0.455] ([xshift=7mm]n2.south);
\draw[prefix link, both ways, overlay] ([xshift=-3.5mm]n0.south) to[out=-90, in=-90, looseness=0.401] ([xshift=3.5mm]n2.south);
\path ([yshift=-23mm]n1.south);
\draw[roster link, both ways] ([xshift=3.5mm]n0.south) to[out=-90, in=-90, looseness=0.642] ([xshift=-3.5mm]n1.south);
\draw[peer link, both ways]   ([xshift=7mm]n0.south) to[out=-90, in=-90, looseness=0.526] ([xshift=-7mm]n1.south);
\draw[prefix link, both ways] ([xshift=10.5mm]n0.south) to[out=-90, in=-90, looseness=0.382] ([xshift=-10.5mm]n1.south);
\draw[roster link, both ways] ([xshift=3.5mm]n1.south) to[out=-90, in=-90, looseness=0.642] ([xshift=-3.5mm]n2.south);
\draw[peer link, both ways]   ([xshift=7mm]n1.south) to[out=-90, in=-90, looseness=0.526] ([xshift=-7mm]n2.south);
\draw[prefix link, both ways] ([xshift=10.5mm]n1.south) to[out=-90, in=-90, looseness=0.382] ([xshift=-10.5mm]n2.south);
\end{tikzpicture}
\end{equation*}
```

Every machine gets a `/data/#` space whose route sends each vertex of `/data/g` to the node identified by `hash()`, and
an
`fs:` space that reads a file in parts.

```mtron_pre
[NO_PROMPT][== demonstrating the role of hash ==]
0.{0,100}plus(1).hash(<//{0,1,2}>)
```

```mtron_pre
[NO_PROMPT][== a distributed memspace share the same uri pattern ==]
move(<//{local,0,1,2}>).         /
  .memspace::[pattern=>/data/#,  /
              route=>[/data/g => hash(<//{0,1,2}/data/g>)]]@::mem/space/data
[NO_PROMPT][== each node needs a fsspace to reach its partition off disk ==]
move(<//{local,0,1,2}>).         /
  .fsspace::[pattern=>fs:#,      /
             q=>[partq::[=>],mimeq::[=>]], /
            route=>[fs:=>/home/killswitch/software/metatron/]]@::mem/space/fs;
```

The qproc `?partq` splits the file into a specified number of disjoint byte ranges that are shifted to account for obj
boundaries. Each part is an address, so the node that dereferences it reads only its own bytes.

```mtron_pre
*<fs:src/test/resources/output.mtron?partq=3>
```

Each part goes to a node that sums the edges into an adjacency list and writes the list to `/data/g/`. The
memspace route redirects (or not) each vertex parsed at a node to the node `hash()` returns. Finally, `;` is sugar for
`end?{0}<=A{*}` (the terminal instruction -- the dual of `start?A{*}<={0}`). It ends the branch's computation by sinking
all output to `noobj` (ensuring the parsed data is sent back to the branch's partition instruction on the initiating
machine).

```mtron_pre
*<fs:src/test/resources/output.mtron?partq=2>.-<. /
  timeout(second::60.0). /
  partition(<//${dom()-1}> => _ => /
    rng().*_.sum().to?<=#{*}(/data/g/);)
```

<aside class="deep-dive" id="barrier_writes">

**Barrier Writes: `to()` vs. `to?<=#{*}`**

The domain coefficient says how many monads an instruction takes from the running pool at each evaluation. `to()` takes
one
at a time, so each entry is its own routed write: a node that holds 1,345 vertices makes 1,345 writes, most of them to
another node. Instructions with dom `{*}`-coefficients are called **barriers** and the write form `to?<=#{*}()`, writes
the entire monad pool at once. The resultant graph is the same; only the number of individual writes changes. On three
local nodes, the time went from ~42 seconds to ~10 seconds.

</aside>

Each node holds a share of the graph, and the route reads them together.

```mtron_pre
*<//0/data/g/+>.count()
*<//1/data/g/+>.count()
*<//2/data/g/+>.count()
*/data/g/+.count()
```

The data was loaded, only global statistics are available for analysis.

```mtron_pre
*::proc/analyzer/analysis
```

Another process analyzer can be created to record statistics for as long as it is alive. Thus, to analyze a particular
expression or series of expressions, create the analyzer, evaluate the expressions of interest, and then turn the
analyzer off.

```mtron_pre
<//{local,0,1,2}::proc/analyzer/profile> -> /data/results/run_1
*/data/g/+.count()
*::net/prefix.<<.-<[_ => mult(</data/results/run_1/analysis>).*_].sum?rec<=rec{*}().to(/data/results/run_1/peer);
[MAXOUTPUT 20]*/data/results/run_1
[MAXOUTPUT 25]*/data/results/run_1>>format
<//{local,0,1,2}::proc/analyzer/profile> -> noobj
```

For a single expression, `profile()` reports the work each node did on its part, which node finished last, and how
evenly the work was spread.

```mtron_pre
*/data/g/+.count().profile()>>format
```

