---
name: sys instruction set
description: >
  The `/m/sys` instruction set and the `fsspace::T` half of the same doc: a guarded
    `bash` whose allow/reject/env/dir policy is baked into the inst's own tid,
    `sleep`/`stdout`/`stdin`, the `sys_stat` thread summary, and the file family
    `read_file`/`edit_file`. The second half is the `fsspace::T` tour, mounted on the
    metatron project root: typed reads by MIME, `?mimeq` tagging and structural parse,
    line addressing, tree walking, and text work on a scratch mount. TRIGGER: when
    shelling out (bash guard, timeout), reading or editing file lines, mounting a
    directory as a space, or discovering what a file is before reading it.
---

# sys instruction set (`/m/sys`)

`/sys` is the required system space — created at boot, it holds the system objs (router, typer, rewriter, environment,
thread registry). The sys instset is its
instruction companion: a guarded `bash`, the blocking I/O primitives `sleep`,
`stdout`, and `stdin`, the `sys_stat` thread summary, and a file family —
`read_file`, `edit_file` — that operates on files mounted by a `fsspace::T`.

The `fsspace::T` half occupies the rest of the doc: a directory, mounted and given the
mime and line query processors, becomes a **typed** file system.

Nothing here presumes a boot-time space. Each space the examples need is loaded by the
doc itself, in the block that introduces it — read those blocks the way the examples
read them.

## instructions

| inst        | dom → rng         | args                          | what it does                                        |
|-------------|-------------------|-------------------------------|-----------------------------------------------------|
| `bash`      | `#{?} → lst[str]` | `cmd`, `timeout?`             | guarded shell (`bash -c`), stdout as lines          |
| `sleep`     | `A{?} → A{?}`     | `time`                        | pause the thread, pass lhs through                  |
| `stdout`    | `#{?} → #{?}`     | `obj`                         | print the arg's jvm obj, pass lhs through           |
| `stdin`     | `#{?} → str`      | —                             | read one line from terminal input                   |
| `sys_stat`  | `#{?} → rec`      | —                             | the thread executor's own summary                   |
| `read_file` | `#{?} → lst`      | `file`, `min?`, `max?`        | a file's lines, indexed, or the `min..max` slice    |
| `edit_file` | `#{?} → rec`      | `file`, `text`, `min`, `max?` | insert at `min` (or replace `min..max`), and report |

## bash (`/m/sys/inst/bash`)

The function-call primitive: reach into the shell with `bash`, shape the result with
metatron's data structures. `cmd` runs under `bash -c`, in the VM's working directory —
in the docs build that is the metatron project root — and returns a `lst[str]`, one
entry per stdout line. A non-zero exit is a `fail::T` that carries the process's stderr
in its message. `timeout` takes a time type — `second::5.0`, `millis::1000.0` — or a
bare int, which is seconds; the default is `second::20.0`.

The signature is not a memory exercise; the inst carries its own doc:

