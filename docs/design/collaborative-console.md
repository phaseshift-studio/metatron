# Collaborative console — external agents in one live console session

*Status: design proposal, revision 2, 2026-11-29. Not implemented. This revision keeps revision 1's
intent and corrects its model of the runtime: §2 lists what the first draft assumed and what the code
actually does, and everything after §2 is written against the code. Read §2 before §3 — most of the
work is smaller than revision 1 thought, because the hard problem it guessed at is not the hard
problem.*

**Context.** A console is the primary interface for working with metatron: a TUI on the human's
machine, driven by keystrokes, holding an expression funnel, a prompt, panels and a history. The
target here is that an agent in another harness — the DeepSeek Harness, Claude Code, anything that
speaks MCP — can **join that session**: see what the human just ran, run something in the same
session, and read what came back. The motivating failure is small and real: *"paste this into
`mtron_eval` — oh, you need the math instset loaded — hmm, that's not what I got."* Two
conversants, one machine, no shared record of the turns.

metatron also has an agent harness of its own (`*dr`: features, MCP tools, memories, `${code}`
interpolation, `compact()`/`summarize()`). That is a foundation, not the target. The direction here
is the opposite one: agents **outside** metatron, participating in the human's console rather than
reasoning in a metatron-side loop.

---

## 0. The thesis, in one paragraph

The console is already an addressable object whose command palette is already a record of
instructions. What is missing is not a protocol but a **job boundary**: a way to hand an expression
to the console's Executor — the one thing that evaluates, in the console's perspective, one turn at a
time — instead of calling it on whatever thread a caller happens to own. Everything else — the user, the ticket, the
history the agent reads — is two fields on records the runtime already keeps. The feature is switched
on from the palette: one Executor queue, two fields, three instructions, one switch.

---

## 1. What the console is, in the code

Worth stating plainly, because revision 1's diagram implied a session object with its own machine.

- **One console per process.** `Console.LOCAL_INSTANCE` is set in the constructor
  (`Console.java:387`); widgets and palette actions reach the console through it.
- **The console is a value at a vid, and the vid is chosen by the boot.** `console::[=>]@/usr/ui/console`
  (`boot/boot.mtron:54`), `/usr/avatar/console` (`boot/spaces.boot.mtron:103`),
  `-<[[=>]@/sys/console.as(console::T)]` (`boot/dsh.boot.mtron:159`). The write at a vid with the type
  `console::T` runs the type constructor, which builds the live `Console` and starts its REPL on a
  virtual thread (`uiInstSet.java:128-137`). There is no per-console machine.
- **The funnel is `Console.execute(String)`** (`Console.java:1584`), which is one line: it delegates
  to `Executor.execute` (`Executor.java:75`). That method parses, splits at `end()` boundaries,
  compiles, and runs each segment through the machine's processor.
- **The console's perspective is thread-local, and it moves.** Each prompt line compiles in
  `Machine.current()` (`Executor.java:120`), and after the job the REPL thread *adopts* wherever the
  work landed (`Executor.java:153-154`). `move` in a console therefore persists across lines. This
  one fact is why the perspective must be owned by whoever evaluates, and why that is the Executor (§6).
- **The palette is populated by the console's constructor, and is the console's command namespace.**
  Items are `Inst` values stored under the console's `menu` key and dispatched by
  `this.at("menu/" + cmdName).apply(...)` (`Console.java:1865-1866`); `CommandPalette` fills them and
  binds each as a jline widget (`CommandPalette.java:87-92,997-1004`). They are the console's own
  constructs — `:reset`, `:help`, `:format` — and giving them URIs was a historical move that also made
  each one addressable: `/usr/marko/console/menu/reset()` runs the `:reset` command, which is fine and
  needs no prohibition. What they are *not* is a place to put a feature's API: a command takes one `str`
  and is shaped by the console, not by mtron (§7.1).
- **`history` is not a record of turns.** It is jline's line history, bound as an `auto_` instruction
  on the rec (`Console.java:464`), answering `[time, entry]` per typed line. It records what was
  typed, not what came back, and includes lines that failed to parse. The expression stack is a plain
  Java field (`Console.java:377`), not addressable.

---

## 2. Errata: what revision 1 got wrong

Recorded rather than silently fixed, because each of these changes a decision.

| revision 1 said | what the code says | evidence |
|---|---|---|
| `mtron_eval` evaluates in "the agent's websocket session", a different machine from the console's, so the console's instsets and spaces are not there | There is one machine. A ws connection evaluates as **the machine whose route it took** (`wsServer.java:471-477`); in every shipped boot that is the root machine, the same one the console lives in, with the same ISA and the same spaces. The motivating "math instset" failure is not a machine split | `boot/boot.mtron:50-54`, `boot/dsh.boot.mtron:46-49,143-160` |
| `ws://booger.local:8555/usr/marko/console` addresses the console from another machine | A dial path is a **route**, not an address; an unregistered one is closed `4004` (`wsServer.java:377-385`). Remote addressing lives *inside* the expression: `from(<//peer/path>)` | `wsServer.java:375-385` |
| `submit`'s body is `console.machine.evaluate(code)` (rev. 1, §7.1) | `Console.machine` is a `Computer`, not a Machine (`Console.java:125`). The existing perspective switch is `Machine.Helper.evalAt` (`Machine.java:938,952`) — but see §6, it is not the right tool here either | `Console.java:125` |
| `LedgerUtil.readMessages`; the ledger is `…/ledger/+` | No such class — its `readMessages` was consolidated into `AbstractMessageFeature` (`:887-906`), and `AGENTS.md` still named it. The append idiom is a write at `…/_?incrq`; `…/+` is a *wildcard read*, not an append address | `QCollection.java:1088-1115`, `AbstractMessageFeature.java:887-906` |
| auto-increment is `?incq` | it is `?incrq`, with `_` as the placeholder | `QCollection.java:1088,1090` |
| the palette's `typer` can drive the prompt | `:typer` sets the type-checker's level (`CommandPalette.java:240`). Prompt driving exists, but as `buffer.write(...)` + `callWidget("accept-line")` — see `moveTo` (`CommandPalette.java:917-927`) | `CommandPalette.java:240,917-927` |
| `state => inst?{0}<=()` | `{0}` is an rng of `noobj`: a signature that returns nothing. And a palette item takes **one** argument, not two | `uiInstSet.java:398` for the shape; `Console.java:1866` for the call |
| the palette is at `…/console/menu/console/command_palette` | the dispatch path is the console's `menu/<name>` | `Console.java:1865` |

Two things revision 1 got **right**, and that this revision keeps:

1. **The frame-binding rule is load-bearing** — not because the machines differ, but because the
   console's perspective moves and a ws frame's does not.
