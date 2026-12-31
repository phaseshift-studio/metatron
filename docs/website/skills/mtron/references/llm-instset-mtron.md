---
name: llm instruction set
description: >
  The `/m/ai/llm` instruction set — models, agents, features, skills and tools, and the Model Context Protocol on
  both sides of the wire: `mcp_client::T` over streamable-http, websockets or stdio, and `mcp_server::T` carried
  by http, ws or the process's own stdio. TRIGGER: When connecting an agent to an MCP server, exposing mtron
  instructions to an MCP client, choosing a transport (streamable-http + sse, ws, stdio), wiring tools into a
  `tool_feature`, or asking how a tool gets its name.
---

# llm instruction set (`/m/ai/llm`)

Three ideas carry the package.

**An agent is a rec, not a class.** `agent::T` is composed of a bag of `feature::T`s. A common feature like
`chat_feature::T`
references a `model::T` which is maintained by a provider (ollama, openai, …). A feature is a stage spliced into the
chat loop (`tool_feature`,
`system_feature`, `cost_feature`, `compaction_feature`, …), where inst `chat?chat_result<=agent()` runs the loop.

A simple chat bot is constructed as such:

```mtron
mtron> memspace::[pattern => /usr/chatter/#,
                  q       => [incrq::[=>]]]@~::mem/space/chatter
mtron> model::[provider=> ollama,
               protocol=> ollama,
               host    => <http://localhost:11434>,
               llm     => <qwen3.5:4b>]@qwen3
==>model::[skill=>[completion,vision,tools,thinking],
           size=>gB::3.1571,
           context=>262144,
           provider=>ollama,
           protocol=>ollama,
           host=>http://localhost:11434,
           llm=><qwen3.5:4b>]@qwen3
mtron> agent::[name    => 'chatter',
               root    => /usr/chatter,
               feature => [
                 chat_feature::[model=>!*qwen3]]]@chatter
==>agent::[name=>'chatter',
           root=>/usr/chatter,
           feature=>[chat_feature::[model=>!*qwen3,
                                    on_before_chat=>λ(){<j>},
                                    on_partial_response=>λ?{0}<=(){<j>},
                                    on_complete_response=>λ?{0}<=(){<j>}]]]@chatter
```
Create a workspace for the agent. Create a model for the agent to use for chatting. Create the agent by composing
the workspace and a chat feature. Then:

```mtron
mtron> @chatter.chat('what is the meaning of nothing?')
==>chat_result::[runtime=>second::48.643,
                 time=>datetime::<//2026.12:30/23/49/53/140?tz=-0700>,
                 prompt=>'what is the meaning of nothing?',
                 chat=>'The meaning of "nothing" is one of the most profound and mu...',
                 user=>'what is the meaning of nothing?']@/usr/chatter/chat_result/1
```
The `/usr/chatter/#` space serves as the default location for features to store their various constructions.

```mtron
mtron> */usr/chatter/chat_result/+
==>chat_result::[runtime=>second::48.643,
                 time=>datetime::<//2026.12:30/23/49/53/140?tz=-0700>,
                 prompt=>'what is the meaning of nothing?',
                 chat=>'The meaning of "nothing" is one of the most profound and mu...',
                 user=>'what is the meaning of nothing?']
mtron> */usr/chatter/chat_result/1/chat
==>"""The meaning of "nothing" is one of the most profound and multifaceted concepts in human experience. It resists a single definition because it operates on different levels: as an absence, as a concept, as a philosophical starting point, and even as a physical reality.
   
   Here are several ways to understand what "nothing" means:
   
   ### 1. The Absence of Substance
   In its most literal sense, **nothing** is the lack of something. It is the emptiness between words on a page, the silence in a quiet room, or the vacuum of outer space before light reaches it. It represents a void where existence is absent. However, paradoxically, in physics, absolute "nothing" (a universe with no matter, energy, laws of physics, or time) is an impossible state; even empty space is filled with quantum fluctuations and virtual particles.
   
   ### 2. A Philosophical Starting Point
   Philosophers have long debated the nature of nothingness:
   *   **As the Source of Being**: In many traditions (including Spinoza and modern physics), "nothing" is not just an empty void but the potentiality from which everything emerges. Some argue that without the concept of "nothing," the word "something" would have no meaning. Thus, "nothing" is actually the prerequisite for existence.
   ...
```
**A tool is an instruction.** There is no tool registry to populate: anything callable *is* a tool, and `mTool`
derives both the JSON schema and the name from the instruction's tid. That one rule is why a `tool_feature` can
be handed an instruction (`!*bash`), a skill, an MCP client or an `mcp_server` — one vocabulary throughout — and
why the same objs can be turned around and exposed outward as a server.