```mtron
mtron> *bash?docq
==>docs::[obj=>bash?lst[str]<=(cmd=>str::T,{?}timeout=>union(time::T,int::T)){<j>},
          dom=>'maybe an obj',
          rng=>'a lst[str] of results',
          args=>[
           {?}timeout=>'a real number denoting timeout of the process (default: /m/...',
           cmd=>"the terminal command to evaluate (uses bash('-c',${cmd}) be..."],
          desc=>'evaluate bash command. *important* the timeout argument tak...',
          example=>["bash('ls')                                           [-- re..."]]
```
```mtron
mtron> bash('ls')
==>['abc.c.mtron',
    'AGENT_DEV',
    'AGENTS.md',
    'AGENTSWARM.md',
    'bin',
    'boot',
    'CLAUDE.md',
    'conf',
    'config',
    'CONTRIBUTING.md',
    ...(21 more)]
mtron> bash(cmd=>'whoami')
==>['killswitch']
mtron> bash('df -h')
==>fail::[inst apply failure: External process `bash` terminated with unexpected exit status 1 after 9ms:
     $ bash -c 'df -h'
     STDERR: df: /run/user/1000/gvfs: Transport endpoint is not connected
     STDOUT: Filesystem             Size  Used Avail Use% Mounted on
     STDOUT: tmpfs                  6.1G  7.0M  6.1G   1% /run
     STDOUT: efivarfs               128K   42K   82K  34% /sys/firmware/efi/efivars
     STDOUT: /dev/nvme1n1p2         916G  720G  150G  83% /
     STDOUT: tmpfs                   31G  239M   31G   1% /dev/shm
     STDOUT: tmpfs                  5.0M   20K  5.0M   1% /run/lock
     STDOUT: tmpfs                   31G     0   31G   0% /run/qemu
     STDOUT: /dev/nvme1n1p1         511M  6.2M  505M   2% /boot/efi
     STDOUT: tmpfs                  6.1G  344K  6.1G   1% /run/user/1000
     STDOUT: /dev/nvme0n1p2         932G  240G  692G  26% /media/hdd0
     STDOUT: //192.168.1.72/beast1  1.8T  1.5T  303G  84% /srv/beast/hdd1
    (at /m/sys/inst/bash[/m/str]) [ProcBuilder<228>]][External process `bash` terminated with unexpected exit status 1 after 9ms:
     $ bash -c 'df -h'
     STDERR: df: /run/user/1000/gvfs: Transport endpoint is not connected
     STDOUT: Filesystem             Size  Used Avail Use% Mounted on
     STDOUT: tmpfs                  6.1G  7.0M  6.1G   1% /run
     STDOUT: efivarfs               128K   42K   82K  34% /sys/firmware/efi/efivars
     STDOUT: /dev/nvme1n1p2         916G  720G  150G  83% /
     STDOUT: tmpfs                   31G  239M   31G   1% /dev/shm
     STDOUT: tmpfs                  5.0M   20K  5.0M   1% /run/lock
     STDOUT: tmpfs                   31G     0   31G   0% /run/qemu
     STDOUT: /dev/nvme1n1p1         511M  6.2M  505M   2% /boot/efi
     STDOUT: tmpfs                  6.1G  344K  6.1G   1% /run/user/1000
     STDOUT: /dev/nvme0n1p2         932G  240G  692G  26% /media/hdd0
     STDOUT: //192.168.1.72/beast1  1.8T  1.5T  303G  84% /srv/beast/hdd1
    [ProcBuilder<228>]]
```
A timeout and a failed exit are both fails, and both are inspectable:

<div hidden class="expected-failure-2 expected-failure-4"></div>

```mtron
mtron> bash(cmd=>'sleep 5', timeout=>millis::500.0)  [-- the timeout kills the process --]
==>fail::[inst apply failure: Process 'bash -c 'sleep 5'' timed out after 500ms. (at /m/sys/inst/bash[/m/str,/m/math/time/millis]) [Proc<155>]][Process 'bash -c 'sleep 5'' timed out after 500ms. [Proc<155>]]
mtron> bash('ls /no/such/directory')                 [-- non-zero exit, stderr in the message --]
==>fail::[inst apply failure: External process `bash` terminated with unexpected exit status 2 after 4ms:
     $ bash -c 'ls /no/such/directory'
     STDERR: ls: cannot access '/no/such/directory': No such file or directory
    (at /m/sys/inst/bash[/m/str]) [ProcBuilder<228>]][External process `bash` terminated with unexpected exit status 2 after 4ms:
     $ bash -c 'ls /no/such/directory'
     STDERR: ls: cannot access '/no/such/directory': No such file or directory
    [ProcBuilder<228>]]
```
### batch

A rec of commands maps to a rec of results, indexed by command; a lst of commands takes
the same `==` projection:

```mtron
mtron> {"ls", "whoami"}.-<[_ => _]==[_ => bash(_)]   [-- rec of cmds => rec of result lsts --]
==>['ls'=>['abc.c.mtron',
           'AGENT_DEV',
           'AGENTS.md',
           'AGENTSWARM.md',
           'bin',
           'boot',
           'CLAUDE.md',
           'conf',
           'config',
           'CONTRIBUTING.md',
           ...(21 more)]]
==>['whoami'=>['killswitch']]
mtron> ["ls", "whoami"]==[_ => bash(_)]>>.sum()       [-- lst of cmds => one flat lst --]
==>[{['abc.c.mtron',
      'AGENT_DEV',
      'AGENTS.md',
      'AGENTSWARM.md',
      'bin',
      'boot',
      'CLAUDE.md',
      'conf',
      'config',
      'CONTRIBUTING.md',
      ...(21 more)],'killswitch'}]
```
`==` is a **select** — one branch per slot of the poly, the rec's value the projection
applied to each. The glyphs are the actions, and the sugar says so in plain sight:

```mtron
mtron> ["ls", "whoami"]==[_ => bash(_)]>>.sum().explain()
==>explain_report::[format=>!λ?str<=(){<j>},
                    desc=>[
                     rng=><#>,
                     insts=>4,
                     rewrite=>explain_report::[
                      format=>!λ?str<=(){<j>},
                      desc=>[rng=><#>,insts=>4],
                      per_inst=>[
                       [
                        op=>start,
   ...
mtron> ["ls", "whoami"]==[_ => bash(_)]>>.sum().explain()>>format
==>"""
    op      dom          rng      args                  f    desc     c_dom  c_rng  c_out 
    start   noobj{0}::T  lst::T   [['ls','whoami']]     <j>  initial  {0}    {1}    {1}   
    select  lst::T       lst::T   [[id()=>bash(id())]]  <j>  mapper   {1}    {1}    {1}   
    rshift  lst::T       #{*}::T  [noobj]               <j>  scatter  {1}    {*}    {*}   
    sum     #{*}::T      #::T                           <?>  reducer  {*}    {1}    {1}   
   """
```
### pipe over the results

`>>` moves right along the data — one step per element; `${_}` binds the current one.
The projection can do the work: first stat line of each entry, nothing else:

```mtron
mtron> bash('ls')==[_ => bash("stat ${_}")>>0]          [-- each entry => its `File:` line --]
==>['  File: abc.c.mtron',
    '  File: AGENT_DEV',
    '  File: AGENTS.md',
    '  File: AGENTSWARM.md',
    '  File: bin',
    '  File: boot',
    '  File: CLAUDE.md',
    '  File: conf',
    '  File: config',
    '  File: CONTRIBUTING.md',
    ...(21 more)]
mtron> bash('ls').>>.bash("stat ${_}")    [-- drain: the full stat per entry --]
==>['  File: abc.c.mtron',
    '  Size: 2932      	Blocks: 8          IO Block: 4096   regu...',
    'Device: 259,5	Inode: 22892128    Links: 1',
    'Access: (0664/-rw-rw-r--)  Uid: ( 1000/killswitch)   Gid: (...',
    'Access: 2027-01-01 17:35:25.227208168 -0700',
   ...
```
### a shape of its own

`bash` supplies the functions; metatron supplies the shape. Each top-level entry's
`Size`, extracted and typed `bB::T`, then converted to `kB::T` — the unit system
converts against itself, so no `awk`, `grep`, or `du`:

```mtron
mtron> bash('ls')==[_ => bash('stat ${_} | sed -n "s/.*Size: \([0-9]*\).*/\1/p"')>>0.as?int<=str(int::T).as(bB::T)]
==>[bB::2932.0,
    bB::4096.0,
    bB::9488.0,
    bB::4182.0,
    bB::4096.0,
    bB::4096.0,
    bB::11.0,
    bB::4096.0,
    bB::4096.0,
    bB::7166.0,
    ...(21 more)]
```
Unit values test against each other's units:

```mtron
mtron> bB::34192.0.gt(kB::30.0)
==>true
```
And they filter a lst by the same predicate — the branches that fail are dropped:

```mtron
mtron> [bB::34192.0, bB::100.0]==[_ => ?>kB::30.0]==[_ => else(none)]
==>[bB::34192.0]
```
### security modulators (q-params)

`bash` is hardened at the **instruction**, not the call site: `allow`, `reject`,
`env`, and `dir` attach as query parameters on the inst's own tid — a policy baked in
once rather than negotiated per call. Query parameters are metatron's way of
annotating an inst at its tid; `?*` is the door, and these are the ones agents meet
first.

| q-param  | type            | semantics                                              |
|----------|-----------------|--------------------------------------------------------|
| `allow`  | `lst[str]`      | whitelist regexes, matched whole-command (`matches()`) |
| `reject` | `lst[str]`      | blacklist regexes, matched anywhere (`find()`)         |
| `env`    | `rec[str=>str]` | environment variables injected into the process        |
| `dir`    | `str`           | the process's working directory                        |

Each guard fails before the process spawns, and the failure names the pattern that
fired:

<div hidden class="expected-failure-2 expected-failure-4"></div>

```mtron
mtron> bash?reject=['\brm\b']("rm -rf /tmp/never-created-here")  [-- the policy, not the file system, stops it --]
==>fail::[inst apply failure: reject patterns match command: rm -rf /tmp/never-created-here in \brm\b (at /m/sys/inst/bash[/m/str])]
mtron> bash?allow=['ls']("whoami")                                [-- allow is whole-command: `whoami` is not `ls` --]
==>fail::[inst apply failure: allowed patterns do not match command: whoami not in ['ls'] (at /m/sys/inst/bash[/m/str])]
```
The allowed form passes — the pattern must match the whole command, and may be a regex — and the env lands in the
process:

```mtron
mtron> bash?allow=['ls .+']('ls AGENTS.md')
==>['AGENTS.md']
mtron> bash?env=[CI => 'docs']('echo CI=$CI')
==>['CI=docs']
```
## sleep / stdout / stdin

```mtron
mtron> sleep(second::1.0)                       [-- one second, then lhs passes through --]
mtron> stdout("the sleep above took one second")
```
`stdout` and `print` write to the stdout of whoever submitted the evaluation, not the server's terminal. A ws
session's frame, an mcp tool call and a shared console job each keep what their program printed, including what its
threads printed, and lead the answer with it as a source header. `bin/wsplus -e '1.print(+2)'` reads
`[== | [std:out=>'3'] | ==] 1`. An mtron reader drops the header like any comment. A client declared
`header_aware=>true` (`ws_client::T`, `mcp_client::T`) prints it on its own side instead, so a print in a lane comes
home. A json answer carries no header.

`stdin()` blocks for one line of terminal input. In the headless docs build there is
no input to take, so it is shown rather than run:

```mtron
stdin()    [-- block for one line, emit it as str::T --]
```

## the registry under /sys

One read each: the environment, the thread count, and the executor's own summary —
`sys_stat` answers with running vs stopped, no introspection ceremony:

```mtron
mtron> */sys/env/HOME
==>'/home/killswitch'
mtron> */sys/thread/+.count()
==>405
mtron> sys_stat()
==>[total_mem_jvm=>mB::600.0,
    free_mem_jvm=>mB::362.1255,
    max_mem_mach=>gB::15.1562,
    used_mem_jvm=>mB::237.8744,
    jvm=>'Java HotSpot(TM) 64-Bit Server VM 25.0.4.1.1',
    os=>'Linux 7.0.0-44-generic',
    arch=>'amd64',
    processor=>16,
    free_jvm=>percent::60,
    free_mach=>percent::98,
    ...(9 more)]
```
# file system space (`fsspace::T`)

An `fsspace::T` mounts a directory into the metatron graph. A file's uri is
`<scheme:path>`; a read returns the file's content **typed by its MIME** — the type is
a predicate on the content.