2. **A record of turns is the read model** for every consumer. Revision 1 then designed that record
   itself — a hand-rolled `turn::T` with a status field — and was wrong twice over: one record per
   turn is *not* better than a submission plus a result, because the runtime already keeps exactly
   that pair (a thread and its computers, §8). Reading the runtime's records rather than minting a
   parallel one is what makes this design small.

**Also pre-empted.** A tempting alternative to §6 is "evaluate at the console's frame address". There
is no address to evaluate at: no `mach://` scheme exists in the tree (`main @ ad098269e`, grepped
2026-11-29), and `eval(<uri>)` honors its uri argument only for a **peer** with a host — the declared
body is `lhs.apply(noobj())`, the address ignored locally (`Obj.java:2057-2064`). The landing point
has to be the evaluating loop.

---

## 3. The problem, stated precisely

Three gaps, in order of how much they cost the conversation:

1. **No job boundary.** An external caller can *invoke* a palette instruction, but that runs on the
   caller's thread in the caller's perspective (`Machine.current()` of the invoking thread) — and the
   console's `Executor`, which is the only thing that evaluates a line, is a plain Java object reached
   by a direct call from the readLine loop. So nothing can submit to it from outside, nothing serializes
   two agents against the human's ENTER, and after the human has `move`d the console an agent's work
   runs somewhere else: the original mismatch, surviving in a new API.
2. **No shared record.** The human's expressions and results are not written down anywhere
   addressable, so *"what did you get?"* is a conversational problem instead of a read.
3. **No orientation.** The agent cannot ask which instruction sets are loaded, which machine the
   console stands in, or what the last turn was. `machine_info` comes close but answers about **the
   caller's** perspective — which is exactly the wrong one for the question.

---

## 4. Non-goals

- **Not building a harness.** External harnesses bring their own loop, tools and memory.
- **Not replacing `*dr`.** The resident agent is one more kind of user, not the thing replaced.
- **Not a new transport.** Websocket routes and MCP are enough; the palette is the contract.
- **Not a sandbox for arbitrary code.** Containment is by *role* and by *pushed machines* (§10), not
  by an interpreter.
- **Not multi-console.** There is one console per process. V5 lets a *view* come and go (§12), which
  is not a second console: the session never moves.

---

## 5. What already exists (and is relied on)

| Capability | Where |
|---|---|
| A console is a first-class value at a vid | `boot/boot.mtron:54`, `uiInstSet.java:128-137` |
| Palette entries are addressable instructions (the console's own commands) | `Console.java:1865-1866`, `CommandPalette.java:87-92` |
| `/m/sys/ui` already holds the console and its widget types, each with a constructor | `uiInstSet.java:71-117,200-360` |
| A native `/m/sys/ui` widget lives at an address, and mtron can write its policy there | `CommandPalette.java:730-733` (`<console>/status`) |
| Native widgets are documented, introspectable objs — a type, declared fields, a ctor and `?docq` | `QCollection.docWrap`, `?docq` on `accordion_widget` |
| The palette has no such surface: opaque Java, no type, no docs | `CommandPalette.java` (whole file) |
| Palette commands are jline widgets bound to keys, each also an address | `CommandPalette.java:997-1004`, `Console.java:1865` |
| The funnel: parse → split → compile → process, in `Machine.current()` | `Console.java:1584`, `Executor.java:75-176` |
| The console adopts where the work landed, so `move` persists | `Executor.java:153-154` |
| A type composed onto an instance at runtime (a fiber), so `instance>>field` reads it | `Type.java:301-330`, `FiberedRec`, `TypeTest.java:1991-2030` |
| Output routed to a specific view: panes have a vid, a machine binding and their own result sink | `Console.printResultToPane:1580`, `tmux/Pane.java:135,182-186,243` |
| A cross-thread request/response shape: a record carrying a `CompletableFuture` | `HumanBroker.java:41,51,107-119` |
| The perspective is captured at submit and returned as a landing, race-free | `ThreadExecutor.java:248-263`, `AbstractThread.java:85-98` |
| Evaluation already runs on a `ThreadExecutor` worker, not the caller | `Executor.java:131,141` |
| Buffer injection + `accept-line` from an arbitrary thread | `CommandPalette.java:917-927`, `ScreenView.java:546` |
| A thread record that *is* a job: code, time, state, result, await handle | `machInstSet.java:215-236`, `AbstractThread.java:147-168` |
| A computer record per execution, with `source` back to its thread | `BasicSwarmProcessor.java:51-73` |
| `?subq` subscriptions, generic, local registration, delivered on a virtual thread | `QCollection.java:1122-1190` |
| A durable, queryable event space with `incrq` + `subq`, and MCP tools declared *in mtron* | `boot/dsh.boot.mtron:58-61,83-87` |
| MCP: `eval_mtron`, `list_space`, `machine_info`, `find_inst`, `read/write_memory` | `mcpMetatronBuilder.java:91,165,190,202,244` |
| `push` gives a machine its own memory union, ISA level, network level, processor, compiler | `Machine.java:455-551` |
| A perspective switch with the caller restored | `Machine.java:938,952`, `Network.java:1311` |
| A deployment identity already named `user` | `Tokens.java:374`, `boot/args/user` (`docker.boot.mtron:42-44`) |

Note what is **not** in that table: roles, a queue, a turn record, `state`, `await`, `cancel`,
`promote`. Those are the design. (The `user` *token* exists; putting it on a turn is the design.)

---

## 6. The first push: the Executor owns evaluation

**Decouple the console's `Executor` from the REPL thread.** The `mtron>` thread (where the human is)
submits *jobs*; an agent submits jobs the same way. The Executor takes a job, evaluates it, and puts
the result in space for later retrieval. The human's prompt gets its own result back directly (pushed
from the Executor rather than polled — faster and simpler to start with); an agent fetches the result
when it is done.

This is the first push because it is the change that makes everything else cheap, and because most of
it is already true.

### 6.1 What is already decoupled, and what is not

Evaluation is **already** off the REPL thread. Following one line:

- `Console.execute` (`Console.java:1584`) → `Executor.execute` (`Executor.java:75`), which parses and
  splits at `end()` boundaries (`:81-104`);
- each segment compiles in `Machine.current()` (`:120-123`), `machine.processor().apply(compiled)`
  builds the computer (`:131`), and `mach.applyAsync()` (`:141`) hands it to a `ThreadExecutor`
  worker — the perspective is captured **on the submitting thread** and carried in
  (`ThreadExecutor.java:248-263`), and the worker records where it landed
  (`AbstractThread.receivedPerspective()`, `:85-98`) before completing the future;
