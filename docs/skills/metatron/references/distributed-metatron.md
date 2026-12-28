---
name: distributed-metatron
description: Index of metatron's distributed primitives — the dispatch seam, every wire transport, the remote endpoints, the in-VM concurrency motifs, and the wire format. Each row is a composable motif with its witness.
---

# Distributed primitives (Java)

An index of every place metatron crosses a process boundary. Each motif is atomic and user-composable; the witness
column is where to look when a byte moves.

## Package map

```
isa/mach/type/Machine.java                    ← the dispatch chokepoint (read / write)
isa/mach/type/Network.java                    ← the network component: peer roster, listeners, authority dispatch
isa/mach/type/Memory.java                     ← data memory + the space index (findSpace)
isa/mach/type/machine/MachineSpace.java       ← the machine's own space, routed by its parent's (routes ~::net to Network)
furi/fURI.java                                ← origin(), authority(), localize()
isa/m/mInstSet.java                           ← from / to / ref — the language's own deref+ref primitives
isa/web/space/ws/wsServer.java                ← ws_server::T (a machine's ws presence: a Listener on a socket)
isa/web/space/ws/WebSocketRec.java            ← wsclient::T (WebSocket client, sendRecv)
isa/web/space/ws/handler/mtron_wsHandler.java ← mtron_ws   (remote eval endpoint)
isa/web/space/http/httpServer.java            ← http_server::T (a machine's http(s) presence: a Listener on a socket)
isa/web/space/http/httpClient.java            ← http_client::T (from = GET, to = POST; http://# is the web gateway)
isa/web/space/http/handler/*_httpHandler.java ← mtron_http, mcp_*, web_ (REST verbs)
isa/web/space/stdio/handler/mcp_stdioHandler.java ← MCP over stdio
isa/mach/type/thread/                         ← virtual / core threads, FutureObj
isa/sys/type/ThreadExecutor.java              ← the shared virtual-thread executor
isa/mach/type/processor/SwarmProcessor.java   ← monad step-loop, running/barrier/halted queues
isa/mach/type/monad/BasicStatefulMonad.java   ← the work unit (obj, inst, state, code)
isa/mach/io/type/*Serializer.java             ← what actually goes on the wire
```

## 1. The dispatch seam

One function decides local vs remote; everything else is a transport it can call.