**IMPORTANT**: any uri may be wrapped in `< >`, but the brackets are *required* when
the uri carries a `.`, a space, a `~`, or a `?`. `/a/b/c` writes bare;
`<mfs:pom.xml>` and `<mfs:AGENTS.md?lineq=1-3>` must be bracketed.

## the space these examples use

The examples read the live metatron project — this very tree — and never write to it.
The route anchors on `<.>`, the cwd of the process, which in the docs build is the
project root:

```mtron
mtron> fsspace::[
         pattern => <mfs:#>,
         q       => [mimeq::[=>], lineq::[=>]],
         route   => [mfs: => <.>]]@~::mem/space/mfs
```
The three keys: `pattern` is the uri space this instance owns (`mfs:#`, `#` the
recursive wildcard); `route` maps the `mfs:` prefix onto the path the files live at;
and `q` is the space's **query processors** — `mimeq` tags and structurally parses
reads, `lineq` addresses lines.

Writes go to a second mount, a scratch directory the docs build owns — made by
`bash`, which is exactly the point of keeping the two halves of this doc in one
conversation:

```mtron
mtron> bash('mkdir -p /tmp/mtron-docs-scratch')
==>['']
mtron> fsspace::[
         pattern => <scratch:#>,
         q       => [lineq::[=>]],
         route   => [scratch: => /tmp/mtron-docs-scratch]]@~::mem/space/scratch
```
## typed reads

```mtron
mtron> *<mfs:README.md>.tid()          [-- markdown's mime --]
==>/m/web/mime/markdown
mtron> *<mfs:pom.xml>.tid()            [-- xml's mime --]
==>/m/web/mime/xml
mtron> *<mfs:boot/docs.mtron>.tid()    [-- a .mtron file reads as the code it is --]
```
Three content types, one `*` — the tid is the referent's claim, and `.tid()` is how
it is read out. A `.mtron` file is not lines: it parses into the objs it declares, so
its referent is a `rec::T`, not a `str::T`. The probe defaults a file with no
extension to the same `application/x-mtron` type — which is a file named `lines` an
invitation to be parsed as code, and a `lines.txt` a note.

## `?mimeq` — tagging, and the structural read

`?mimeq` is a post-read query processor: it tags the string with the MIME's tid — the
tag *is* the predicate validation — and, for `application/x-mtron`, parses the content
into its structural form. Where in doubt, `?docq` and `.explain()` say what an inst
is doing — the sugar is short precisely because it is legible once:

```mtron
mtron> *<mfs:README.md?mimeq=text/markdown>                    [-- explicit tag, same referent typed --]
==>
   markdown::"""---
   math: 'jax'
   ---
   
   ...
*<mfs:boot/docs.mtron>                   [-- the doc boot, read as its code --]
```
## walking the tree

Wildcards are space-side. `+` is one segment, `#` is the recursion. A directory stores
nothing, so it reads as its subtree, laid out from the names alone: each file in it is a
lazy `!*<file>` reference, read (a program in it run) only when it is read -- its key
called, or a read of values: `*<x/+>` reads each file directly in `x` (a directory answers
its lazy subtree), `*<x/#>` every file below `x`. Drawing a file, writing over it and
deleting it read nothing; a pattern write that fills the polys stored in files reads those
files. `*<x/+/>` names each file in `x` with its reference and each directory with its lazy
subtree (an empty one holds nothing, so it is not named). The walk `.>>` names the children
and reads nothing below them:

```mtron
mtron> mfs:src/main/java.>>                     [-- the children of src/main/java --]
==>mfs:src/main/java/studio
==><mfs:src/main/java/AGENTS.md>
==><mfs:src/main/java/CLAUDE.md>
mtron> mfs:docs/skills/mtron.>>                 [-- this doc's siblings --]
==><mfs:docs/skills/mtron/SKILL.md>
==>mfs:docs/skills/mtron/references
==>mfs:docs/skills/mtron/assets
```
## text work on the tree

A file is a string and a string splits: `-<` divides on the separator, and the rec
decides which pieces survive — here, everything before line 10:

```mtron
mtron> *<mfs:AGENTS.md>.-<'\n'==[?>10 => none, _ => _]
==>['# metatron',
    '',
    'metatron is the Java virtual machine. mtron is its function...',
    'Use American English. Before naming a class, method, or fie...',
    'look up the term in the API that defines the concept and in...',
    'For example, call an instruction set an instruction set and...',
    'If the sources disagree or the term is unclear, ask the use...',
    'Name new mtron files `<name>.<usage>.mtron`, such as `mach....',
    '',
    'Read "Terminology Rosetta Stone" in Hindsight bank `coding-...',
    ...(1 more)]
```
## line addressing — on the scratch mount

The scratch mount is where the doc writes. `bash` authors the file in the shell's own
voice — and names it `lines.txt`, because the probe reads an extension-less file as
`application/x-mtron` code, while a `.txt` name is what makes prose prose. The space
half then addresses the same file by line: `N` or `A-B` for a slice, `N+` to insert
before line N, `+` to append; a read takes the slice, a write replaces it:

```mtron
mtron> bash('printf "the metatron docs pipeline\nevaluates this block\nand inlines the result" > /tmp/mtron-docs-scratch/lines.txt')
==>['']
mtron> *<scratch:lines.txt?lineq=1>                     [-- line two, zero-indexed --]
==>'evaluates this block'
mtron> <scratch:lines.txt?lineq=1> -> "rewrote line two"  [-- replace --]
==>'rewrote line two'
mtron> *<scratch:lines.txt>                                  [-- the file after the write --]
==>"""the metatron docs pipeline
   rewrote line two
   and inlines the result"""
