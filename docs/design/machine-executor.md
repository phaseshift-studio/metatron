# Machine executor — one submit path and a promise table per VM

*Status: design proposal, revision 1, 2026-12-13. V0 is implemented and landed; V1's core (the budget, the
promise table, resolve/halt, the wire rule) is implemented on branch `executor-v1-budget`, unlanded; the
mtron surface and V2's session route are not. §1 is what the code did before the change, read and then probed
against a live VM (§1.7); §2 onward is the proposal. §4 is the decision that shapes the code; §8 lists the
rest.*

**Context.** The console has an executor; the websocket and MCP paths do not. So a program's fate depends on
the door it came through: a console line is sequenced, attributed and on a record; an `/mtron` frame is
evaluated beside the executor and leaves no trace. The executor is also a child of the console
(`<console>/executor`), so a VM booted without a console has none at all. The target is the inverse: every
VM owns one executor, everything that evaluates submits to it, and it answers either the value or a future
pinned at an address.

---

## 1. What exists today

### 1.1 The object

| | today |
|---|---|
| constructor | `Console` is the only one (`Console.java:399-405`) |
| address | `<console>/executor` (the console's `vid` and one more segment) |
| reachability | Java only: `Console.executor()`, and the MCP tools read it at the console's address, falling back to `Console.LOCAL_INSTANCE` (`mcpMetatronBuilder.java:147-158`) |
| the funnel | `submit` parses nothing (the caller parses), compiles in `Machine.current()`, starts a `Computer`, and lands the answer on a watcher thread (`Executor.java:192-252`) |
| the stream | `history` and `chat` are `FIFOLst`s of the newest `ThreadExecutor.HISTORY` (100), each entry carrying a monotonic `seq`; every post wakes the waiters and publishes at its door (`Executor.java:338-359`) |
| the doors | `history`, `submit`, `result`, `chat`, answered as copies from `at()` (`Executor.java:150-161`) |
| the policy | `allow(submit|status|halt|history|chat)`, read by the MCP tools (`Executor.java:457-468`) |
| the redirect | `input`, applied to the line instead of compiling it (`Executor.java:127-129, 205-208`); the palette command is `:redirect/input` (`CommandPalette.java:270-284`) |

### 1.2 The return shape is two shapes

`submit` answers the value when the line is a bare value or a redirect, and the started `Computer` when it
is a program — whose answer arrives later, on the stream, when the job lands. A caller that wants the answer
holds the `Computer` and blocks on its future; the console does exactly that
(`Console.java:1706-1732`). The future type already exists and a job already has one
(`mThread.java:96-146`), so the handle is not the new part.

### 1.3 Three paths evaluate; one is recorded

| door | path | on the stream? |
|---|---|---|
| console | `Console.execute` → `Executor.submit` | yes |
| `/mtron` frame | `mtron_wsHandler.onMessage` → `Machine.evaluate` (`mtron_wsHandler.java:161-213`) | no |
| MCP `eval_mtron` | `mcpMetatronBuilder.java:332` → `Machine.evaluate` | no |
| MCP `console_submit` | the executor, at the console's address (`mcpMetatronBuilder.java:500-545`) | yes |

The session route in [remote-console.md](remote-console.md) needs the second and third rows on the stream,
or a view cannot show an agent's work. That is this design's first reason to exist: not architecture
tidiness, but that a program's record depends on the door.

### 1.4 A future on the wire is a value, not a handle

The serializer resolves every `FutureObj` it writes, blocking up to the tracer's future timeout
(`ObjSerializer.java:84-85`), and `resolveFuture` does the same when a future is used as an argument
(`FutureObj.java:294-302`). A `FutureObj` is also transparent to type testing (`Obj.java:971`). So today
"return the future to the client" cannot mean what it says: the frame would block and carry the answer.

### 1.5 Three histories

| history | lives | capped |
|---|---|---|
| the executor's stream (submits, answers, chat) | Java fields on the executor, doors synthesized | 100 per ledger |
| a processor's computers | `~/processor/computer`, a `FIFORec` keyed by slot | 100, running ones pinned by a live predicate (`FIFORec.java:41-53`) |
| ended threads | `ThreadExecutor`, server-wide | 100 (`ThreadExecutor.java:69`) |

The proposal below does not merge them. It gives the stream one owner and lets the other two keep being
what they are.

### 1.6 The live executor, as a client sees it (captured before V0; the executor now lives at
`~::proc/executor`, and `<console>/executor` is its alias)

