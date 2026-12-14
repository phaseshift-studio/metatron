# Remote console — a view that attaches to a served VM

*Status: design proposal, revision 1, 2026-12-13. Not implemented. §1 and §2 state what the code does
today and were verified by reading it; §3 onward is the proposal.*

**Context.** A metatron VM should be able to stand up on a machine with no console at all — a served
space with listeners, its instruction sets and its agent, and nothing drawing on a terminal. A person
then runs a bare boot whose only job is `console::T`, and that console works as it always has: panes,
hotkeys, floating widgets, the prompt. It reaches the VM over the mtron websocket — not over ssh and
not through a pty. The reference for the shape is the JS portal: the browser holds the view, the VM
holds the state, and the two speak the same wire the console would.

The console is already addressable and already has a shared submission point. What it does not have
is a line between *where a line is evaluated* and *where it is drawn*.

---

## 1. What the console is today

`console::T` is one object doing two jobs.

| job | what it is | where it lives |
|---|---|---|
| **view** | JLine terminal, `PaneManager`, `FloatingSurface`, hotkeys, prompt, line reader, `printResult` through `ObjmtronUISerializer` | the process with the TTY (`Console.java:399-466`) |
| **session** | the `Executor`: parsing and compilation in `Machine.current()`, the started `Computer`, the submit/answer stream, the `allow` policy | the process that evaluates (`Executor.java:192-252`) |

The fusion is visible in one line: the console builds the executor and files it under itself
(`Console.java:402-405`), so the executor's address is `<console>/executor` and there is exactly one
per process — `Console.LOCAL_INSTANCE` and the terminal are static (`Console.java:407-432`).

Four facts follow, and they are what the design has to work with:

1. **Headless is supported, not a workaround.** With no console the boot finishes immediately and the
   main thread parks on a latch until `close()` (`BootLoader.java:825-836`). `boot/docker.boot.mtron`
   already ships that way and prints the address a remote console should dial (`docker.boot.mtron:52-55`).
2. **The executor is already the shared submission point.** The console submits each line
   (`Console.java:1697-1732`), and the MCP console tools submit to the same object, read at its address
   (`mcpMetatronBuilder.java:147-158`). Two callers, one funnel — but the funnel is reached *through the
   console*, and falls back to `Console.LOCAL_INSTANCE` when no address is given.
3. **The redirect seam already exists.** `Executor.input`, when set, applies the line to a target
   instead of compiling it (`Executor.java:127-129, 205-208`). The palette command is `:redirect/input`
   (`CommandPalette.java:270-284`).
4. **A remote console helper already exists and is unwired.** `webHelper.remoteConsole()` prompts for
   a location, dials a `ws_client`, and sets `Console.LOCAL_INSTANCE.executor().input` to ship each line
   over `send_recv` (`webHelper.java:150-176`). It is registered as `remote_console` under
   `/m/web/helper` (`webInstSet.java:287`); no boot, test or doc calls it.

So the client half of "a console that evaluates elsewhere" is written. What is missing is the server
half — a session that survives the view — and a boot that uses either.

---

## 2. What the portal already proves

The portal is the shape this design copies, and it is in the tree.

| step | where |
|---|---|
| the client dials a route with the codec pair it wants (`?in=…&out=…`) | `portal.js:454-458`, `mtron-session.js:42-48` |
| on open, the server mints a session address and sends it as the first frame | `portal_wsHandler.java:46-50`, `PortalSpace.java:100-113` |
| the session's initial state is written at that address, and a read of the address answers it | `PortalSpace.java:77-114` |
| the client writes state at the session address; the server validates, rebinds and answers | `PortalSpace.java:262-291` |
| a change pushes a correlated instruction instead of the state | `portal_wsHandler.java:57-62` |
| the client re-reads a snapshot on notification (pull-on-notify) | `portal-session.js:54-96` |
| disconnect removes the session and its subscriptions | `PortalSpace.java:162-192` |

Two properties matter for a console:

- **The state is the VM's, the rendering is the client's.** A card is a rec at an address; the JS turns
  it into DOM. Nothing is drawn where it is stored.
- **One socket is enough for the JVM client.** The JS client queues its requests because it treats every
  frame as the answer to the last one (`mtron-session.js:19-33`). The Java wire is stronger: a request
  with no vid is minted a tag, the reply comes back addressed with that tag, and a frame that is not a
  reply goes to `on_message` (`WebSocketObj.java:219-245, 307-325`). A console view can therefore submit
  and receive pushes on one connection.