```
## a bag file is a stream

A `.mtron` file whose top level is one bag reads as a **stream**: its members are parsed as they are taken, so a fold
that pages it holds a page in hand, never the file, and a gather drains it. An edge list, written by `bash`, paged
two edges at a time:

```mtron
mtron> bash('printf "{marko=>lop,marko=>vadas,josh=>lop,josh=>ripple,peter=>lop}" > /tmp/mtron-docs-scratch/edges.mtron')
==>['']
mtron> *<scratch:edges.mtron>.count()            [-- a gather drains the stream --]
==>5
mtron> *<scratch:edges.mtron>.sum?<=rel{1,2}()   [-- each page of two summed, the last one short --]
==>marko=>{lop,vadas}
==>josh=>{lop,ripple}
==>peter=>lop
```
A space states what it refuses to read with `reject`. A streamed member that tests as the value is a caught fail in
its place, the rest read on, and a file read whole that tests as it, as written, fails before it is read (a `.mtron`
file read whole is evaluated, so a boot file read there would boot again). A mount of data that never reads code:

```
fsspace::[pattern=><data:#>, route=>[data: => /tmp/data], reject=>code::T]@~::mem/space/data
*<data:mixed.mtron>    [-- {1,plus(1).mult(2),3} reads 1, a caught fail (it is code::T), 3 --]
*<data:boot.mtron>     [-- a file of code fails: the space refuses it --]
```

## the file family — `read_file`, `edit_file`

The same lines, as instructions, when the shape of the answer matters. A uri with a
dot in its name takes the angle brackets, even as an argument. `read_file` indexes its
lines:

```mtron
mtron> read_file(file=><scratch:lines.txt>, min=>0, max=>2)
==>[[0,'the metatron docs pipeline'],
    [1,'rewrote line two']]
```
`edit_file` states the write as arguments — insert at `min`, replace the `min..max`
span when `max` is given — and answers with a status report:

```mtron
mtron> edit_file(file=><scratch:lines.txt>, text=>'added by edit_file', min=>1, max=>1)
==>[status=>success,
    obj=>!*<scratch:lines.txt>,
    start_line_count=>4,
    inserted_line_count=>1,
    end_line_count=>4]
```
A rec written as data and read back — the round trip closes the scratch story:

```mtron
mtron> scratch:meta -> [doc => 'sys-instset', revision=>2]
==>[doc=>'sys-instset',revision=>2]
mtron> *scratch:meta
==>[doc=>'sys-instset',revision=>2]
```
## a file as an instruction

A file that is executable is read back as an `inst::T` — the space exposes the call,
and the type carries where the space stood when it served it. `bin/metatron` shows
the shape; it is read here, never run:

```mtron
mtron> *<mfs:bin/metatron>
...
mtron> *<mfs:bin/metatron>.tid()
==><::mem/space/mfs/exec/metatron[#{*}]?rng=#{*}&dom=#{?}>
```
## taking the mounts down

The doc leaves the graph as it found it — the two mounts it added are removed, and
the scratch directory goes with `bash`, the tool that made it:

```mtron
mtron> ~::mem/space/scratch -> noobj
mtron> ~::mem/space/mfs     -> noobj
mtron> bash('rm -rf /tmp/mtron-docs-scratch')
==>['']
```
## failure contract

Every failure from this surface names **what** happened. Only if it knows do
it add **where**, then the **suspected cause**, then a hint. Raw java — a
`Throwable.toString`, a `java.lang` class name, a `cannot be cast to` — never
reaches the fail text.

The grammar, as it has settled across the code:

```
phenomenon (bounds) — suspected cause [; remediation hint]  (at <inst location>)
```

The `(at …)` origin is appended exactly once, by the funnel, at the failing
instruction — a message that already carries one is forwarded untouched, so a
nested failure never names two places.

Failures as they actually read today:

```
inst apply failure: unable to convert mfail to bool (at /m/inst/is@1)

clone depth limit exceeded (128) — self-referential obj at !*<#{?}>::T

computation budget exceeded (50000000 frame operations in one expression) —
unbounded work, likely a self-referential read; name a bounded subpath or a
specific inst

execution state stack corrupted — pop on empty stack (thread: main)

token list end — asked for token 5 of 3 (a malformed parse structure)

parse error at line 1, col 2:
  1e
   ^
  unexpected 'e' — two adjacent terms need an operator or sugar between them (e.g. 1 + 2)
```

The last three lines of a parse failure are the designed text — the bracket
heuristics (`unclosed '[' — missing ']'?`), the content rules above, and the
quote rules (`unclosed single-quote — missing closing '''`) replace what the
parser's raw failures used to be.

### the self-referential inst space

The inst namespace references itself — an inst whose tid is
`?rng=#{*}&dom=#{?}` is an inst containing itself. A deep read of the whole
namespace (`!*/m`, `*/m.as(rec::T)`) walks that graph, and four guards stand
between that walk and a hung machine:

1. the **frame cap** (64) — the rendered trace cannot grow;
2. the **clone gauge** (128, in objClone) — the deep read fails with
   `clone depth limit exceeded` instead of a stack overflow;
3. the **work budget** — a walk that spins flat, within the depth cap, is
   caught by the per-expression frame-operation count (`-Dmetatron.execution.workBudget` to raise it for a legitimately
   big read);
4. the **×N collapse** in the rendered trace — the repeated frames render as
   `… (×63 more — same frame repeated: …)`, so the loop reads as a loop.

A bounded subpath (`!*/m/math/cat`) or a named inst stays well-formed; the
whole namespace does not, and the failures above say exactly that.

The texts are produced at `MTronException` (funnel, translator),
`ExecutionStack` (cap, budget, pop guard, render), `mParser` (designed parse
text), and `objClone` (the gauge) — a new throw site belongs to this grammar.

## see also

* [mtron type system](type-system-mtron.md) — vid/tid, coefficients, `.as(type::T)`.
* [mtron language reference](m-instset-mtron.md) — `>>`, the `?`-family filters, select (`==`), split (`-<`),
  `->` write.
* [web instruction set](web-instset-mtron.md) — the route tables an `fsspace` mount hangs behind.
* [tble instruction set](tble-instset-mtron.md) — the same space protocol, on a database.