- the REPL then blocks: `awaitForeground(mach, future, line)` (`:142`) and `future.get()` (`:147`),
  prints (`:161`), and *adopts the landing* (`:153-154`) so that a `move` persists to the next line.

So four things are still tied to the REPL thread, and those are the work:

| coupled | today | after the push |
|---|---|---|
| **submission** | a direct call from `Console.execute` | a job handed to the Executor's queue |
| **delivery** | a `FutureObj` the *caller* holds and blocks on | the result lands in space; the human's handle is completed by the Executor |
| **printing** | inline, on the caller's thread (`:161`) | the job's **sink** (§6.2) |
| **interrupt** | the console's keys reach the computer it holds (`ForegroundJobs.awaitForeground`, `Console.java:1599-1601`, via `Console.machine`, `:125`) | the console *asks the Executor*; the Executor holds the computer |

### 6.2 The job loop

A job is `[code, user, at]` plus a handle for its result — exactly the shape `HumanBroker` already
uses to ask the human a question (`HumanRead(prompt, CompletableFuture<String>)`,
`HumanBroker.java:41`). One loop takes one job at a time and evaluates it with the machinery above,
minting the **submission thread** for the job and standing in it while the segment computers are built
(§8.3) — which is what gives every computer an attributable `source`.

```
   human readLine ─┐
                   ├─► [jobs] ─► Executor loop ─► evaluate ─► turn record in space
   agent submit ───┘                   │                        │
                                       │                        └─► <thread>/result (+ its computers)
                                       └─► complete the job's handle (the human's view prints it)
```

What falls out, and why this is the right first push:

- **The perspective becomes an Executor field, not a REPL thread-local.** `ThreadExecutor` already
  captures the submitter's `Machine.current()` and returns the landing, so the loop passes the
  perspective in and adopts the result. `state.machine` (§9.1) is then a *read* of that field, and a
  view owns no perspective at all — which is what makes V5 detach/attach possible later.
- **Nothing has to break the prompt.** Revision 2 built a drain inside the readLine loop, complete with
  an `accept-line` nudge and a fairness rule to avoid executing the human's half-typed line. All of
  that **disappears**: an agent's job never needs the terminal, so nobody nudges anybody.
- **Serialization and ordering fall out** of one loop pulling one job.
- **An agent cannot paint the human's screen**, because printing is the job's sink (§6.2a), not
  something the evaluating thread does.

#### 6.2a Output is a pane, and a pane has an address

The console already routes output per view: `printResult` appends to the **active pane** in split mode,
otherwise to the transcript (`Console.java:1452-1464`), and there is already a targeted form —
`printResultToPane(Pane, Obj)` (`:1580`). A `Pane` is not a pass-through: it has a `vid()`
(`tmux/Pane.java:135`), a `machine(Computer)` binding (`:182-186`), and its own `appendResult` (`:243`).

So the sink is not something to invent, and it is not "nothing":

- the **human's** job prints where it prints today — the active pane or the transcript;
- an **agent's** job prints to **its own pane**, opened on demand and addressed by its vid. The human
  watches it or ignores it; the mtron> transcript stays exactly what the human typed.
- if nobody opened a pane for it, the result is still in the record (§8). The pane is a *view* of the
  work, never the work.

That is the same shape as the floating `messages` panel in the console today — a pane of system log
events, opened and closed at will over the transcript. An agent's pane is one more of those, and a later
`ui:*_widget` panel (§7.1) can present the same content with more structure. It also disposes of the
"grey gutter line" idea from the earlier drafts: a pane can be scrolled, followed, and closed, which a
gutter cannot.

### 6.3 "Landing" means a machine, not an output

The word is doing too much work, so: **the landing is the machine a job ended in.** `move` changes the
frame of reference; `AbstractThread.receivedPerspective()` reports where the work stopped
(`AbstractThread.java:85-98`); today the REPL adopts it (`Executor.java:153-154`) so that a `move`
persists to the next line. Nothing about it concerns printing — printing is the pane (§6.2a).

**And it does not propagate by itself**, which is the part worth being exact about, because it makes the
policy a one-line choice rather than a property:

- `ThreadExecutor` captures the *submitter's* `Machine.current()` and sets it on the worker, so every job
  **starts** where the loop stands — the loop is the root of that job's frame tree;
- the computer's own `move` changes only **its** thread-local (the worker's), never the loop's;
- before the future completes, the worker records `receivedPerspective = Machine.current()`
  (`AbstractThread.complete`, `:107-110`), so a caller that reads the future can never miss it;
- the loop then chooses: copying it (`Machine.current(worker.receivedPerspective())`) is what makes the
  move persist. The timed-cut path makes the same choice by hand for its inner run
  (`machInstSet.java:1197-1198`), which is why `move ?timeout=n` still lands.

So "the agent's submission is in the same machine as the human's" is not a fact of the architecture — it
is the `if` on that copy. Adopt it for everyone, or snapshot before an agent's job and restore after.

So the question is only this: **when an agent's job moves the console, does the human's next prompt
follow it into that machine?**

- **adopt everyone's landing** — one session, one frame: whoever moved the session, moved it, and the
  human's next line runs there. `state.machine` makes the drift visible, and the human can always `move`
  back. Coherent with "one shared session", and it lets an agent set up a working machine and use it
  across several submissions without re-establishing it.
- **adopt the human's, bracket an agent's** — an agent's job starts where the human is and leaves it as
  it found it; the machine it *ran* in is recorded on the turn, so the human can see where it went and
  follow deliberately. Safer against surprise, worse for an agent that wants to build something and keep
  working in it.

Both are defensible and the difference is invisible until an agent actually moves, which is why this is
still open (§14.1) rather than decided. It is also the one thing a **pane** cannot fix: a pane can show a
machine, but the loop's perspective is a single field, not one per view.

### 6.4 Interrupt is the existing thread kill; only the keys are new work

The interrupt act already exists and is documented for exactly this job — `mach:inst/stop`
(`machInstSet.java:1082-1099`):

> *"halt a thread for good. The thread's `state` becomes `stop`, its carrier is interrupted and any
> waiter is woken … The rec stays where it was, so `result` and `runtime` remain readable from the
> address that held it."*

and its `dom` is `MACH_THREAD_TID` — *"the thread rec to halt: the lhs is the thread itself, never a
value it carries"*. Since **a computer is a thread** (`BasicSwarmComputer extends VirtualThread`,
§8.3), that one instruction interrupts a submission or a segment of it:

```
*</sys/thread/7c1d9f3a>.stop()          # interrupt the submission
*<~/processor/computer/131>.stop()      # ... or one segment of it
*</sys/thread/7c1d9f3a>.pause()         # hold it at the next cycle boundary
```

