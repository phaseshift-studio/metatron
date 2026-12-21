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

```mtron
mtron> import(*<fs:lib/phaseshift/clstr/clstr.instset.mtron>,clstr)
mtron> {0,1,2}.harvest(*<fs:lib/phaseshift/clstr/clstr.instset.mtron>)
==>[//0=>ws://localhost:1111/mtron,
    //1=>ws://localhost:1112/mtron,
    //2=>ws://localhost:1113/mtron]
mtron> {0,1,2}.move(<//{0,1,2}>).harvest()
==>{3}[//0=>ws://localhost:1111/mtron,
       //1=>ws://localhost:1112/mtron,
       //2=>ws://localhost:1113/mtron]
mtron> 1.topology({//0,//1,//2},<::>)
==>[//0=>{//1,//2},
    //1=>{//0,//2},
    //2=>{//0,//1}]
```
![the roster, peer and prefix links from //local to //0, //1 and //2, and both ways among the three nodes](images/distributed-computing-motifs-mtron/fig-01.svg)

Every machine gets a `/data/#` space whose route sends each vertex of `/data/g` to the node identified by `hash()`, and
an
`fs:` space that reads a file in parts.

```mtron
mtron> 0.{0,100}plus(1).hash(<//{0,1,2}>)
==>{31}//1
==>{31}//2
==>{39}//0
```
```mtron
mtron> move(<//{local,0,1,2}>).
         .memspace::[pattern=>/data/#,
                     route=>[/data/g => hash(<//{0,1,2}/data/g>)]]@::mem/space/data
mtron> move(<//{local,0,1,2}>).
         .fsspace::[pattern=>fs:#,
                    q=>[partq::[=>],mimeq::[=>]],
                   route=>[fs:=>/home/killswitch/software/metatron/]]@::mem/space/fs;
```
The qproc `?partq` splits the file into a specified number of disjoint byte ranges that are shifted to account for obj
boundaries. Each part is an address, so the node that dereferences it reads only its own bytes.

```mtron
mtron> *<fs:src/test/resources/output.mtron?partq=3>
==>[1=><fs:src/test/resources/output.mtron?partq=1-430475>,
    2=><fs:src/test/resources/output.mtron?partq=430475-860932>,
    3=><fs:src/test/resources/output.mtron?partq=860932-1291398>]
```
Each part goes to a node that sums the edges into an adjacency list and writes the list to `/data/g/`. The
memspace route redirects (or not) each vertex parsed at a node to the node `hash()` returns. Finally, `;` is sugar for
`end?{0}<=A{*}` (the terminal instruction -- the dual of `start?A{*}<={0}`). It ends the branch's computation by sinking
all output to `noobj` (ensuring the parsed data is sent back to the branch's partition instruction on the initiating
machine).

```mtron
mtron> *<fs:src/test/resources/output.mtron?partq=2>.-<.
         timeout(second::60.0).
         partition(<//${dom()-1}> => _ =>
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

```mtron
mtron> *<//0/data/g/+>.count()
==>37770
mtron> *<//1/data/g/+>.count()
==>34036
mtron> *<//2/data/g/+>.count()
==>37007
mtron> */data/g/+.count()
==>108813
```
The data was loaded, only global statistics are available for analysis.

```mtron
mtron> *::proc/analyzer/analysis
==>analysis::[computer=>[
               raw_computer=>[count=>counter::26],
               single_computer=>[count=>counter::180],
               swarm_computer=>[count=>counter::81]],
              eval=>counter::287,
              time=>timer::[
               count=>287,
               total=>74336017691,
               min=>43561,
               max=>10075290223]]
```
Another process analyzer can be created to record statistics for as long as it is alive. Thus, to analyze a particular
expression or series of expressions, create the analyzer, evaluate the expressions of interest, and then turn the
analyzer off.

```mtron
mtron> <//{local,0,1,2}::proc/analyzer/profile> -> /data/results/run_1
==>/data/results/run_1
mtron> */data/g/+.count()
==>108813
mtron> *::net/prefix.<<.-<[_ => mult(</data/results/run_1/analysis>).*_].sum?rec<=rec{*}().to(/data/results/run_1/peer);
mtron> */data/results/run_1
==>analyzer::[state=>!λ(#{*}::T){<j>},
              format=>!λ(#{*}::T){<j>},
              analysis=>!λ(#{*}::T){<j>},
              mute=>!λ(#{*}::T){<j>},
              peer=>[
               //0=>analysis::[
                apply=>[
                 apply=>timer::[
                  count=>1,
                  total=>107823055,
                  min=>107823055,
                  max=>107823055],
                 next=>timer::[
                  count=>1,
                  total=>7865,
                  min=>7865,
                  max=>7865],
                 split=>timer::[
                  count=>1,
                  total=>33512,
   ...
mtron> */data/results/run_1>>format
==>"""                                                                                                
    probe                                 meter   //local   //0       //1      //2      total      
    apply/apply                           timer   560198730 107823055 98838477 99902185 866762447  
    apply/next                            timer   44645     7865      8566     5089     66165      
    apply/split                           timer   311447    33512     20639    19907    385505     
    cache/hits                            counter 71025     20515     20815    20575    132930     
    cache/misses                          counter 3                                     3          
    flow/c_sum                            counter 31        37771     34037    37008    108847     
    flow/monads                           counter 43        3         3        3        52         
    flow/processors                       counter 24        2         2        2        30         
    per_inst/0/c_out                      counter 13        37770     34036    37007    108826     
    per_inst/0/monad_out                  counter 14        1         1        1        17         
    per_inst/0/time                       timer   203173945 107823055 98838477 99902185 509737662  
    per_inst/1/c_in                       counter 13        37770     34036    37007    108826     
    per_inst/1/c_out                      counter 12        1         1        1        15         
    per_inst/1/monad_in                   counter 14        1         1        1        17         
    per_inst/1/monad_out                  counter 13        1         1        1        16         
    per_inst/1/time                       timer   2021920                               2021920    
    per_inst/2/c_in                       counter 8                                     8          
    per_inst/2/c_out                      counter 7                                     7          
    per_inst/2/monad_in                   counter 5                                     5          
    per_inst/2/monad_out                  counter 8                                     8          
    per_inst/2/time                       timer   350373115                             350373115  
    per_inst/3/c_in                       counter 4                                     4          
    per_inst/3/c_out                      counter 1                                     1          
   ...
mtron> <//{local,0,1,2}::proc/analyzer/profile> -> noobj
```
For a single expression, `profile()` reports the work each node did on its part, which node finished last, and how
evenly the work was spread.

```mtron
mtron> */data/g/+.count().profile()>>format
==>"""
     master //local   apply 890.980 ms, 3 places
       places      3, gathered in 890.980 ms (the master's apply, its gather wait included)
       place      objs  apply (ms)   share
       //0       37770      90.818   34.7%  straggler
       //1       34036      85.521   32.7%
       //2       37007      85.391   32.6%
       apply       min 85.391   max 90.818   mean 87.243 (ms)
       imbalance   1.04 (max ÷ mean apply)
       efficiency  0.098 (Σ lane apply ÷ (k × gather wait))
       tree        depth 1   leaves 3   objs 108813   lane time 261.730 ms
       level 1     3 places, imbalance 1.04
       critical    //0 90.818 ms
       stage     min (ms)   max (ms)
       rewrite     23.888     39.659
       resolve      0.033      0.066
       apply      890.980   1004.287
       insts     1
       resolve sub-stages (avg ms):
         inst-resolve         1.100   53.1%
         generic-binding      0.615   29.7%
         inst-composition     0.356   17.2%
       rewrite rules:
                     law_shard           derivation_contractionbranch_factor       nomadic_extract     theory_unit_removal branch_collapse     
           insts.in  70                  70                  70                  70                  70                  70                  
           insts.out 70                  70                  70                  70                  70                  70                  
           time(ms)  82.326              11.826              11.622              1.608               1.526               1.490               
           TOTAL     inst.in 1   inst.out 1   time(ms) 138.332
       apply sub-stages (avg ms):
         split        0.028    0.0%
         apply      948.180  100.0%
         next         0.001    0.0%
       per-instruction (per iteration):
                     branch    
           in.monad  0         
           in.coeff  0         
           out.monad 1         
           out.coeff 3         
           time(ms)  948.180   
       flow       monads=5 coeff-sum=0 compression=0.00 processors=10
       cache     hits=100485 misses=1 hit=100.0%
       //0   apply 90.818 ms, a leaf, objs 37770, straggler
         stage     min (ms)   max (ms)
         rewrite     10.119     13.303
         resolve      0.037      0.044
         apply       90.818     98.776
         insts     2
         resolve sub-stages (avg ms):
           inst-resolve         1.481   37.7%
           generic-binding      2.084   53.1%
           inst-composition     0.359    9.1%
         rewrite rules:
                       law_shard           branch_factor       derivation_contractionnomadic_extract     branch_collapse     theory_unit_removal 
             insts.in  20                  20                  20                  20                  20                  20                  
             insts.out 20                  20                  20                  20                  20                  20                  
             time(ms)  45.717              7.232               1.591               0.395               0.314               0.286               
             TOTAL     inst.in 2   inst.out 2   time(ms) 58.969
         apply sub-stages (avg ms):
           split        0.018    0.0%
           apply       79.638  100.0%
           next         0.013    0.0%
         per-instruction (per iteration):
                       from      count     
             in.monad  0         1         
             in.coeff  0         37770     
             out.monad 1         1         
             out.coeff 37770     1         
             time(ms)  79.638    0.000     
         flow       monads=15 coeff-sum=188855 compression=12590.33 processors=10
         cache     hits=129041 misses=0 hit=100.0%
       //1   apply 85.521 ms, a leaf, objs 34036
         stage     min (ms)   max (ms)
         rewrite     10.004     18.681
         resolve      0.036      0.067
         apply       85.521     92.804
         insts     2
         resolve sub-stages (avg ms):
           inst-resolve         1.544   35.6%
           generic-binding      2.404   55.4%
           inst-composition     0.394    9.1%
         rewrite rules:
                       law_shard           branch_factor       derivation_contractionnomadic_extract     branch_collapse     at_move             
             insts.in  20                  20                  20                  20                  20                  20                  
             insts.out 20                  20                  20                  20                  20                  20                  
             time(ms)  49.008              7.401               1.651               0.399               0.346               0.287               
             TOTAL     inst.in 2   inst.out 2   time(ms) 62.724
         apply sub-stages (avg ms):
           split        0.021    0.0%
           apply       73.921  100.0%
           next         0.014    0.0%
         per-instruction (per iteration):
                       from      count     
             in.monad  0         1         
             in.coeff  0         34036     
             out.monad 1         1         
             out.coeff 34036     1         
             time(ms)  73.921    0.000     
         flow       monads=15 coeff-sum=170185 compression=11345.67 processors=10
         cache     hits=130541 misses=0 hit=100.0%
       //2   apply 85.391 ms, a leaf, objs 37007
   ...
```