---

## 3. The split

| | **view** (`console::T`) | **session** |
|---|---|---|
| owns | terminal, panes, floating widgets, keys, prompt, local `?subq` for its own space | `Executor`: evaluation, perspective, running jobs, the stream, the `allow` policy |
| address | `<console>` in the client VM | minted per view, e.g. `<root>/sys/console/session/<5hex>` |
| lifetime | the user's TTY | the VM's, across views |
| wire | `application/x-mtron` both ways; renders locally with `x-mtron-ui` | same |

The console stays exactly what it is; it loses only the assumption that its executor compiles locally.
The session becomes an address on the VM, so a second view, an MCP agent and the portal can all read the
same stream.

---

## 4. V1 — redirect the line

The smallest change that produces the request. Two hooks and a boot.

- `Console` takes a `location` option: when present, dial a `ws_client::T` against it (with
  `protocol => mtron_ws` and explicit codecs) and set `executor.input` to the client's `send_recv`, which
  is what `remote_console` already does.
- Set `prefix` to carry the frame: `move(<frame>)..` — the portal's rule, and the console already has
  the field and the palette command (`Console.java:103-105`, `CommandPalette.java:565-575`). The field is
  prepended before parsing (`Console.java:1697-1700`), so a `move` persists across lines even though each
  frame is evaluated afresh.

The client boot — a bare VM that binds nothing and draws everything:

```mtron
[space => ::mem/space, log => info]
import(/m/web,web);
import(/m/sys/ui,ui);
memspace::[pattern => /usr/#, q => [subq::[=>], docq::[=>]]]@~::mem/space/usr;
[== the only job of this boot: the view ==]
console::[location => <ws://vm:8555/mtron?in=application/x-mtron&out=application/x-mtron>,
          header   => !*boot/args/header]@/usr/ui/console;
```

What works: every line evaluates on the VM, the answer comes back complete (`x-mtron`, not the clipping
UI form) and is drawn locally; panes, history, hotkeys, the palette and `:prefix` are all local and
unchanged; `*</m/math>` and friends resolve on the VM.

What does not: the stream. The view sees only the answers to its own lines, so an agent's work is
invisible; interrupt and `<alt>+b` hold a local `Computer` that is not the job; and a line reaches the VM
re-serialized from its parsed form, so source-only detail (comments, formatting) is lost. Those are the
reasons for V2 rather than patchable omissions.

**As built.** The console takes no `location` option: the palette command `:remote <name>` sets the frame
prefix `move(<name>)..` through `:prefix`; `//local` (the default) prefixes nothing, and a bare `:remote`
reports where the lines run. `metatron -w <uri>` does the same thing after boot — dial the websocket, name
it `//0` in the prefix table, run `:remote //0` — so the first prompt already reads `move(//0)..`. The wire
is untouched: the line is one frame of the mtron protocol, as any other line.

---

## 5. V2 — the session route

A route whose handler owns the session, built the way `portal_wsHandler` is built.

```mtron
ws_server::[origin => <ws://0.0.0.0:8555>,
            route  => [/mtron   => mtron_ws,
                       /console => console_ws,
                       /mcp     => mcp_mtron]]@~::net/listener/web/ws;
```

### 5.1 The lifecycle

1. On open, mint a session address and send it — the portal's first frame.
2. Accept one expression per frame and submit it to **the VM's executor** with the view's user.
3. Answer the frame as `Executor.submit` already does: the answer itself when the line was a value or a
   redirect, else the ticket `[machine => <job vid>, state => run]` — the pair the MCP `console_submit`
   tool answers (`mcpMetatronBuilder.java:500-545`).
4. On every land, push the entry (not the state) to the view — the portal's `to(/session)` notification
   (`portal_wsHandler.java:57-62`). The view then reads the stream from its last `seq`.
5. On close, remove the session and its subscriptions; the jobs keep running, because the session is the
   VM's and the view was only watching.

### 5.2 The five operations already exist

The console's remote API is not new. `mcpMetatronBuilder` already implements, over MCP and against the
same executor, with the same `allow` gate: submit (`:529`), status (`:610`), halt (`:678`), history
(`:735`), chat (`:790`). The `/console` route is a second facade over that surface, shaped in mtron
frames rather than JSON-RPC. If the two disagree, the MCP tools are right.