Two consequences worth stating:

- **No `collab_interrupt` instruction is needed.** The ticket is the thread's vid, so the ticket *is*
  the kill handle — an agent interrupts through the ordinary address space, like anything else.
- **A waiter is woken**, so a `rhs` await returns rather than hanging when the job is stopped. That is
  the difference between an interrupt and a lost thread.
- **An expression can stop itself**, because the running computer is in the index like any other
  (Marko, 2026-11-29):

  ```
  mtron> */processor/computer/+.take(-1).stop()
  ==>swarm_computer::[code=>…take?<=#{*}(-1){<j>}.stop?/m/mach/thread<=/m/mach/thread(){<j>},
                      …, cache=>[barrier=>[,],halted=>noobj], state=>stop]@~/processor/computer/572
  ```

  Which means **a watchdog is an expression, not a feature**: a budget, a timeout or a guard is
  something that reads a running job's `time`, applies its `runtime` (a `<#>::T`, a code — you apply it,
  you do not read a number), and calls `stop` on its rec. Nothing in the console has to provide it, and
  nothing here needs a Java hook.

  One caveat for *this* feature, since everything is in one address space: **deleting a record is not an
  interrupt.** `stop` ends the work and wakes its waiter; a `>>= noobj` at the vid removes the address a
  waiter is waiting on. A submission that ends by deleting itself leaves an agent holding a ticket that
  answers `noobj` for ever, so `stop` is the supported way for a submission to end itself.

The three acts stay distinct (§6.4a).

#### 6.4a The three acts

- **interrupt** — `stop` (§6.4): the job ends, `state => stop`, the record and its `result` stay
  readable. This is "kill a submission before its result is generated".
- **background** (`alt+b`) — take the keyboard back *without* stopping the job, which keeps its own
  thread and its pane. The turn is not over; the prompt is free.
- **cancel** — drop a job that has **not started**, so there is no thread to stop: a queue operation on
  a queued submission, and it must not be conflated with the interrupt of a running one
  (`ForegroundJobs` already offers a cancel after a job has held the console for 10s,
  `CANCEL_OFFER_MS`).

**The index is live**, not a post-mortem: the running computer is in it while it runs, with its `code`
and `result => noobj` until it halts. So an agent's "what has transpired since" query sees a job while
it is still going, and needs no status *field* of its own (§8) — an unfinished result is simply
`noobj`. A stopped job keeps its record with `state => stop`; whether its `halted` holds a value
depends on whether it was interrupted before producing one, so a reader that cares must look at both.

### 6.5 The cost, stated plainly

The *act* is existing (`stop`/`pause`/`resume` on a thread rec, §6.4). What is wired to the keyboard
is not: `ctrl-c`, `alt+b` and the cancel offer all go through `ForegroundJobs.awaitForeground`
(`Console.java:1599-1601`), which reaches the computer through `Console.machine` (`:125`) — the field
the push removes. So the work is not bigger machinery, it is *plumbing*: the console must ask the
Executor for the current job's thread rec and apply `stop`/`pause`/`resume` to it, and the keystroke
classification has to stay where it is.

That is still the most-trodden path in the console — every keypress line goes through it — so it is the
part to test hardest, and the pty console harness is the instrument
(`bin/metatron-docker build console --steps …`, `docs/agents/console-harness.md`).

---

## 7. Architecture

```
   human (console TUI) ──readLine──┐
                                   │        external harness
                                   │        (DSH, Claude Code, …)
                                   │              │ MCP / raw mtron_eval
                                   ▼              ▼
   one process:                              collab_submit(code, user)
     [ jobs ] ──► console EXECUTOR loop ──► parse ─► compile ─► processor
                        │   (owns the perspective)         │
                        │                                  ▼
                        │                  a mach:thread ──► /sys/thread/<id>
                        │                                  │
                        └──► complete the job's handle ─────┘
                                    │
                                    ▼
                          the job's SINK: the console screen (human) | nothing (agent)
```

Four moving parts, and only the job loop is new machinery:

1. **The feature** — a native `ui:collab_widget` at `<console>/collab`, typed and documented like
   every other ui widget, whose `enabled` field gates submission. `:collab on|off` is the human's
   handle on it — a palette command, a different kind of widget (§7.1).
2. **The job loop** — the console's `Executor`, decoupled from the REPL thread, owning the
   perspective, one job at a time, gated by the switch (§6).
3. **The record** — no new record: the turn is a `mach:thread`, its segments are the processor's
   computers, and `context` on both is what makes them findable (§8).
4. **The users** — a `user` on every record; roles later (§10).

### 7.1 Two senses of "widget", and where each piece lives

The word is overloaded, and the two libraries are unrelated:

- **A palette widget is a jline `Widget`** — a key-bound callback in the console's reader.
  `CommandPalette.bindKeys` binds one per command (`:997-1004`), and the same command is also
  addressable at `<console>/menu/<name>` (§1). This is the console's mini-DSL: `:reset`, `:help`,
  `:format`.
- **A `/m/sys/ui` widget is a native metatron object** — `ui:accordion_widget`, `ui:progress_widget`,
  `ui:panel_widget`, `ui:network_panel_tool`, … — declared as types in the ui instruction set with
  constructors that build the Java object (`uiInstSet.java:78-112,200-360`), and typically living at an
  address so geometry and policy are data (`<console>/status` for the network panel,
  `CommandPalette.java:730-733`).

They cooperate and nothing more: a palette command may build a native widget and float it.

**The native kind is the documented kind, and that decides the shape of this feature.** A native widget
is a first-class obj with a declared API and docs served by `?docq`:

```
mtron> *accordion_widget?docq
==>docs::[obj=>widget::T[?[{?}title=>str::T,{?}body=>str{*}::T]][ctor?accordion_widget<=(#{*}::T){<j>}]@/m/sys/ui/widget/accordion_widget,
          dom=>'maybe an obj',
          rng=>'an accordion obj',
          args=>[{?}title=>'the title of the accordion', {?}body=>'the body content of the accordion'],
          desc=>'an expandable/collapsible accordion widget']
```

Nothing like that exists for `CommandPalette`: it is opaque Java, with no type, no declared fields and
no `?docq`. Which matters here more than anywhere, because the entire point of this feature is that an
**external agent** can find the session and use it. An undocumented command is invisible; a typed,
documented widget is discoverable through `?docq` and `find_inst`. So the feature's body is the
documented kind, and the palette command is only the human's handle on it.