```
*</usr/marko/console>                    → console::[header=>…, user=>/usr/marko,
                                             executor=>[allow=>[…]@/usr/marko/console/executor,
                                             deliver=>sub::[…]…]
*</usr/marko/console/executor>           → [allow=>[submit=>false,status=>true,halt=>false,
                                             history=>true,chat=>true], out=>console]
*</usr/marko/console/executor/allow>     → [submit=>false,status=>true,halt=>false,…]
*</usr/marko/console/executor/history>   → [,]
```

Two facts from that: the executor's serialized form is only its stored fields (`allow`, `out`) — the
ledgers are not in it — and a synthesized door still answers a read.

### 1.7 The probe that decides where a promise can live

I expected the promise table to need a space of its own, because `Space.Helper.resolveRead` appeared to
read stored entries and stored children but not a rec's members (`Space.java:758-795`), and `readHeld` —
the rec descent — looked confined to the variable stack (`variableStack.java:128`) and the layout walk
(`Space.java:1067`) rather than a space's own `read`. The live VM says
otherwise: every path in §1.6 resolves, including the door. So memory does descend into a stored rec at
some level the reading missed, and **an object a machine holds can answer reads below it**. The promise
table can therefore live under the executor, answered from `at()`, exactly as the doors do — no new space,
no new resolution rule.

---

## 2. The contract

```
submit(obj, user, frame, budget) → Obj
```

- **budget** — how long the call may wait for the answer; default 3000 ms, per call, and a boot default.
  A value of 0 means "never wait" (always answer a handle); a huge value is a caller's choice.
- **fast path** — the job finishes within the budget: answer the **manifest**, the answer as a value, the
  same obj the wire would have carried. Nothing is minted and nothing new is addressable.
- **slow path** — it does not: pin the job's `FutureObj` at `<executor>/future/<id>`, and answer the
  future. In-process the caller holds the `FutureObj` itself; across a wire it is the address. A `FutureObj`
  **that has a vid writes as its address**; one without a vid keeps resolving as today (§1.4). That single
  rule is what turns a future into a handle, and the vid is the discriminator.
- **a read never waits.** Reading the vid answers what is there now: the handle while pending, the answer
  once landed. Waiting after the budget is explicit — `resolve(<handle>, timeout)`.
- **`halt(<handle>)` and `status(<handle>)`** are the executor's lookups: it owns both the promise table
  and its running map, so a client never needs the thread's address.
- **`user`** is attribution on the entry, as it is today. **`frame`** is §4.

The shape a caller sees:

```mtron
[== a line whose answer is ready ==]              [== one that is not ==]
1.plus(2)                                          slow_job()
==>3                                              ==>~::proc/executor/future/0xa3f91c2b
[== and later, with no wait ==]
*<~::proc/executor/future/0xa3f91c2b>
==>3
```

The handle writes as the address; whether it is the bare address or a `future::[state => run, at => <vid>]`
rec is §8.3, and it is the one spelling decision in the design.

---

## 3. The machinery

### 3.1 Where it lives

`bootstrap` seeds per-machine infrastructure at `<machine>/sys/…` — the log sink is written to `~/sys/log`
for every machine, root and pushed alike (`Machine.java:745-755`, `Machine.java:564-571`). The executor is
one per VM, so only the root mints it, and it goes below the processor rather than beside the log.

