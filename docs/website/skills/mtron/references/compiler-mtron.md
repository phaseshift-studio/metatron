---
name: compiler
description: |
  The mtron reference for the machine's compiler at `~::compiler`. Inspect and configure its process and
  structure stages, compare candidates with the decider, and read the analyzer's measurements.
---

# the compiler

A machine holds its compiler at `~::compiler`. Apply it to a program's source to obtain `code::T`.
The process compiler rewrites the program and resolves its instructions. A rewrite that needs to know
where a read will run can ask the structure compiler to arrange the read, then ask the decider to
choose among the programs that can perform it.

```text
~::compiler
├── process     parser → rewriter → resolver → typer
├── structure   partitioner → assigner → referencer → validator
├── decider     decision report → decision with selection
└── analyzer    measurements from the compiler
```

## configure a machine's compiler

A `compiler::T` is a record. Each slot under `process` or `structure` holds the component the
schedule invokes. Write to the slot to replace a stage, or write to a field on the component to
change one setting. A pushed machine starts with a copy of its parent's compiler.

Here the child frame changes `process/rewriter/max` from its default of one to three. The fixpoint
rewriter counts a stable pass when the pass leaves the code's instructions as they were. A changed
pass leaves the remaining count alone.

```mtron
mtron> push(~::compiler_example::)
mtron> ~::compiler/process/rewriter/max -> 3
==>3
mtron> *~::compiler/process/rewriter/max
==>3
mtron> pop()
```
## process — from source to code