| piece | kind | where |
|---|---|---|
| the feature itself: `enabled`, `lastTurn`, and its docs | **native widget** `ui:collab_widget` | `/m/sys/ui/widget/collab_widget`, declared in `uiInstSet` beside `accordion_widget` |
| the live instance | that widget, at an address | `<console>/collab` |
| `:collab on` / `:collab off` | **palette command** (a jline widget) | `CommandPalette`, populated by the console's constructor |
| `collab_submit`, `collab_read`, `collab_state` | **mtron instructions**, each `docWrap`'d | `/m/sys/ui/inst/…` (`uiInstSet.java:397-412` is where `display`/`nano`/`less` live) |
| where an agent's output goes | a **pane** — no new type; panes already have a vid and a result sink | `printResultToPane` (`Console.java:1580`), `tmux/Pane.java:135,243` |

A widget's fields are declared in its tid refinement, which is what `?docq` renders, so the widget's
API is written down where an agent will look for it:

```
widget::T[?[{?}enabled=>bool::T, {?}lastTurn=>int::T]][ctor?collab_widget<=(#{*}::T){<j>}]
```

**V1's widget may draw nothing at all.** A type, a constructor and a `docWrap` are cheap, and they are
the part an agent can discover; the visible half — a gutter, a panel — is V2 and rides on the same
type. Skipping the drawing is a scope cut; skipping the *type* would cut the API's documentation, which
is the one thing this feature cannot do without.

The switch is data, so mtron can throw it as well as the human can type it:

```
@<console>/collab >>= [enabled=>true]       # arm it (what :collab on does)
```