### 5.3 What the session owns that the view cannot

- **Perspective.** `Executor.submit` compiles in `Machine.current()` of the submitting thread and the
  REPL adopts where the work landed (`Executor.java:209-243`). A ws frame is evaluated under
  `as(session.route().machine())` (`wsServer.java:467-496`), so a `move` inside a frame does not persist.
  The session's executor is the only thing that can hold it.
- **Running jobs.** `Executor.running(vid)` is the live handle a halt needs; the processor files a
  re-coded copy at the address, so stopping the copy stops nothing (`Executor.java:393-396`,
  `mcpMetatronBuilder.java:678-700`).
- **The stream.** `post`/`land` give every submit and answer a monotonic `seq`, publish at the doors, and
  `await(seq, ms)` is the long poll (`Executor.java:338-359, 425-430`). Attach is "read from seq 0".
- **Policy.** `allow(submit|status|halt|history|chat)` (`Executor.java:457-468`).

### 5.4 Dependency: the executor is not yet the VM's

V2 as written needs an executor that belongs to the machine, not to a console, because a headless VM has
no console. Today the only constructor is `Console`'s (`Console.java:402`), the MCP tools find it at
`<console>/executor` and fall back to the process's console (`mcpMetatronBuilder.java:147-158`), and its
ledgers are Java fields rather than space. It is also not the only place a program runs: `/mtron` frames
evaluate through `Machine.evaluate` (`mtron_wsHandler.java:161-213`) and so does the `eval_mtron` tool
(`mcpMetatronBuilder.java:332`), neither of which reaches the executor — so today only console lines are
on the stream. A session that shows an agent's work needs one path, not three. Isolating the executor —
one per VM, accepting objs and answering handles — is the prerequisite for this section, and is written up
in [machine-executor.md](machine-executor.md).

---

## 6. Widgets: the view draws, the VM holds

`@<panel>.display()` is `widget.run()` (`uiInstSet.java:397-402`), and `run()` writes to
`Console.getTerminal()` or to the live console's floating surface (`Widget.java:93-101`). A widget
captures its terminal at construction (`AbstractWidget.java:52-65`). On a headless VM there is no
terminal, so a server-side `.display()` cannot work — and should not be made to.

The rule is the portal's: **a widget is data at an address; the view instantiates it and draws it.**
The VM keeps the rec (body, style, title, anchor); the view owns the terminal geometry and the redraw.
A change is a write at the widget's address and a push to the session, exactly like a card.

Consequences, stated so that nobody discovers them later:

- An agent boot that the VM runs must write widget *state* and must not call `.display()`.
- A `style.anchor` is a view concern; it is legitimately in the data because a person set it, but only
  the view acts on it.
- The scope of "widget data" is the widget types' own declared fields; a widget whose rendering reads
  space (a tree that reads a path) needs that read to cross the wire, which is a per-type decision.

Two alternatives were considered and rejected. **A server-side console with the screen streamed** keeps
`.display()` working but makes the view dumb: every keypress and every redraw crosses the wire, local
scrollback and selection are lost, and the client is a terminal again — which is the ssh pty this
design exists to avoid. **A separate widget protocol** duplicates what `?subq` already does.

---

## 7. What the drstynx boot becomes

`docs/skills/drstynx/assets/drstynx.boot.mtron` is the deployment (its rendered copy under
`docs/website/skills/` is build output). It currently fuses the two halves. The view coupling is small
enough to list:

| lines | what |
|---|---|
| 366-367 | `token_widget` declared in the agent's ctor, displayed from `token_message_feature.to` |
| 374-383 | `think_widget` accordion, cleared on `on_before_chat`, displayed from `think_feature.think` |
| 392-402 | `audit_widget` accordion, displayed from `audit_feature.to` |
| 433-442 | `tool_widget` grid plus per-tool accordions, displayed from `tool_feature.to` |
| 450 | `console::[header=>!*boot/args/header]@/usr/marko/console` |

Everything else — spaces, listeners, docker, the LLM, the agent's features, the `skill` and MCP tools —
is server. The split is therefore:

- **server boot**: the file minus those lines, plus the `/console` route. No terminal, no `.display()`.
- **view boot**: a bare console (V1's sketch, or V2's attach) plus the four widget declarations, bound to
  the session's addresses.