For source text, the first edge is `str::T` to `code::T`. The parser reads an obj, and the process
compiler hands it to the rewriter as code. A lone instruction becomes one-instruction code. A
literal starts a program with that value. Reading a program runs none of it: its value literals are
constructed by the instructions that take them ([construction](#construction--a-literal-is-constructed-by-the-instruction-that-takes-it)).
An already parsed, non-string obj enters through the same stage and skips the text parse. Every
subsequent edge carries `code::T`.

$$
\begin{array}{ccccccccc}
 & \scriptstyle\mathtt{instset{>}{>}sugar}
 & & \scriptstyle\mathtt{instset{>}{>}rewrite}
 & & \scriptstyle\mathtt{instset{>}{>}inst}
 & & \scriptstyle\mathtt{instset{>}{>}type} & \\
 & \downarrow & & \downarrow & & \downarrow & & \downarrow & \\
\mathtt{str} & \xrightarrow{\mathrm{parser}}
 & \mathtt{code} & \xrightarrow{\mathrm{rewriter}}
 & \mathtt{code} & \xrightarrow{\mathrm{resolver}}
 & \mathtt{code} & \xrightarrow{\mathrm{typer}} & \mathtt{code}
\end{array}
$$

Above each arrow is the part of the machine's instruction set that supplies the stage's vocabulary.
The slots below belong to the compiler in the current frame.

| Slot under `~::compiler/process` | Default | What it uses and what you can change |
| --- | --- | --- |
| `parser` | `mtron_parser::T` | Reads mtron syntax using the declared `sugar`. Replace the parser to read another syntax into the same code pipeline. |
| `rewriter` | `fixpoint_rewriter::T` | Applies the visible `rewrite` rules in their declared order. Set `max` for the number of stable passes. |
| `resolver` | `scoring_resolver::T` | For each instruction, the `selector` ranks matching `inst` declarations. The `binder` tries them in order against the incoming domain and arguments. The resolved range supplies the type for the next instruction. On a stream of several types (`{1,'a'}`), a call taken an obj at a time binds at the lcd of the stream's types only where every type resolves it to the same instruction; otherwise it waits for run time, where each obj takes its own. |
| `typer` | `typer::T` | The default stage passes resolved code through. Its `check` record controls where evaluation enforces the declared types (`code_resolve`, `inst_dom`, `inst_rng`, `type_pred`, `obj_write`). Its `unfold` record bounds the copies a uri, lst or rec span unfolds into, and the copies of a str the str sum lays end to end. It returns the type at an address from the address's `?typeq`, which the selector types a read by where one type is declared at the address itself, or at a graph label's address by its elements' type, and its `analyzer` counts those asks (`type/known`, `type/unknown`). |
| `cache` | an empty rec | The codes it compiled from text, each program's text to its code, the oldest of 1024 dropped first, read as `[code=>[<text>=><code>], inst=>[<name>=><insts>], version=>[instset=>..,mem=>..,net=>..,compiler=>..]]`: the codes, the instructions its memo read for each name a compile resolved, and the versions of the components the codes hold under. A text compiled again returns the code it compiled to while the machine compiles as it did: the same machine, stages, check points and types, and the same version of its instruction set, memory, network and compiler (`*~::compiler.version()`), which a declaration, a name bound or unbound, a mount, a write under `::mem` or `::compiler`, a check point set, a prefix written, a listener or a named peer joining or leaving, or a `?typeq` declaration moves. A pushed machine's instruction set, memory and prefix names move with its parent's, never the other way, so such a change in a frame leaves its parent's codes kept. Its types are one cache with every level's, so a write where a type is resolved, at any level, takes back the codes of every level that resolved it. Its compiler is its own, a copy of its parent's at the push. A pushed machine starts with its parent's codes and memo, all but the codes typed where its parent stands (`~`). A compile that touched state outside its text is never kept: one that read data (a read typed by reading it, a variable, a peer, a rewrite guard asking its store for a label, a table or a collection), wrote, or ran a type's constructor; nor is a reply read or a sum. A run is handed the kept code itself, so a code that holds a value an edit could change (a rec, a lst, a rel or a bag literal, or a code it hands on, `|code`) is never kept: `x -> [a=>1]` then `x/a -> 9` edits the rec the write stored. Nor is a code with a literal not yet constructed (`nat::2`, `5@x`), which its run constructs. The compiler's `analyzer` counts `process/cache/hit` and `process/cache/kept`. |
| `data` | true | Whether a compile may read data. Set to `false` (`::compiler/process/data -> false`, or `-c --no-data` for one compile), a compile's reads of data answer nothing: no rewrite plans against data (a graph's labels, a table space's tables, a document store's collections, a peer's answer) and nothing is typed by reading a value, so the program is planned when it runs, where it is compiled again. A read an instruction set or a declared type answers is no data, and is made as ever. `-c` says when a compile read data: a written program outlives the data it was planned on. |

### construction — a literal is constructed by the instruction that takes it

Reading a program runs none of it. A value literal with a type other than a base type, or with a
`@vid` (`nat::5`, `[a=>1]@x`, `memspace::[pattern=>a/#]@x`), is read as written, and its tid is
marked `?proto`: its type's constructor has not run, its type's predicate has not judged it, and
nothing is written at its vid. A rec, lst or rel is marked by its own type or vid in the same way,
never because a literal inside it is. The mark is no part of the tid. Equality, hashing and matching
never see it, and it is never written, so `nat::5` prints as `nat::5` before and after its
construction. The key `proto` is reserved on every uri, so a web address's own `?proto=…` is
neither written nor compared.

- **An instruction constructs the literals it takes.** Right before an instruction applies, it
  searches its arguments for marked literals, an argument itself or one inside a rec, lst, rel or
  bag argument at any depth, and constructs each. It never looks into a code, whose own
  instructions construct theirs when they apply. Once its arguments are found constructed, the
  instruction records it, and its later applies do not search them again. `{1,2,3}.plus(nat::5)`
  constructs `nat::5` once, not once per obj, and `1.move(//0)..memspace::[pattern=>a/#]@x`
  constructs the space on `//0` alone, where the instruction that takes it runs.
- **Construction does what reading did.** A literal's parts are constructed first, inside out:
  `fsspace::[q=>[mimeq::[=>]]]@x` hands its constructor a constructed `mimeq`. Then an int, a bool or
  a rec runs its type's constructor; a str, real, uri, bytes, lst or rel runs none, as none ever did
  when it was read. The predicate judges the result, and it is written at the vid.
- **The literal itself, or a new obj in the instruction's arguments.** When no constructor ran and
  nothing inside the literal was replaced, construction returns the literal itself: it is judged
  and written first, then its mark is removed, and everything that refers to it sees it
  constructed, a program compiled again too. Otherwise construction returns another obj (a space, a
  client, a value a constructor computes, or a rec with a constructed space inside), and that obj
  replaces the literal in the instruction's arguments. Another instruction with the same literal as
  an argument constructs its own, and so does each compile of a code: a code that `map` applies is
  compiled for each obj, so in `{1,2,3}.map(plus(1).mult(c::5))` a type `c` with a constructor
  constructs three times, while a type with none constructs its literal in place, once.
- **Concurrency.** An instruction searches and replaces its arguments under its own lock, and a
  literal constructed in place is constructed under its own, its mark removed only after it is
  judged and written. Threads that apply one instruction at once construct each of its literals
  once, and a thread that finds a literal unmarked finds it constructed.
- **A block constructs its argument.** `|` keeps its argument from being applied, not from being
  constructed: `|memspace::[pattern=>a/#]@x` returns the mounted space.
- **A statement applied by itself constructs its literals.** A statement with no instruction around
  it, in a boot file, a piped `-p` expression, a redirected console line or a docs example,
  constructs its literals at any depth as an instruction does: `memspace::[pattern=>a/#]@x` in a
  boot file mounts the space when the statement runs.
- **What is not constructed:**
  - a literal in a code that a block returns: `|plus(nat::5)` constructs nothing until the code runs;
  - a literal of an instruction that no obj flows to: `1.is(false).plus(nat::5)` never applies `plus`.
- **A span inside a lst is laid as it is read,** so `[nat::5{3}]` is three literals, and each one is
  constructed by itself, while `[[nat::5]{3}]` repeats one literal, constructed once.
- **A refused construction is the instruction's fail,** which a `catch()` after it takes, and its
  message gives the location of the literal in the source, a boot statement's in its file:

  ```
  error at line 3, col 12: 2 is not a time::T[…]@day
  	while constructing: day::2
  ```

- **A type literal is constructed as it is read.** `int::T[?>0]@nat` declares `nat` when it is
  read, and in a pattern the same text binds a variable.
- **A value read constructs as it reads.** A value that arrives as text (a file, an HTTP body, a
  page, a test file, piped stdin) is read with every literal constructed. A reply a client reads is
  not constructed here: it keeps what the machine that sent it constructed.

## structure — from a logical read to its placed parts

The structure compiler takes one logical read URI. For an addressed sum, the rewrite gets it from
`from(<address>)`. Follow the horizontal arrows to see which stage produces each record. The call
frame, prefixes and storage route above the arrows supply information about that URI.

$$
\begin{array}{ccccccccc}
 & \scriptstyle\text{call frame, prefixes}
 & & \scriptstyle\mathtt{space{>}{>}route}
 & & & & \\
 & \downarrow & & \downarrow & & & & \\
\mathtt{uri} & \xrightarrow{\mathrm{partitioner}}
 & \underbrace{\mathtt{rec}}_{\text{partition}} & \xrightarrow{\mathrm{assigner}}
 & \underbrace{\mathtt{rec}}_{\text{placement}} & \xrightarrow{\mathrm{referencer}}
 & \underbrace{\mathtt{rec}}_{\text{arrangement}} & \xrightarrow{\mathrm{validator}} & \mathtt{bool}
\end{array}
$$

| Slot under `~::compiler/structure` | Default | Input and result of `apply` |
| --- | --- | --- |
| `partitioner` | `address_partitioner::T` | **Read URI → partition record.** Resolves a relative, scheme-free argument name when its call-frame binding is a single literal auto-reference. Aligns scheme or host prefixes and returns the URI terms in read order in `parts` (a `/m/mach/struct/partition` list). A tagged projection stays together. |
| `assigner` | `route_assigner::T` | **Partition → placement record.** Invokes its configured `placer` on each term in `parts`, in order. An explicitly hosted term names its place. For a term needing placement, the serving space supplies its route. The output's `parts` is a `/m/mach/struct/placement` list of `place => target` URI relations. |
| `referencer` | `address_referencer::T` | **Placement → arrangement record.** The default keeps the placed `parts` together. For a literal named arm it also records its tagged `source` URI, its `place` and the unevaluated owner-local `from` reference in `references`. The `from` operation derives the read address at that owner. |
| `validator` | `address_validator::T` | **Arrangement → boolean.** Checks that `parts` is a list of URI-to-URI relations. On `true` the *structure compiler* returns the arrangement produced by the referencer. On `false` it raises an invalid read arrangement error. |

Other structure operations use the same components. `owners` groups the owner-local read URIs by
place. On the assigner, `placer` places one term, and `placement` and `same_placement` describe
and compare routes. The referencer exposes `from` and `to` for read and write references.
For a write, `lower` takes a value and an optional destination. It uses the partitioner's
`projection` to derive a key, the assigner's `router` to choose a target, and the referencer's
`rewrite` to emit the write program in the result's `code` field. For a scan comparison, the
validator's `sample` checks that the proposed layout preserves the supplied logical reads.

## decider — from candidates to a selection

The operation requesting a decision builds a `decision::T` report. It names the `reads`, the
`workload`, the `objective` to minimize and the `candidates` it can offer. An active report also
collects observations as compiler stages finish. The decider receives the report and returns a
decision record. Read its `selection/choice` to find the winning key in `candidates` and its
`selection/reason` to see why it won.

$$
\begin{array}{rcl}
& \displaystyle\underbrace{
  \underset{\substack{\text{source}\\\text{parsed obj}}}{\mathrm{parser}}
  \longrightarrow
  \underset{\substack{\text{rule, changed?}\\\text{inst counts, time}}}{\mathrm{rewriter}}
  \longrightarrow
  \underset{\substack{\text{code before/after}\\\text{inst counts}}}{\mathrm{resolver}}
  \longrightarrow
  \underset{\substack{\text{code in/out}\\\text{inst counts}}}{\mathrm{typer}}
}_{\text{process observations}} & \\
& \downarrow & \\
\left.\substack{
  \text{scan: reference, reads, layouts}\\
  \text{sum: read, placement, fold law}\\
  \text{dot: row and column reports}
}\right\}\,\mathrm{candidates} &
\xrightarrow{\qquad\quad\phantom{\mathrm{decider}}\quad\qquad}\boxed{\mathrm{report}}
\xrightarrow{\qquad\quad\mathrm{decider}\quad\qquad} &
\mathrm{selection}\,
\left\{\substack{
  \text{all: }\mathtt{choice},\,\mathtt{reason}\\
  \text{scan: }\mathtt{partition},\,\mathtt{references}\\
  \text{sum, dot: }\mathtt{mode},\,\mathtt{code},\,\mathtt{cost}\\
  \text{sum: }\mathtt{lanes},\,\mathtt{remote\_lanes}\\
  \text{dot: }\mathtt{place},\,\mathtt{references},\,\mathtt{partition}
}\right.\\
& \uparrow & \\
& \displaystyle\overbrace{
  \overset{\substack{\text{read terms, refs}\\\text{part count}}}{\mathrm{partitioner}}
  \longrightarrow
  \overset{\substack{\text{owners, targets}\\\text{owner count}}}{\mathrm{assigner}}
  \longrightarrow
  \overset{\substack{\text{arrangement}\\\text{owner/location refs}}}{\mathrm{referencer}}
  \longrightarrow
  \overset{\substack{\text{arrangement}\\\text{true or false}}}{\mathrm{validator}}
}^{\text{structure observations}} &
\end{array}
$$

### reading a stage observation

Each entry in `observations` names the `branch`, `stage`, `source`, `result` and `data`.
The list preserves completion order, including repeat visits. For the latest result for a
particular stage and source, look under `process` or `structure` in the same report.

- **Process.** The parser records the source and the obj it read. The rewriter, resolver and typer
  record their input and output code. A call on either side contributes `data/input_insts` or
  `data/output_insts`. Each fixpoint `pass` also records a list of rules with their `in` and `out`
  instruction counts, `changed` flags and `time_ns`.
- **Structure.** During a read arrangement, `source` identifies the logical read throughout.
  `data/in` is the input to this particular stage. The partitioner records the terms, their
  references and `part_count`. The assigner and referencer record the placed parts, the
  `owner` and `location` references, and `owner_count`. The validator's `data/in` is the
  arrangement it checked, and its `result` is the boolean it returned.

### building candidates and reading the choice

Each key in `candidates` names one alternative. Its record holds the program and the evidence
for comparing it. The requesting operation determines which alternatives are admissible.

| Workload | Who builds the candidates, and from what? | How the default decider chooses |
| --- | --- | --- |
| Scan | The structure compiler's `decide` takes a reference record, relative reads and named layouts mapping logical keys to stored subtrees. It builds one program per layout, counts distinct subtree fetches and checks the sampled walks against the reference. | Minimize `cost/per_operation/scan/requests` among layouts with successful fetches and matching walks. If none qualify, the report has no selected layout. |
| Addressed sum | The `law_shard` rewrite offers the original read and sum as `local`. A storage route attesting complete copies can supply a single-owner plan per eligible remote replica. For partitioned data, the placed terms must form a complete cut across reachable owners. Combining partial sums across owners also requires the fold law. | Minimize `cost/latency_ns`, breaking ties by fewer `remote_lanes`. Without a local latency estimate, the default cost comparison keeps `local`. |
| Packed vector dot | The vector instruction set's `decide` takes row and column partition reports. Their references and equal, nonzero item counts supply the local dot plan. If both operands are at the same reachable remote owner and both reports identify the dot operation, it also offers a plan there. | Minimize `cost/transferred_items`. The local plan fetches each remote operand. The owner plan returns one item. |

For a **scan**, `selection` carries `choice`, `reason`, and the winning layout's `partition` and
`references` when supplied. Its executable is in the named candidate's `code`. For **sum** and
**dot**, the decider copies the chosen candidate's fields into `selection`, including `mode`,
`code` and `cost`. A sum carries its `lanes` and `remote_lanes`, plus a `combiner` for multiple
owners. A dot carries its `place`, operand `references` and `partition`.

To change how candidates are compared, set `~::compiler/decider/policy`. The `distributed`
policy chooses the first admissible owner plan for a sum or dot and falls back to local.
Weighted history paths can price complete replicas for a sum. Clearing the policy with `noobj`
restores selection by cost. To supply a different selection instruction, replace
`~::compiler/decider/apply`.

## analyzer — observing the compiler

Read `*~::compiler/analyzer/analysis` for measurements accumulated across compilations, or
`*~::compiler/analyzer/format` for their formatted table. For example, `process/rewrite/passes`
counts rewrite passes and `structure/placement/owners` gives the owner count for the latest
arrangement. Set the analyzer's `state` to `inactive` to pause collection or `active` to resume.
To explain one choice, read that decision's `candidates` and `selection`.

## worked example — an addressed sum

When `law_shard` recognizes `from(<address>).sum()`, the decision happens *inside rewriting*.

1. The rewrite offers the original program as `local`. When considering owner plans, it passes
   `<address>` through the structure stages and uses the validated arrangement and the storage
   route to establish which owners can serve the read.
2. It adds the eligible owner plans to `candidates`, along with their lanes and estimated
   costs. The decider sees the observations available at that point. With the default policy,
   even an eligible remote plan needs a lower estimated latency to displace the local plan.
3. The rewrite takes `code` from the candidate named by `selection/choice`. If a custom decider
   returns an unknown choice, it keeps the local program. Rewriting continues, then the resolver
   and typer receive the resulting code.

See the [machine instruction set](mach-instset-mtron.md#compiler) for frame-local compiler settings and
[distributed computing](distributed-computing-mtron.md) for the laws that permit a fold to run at its owners.