"When the feature is on it exposes its instructions" is a **gate**, not a registration: the instructions
are part of the ui ISA, and `enabled` decides whether they do anything (`collab_submit` answers "collab
is off" while it is off). That is the idiom the panel already uses for its own policy, and it is
simpler than pushing and popping an ISA level. There is also no security argument for unregistering
them — this document has no security model to enforce (§10).

Instruction names take a `collab_` prefix because multi-word instructions spell it that way
(`pure_from`, `auto_from`, `explain_analysis`), and because `submit`, `read` and `state` are too general
for a namespace shared with the console and every native widget.

## 8. A turn is a thread; the index is the ledger

The runtime already maintains the pair this feature needs, so the design does not define one. Two
records, one per layer:

- **`mach:thread`** (`machInstSet.java:215-236`) — the *submit*. Its declaration is the anchor for
  everything below, so it is worth having verbatim:

  ```
  */m/mach/thread
  ==>rec::T[?[code=><#>::T,            {?}source=>uri::T,
              {?}runtime=><#>::T,      {?}yield=>/m/mach/thread::T,
              {?}loop=>real::T@/m/math/time,  {?}timeout=>real::T@/m/math/time,
              {?}state=>union(stop,run,pause),  {?}result=><#{*}>::T]]@/m/mach/thread
  ```

  Read off that: `state` is the three states (`stop|run|pause`); `result` is **any multiplicity** of
  any objs, not one value; `runtime` is a **code** you apply for the running time, not a number;
  `yield` is a thread's **children**; `loop`/`timeout` are times; `source` is a uri. And the record adds
  `rhs => !λawait()` — a lazy handle that blocks on the future with the thread's own `timeout`
  (`AbstractThread.java:162-168`). Minted at `~/sys/thread/<id>` (`:147`).
- **the processor's `computer`** — the *execution*, one per segment: `code`, `barrier`, `source =>
  !*/sys/thread/<id>` (the thread that spawned it), `result` (the halt), `on_halt`, `cache`, indexed at
  `<machine>/processor/computer/<n>` (`BasicSwarmProcessor.java:51-73`).

So the ticket is a thread's vid, the handle is its `rhs`, the lifecycle is its `state`, and per-segment
detail is its computers. Nothing new is stored.

### 8.1 Two keys, and optionally a type

What the runtime cannot tell you is *why* a computation happened. Three distinct questions, three
fields:

| question | field | today |
|---|---|---|
| what spawned this? | `source` | **exists** — the parent thread's vid, already a lazy auto pointer (`auto_from_(parent.vid())`, `AbstractThread.java:153`), so reading it is a deref, not a copy |
| who asked for this? | `user` | **missing** |
| what does this work belong to? | `context` | **missing** |

**The mechanism is a write, not a type.** Open world means a record may carry anything and a predicate
asks only for what it needs (Marko, 2026-11-29), so the two fields are simply added to the record that
should carry them — demonstrated on a *running* computer:

```
mtron> */processor/computer/+.take(-2).at(vid()) >>= +[context=>'example', user=>'marko']
==>swarm_computer::[…, context=>'example', user=>'marko']@/processor/computer/650
```

and they stay there for later reads (`*/processor/computer/+.take(-2)` still shows them).

**`>>=` is sugar for `update`, and the leading `+` is the record algebra's sum**, which is worth being
exact about, because it is not an overwrite (Marko, 2026-11-29):

```
mtron> [a=>b]+[a=>c]+[b=>d]
==>[a=>{b,c},b=>d]
```

Keys the record did not have are **gained**; a key it *did* have is **summed**, so a second stamp of
`user` answers `{old,new}` rather than replacing it. Two consequences:

- the stamp is a **fresh-record** operation, and that is how the design uses it — a minted thread has
  neither key, so the sum is simply the value. A retry or a correction must be an at-write, never
  another `+`;
- anything reading `user` or `context` should expect **one or many** and stream it, the way the rest of
  the system does (`.stream()` covers both without a shape check). One value is the normal case, not a
  guarantee.

No declaration has to know, no schema is extended, and `?[context=>_]` reads it directly. One turn, one
write.

The `code` in that record is not a symptom of self-modification: it is the submitted expression, which
happened to be an update, desugared. Since `.take(-2)` selected the computers nearest to now — including
the one evaluating the update — the expression labelled **its own evaluator**. Faithful, not corrupt.

**The type is the optional half.** Declaring `submission::T[?[user=>?str::T, context=>?uri::T]]` and
composing it as a **fibre** — `virtual[submission]::[…, submission=>[user=…, context=…]@xyz]` — buys
three things, none of them required for V1:

- the aspect gets a **declaration**: documented by `?docq`, listed by `find_inst`, checkable — which is
  what an outside agent discovering the API reads (§9.3);
- `xyz>>user` reads flat instead of `xyz>>submission>>user`, so a query needs no digging;
- a thread wearing it is acceptable where a `submission::T` is expected, because a fibered rec is
  acceptable wherever one of its fibres is (`Type.Helper.testFibration` / `refinesPolys`,
  `Type.java:781-805`; proven by the `person[ninja]`-is-a-`ninja` rows in `TypeTest.java:1991-2030`).

So the build order is **keys first** — V1 needs nothing else — and the declared aspect when
discoverability matters. That keeps V1's scope honest: two keys on a thread, not a type-system change.

### 8.2 Stamp once per turn, and decide who else carries it

The stamp is one write per turn, on the **submission thread**: `>>= +[user=>…, context=>…]` (§8.1). What
is left to decide is how the turn's **computers** come by it, and there are two ways, both cheap:

- **carry it** — the loop writes the same two keys onto each computer as it is minted (the update above,
  applied to a computer, is exactly the demonstrated idiom). Then `?[context=>…]` filters computers
  **directly**, which is the query an agent actually runs.
- **hop once** — leave them on the submission thread and let each row deref `source`, which is one hop
  because a computer's `source` *is* its submission thread (§8.3).

Carrying is one write per computer; hopping is one deref per row. At ring scale both are nothing, so
pick the one that makes the query read as written — and note the hop is the fallback regardless, because
records exist that predate the stamp and structures exist where it could not be applied:

```
*/sys/thread/1.repeat(code=>>>source, until=>has(context)) >>context
```

**The walk fails closed**, which is the property that makes it safe: `repeat` answers the *last
application*, so a chain that runs out without matching answers **nothing**, not the last thing it saw
(Marko, 2026-11-29):

```
mtron> [a=>[b=>[c=>6]]].repeat(code=>>>, emit=>true)
==>[a=>[b=>[c=>6]]]      # emit shows each step — the trace to debug a walk with
==>[b=>[c=>6]]
==>[c=>6]
==>6
mtron> [a=>[b=>[c=>6]]].repeat(code=>>>)
mtron>                   # nothing: the walk ran to its end, so the answer is noobj
```

So an unattributable record reads `noobj` rather than inheriting a wrong `user` or `context`, and a
`?[context=>…]` filter drops it instead of matching it to something else. No sentinel to invent, and no
way for the walk to spin: it stops where `>>>` stops.

### 8.3 The chain is one hop anyway

Not a hope — a consequence of two facts already in the code:

- **A computer *is* a thread.** `BasicSwarmComputer extends VirtualThread implements Computer`, and
  `Computer extends mThread` (`BasicSwarmComputer.java:78`, `Computer.java:34`). So the row a query
  filters and the thread that submitted it are the same kind of thing.
- **`source` is filled from the standing thread.** `AbstractThread` sets `source` from
  `BootLoader.CURRENT_THREAD` at construction (`:151-155`), and `ThreadExecutor` sets `CURRENT_THREAD`
  around every task it runs (`:217-222`).

So if the job loop **mints the submission thread and stands in it** while the processor builds the
segment computers, each computer's `source` *is* the submission thread — by construction, with no field
to write and nothing to propagate. That is the "one hop" claim, satisfied mechanically.

The declared shape also carries the edge the other way: `{?}yield => /m/mach/thread::T` is a thread's
children, so a submission thread knows what it spawned without anyone scanning `source` for it. The
chain is readable from both ends.

Today the chain does not distinguish turns: a human's line runs on the console's **named REPL virtual
thread** (`console repl`, `uiInstSet.java:132-136`), so every computer a human ever ran shares that one
ancestor. Minting a submission thread per job is what turns a shared ancestor into a per-turn one.

Two details worth having in mind: a computer reports `named() == false` on purpose — "A COMPUTER IS NEVER
NAMED: … the processor's history keeps or drops it" (`BasicSwarmComputer.java:358-362`) — so nothing
leaks into the executor's pinned set; and the submission thread itself is minted, so it ages out with
the ring (the chain-breaking case in §14.4).

### 8.4 Retention, and what naming claims

The thread history is `ThreadExecutor.HISTORY = 100` (`ThreadExecutor.java:72`): a FIFO of ended
threads, **every named thread kept for good**, a dropped minted thread deleted with its doc (`:224-228`).
The processor index is likewise `HISTORY = 100`, except that every *running* computer stays
(`BasicSwarmProcessor.java:61-65`).

So the ledger's depth is a ring, which is right for "what has the human just been doing" and wrong for
an audit. Two consequences:

- **Do not name a thread per turn.** A name is a claim that the thread is *important* — something the
  user may want to interact with later, after it has stopped — and the executor never drops a named
  thread for that reason ("the named ones it keeps grow with the consoles and supervised levels that
  name them"). A turn is not that important, so turns are minted and collected; naming each one would
  grow without bound *and* mean something false.
- **Audit is a separate, boot-level concern** (ruling 2): a durable record is a space the boot picks, fed
  from the same field. It must not be the ring.

### 8.5 Attribution is not authority

Without a security model (ruling 5), `user` and `context` are **claims, not credentials**: anything can
write any value on work it spawns. That is fine for attribution and for a human reading their own
session; it is not evidence of who did something. Say it in the docs the agent reads, so nobody builds
on the assumption.

## 9. The instructions

Declared in `uiInstSet`, beside `display`/`nano`/`less` (§7.1), and each `docWrap`'d. They are thin —
the mechanism is the runtime's.

```
collab_submit => inst?thread <= rec{code, user, context}   # → the mach:thread (the ticket)
collab_read   => inst?lst{*} <= rec{since?}                # → computers with this context, in time order
collab_state  => inst?rec         ()                       # → machine, prompt, last
```

**`collab_submit(code, user, context)`** mints the submission thread — a `virtual::T` whose `code` is
the line, stamped `+[user=>…, context=>…]` (§8.1) — adopts the switch (§7.1), and answers it. Its vid *is* the ticket and its `rhs` *is* the handle. A `turn` is just
this thread, viewed through its aspect. It evaluates **nothing**. That is the design, not an omission: it
does not even spawn the job, the Executor's loop does, so that jobs stay serialized (§6).

**`collab_read(since?)`** is the query of §8.1:

```
*/processor/computer/+.?[context=></usr/marko/console>].order(>>time)
```

with `since` a time, not a turn id — a reconnecting agent takes the `time` of the last thing it saw and
asks for what came after. `take(-N)` when a caller wants a window rather than everything.

**Interrupting needs no instruction of this feature at all** — the ticket is the submission thread's
vid, and `stop` on it is the act (§6.4). A `collab_cancel` would cover only the case that has no thread
yet: a submission still queued (§6.4a).

**`collab_state()`** answers the three things the index cannot:

```
state::[ machine  => </.>            # the loop's perspective (§9.1)
         prompt   => typing | running
         last     => 2026-11-29T21:42:11Z ]   # the newest computer's time
```

Everything else an agent wants is already served — `machine_info` for the machine's vid/tid, its
`prefix` table, spaces, peers, analysis; `list_space`; `find_inst` for documentation — with the caveat
that they answer about **the caller's** perspective. `state` bridges exactly that gap.

The human's own turns are stamped by the Executor when it takes a job off the REPL, with
`user => !*boot/args/user` and `context => <this console>`: the console has one deployment identity, and
every turn that did not come from an external caller is that identity's.

### 9.1 Where `machine` comes from

The job loop **owns** the perspective as a field (§6.2), so `state.machine` is a read of it and
`state.prompt` is the loop's own state. A view owns nothing to publish.

Root's vid is `/.` (`BootLoader.java:626`; `*~.vid()` answers `/.`), while a machine minted by
`push(xyz)` reads as `/xyz` (the examples on `PUSH_INST_TID`, `machInstSet.java:101`).

### 9.2 Result size

There is no copied result to truncate: the answer is the thread's `result` and its computers' halts,
read at their addresses. Note the declared type — `{?}result => <#{*}>::T` — so a turn's answer may be
**many** objs, and anything reading it streams rather than expecting one value. A tool that returns text should render the printed form and cap it at 4–8 KB,
handing back the vid for anything larger — but the *record* keeps everything, because it is the
runtime's, not ours.

### 9.3 The docs are part of the interface

This feature exists so an outside agent can find a live session and use it — so how the agent *learns*
the API is a design surface, not an afterthought. It is also why the feature is a native widget and not
a palette command (§7.1): only the native kind answers `?docq`.

Every piece the agent can call gets a doc rec with `dom`, `rng`, `args` and `desc`, reachable two ways:

```
mtron> *collab_widget?docq          [-- the feature: its fields, its ctor, its purpose --]
mtron> *collab_submit?docq          [-- arg names and meanings, in the rec, not in this file --]
```

and the MCP tool `find_inst` lists the instructions with their docs, which is how a harness discovers
them without reading this document. The `context` and `user` fields on thread and computer (§8.1) get
docs the same way, since an agent will read *those* records directly.

## 10. Users, and later roles

**metatron has no security model**: no passwords, no enforcement, no capability checking. That is a
deliberate fact about the project, not a gap this feature closes. The collaborative console is simply
the first feature that needs the *concept* of a user — to say **who did what, when** — and that
distinction is the whole requirement. `user` on a turn is attribution.

So this section is not an authentication design, and V1 does not pretend otherwise: any host that can
reach a served route can invoke any palette instruction, `submit` included. If roles arrive, they are
advisory by construction, and their job is to keep a collaborator from surprising a human — not to
stop a hostile one.

```
user::[ id => <dsh:a17>, harness => dsh | claude-code | api | mtron,
        role => read | propose | drive, grantedBy => marko, at => … ]
```

- **read** — `state`, `read`. The default.
- **propose** — may `submit`; the turn lands `propose` and waits for the human to accept it (a key in
  the TUI) before running. Drafts, and the human presses a key.
- **drive** — may `submit` and be run without acceptance, recorded on every turn it produces.

**Containment by machines.** For an agent that should experiment rather than contribute, `push` gives
it the same ISA in a machine whose variables and spaces do not leak into the human's
(`Machine.java:455-551`). Note there is **no `promote`** — the instruction set is
`push pop move stay cut spawn reply stop pause resume` — so copying a chosen binding back up is new
work, and it should be designed as an explicit act, not a side effect of leaving. This is blast-radius
control, not sandboxing: it keeps an explorer's bindings out of the session, and it is not a
security boundary because there isn't one.

**Audit.** The index is the audit — every computer run under a console's context, by whom, in which
machine, with what result — as far back as the ring keeps it (§8.4). Replay is a read.

---

## 11. Interfaces

**Sufficient today** — the whole of V1 can be proven without a new MCP tool: `eval_mtron` with the
widget's instructions, which are ordinary mtron once they are registered (as revision 1 argued, and it
was right about that):