The agent's `think`/`audit`/`to` callbacks keep writing recs; they write them at the session (or at the
widget addresses the view also reads) instead of calling `.display()`.

---

## 8. Phases

| phase | scope | acceptance |
|---|---|---|
| **V0** — today | headless boot, `bin/wsplus` or the portal | a boot with no `console::` line serves `/mtron`; `wsplus -e '1.plus(2)' ws://host:8555/mtron` answers `3` |
| **V1** — redirect | `location` option on the console (wrapping `remote_console`'s body), frame prefix, explicit codecs | a bare console boot evaluates a line on a headless VM and draws the answer; `move` in one line still holds in the next; `:prefix` still does what it did |
| **V2** — session | `/console` route, session address, ticket answer, push on land, read by seq; executor reaches the machine | two views on one VM: the second reads the stream from seq 0 and sees the first's turns and an agent's; one view closes, the other keeps its stream; halt stops a job neither view holds |
| **V3** — widgets | widget state at addresses, view instantiates and draws | the drstynx think/audit/tool widgets render in the view while the VM is headless; a widget write on the VM refreshes the view |

V1 exists to prove the redirect; V2 is the design. V3 is the expensive one and can arrive after V2 has
been in use.

---

## 9. Decisions and open questions

**Taken.**

1. No new transport. The mtron codec pair is the contract; `x-mtron` on the wire, `x-mtron-ui` at the
   view (`x-mtron` is complete and the UI form clips — `portal.js:518`, and `Executor.clip` clips through
   the UI serializer, `Executor.java:315-321`).
2. The session is not a `Console`, and the view is not on the server. Statics forbid the first
   (`Console.java:407-432`); the terminal forbids the second (§6).
3. Widgets belong to the view (§6).
4. V1 reuses `executor.input`; V2 retires it as a hack and makes the line a frame of a session route.

**Open.**

1. Where the session address lives, and whether it is minted per view or named by the boot (a named
   session would let a view reconnect mid-stream).
2. Whether the frame's answer is the ticket (§5.1) or the landed entry, which blocks the frame until the
   answer lands. The MCP tool waits with a timeout; a TUI wants the ticket so `ctrl-c` can cancel the
   wait without cancelling the job.
3. Identity: the view's `user`, set by the boot, and whether the VM attributes a frame's submit to it.
4. Authentication: there is none anywhere in metatron today, and a served `/console` can halt jobs. This
   is a decision about the deployment, not the protocol.
5. Whether the portal's card renderers and the TUI widget types converge on one "widget data" shape, or
   remain two renderers over the same recs.

---

## Appendix — a worked exchange

Two views (a terminal and the portal) on one headless VM, one agent's job, one detach:

```
# view A dials
-> ws://vm:8555/console?in=application/x-mtron&out=application/x-mtron
<- /sys/console/session/a1b2c                      # minted, sent on open

# view A submits a line; the answer is the ticket, and the answer lands after it
-> 1.plus(2)
<- [machine=>/sys/thread/7c1d9f3a, state=>run]
<- true.to(/session)                               # it landed: the view reads from its last seq
-> from(/sys/console/session/a1b2c/history?seq=0)
<- [[seq=>0, user=></usr/marko, code=>1.plus(2), date=>…],
    [seq=>1, submit=>0, user=></usr/marko, machine=>/sys/thread/7c1d9f3a, obj=>3, date=>…]]

# view B dials while A is attached; it reads the same stream and is current
-> ws://vm:8555/console?in=application/x-mtron&out=application/x-mtron&session=a1b2c
<- /sys/console/session/a1b2c
-> from(/sys/console/session/a1b2c/history?seq=1)
<- [[seq=>1, submit=>0, user=></usr/marko, machine=>/sys/thread/7c1d9f3a, obj=>3, date=>…]]

# the agent submits a long job through MCP; both views are notified, neither is sent the state
<- true.to(/session)
<- true.to(/session)

# view A halts the job it does not hold
-> halt(/sys/thread/8d2e0b71)
<- [machine=>/sys/thread/8d2e0b71, state=>stop]

# view A detaches; the session stays, B keeps reading
```

The stream is the session. A view that goes away changes nothing about the work; a view that arrives
reads what happened, in the order it happened, because every entry carries the `seq` the funnel gave it.