**MCP is a projection, not a port.** `mcp_server::T` is transport-agnostic: it speaks JSON-RPC 2.0 over its own
`tool` / `resource` / `prompt` recs and knows nothing about sockets. A *carrier* wraps it — `mcp_http`, `mcp_ws`,
`mcp_stdio` — and owns exactly the one thing the server does not: how bytes arrive. The other end is
`mcp_client::T`, one connection to any server over any of those transports.

## the space these examples use

The examples that *compile* (a `mtron_pre` block is executed by the docs pipeline and inlined with its results;
a plain `mtron` block is only shown) need no server: they define a server, select its tools, and read what came
out. The examples that *talk to a carrier* — a client reaching a mounted server — are shown, and they address the
live carrier the way a boot file does, at `http://localhost:8777` and `ws://localhost:8555`.

```mtron
mtron> import(/m/ai/llm)
mtron> import(/m/web,web)
mtron> mcp_server::[tool => [!*eval]]@~::mem/space/mcp/basic_server
==>mcp_server::[tool=>[m_inst_eval=>eval?A{*}<=code(uri::T){<j>}],
                status=>!λstatus?bool<=(){<j>}]@::mem/space/mcp/basic_server
```
What the shown blocks assume is a route table like this one — the same mounts the live profile uses, one route
per server, `mcp_mtron` for the metatron-native tools, `mcp_message` for the ledger, and `/basic` for the server
just defined:

```mtron
[-- a carrier is a server (http_server, ws_server); a route binds an mcp server to it. `else` makes a mount idempotent --]
*<::net/listener/http/localhost/8777>.else(http_server::[origin => http://localhost:8777, route => [/mcp => mcp_mtron, /message => mcp_message, /basic => !*<~::mem/space/mcp/basic_server>, / => /usr]])
*<::net/listener/ws/localhost/8555>.else(ws_server::[origin => ws://localhost:8555, route => [/mcp => mcp_mtron, /message => mcp_message]])
```

## types

| type             | vid                         | meaning                                                               |
|------------------|-----------------------------|-----------------------------------------------------------------------|
| `agent::T`       | `/m/ai/llm/agent`           | a model + features; `.chat()` runs the loop                           |
| `model::T`       | `/m/ai/llm/model`           | a provider, a protocol, a host, an llm name                           |
| `feature::T`     | `/m/ai/llm/feature`         | a stage in the chat loop (`tool_feature`, `chat_feature`, …)          |
| `tool::T`        | `/m/ai/llm/tool`            | an instruction with a name, a description and an argument schema      |
| `skill::T`       | `/m/ai/llm/skill`           | a directory of markdown: front matter, instructions, tools, resources |
| `message::T`     | `/m/ai/llm/message`         | one ledger record — `user`, `ai`, `system`, `thinking`, `tool_result` |
| `mcp_client::T`  | `/m/web/mcp/mcp_client`     | a connection to an MCP server                                         |
| `mcp_message::T` | `/m/ai/llm/mcp/mcp_message` | the message-ledger server                                             |
| `mcp_server::T`  | `/m/web/mcp/mcp_server`     | a transport-agnostic MCP server                                       |

`mcp_client::T` is *declared* by `/m/web` — transport surfaces are its business — and *implemented* by
`studio.phaseshift.metatron.isa.m.ai.llm.type.mcp.mcpClient`, which is why this document, the llm one, is where a
client is documented.