```
mtron_eval  collab_submit("1+2", <dsh:a17>)
mtron_eval  collab_read([since=>datetime::<//2026.11:29/21/40/00?tz=-0700>])
mtron_eval  */sys/thread/7c1d9f3a/result
mtron_eval  *collab_widget?docq                 # what the feature is, and how to call it
```

**Targeted tools** (ergonomics, not capability): `console_submit`, `console_turn`, `console_read`,
`console_state`, and later `console_attach` / `console_cancel`. What they add over raw eval: JSON
arguments instead of nested expression quoting, result truncation with a handle, long-poll `await`,
and a stable contract when the console's internals move.

**Per-harness integration.** MCP first, because every harness speaks it. `boot/dsh.boot.mtron` is the
existing template: one process serving `/mcp` (query), `/dsh` (write) and, behind `console=>true`, a
TUI console (`:143-160`). Its `write_event`/`write_events` tools are declared **in mtron** (`:83-87`),
which is the shape the widget's instructions want.

**Which process.** A plain TUI boot binds no ports at all (`boot/console.boot.mtron:1,15`); a served
boot gates the console behind a boot arg. So "attach to a live console" presupposes a console that
serves — either the human runs a boot that does (`dsh.boot.mtron`), or, later, the console gains a way
to serve on demand. V1 assumes the former.

---

## 12. Phases