- It is mounted at the end of the root machine's construction, at `<machine>::proc/executor`: below the
  processor **part** (`::proc`, where the tracer's stack already lives), not at `<machine>/proc`, which is the
  machine's temporary data space, and not beside the log. The write needs the components bound, so it follows `bootstrap`.
- `Console.executor()` answers the machine's executor (the console becomes a caller, not the parent).
- `<console>/executor` stays readable as an alias, because the MCP console tools name a console by it and
  the console files the executor there. An alias, not a second object.
- One per VM: a pushed frame shares its root's executor. The frame a submission ran in is on the entry
  (`land` already files `machine`), so attribution is not lost, and the stream stays one stream. Per-frame
  executors are the alternative (§8.7); nothing here needs them.
- **Below `::proc`, because publication is the processor's traffic — and `subq` comes with it.** The machine
  space declares `subq` at `::` (`MachineSpace.java:169`), and a space's q-procs answer every address under
  its pattern, so `~::proc/executor` is subscribable without a second address: the console subscribes where
  the executor lives, and a `*`-read of a door lands at the executor's own address. `<console>/executor`
  remains the alias the MCP tools and the console's own reads use.
- **The VM's executor serves the process's console — the first one to open.** A later console in the same
  process (a shape only fixtures have) is a session of its own and mints its own executor, as every console
  did before; `Executor#served` is the one bit that tells them apart, and it is what keeps a fixture's two
  consoles from sharing a ledger. A remote view (V2) never adopts anything — it reads the server's stream.

**A layering exception, named.** The executor still lives in `isa.m.sys.ui.console`, because the console
owned it; V0 leaves it there and `Machine.java` therefore imports it (`Machine.java:54`). The class has no
console in it — it is the session, not the view — and V1 should move
it beside the machine (`isa.m.mach.type.executor`), which removes the import and puts the spine where the
rest of the machine's components live.

### 3.2 The promise table

A slot **in space** at `<executor>/future/<id>`, capped like the ledgers, so a reader visits it like any
other address and no rec holds a `FutureObj` — a rec resolves one the moment it is put in one
(`Rec.at` → `isNoObj`). While the job runs the slot is `[state => run, at => <address>]`; once it lands the
same address answers the WHOLE answer (the ledger keeps a clipped preview). The live future and its job stay
in Java, where `resolve` and `halt` find them; `<executor>/future` answers a view keyed by id. The oldest
SETTLED promise is let go past the cap; a running one never is.

Two rules it must obey:

- **The slot holds the whole answer**, never the clipped form the ledger keeps (`Executor.clip` bounds a
  landed entry at 4096 bytes for the stream's sake — `Executor.java:315-321`). A client that asked for the
  value gets the value.
- **The id is minted, not derived** (`CommonUtil.mintShortUUID`), so an answer cannot collide with a vid
  an obj already carries.

### 3.3 The wire rule

One branch, at `ObjSerializer`'s `case FutureObj<?>` (`ObjSerializer.java:84`):

```
a FutureObj with a vid  → write its address (the handle)
a FutureObj without one → resolve, exactly as today
```

Everything else keeps its meaning: `FutureObj.async` results, round trips and `applyAsync` values still
travel as values. The pinned future is the only one that travels as a promise.

### 3.4 Completion

The watcher that already lands every answer (`Executor.java:286-299`) does three things, in this order:

1. rewrite the promise slot with the answer (whole, §3.2);
2. post the entry to the stream, with its `seq` and `machine` — as today;
3. publish at the promise's door (`?subq`), so a view can be notified instead of polling. That is the same
   doorbell `PortalSpace` rings when a card changes (`PortalSpace.java:209-253`), not a new mechanism.

A VM that shuts down with promises pending leaves their vids unread; a read afterwards is a space miss, the
same as any other address whose owner is gone.

### 3.5 One path

`/mtron` frames and `eval_mtron` stop calling `Machine.evaluate` and submit instead;
`mtron_wsHandler` keeps the frame's parse and hands the code to the machine's executor. With that, every
program is on one stream, attributed to a user and a machine, and `console_submit` is no longer special.

What this design does **not** promise: that a ws frame waits like a console line. A frame submits with its
own budget (a view's submit wants the fast path and then a handle), and the answer it gets is §2's either/or.

---

## 4. Perspective — the one decision

`submit` today compiles in `Machine.current()` of the *caller* (`Executor.java:209-217`), and the console's
REPL adopts wherever the work landed (`Console.java:1726-1727`). Three options:

| option | a remote `move` | a shared executor | a pushed frame |
|---|---|---|---|
| **caller's** (today) | a text prefix, per line — the portal's `move(</a>)..` trick | two callers' frames are independent, which is right; no state to leak | submits in its own frame, correct |
| **executor's** | persistent, and the view has nothing to prefix | every caller inherits one frame; a `move` by one leaks to all | submits in the root, wrong |
| **an explicit `frame` argument** (defaulting to the executor's own) | persistent: the session passes the frame it moved to | no leak — the frame is data on the call, not ambient state | passes its own frame, correct |

**Recommended: the third.** `submit(obj, user, frame, budget)`, where `frame` defaults to the executor's
own machine. It makes the perspective a value the session can hold — which is what the remote console needs
(a `move` is a submit that changes the session's frame, not a string glued to the next line) — while
leaving a pushed frame's work in the pushed frame. The console's REPL then keeps its frame in a field and
passes it, instead of relying on a thread-local that only it can see.

The cost is real and small: `Console.execute` must pass its frame explicitly, and the "session adopts where
the work landed" rule becomes "the session adopts the `frame` of the submit it waited on".

---

## 5. The console as one caller

- A fast submit returns the manifest; the console prints it and has no job to watch, which is correct
  because there is no longer a job.
- A slow submit returns a handle; that is the console's foreground job. `<alt>+b` detaches the *view* —
  the job keeps running because the executor holds it — and `ctrl-c` cancels the *wait*, not the job. Halt
  is the executor's existing `running` + `stop` path (`Executor.running`, `mcpMetatronBuilder.java:678-700`),
  addressed by the handle.
- The status bar's "still running" reads the handle's state, not a `Computer` the console happens to hold.
- `:redirect/input` stops being a mutable field on a possibly shared object and becomes a property of a
  submit, which is what it always meant. On a machine-wide executor a mutable `input` is a cross-talk bug:
  one view's redirect would silently take every other submitter's line.

---

## 6. What must not regress

| behavior | how it survives |
|---|---|
| the live address `<console>/executor/allow` (and every read in §1.6) | `<console>/executor` is an alias of the machine's executor (§3.1) |
| `:collab`'s `allow` gate, and the MCP tools' error text | the executor still holds `allow`; it is now the machine's policy, not the console's |
| the `history`/`submit`/`result`/`chat` doors | unchanged in shape; owned by the machine's executor |
| the redirect | per submit (§5) |
| `ThreadExecutor`'s pool | untouched: the executor submits to the shared pool, as the console does |
| a pushed frame's isolation | it shares the executor but passes its own `frame` (§4) |

---

## 7. Phases

| phase | scope | acceptance |
|---|---|---|
| **V0** — home | mount the executor at `<machine>::proc/executor` after the components, alias the console's address, no behavior change | every existing console/MCP test passes; the door `*<~::proc/executor/history>` answers and is stamped there, `<console>/executor` reads the same object, and a headless boot has an executor |
| **V1** — budget | `submit(…, budget)`, the fast/slow answer, the promise table (§3.2), `resolve`/`halt`/`status` by handle — **implemented, `executor-v1-budget`** | a fast line answers the value; a slow one answers a handle; the slot says `run` then answers the whole value; halt settles the slot with the fail; a pinned future writes as its address |
| **V2** — wire | the `FutureObj`-with-a-vid branch (§3.3) | a handle crosses a ws frame as a handle (no block); a `FutureObj.async` value still crosses as a value; `wsplus` sees the handle and can read it later |
| **V3** — one path | `/mtron` and `eval_mtron` submit; `mtron_wsHandler` uses the executor | a frame appears on the stream with its user and machine; an agent's `console_history` shows a frame's program; nothing evaluates beside the funnel |
| **V4** — the view | [remote-console.md](remote-console.md) V2's `/console` route consumes the stream | two views on one VM; detach/attach; a slow job halted by handle |

V0 and V1 are the spine; V2 is the wire; V3 is the reason; V4 is the payoff.

---

## 8. Still open

1. **§4, the frame argument** — recommended above; needs a ruling, because it changes `submit`'s signature
   and the console's adoption rule.
2. **The budget's name and default.** `budget`/3000 ms is a proposal. The tracer already has a future
   timeout with a different meaning (`futureTimeoutMillis`, how long any round trip waits); these must not
   be confused.
3. **The handle's spelling on the wire.** The address alone, or a `future::[state => run, at => <vid>]` rec?
   The address is smaller; the rec is inspectable and does not rely on the reader comparing addresses.
4. **The cap and eviction.** 100 with running promises pinned; whether a completed answer is kept at all
   (it is already on the stream, clipped) or the slot is the only copy (whole).
5. **`allow` at machine scope.** Today the policy is a console's. On a machine-wide executor it needs an
   owner — the boot, presumably, with the same rec shape so `:collab` keeps writing it.
6. **Durability.** Nothing here persists the promise table; a restart loses pending handles. That is
   consistent with the ledgers being Java fields, and it should be a decision, not an accident.
7. **One executor per frame.** The recommendation is one per VM (§3.1). Giving a pushed frame its own would
   buy a per-frame stream and a per-frame policy at the cost of a fragmented history; the `frame` argument
   (§4) makes the opposite choice cheap to reverse.
8. **Adoption is in-memory.** `serves` mutates the VM executor's `console`, `defaultUser` and `served` in
   Java, where mtron cannot read them and a restart re-derives nothing. A named session (V2) is
   where those become rec fields and where adoption gains a release path; today only a second console's
   refusal bounds it.
9. **What `ctrl-c` means once the job is the executor's.** The proposal is "stop waiting, the job keeps
   running", which is what makes detach/attach honest — but a person pressing ctrl-c usually means stop.
   Whether the key sends `halt(<handle>)` as well, and whether that is a setting, is a UI decision the
   console should make once, not per call.

---

## Appendix — a worked exchange

```
# a console line that answers at once: no vid, no handle
mtron> 1.plus(2)
==>3

# a long one: the budget expires, the future is pinned, the call answers a handle
mtron> slow_job()
==>~::proc/executor/future/0xa3f91c2b

# the same handle over the wire, from a view that never blocks on a read
-> *<~::proc/executor/future/0xa3f91c2b>
<- ~::proc/executor/future/0xa3f91c2b      # still pending: the slot holds the future

# it lands; the slot answers the value and the stream gets the entry
-> *<~::proc/executor/future/0xa3f91c2b>
<- 42

# a frame that would have bypassed the funnel now does not
-> 1.plus(2)                                            # the /mtron route
<- 3
-> from(<~::proc/executor/history>)
<- [[seq=>0, user=></usr/marko, code=>1.plus(2), …],
    [seq=>1, submit=>0, user=></usr/marko, obj=>3, …]]

# halt by handle, from a client that never held the job
-> halt(<~::proc/executor/future/0xa3f91c2b>)
<- [machine=>/sys/thread/7c1d9f3a, state=>stop]
```

The rule the whole design reduces to: **a submission is one event, and it answers the value or a promise —
never a call that blocks for as long as the work takes.**