| primitive                               | what it does                                                                      | witness                 |
|-----------------------------------------|-----------------------------------------------------------------------------------|-------------------------|
| `*x` / `from(x)`                        | dereference — reads through the Machine                                            | `mInstSet.java:146`     |
| `x -> y` / `to(x)`                      | reference — writes through the Machine                                             | `mInstSet.java:145`     |
| `x.ref(y)`                              | reference, explicit                                                               | `mInstSet.java:147`     |
| `Machine.read` / `Machine.write`               | the only two doors; every deref and ref ends here                          | `Machine.java:154`, `:224` |
| `Network.read` / `Network.write`               | authority dispatch — a dialed peer's origin answers, else fall through       | `Network.java:526`, `:556` |
| `Network.peerOf`                               | the member that serves an origin (exact match, then a name its roster row lists, then wildcard) | `Network.java:350` |
| `Network.topology()` / `*~::net/topology` | directed adjacency rows for the owning frame and its live named peers on the same stack | `Network.java:162` |
| `/m/mach/inst/topology` | collects those rows for the selected frames and expresses the edges in the coordinator's prefix names | `NetworkTopology.java:99` |
| `Network.overrideOf`                           | the peer's override for an instruction (`from` / `to` / `eval`)              | `Network.java:373`         |
| `Network.index`                                | construct = connect: index a client as a peer                                | `Network.java:303`         |
| `Memory.findSpace`                             | picks the space by pattern — most specific wins                              | `Memory.java`              |
| `fURI.isLoopbackHost`                         | `0.0.0.0`/`127.0.0.1`/`localhost`/`::1` are one service                      | `fURI.java`                |
| `Network.Helper.sameService`                   | origin equality, loopback-aliased; this host's `::net/host` at a stated port is this box | `Network.java:909` |
| `~::net/peer`                               | dialed peers: `<dial as a path>` => peer::T (one per surface)                | `Network.java:333`         |
| `~::net/listener`                           | bound sockets: `<key>` → the listener (a machine's presence)                    | `Network.java:199`         |
| `~::net/prefix`                             | the NAMES a peer goes by: `//ginger => origin`, stored `ginger => origin`     | `Network.java` (`alignPrefix`) |
| `~::instset/prefix`                             | the NAMES a vocabulary goes by: scheme → vid (`import(/m/math, math)`)        | `AbstractInstSet.java`     |
| `Machine.Helper.align`                         | the ONE canonicalization door: read, write and the nomadic extractor ask it   | `Machine.java`             |
| `Network.Helper.authorities()`                 | the origins this VM answers on (its listeners)                               | `Network.java:695`         |
| `fURI.origin()` / `authority()` / `localize()` | `scheme://host:port`; `host:port`; strip scheme+origin, keep the machine part and path (`//1::a:::x` is `::a:::x`), refuse a retired prefix path (`//1//fs:a`: write `//1:::fs:a`) | `fURI.java:215`, `:319`, `:353` |

Order in `read`/`write`: **authority dispatch before memory**. An address carrying an origin a peer has declared is
that peer's to answer; memory only ever sees an address already localized. An undeclared origin → falls through
(fail-closed), never emergent membership.

## 2. Wire transports

| type             | direction | pattern                                               | witness                                                       |
|------------------|-----------|-------------------------------------------------------|---------------------------------------------------------------|
| `ws_server::T`   | server    | `ws://host:port`, routes per machine                  | `wsServer.java`                                               |
| `ws_client::T`   | client    | `ws://host:port/path`                                 | `wsServer.java` (`WS_CLIENT_TYPE`), `WebSocketRecClient.java` |
| `http_server::T` | server    | `http(s)://host:port`, routes per machine             | `httpServer.java`                                             |
| `http_client::T` | client    | `http(s)://host:port`, or `http(s)://#` (the gateway) | `httpClient.java`                                             |
| `mqttspace::T`   | both      | broker URI                                            | `mqttSpace.java`                                              |
| `serialspace::T` | both      | device path                                           | `serialSpace.java`                                            |
| `dckrspace::T`   | client    | Docker daemon TCP                                     | `dckrSpace.java`                                              |
| `grphspace::T`   | client    | Gremlin `DriverRemoteConnection`                      | `grphSpace.java`                                              |
| `vecspace::T`    | client    | ChromaDB HTTP                                         | `vecSpace.java`                                               |
| `tblespace::T`   | client    | JDBC                                                  | `tbleSpace.java`                                              |
| `fsspace::T`     | local     | `local:#`                                             | `fsSpace.java`                                                |

Only `ws_server` + `ws_client` carry **metatron-to-metatron** traffic today. The rest are remote *service* access.

## 3. Remote endpoints (what the far side runs)

| handler                                                  | transport         | what it does                                                                                                                                                                                                                     | witness                    |
|----------------------------------------------------------|-------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------|
| `mtron_ws`                                               | ws                | evaluates each frame once on a pooled thread, where the session's last frame ended (its record, `::net/session/<id>`, keeps the place: a `move()` lasts; a `reply()` payload never moves it); answers in the order frames finish | `mtron_wsHandler.java`     |
| `mtron_http`                                             | http              | declared `mtron::T`, but does not evaluate yet: answers the request rec it received                                                                                                                                              | `mtron_httpHandler.java`   |
| `web_httpHandler`                                        | http              | REST verbs → `writeToSpace` (`GET`/`POST`/`PUT`/`PATCH`/`DELETE`)                                                                                                                                                                | `web_httpHandler.java`     |
| `mcp_wsHandler` / `mcp_httpHandler` / `mcp_stdioHandler` | ws / http / stdio | MCP servers                                                                                                                                                                                                                      | `isa/web/space/*/handler/` |
| `bin/wsplus`                                             | ws                | standalone CLI client (`-e` one-shot)                                                                                                                                                                                            | `bin/wsplus`               |

## 4. In-VM concurrency

Concurrent, not remote — but the same monad is the work unit in both cases.

| primitive                          | what it does                                                   | witness                                         |
|------------------------------------|----------------------------------------------------------------|-------------------------------------------------|
| `/m/mach/thread`                   | thread base type (`/thread/virtual`, `/thread/core`)           | `machInstSet.java:68-70`                        |
| `/m/mach/thread_executor`          | the shared executor; `sys_stat` reports counts                 | `machInstSet.java:76`, `ThreadExecutor.java:94` |
| `virtual::[code=>…]@/sys/thread/x` | run code on a virtual thread                                   | `VirtualThread.java`                            |
| `core::[code=>…]@/sys/thread/x`    | run code on a platform thread                                  | `CoreThread.java`                               |
| `FutureObj`                        | a thread handle whose result is readable                       | `FutureObj.java`                                |
| `SwarmProcessor`                   | monadic step-loop over `running` / `barrier` / `HALTED` queues | `SwarmProcessor.java:100-171`                   |
| `StatefulMonad`                    | `lst(obj, inst, state, code)` — the unit of work               | `BasicStatefulMonad.java`                       |
| `/sys/thread/main`                 | root thread; shutdown waits on it                              | `BootLoader.java:557`                           |

## 5. Wire format

| serializer                               | used for                                  | witness                                 |
|------------------------------------------|-------------------------------------------|-----------------------------------------|
| `ObjmtronSerializer`                     | mtron text — the default frame body       | `ObjmtronSerializer.java`               |
| `ObjByteBufferSerializer`                | mtron text with every value typed         | `ObjByteBufferSerializer.java`          |
| `ObjJavaSerializer`                      | Java object graph                         | `ObjJavaSerializer.java`                |
| `ObjJSONSerializer`                      | JSON: a plain document (`web()`, `simple()`), or an obj as lossless data (OPAQUE, its default); each configuration is one serializer at its own address, `/m/web/serializer/obj_json_lossless`, `obj_json_web`, `obj_json_simple` and `obj_json_literal`, and `obj_json`, their tid, is the nominal type that groups them | `isa/web/parser/ObjJSONSerializer.java` |
| `ObjJSONLDSerializer`                    | JSON-LD: one `JsonObject` per line, each line a rec read and written through `ObjJSONSerializer.single()`; a stream of lines is an objs of recs, and any non-rec is not a valid JSONLD object; `application/ld+json` dispatches to it in `MIME` | `isa/web/parser/ObjJSONLDSerializer.java` |
| `ObjSQLSerializer` / `ObjYAMLSerializer` | SQL rows / YAML                           | `isa/mach/io/type/`                     |
| `ObjZipSerializer`                       | an obj (mtron source) or a file tree, zipped | `isa/web/type/ObjZipSerializer.java`  |
| `MIME.MIMEType.APPLICATION_MTRON`        | negotiates the mtron codec on a transport | `MIME.java`                             |
| `MIME.MIMEType.APPLICATION_MTRON_JSON`   | negotiates the lossless JSON (`application/x-mtron+json`) | `MIME.java`             |

## Rules that hold across all of them

- **An origin you own is decoration unless a space serves that address.** `ws://localhost:8555/usr/x` localizes
  to `/usr/x`. A server's sessions and handlers are no addresses: a ws session is held by its socket and reached
  through the peer it mints, and an http handler is held by its server. The literal rule in
  `Network.read` / `Network.write`: localize only when the origin-free path still resolves to memory.
- **A space is not a wire payload.** Asking a peer for a space itself yields no response at all — ask for `.vid()`.
- **A remote dereference returns a value whose tid carries coefficient `*`** (renders `{*}1`), because the reply is
  typed by the transport inst's rng. The value is correct; only the coefficient differs.
- **A NAME IS RESOLVED ONCE, BEFORE ANY DISPATCH, AND TRAVELS RESOLVED.** `math:cos` and `//ginger/a` are
  canonicalized at the gatekeeper (`Machine.Helper.align`), each component answering for the slot it owns — the ISA for
  a scheme, the network for an authority — so the slots cannot collide and no dispatch below ever sees a spelling. The
  compiler's nomadic extractor asks the same door, so the tail shipped to a peer carries the resolved origin: a name
  is the caller's, and the far side has never heard of it.
- **A multiplicity of dereferences is a program, not data.** `{*A,*B}` holds unapplied `from` insts (`.explain()`
  reports `rng=>from`), so arithmetic applies element-wise to instructions. Chaining works: `*A.plus(*B)`.
- **Evaluating one has a lasting side effect**: it re-types the dereferenced vids to `*`, so later reads of those
  paths render `{*}1`. Do not put one in a test suite.
- **Wildcard reads yield monads**, not scalars: `*</n/#>` → `{**}1,{**}2,…`.

Deeper rationale, defect list, and the staged plan: `docs/design/distributed-computing.md`.