## Model Context Protocol

MCP is JSON-RPC 2.0 over `tool` / `resource` / `prompt`, plus a handshake. metatron splits it in three:
`mcp_server::T` is the protocol, a carrier is the bytes, `mcp_client::T` is the other end. One server obj rides
all three carriers unchanged — mount it on http and a browser-driven client reaches it, mount it on ws and a
websocket client does, hand it to stdio and a client that spawns a process does.

### mcp client

An `mcp_client::T` is one connection — and it connects **eagerly**: the constructor calls `listTools()` and
`listResources()`, so by the time you hold the obj, `tool` and `resource` are populated and `status` can answer a
health check.

| key         | type   | meaning                                                                                              |
|-------------|--------|------------------------------------------------------------------------------------------------------|
| `host`      | `uri`  | the endpoint; the **scheme picks the transport** (`http`/`https` → streamable-http, `ws`/`wss` → ws) |
| `url`       | `uri`  | the endpoint as an mcp.json spells it; it wins over `host`                                           |
| `pattern`   | `uri`  | the client's claim (`ws://host:port/mcp/#`): the endpoint is the pattern retracted, ahead of both    |
| `transport` | `uri`  | force a transport when the scheme is ambiguous (`streamable-http`)                                   |
| `type`      | `uri`  | the transport as an mcp.json spells it; `transport` wins over it                                     |
| `command`   | `lst`  | **stdio**: the argv that spawns the server as a subprocess                                           |
| `env`       | `rec`  | **stdio**: the spawned server's environment, over `header` (`env` wins a name both give)             |
| `header`    | `rec`  | http(s) request headers (mcp.json's `headers`); a ws server is sent none, a stdio process gets them  |
| `version`   | `str`  | the mcp protocol version the client asks for                                                         |
| `inst_map`  | `rec`  | instruction tid → tool name: the server's tools that stand in for `eval`, `from`, `to`               |
| `tool`      | `rec`  | *populated*: tool name → `tool::T`, each carrying the `inst` to call                                 |
| `resource`  | `rec`  | *populated*: resource uri → rec (`uri`, `name`, `desc`, `mimeType`), as the server lists them         |
| `resources` | `rec`  | the MCP methods the client answers; `read(uri=><...>)` sends `resources/read`                         |
| `status`    | `bool` | *populated*: applying it runs a health check and answers true/false                                  |

```mtron
mcp_client::[host=>http://localhost:8777/mcp]@/usr/ai/mcp/a
*/usr/ai/mcp/a>>status                        [-- the endpoint answers --]
*/usr/ai/mcp/a>>tool                          [-- one tool::T per tool --]
*/usr/ai/mcp/a>>resource                      [-- the server's resources --]
```

A resource's content is read when wanted: the client answers `resources/read` by the resource's uri
(`*/usr/ai/mcp/a/resources/read(uri=><...>)`) and answers the resource rec with its `text` (a blob's base64 text).

Invoking a tool is applying the `inst` it carries. The client is only a transport, so there is no call
vocabulary to learn:

```mtron
[-- the tool is applied through the inst it carries; the client is only a transport --]
/usr/ai/mcp/a/tool/m_web_mcp_mcp_mtron_eval_mtron/inst("1+2")     [-- => 3 --]
/usr/ai/mcp/a/tool/m_web_mcp_mcp_mtron_find_inst/inst("plus")
```

And the custom server defined above — one instruction — is reachable the same way through its own mount:

```mtron
[-- the same for a server you defined: its vid is the route target, and a client reaches it like any other --]
/basic => !*<~::mem/space/mcp/basic_server>
mcp_client::[host=>http://localhost:8777/basic]@/usr/ai/mcp/b
/usr/ai/mcp/b>>tool                                          [-- => [m_inst_eval => tool::[…]] --]
/usr/ai/mcp/b/tool/m_inst_eval/inst("[1,2,3,4]>-.sum()")     [-- => 10 --]
```

#### transports, and where sse lives

`createTransport` picks the carrier in this order: an explicit `transport => streamable-http`, else a non-empty
`command` (stdio), else the `host` scheme.

* **streamable-http** — `host => http://…`. The client POSTs a JSON-RPC request and reads the response; the
  server-to-client channel is the GET half of the same endpoint, an **sse** stream (`text/event-stream`) that the
  server holds open and pushes `event: message` frames down. A client never opens it explicitly — that is the
  streamable transport's business, and it is why one endpoint is enough.
* **websocket** — `host => ws://…`. One frame is one message, and there is no second channel because the socket
  is already bidirectional. It is the simplest carrier to reason about:

```mtron
mcp_client::[host=>ws://localhost:8555/mcp]@/usr/ai/mcp/c
*/usr/ai/mcp/c>>tool
```

* **stdio** — `command => […]`. The client spawns the server process and speaks newline-delimited JSON on its
  pipes: no port, no listener, and the server *is* a subprocess.

```mtron
[-- a stdio server: argv only — the client owns the process --]
mcp_client::[command=>['bin/metatron','--mcp']]@/usr/ai/mcp/metatron
mcp_client::[command=>['codegraph','serve','--mcp']]@/usr/ai/mcp/codegraph
```

A stdio client's `env` rec goes to the child process's environment, over its `header` (`env` wins a name both
give); an http(s) client sends its `header` with every request.

#### the JSON snippet path

A published MCP server config is JSON, so it can be typecast instead of transcribed:

```mtron
mtron> """
       {"mcpServers": {
         "local" : {
           "type": "streamable-http",
           "url": "http://localhost:8777/mcp",
           "headers": {
            "IJ_MCP_SERVER_PROJECT_PATH": "."
           }
         }}}
       """.as(json::T).as(rec::T)>>mcpServers/local.as(json::T)@/usr/ai/mcp/local_cfg
==>
   json::'{"type":"streamable-http","url":"http://localhost:8777/mcp","headers":{}}'
```
That value is a `json::T` str — exactly what the client cast takes — so a published snippet becomes a client in
one line:

```mtron
[-- the same snippet, straight to a client: the cast reads the json::T str it produced --]
""".as(json::T).as(mcp_client::T)@/usr/ai/mcp/local
```

`as?mcp_client<=json` unwraps an `mcpServers` wrapper (every entry, as a lst) and merges `args` into `command`,
reads `headers` as `header` and keeps `env` — so the snippet a harness reads is the snippet mtron reads.

One wrinkle worth knowing before it bites: `simple()` hands every untyped JSON string to the **mtron parser**, so
a bare `"--mcp"` in a snippet parses as `minus(minus(mcp))`. Published stdio snippets spell the argument as a uri
(`"<--mcp>"`), which is what the drstynx boot does; `ObjJSONSerializer.literal()` skips the mtron parse, so a
string is kept as written unless it reads as an address (`<…>`, `http:`, `https:`, `uri::…`, or a token with no space
that parses as one) or bytes (`0x…`), and a quoted string (`"'x'"`) loses its quotes. It is the reader to use for a
document whose fields are all strings.

#### tools from a client, for an agent

A client is a tool *source*, which is how an agent gets someone else's tools with no wrapper:

```mtron
[-- the drstynx tool bag: instructions, skills, and two mcp servers — one of them a spawned subprocess --]
tool_feature::[tool => [!*gremlin,/
                       !*sql,/
                       !(map(json::"""{"mcpServers":{"codegraph":{"command":"codegraph","args":["<--mcp>"]}}}""").as(mcp_client::T)),/
                       mcp_client::[host=><http://localhost:8777/mcp>]]]
```

`tool_feature`'s intake ladder is `mTool | mcp_client | mTool.tool(t)`: an `mcp_client` in that list contributes **all
of its tools**, each keyed by the name the server advertised.

A client holds a live connection — and on http a server-side session — so a client that is never closed leaks
one. `close()` releases it; `clone()` returns the same client rather than opening a second connection.

### mcp server

An `mcp_server::T` is a rec with three optional collections — `tool`, `resource`, `prompt` — and it is
transport-agnostic: mount it, and the carrier supplies the bytes.

Because a tool is an instruction, a server is a **selection over instructions**, and that selection is boot data:

```mtron
mtron> mcp_server::[tool => [!*eval, !*eval]]@~::mem/space/mcp/two_say
==>mcp_server::[tool=>[m_inst_eval=>eval?A{*}<=code(uri::T){<j>}],
                status=>!λstatus?bool<=(){<j>}]@::mem/space/mcp/two_say
mtron> *~::mem/space/mcp/two_say>>tool     [-- one entry: a collection is keyed by the instruction --]
==>[m_inst_eval=>eval?A{*}<=code(uri::T){<j>}]
```
Three rules follow, and the third is the one that surprises people:

* **a tool's name is derived, never typed.** `mTool.toolName` flattens the instruction's path, so `/m/inst/eval`
  is `m_inst_eval` and `/m/ai/llm/mcp/mcp_message/add_message` is `m_llm_mcp_mcp_message_add_message`. The name is
  stable across carriers *and across servers* — the same instruction is the same tool wherever it is mounted.
* **`tool` may be a list, a single instruction, or an already-keyed rec.** The type's constructor reshapes it into
  the keyed rec its `::T` declares, and it does so before `super(...)` — a typed obj is checked against its
  predicate *at construction*, so an unreshaped list could not be constructed at all. Which name an entry lands
  under follows from how you wrote it: a **collection** entry is named by its instruction (`!*eval` →
  `m_inst_eval`), while an **authored key is the name** (`adduser => …` publishes `adduser`, which is what the
  emulator's own clients call). Either way the key is what `tools/list` advertises, so a client can always call
  what it was shown.
* **`!*` is dereferenced when the server is built** — `!*eval` means "whatever `eval` resolves to right now",
  not a pointer the server carries.

A server can be built from a skill instead: its instructions become tools and its documents become resources.

```mtron
[-- a skill as a server; `.as(mcp_server::T)` is the whole mapping --]
<fs:skills/mtron>.as(skill::T).as(mcp_server::T)@~::mem/space/mcp/mtron_skill
```

#### resources and prompts

* **resources** are the server's documents. A skill's markdown becomes resources keyed by relative path, each
  with `uri` / `name` / `description` and its text inline — except a document over 256 KB, which is exposed as a **
  `reference`** (a path to read) rather than inlined, so a listing stays small.
* **prompts** are templated messages: a prompt entry resolves against `noobj()` and returns one `user` message.

#### the ledger server (`mcp_message`)

`/m/ai/llm`'s own server is `mcp_message` — the chat ledger over MCP, mounted as `/message` above. Its tools are
`add_message`, `get_messages` and `search_messages`, and it is the bus a harness lifecycle is mirrored onto (see
the `dsh-mtron` reference). Mounting it is one route away:

```mtron
mcp_client::[host=>http://localhost:8777/message]@/usr/ai/mcp/m
/usr/ai/mcp/m>>tool                       [-- add_message, get_messages, search_messages --]
```

`add_message` returns a **receipt**: the record, its `location`, and a `status` of `published`, `parked` (its tool
group still owes results) or `unpaired` (refused). Reads are windowed, session-scoped and newest-first:

```mtron
[-- root is an absolute space that serves incrq; session is the envelope that scopes the ledger --]
m_llm_mcp_mcp_message_add_message(root='/usr/doc/message', kind='user', text='first light', session='/usr/doc/session/a')
m_llm_mcp_mcp_message_get_messages(root='/usr/doc/message', session='/usr/doc/session/a', max=10)
m_llm_mcp_mcp_message_search_messages(root='/usr/doc/message', pattern='light', session='/usr/doc/session/a')
```

#### the carriers

| carrier     | vid                    | what it owns                                                                                        |
|-------------|------------------------|-----------------------------------------------------------------------------------------------------|
| `mcp_http`  | `/m/web/mcp/mcp_http`  | POST answers a request; **GET is the sse notification channel**; HEAD probes; DELETE ends a session |
| `mcp_ws`    | `/m/web/mcp/mcp_ws`    | one handler per connection; the socket is already bidirectional                                     |
| `mcp_stdio` | `/m/web/mcp/mcp_stdio` | the process's own stdin/stdout; **fd 1 is the wire**                                                |

`mcp_http` is Streamable HTTP: `initialize` opens a session (`Mcp-Session-Id`), a POST carries requests, and the
GET half answers only when the client sends `Accept: text/event-stream` — anything else is a 405 rather than a
socket held open forever. That GET drains the server's subscription outbox, then holds the stream open with
heartbeats, so a `?subq`-driven `notifications/resources/updated` reaches the client without a second request.

A route is what binds a server to a carrier, and a **short name is a factory, not an instance** — dereferencing
it yields the type, and the carrier builds one:

```mtron
/mcp       => mcp_mtron                               [-- the router's redirect table: a type with a ctor --]
/message   => mcp_message
/basic     => !*<~::mem/space/mcp/basic_server>         [-- an instance already built --]
/drstynx   => *dr.as(skill::T).as(mcp_server::T)      [-- an evaluated expression: built at mount time --]
```

#### stdio: the carrier with no carrier

`mcp_stdio` serves a server on the process's own streams, which is what lets an agent attach to a VM by spawning
one — no port, no listener, nothing left running:

```bash
bin/metatron --mcp                       # boot/mcp.boot.mtron, then serve on stdin/stdout
bin/metatron --mcp -b some.boot.mtron    # another profile, the same stdio discipline
```

A profile mounts the carrier like any other, and the `mcp => stdio` boot arg is what tells the BootLoader to
claim fd 1 *before* the boot file runs:

```mtron
[space       => ~::mem/space,
 log         => warn,
 mcp         => stdio,
 typer/stage => [code_resolve => false]]
[== ========= ==]
import(/m/web);
import(/m/web,web);
import(/m/ai/llm);
fsspace::[pattern => fs:#, q => [mimeq::[=>]], route => [fs: => <.>]]@~::mem/space/fs/metatron;
memspace::[pattern => </usr/#>, q => [docq::[=>],subq::[=>],incrq::[=>]]]@~::mem/space/usr;
mcp_server::[tool => [!*eval]]@~::mem/space/mcp/basic_server;
mcp_stdio::[server => !*<~::mem/space/mcp/basic_server>]@/sys/io/mcp/stdio;
```

Three properties are worth stating because none of them is obvious:

* **stdout belongs to the protocol.** fd 1 is claimed for the wire, and `System.out` — with every logback console
  appender, which capture their stream once at start — is re-pointed at stderr. A boot banner, a log line or a
  widget render on fd 1 is read by the client as a malformed frame.
* **the session is the process.** One client, one VM, one session: `initialize` is answered inline, there is no
  session id, and the client closing stdin is the shutdown. There is no per-call mode — the JVM boots once and
  serves many calls.
* **what an agent can see is decided by the boot's spaces, not the transport.** All-memspace state makes the
  session an ephemeral island; mounting the same sqlite or database the live server mounts makes it another door
  into the same world. The carrier takes no position — one line of boot data decides.

A harness registers it like any other stdio server, which is the point:

```json
{
  "mcpServers": {
    "metatron": {
      "command": "bin/metatron",
      "args": [
        "--mcp"
      ]
    }
  }
}
```

## see also

* [web instruction set](web-instset-mtron.md) — the `protocol::T` lattice, route tables, `sse::T`, the `mcp::T`
  surfaces a carrier realizes, tool registration, and the `?subq` server→client notification envelope (the `json::`
  type, and the `-<` / `.inst()` split those notifications ride on).
* `docs/design/mcp-stdio.md` — the stdio carrier in full: stdout discipline, the constructor reshape, and why the
  tools are being pulled out into instructions.
* `.metatron/skills/drstynx/assets/drstynx.boot.mtron` — a real boot file with two MCP clients (one http, one a
  spawned subprocess) inside a single `tool_feature`.