| phase | scope | acceptance |
|---|---|---|
| **V0** — the first push | the Executor job loop (§6), nothing else: `submit` as a job, a result handle, the perspective owned by the loop, a sink per job. The human's `mtron>` path is unchanged from the outside. No record, no ledger, no widget, no users | an agent's job evaluates and its result arrives at its handle while the human's prompt is idle or mid-type; the pty harness shows the human path unchanged (interrupt, `alt+b`, cancel); with the console `move`d into a child machine, the agent's job runs **there** |
| **V1** | the `submission::T` aspect composed on submit (§8.1), `datetime::T` filed on the computer, `ui:collab_widget` (type, fields, `docWrap`, drawing nothing), `:collab`, the three `collab_*` instructions documented, the agent's **pane** for output, the loop's `machine` in `state` | three `eval_mtron` calls: `submit` returns a thread, its `result`/`rhs` resolve, and the `context` query returns the human's computers and the agent's in time order; `:collab off` makes `collab_submit` answer "collab is off" |
| **V2** | roles (read/propose/drive), a **native widget** panel over the `context` query (`ui:*_widget`, floated at its own address), TUI gutter for agent turns, an accept/reject key, several agents | two external agents plus a human in one console: turns serialized, attributed, and a rejected proposal observable by the agent |
| **V3** | queued-`cancel`, `?subq` push instead of polling, result handles, a mirror panel in DSH. (Interrupting is not here — it is `stop` on the ticket's vid, §6.4) | an agent sees the human's turn without polling |
| **V4** | child-machine sandbox, `promote`, replay, cross-agent handoff | an agent experiments in a pushed machine without leaking bindings, and promotes one deliberately |
| **V5** | **detach/attach** — a console view that can come and go while the console keeps running, `screen`-style over ssh | ssh in, attach to the live console, see the computers under its `context` and its prompt, detach, and find the session where it was |

V5 is the payoff of this design rather than a separate one: once jobs are threads with a `context`,
"detach" is a view that stops showing and "attach" is a view that resumes — the session never moved,
because the Executor never stopped.

V0 is not a spike on the side of the console: it *is* the console, rewired. Its cost is the interrupt
path (§6.5), and its proof is the pty harness showing the human's `mtron>` behaving exactly as before
while an agent's job runs behind it. If that cannot be done cleanly, the rest of this document is
wrong, and it is cheaper to learn that from one rewiring than from a phase built on top of it.

---

## 13. Decisions taken (2026-11-29)

| # | question | ruling |
|---|---|---|
| 1 | vocabulary | `participant` is retired in favor of the existing **`user`** token; `ticket` survives as the thread's vid; `turn` names a thread-with-context for display, not a record of its own |
| 2 | durability | the **boot** decides, and the design stays agnostic: the live record is the runtime's own index ring (§8.4); a durable tail is a space the boot picks, fed from the same fields, and is not needed for V1 |
| 3 | where the feature lives | **`/m/sys/ui`**, the set that already holds the console and the native widget library. The feature's **body is a native widget** (`ui:collab_widget`, at `<console>/collab`) because that is the documented, introspectable kind — a type, declared fields, a ctor, `?docq`, `find_inst` — while the palette is opaque Java with no surface an agent can read. `:collab` is a palette command (a jline widget, a different thing) and is only the human's handle. **Instructions** are in the same set (`/m/sys/ui/inst/collab_*`), each `docWrap`'d |
| 4 | which process / multiple consoles | the console stays **tied to the thread** for now; detach/attach is a **later** feature (V5), and this design's jobs-as-threads plus `context` is how it gets built |
| 5 | remote trust | **no security model exists**, by design. `user` distinguishes who did what, when — that is sufficient, and nothing here enforces anything |
| 6 | the resident agent | orthogonal: `*dr` may run the `context` query itself (§8.1), or fold `take(-5)` of it into its `system_feature::T`. Not part of this effort |
| 7 | idempotency | **accept the risk today.** If it matters, the shape will suggest itself ("oh — because of that, we have idempotency"); otherwise force it later |
| 8 | the first push | **decouple the Executor from the REPL thread.** The `mtron>` thread and agents alike submit *jobs*; the Executor takes one, evaluates it, files the result, and completes the submitter's handle. The human's view gets its result pushed back and prints it; an agent reads the thread the job minted (§6, §8) |
| 9 | attribution | add **`user`** and **`context`** as two keys written onto the submission thread — `>>= +[user=>…, context=>…]`, demonstrated on a live record. Open world means no declaration changes; a **`submission::T`** type composed as a fibre is the optional half, for documentation and flat reads (§8.1-8.2) |
| 10 | `datetime::T` on `computer::T` | file the time the processor already measures (`BasicSwarmComputer.java:346`), so `.order(>>time)` is honest rather than accidentally correct by index order. Agreed, small |
| 11 | optional fields | both are `{?}`, and a query filters with `?[field=>_]` **before** ordering: `.order` on mixed-shape rows fails rather than skipping (§8.2) |

## 14. Still open

1. **The perspective policy.** Adopt everyone's landing, or adopt the human's and bracket an agent's
   (§6.3)? The second is the recommendation, and it is the one place where equal treatment is worth
   breaking.
2. **Interrupt ownership.** After the push, `ctrl-c` / `alt+b` / cancel travel as requests to the
   Executor rather than as handles on a computer the console holds (§6.4-6.5). Which of them the loop
   honors mid-job, and what a backgrounded job reports when it finishes, is the detailed work of V0.
3. **Carry, or hop?** The two keys are written once per turn (§8.2). Whether every computer also carries
   them — making `?[context=>…]` a direct read — or only the submission thread does and each row takes a
   `source` hop, is one write per computer versus one deref per row. Related work: which thread a
   hand-submitted job (one with no `collab_submit`) gets its stamp from, so that nothing runs
   unattributed.
4. **The audit horizon.** The ring is 100 threads and 100 computers per machine; "since my last
   interaction" is bounded by that. Whether a console keeps a durable tail, and where, is the boot's
   decision (ruling 2) and should be designed against the ring, not instead of it.
5. **Names.** `ui:collab_widget` follows the set's `*_widget` convention, and `collab_submit` /
   `collab_read` / `collab_state` follow the multi-word one (`pure_from`, `explain_analysis`) while
   keeping three general words out of a shared namespace. All four need a nod. `context` is a new term
   and needs one too.
6. **Whether `ticket` survives as a word** now that the ticket is simply the thread's vid.

## Appendix — a worked exchange

```
# human, in the console (machine /. — the root)
mtron> *http://example.com/html/head/title
==>"Example Domain"

# an external agent submits; collab_submit mints the submission thread and the Executor's loop runs it
collab_submit("1+2", <dsh:a17>, </usr/marko/console>)
==>virtual::[code=>λ(){<j>}, state=>stop,
             time=>datetime::<//2026.11:29/21/42/11/004?tz=-0700>,
             rhs=>!λawait(){<j>}, result=>3,
             user=><dsh:a17>, context=></usr/marko/console>]@/sys/thread/7c1d9f3a

# the two keys read as the thread's own fields, and no declaration knows about them
*/sys/thread/7c1d9f3a>>context
==></usr/marko/console>

# the answer is at the thread, and its segments are in the processor's index
*/sys/thread/7c1d9f3a/result
==>3
*/processor/computer/+.?[context=></usr/marko/console>].order(>>time).take(-1)
==>swarm_computer::[code=>…, source=>!*/sys/thread/7c1d9f3a, time=>datetime::<…>,
                    result=>!*/processor/computer/131/halted]@~/processor/computer/131

# ...or, for a record that never got the aspect, the fallback: walk source until one has it
# (and note it answers NOTHING when the chain ends without a match — fail closed)
*/processor/computer/131.repeat(code=>>>source, until=>has(submission)) == [user=>_, context=>_]
==>[user=><dsh:a17>, context=></usr/marko/console>]

# the human's own line, in the same index under the same context
*/processor/computer/+.?[context=></usr/marko/console>].order(>>time)
==>[ …@~/processor/computer/130, …@~/processor/computer/129, … ]
```

The turn is not a new record: it is the thread the agents share, the computers it ran, and one
`submission` aspect — `user` and `context` — carried by reference. `context` is what makes the last
query possible, and it is the one field with value far beyond this feature.
