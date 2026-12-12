# Portal — an obj widget dashboard

*Status: design record, 2026-12-04, from a session between Marko and Claude. Nothing here is built. It is the web
counterpart of `space-native-guis.md` (`as(view::T)`, the terminal one) and rests on `webspace.md` (§3.2 the
content types, §4 the `as` graph as the registry). Start after the fURI/machine refactor
(`furi-location-data.md`): a card's address becomes a location plus data, and §8 depends on it.*

---

## 0. The thesis, in one paragraph

In metatron everything is an obj at a uri, so the portal is one thing: a dashboard of objs. A card holds a uri.
What the card shows is a **representation** of the obj, chosen the way every representation is chosen already,
with `?mimeq` and the `as` graph: the media type names the leaf, `MIME.MIMEType.toTid()` gives its type, and the
most specific `as` row from the obj's type to that leaf produces it. A **widget** is the representation whose leaf
is an interactive one, an ES module the browser runs. Every obj has the **standard widgets** (text, json, tree,
table, edit); a type that wants a rich one declares an `as` row to it, written in mtron and stored in space like any
other row. The browser keeps no registry of its own and no per-type code: it fetches an obj, asks which widgets it
has, and mounts the one the card shows.

## 1. What exists

| piece | today | where |
|---|---|---|
| the shell | top bar, server tabs, obj modal, layout sidepanel; one `<main>` per machine | `boot/space/web/index.html`, `docs/website/js/app/portal.js` |
| the page | a `portal_page` obj in space: `obj_card::[tid, vid, label, view, span]` and groups | `boot/space/web/default.mtron` |
| a card's views | `[panel][mtron][json]`; mtron and json for every obj, panel when a type has one | `portal.js` (`inspectObjCard`) |
| panels | ~25 JS factories `(env, api) => HTMLElement`, keyed by tid in a browser-side registry that walks a tid's parents | `docs/website/js/ui/mtron-obj-panels.js` |
| the wire | one session per output codec; one frame in, one answer out, queued | `sdk/mtron-session.js` |
| the codecs | the obj model, the mtron reader/writer, fURI | `sdk/mtron-obj.js`, `sdk/obj_mtron_serializer.js`, `sdk/furi.js` |
| representation per read | `*</usr/marko/console?mimeq=application/json>` answers the console as json text | `QCollection` `mimeQ` |
| push | `SseStream`, a server-sent-events channel a `?subq` subscription can write into | `isa/m/web/space/http/SseStream.java` |

The panels are where the cost is. Each one re-implements the same few shapes (read some fields, draw a table or a
tree, poll, sometimes write), and the registry that picks them duplicates what the `as` graph already does on the
machine, refinement-aware and audited (`Inst.Helper.checkAsGraph`).

## 2. The model

```
obj at a uri ──?mimeq=<media type>──▶ as(<leaf type>) ──▶ representation
                                         │
                     standard leaves:    text (x-mtron-ui), json, tree, table, edit      every obj
                     typed leaves:       declared as-rows, most specific dom wins         rich types
                     attached:           named on the card                                 per person
```

- **Standard widgets** answer for every obj. They are rows at the top of the lattice (dom `#`), so any typed row
  outranks them in `scoreSpecificity` and they never shadow a rich widget.
- **Typed widgets** are `as` rows from a type to the widget leaf, so a type and every refinement of it share one
  (`implicitAsGraph` closes the rows under subtyping). This replaces the browser's parent walk. Most of them are no
  new code: a typed widget is usually an **abstract widget plus a tweak rec** (§5.1), so the row answers data.
- **Attached widgets** are named on the card. A person writes a widget into space and attaches it to any card;
  nothing about the obj's type has to change.

The question "which widgets does this obj have" is itself a read: the machine answers the leaves the `as` graph can
reach from the obj's type (standard plus typed), and the card adds its attached ones.

## 3. The web contract — a widget is a custom element

A widget module's default export is a **custom element** class. Custom elements are the platform's own widget
lifecycle, which is exactly the lifecycle the panels lacked (polls that died after a tab switch, listeners that
outlived their card):

```js
import { deref } from 'metatron/obj_mtron_serializer.js';

export default class WireWidget extends HTMLElement {
    /* the portal sets these before it connects the element */
    obj;        // {tid, vid, raw}: the obj the card shows
    machine;    // the machine context (§4)

    constructor() {
        super();
        this.attachShadow({mode: 'open'});   // once: an element connects and disconnects many times
    }

    async connectedCallback() {    // on screen: start
        this.life = new AbortController();
        for await (const trace of this.machine.watch(deref(this.obj.vid), {every: 4000, signal: this.life.signal}))
            this.render(trace);
    }

    disconnectedCallback() {       // off screen (another machine's tab, another tab of the card) or gone
        this.life.abort();         // ends the watch, so the loop above returns
    }
}
```

- **Lifecycle for free.** `connectedCallback` runs whenever the element enters the document and
  `disconnectedCallback` whenever it leaves: a machine switch, another tab of the card, a closed modal, an unpin.
  A widget that starts its work on connect and aborts it on disconnect pauses off screen and resumes on return, and
  a dropped element is garbage once nothing holds it. Nothing has to track lifetimes from outside.
- **Shadow DOM** keeps a widget's styles in, and the shell's out, which matters once widgets come from space. The
  theme crosses the boundary as CSS custom properties (`portal.css` already keeps its palette in variables).
- **Import map.** `index.html` maps bare names to the SDK (`"metatron/": "/js/sdk/"`, `"metatron/ui/": "/js/ui/"`),
  so a widget imports the SDK the same way wherever its own code came from.
- **No framework, no build step,** as today: ES modules, `<template>`, custom elements, the SDK.
- **Events up, not calls across:** a widget asks the shell for things with DOM events (`mtron-open` with a uri to
  open another card, `mtron-wrote` after a write), so it never reaches into the shell.

Today's factories keep working during the move: a small host element wraps `(env, api) => HTMLElement`, giving it
the same connect/disconnect lifetime through `api.signal`.

## 4. The machine context

A widget talks to its machine through one small object, the card's machine context. It replaces the panel `api`'s
sixteen members (`json`, `read`, `pretty`, `eval`, `evalJson`, `mtron`, `mtronApart`, …), several of which were
the same read at different codecs:

| member | does | over |
|---|---|---|
| `read(uri, {as})` | the obj at a uri: x-mtron parsed to an obj by default, `as: 'json'` or `'text'` for the other codecs | the session for that codec |
| `eval(expr)` | an expression's answer, parsed | the x-mtron session |
| `write(uri, value)` | `<uri> -> value`, value written by the serializer (never concatenated) | the x-mtron session |
| `watch(uri, {every, signal})` | an async iterable of the value over time: pushed (§7) where the machine can, polled with backoff where not | |
| `location` | the card's location (§8) | |

Every member takes a uri or an obj, never a string to splice into mtron: `deref`, `angleQuoted` and the serializer
build the text. Each card gets its own context, so a widget can only act on the machine its card names.

## 5. The standard widgets

| widget | for | does |
|---|---|---|
| **text** | every obj | the x-mtron-ui rendering, highlighted; every address in it opens its card (today's mtron view) |
| **json** | every obj | the json rendering (today's json view) |
| **tree** | recs, lsts | an outline that reads a child's value only when it is opened, by address, so a large rec costs nothing up front |
| **table** | an objs of recs, a lst of recs, a space read (`/x/+`) | columns from the recs' keys; the tblespace grid generalized |
| **edit** | every obj with a vid | §6 |
| **form** | objs whose type has a predicate rec | one input per field of the type's `?[…]`, with optional (`{?}`) fields marked; writes through `write` |
| **docs** | every obj | its type's `?docq` |
| **type** | every obj | `*<tid>`, its type, as a card of its own |
| **explain** | code | the explain flow (today's explain panel) |

The rich panels that are really bespoke (the explain flow, the wire, the compiler) become typed widgets: the same
code, moved into space (§9). The machine tree is not among them: it is a directory (§5.2).

### 5.1 Abstract widgets, and a type's tweaks

Most widgets are a handful of **abstract** kinds: table, tree, directory, form, editor, log, chart. Each is one
custom element, parameterized by a rec. A type's rich widget is usually one of them plus a **tweak rec**: which
columns, which keys label a row, what a click does, which children to walk. So the `as` row of a typed widget
answers data, not code, and a new module is needed only for an interaction no kind has.

```mtron
[-- a table, tweaked for a tblespace: its rows are the table's records, one column per schema field --]
table::[rows=>*<data/+>, columns=>schema, open=>record]
```

**Tweaks cascade down the type chain.** A refinement's tweak rec merges over its parent's, the most specific key
winning, as a refinement inherits its parent's widget in the `as` graph. `space` declares a directory; `fsspace`
inherits it and adds what a file system wants (a file opens in the edit widget, the open… dialog picks with it);
nothing is copied. The same holds for a person's attached widget: it can be a kind plus a tweak, kept on their card.

### 5.2 The directory widget — walking a uri's components

A directory is a folder view of addresses: a root, the step that lists a node's children, and what a leaf does.
Every hierarchy in the portal is one, and today each panel builds its own:

| today | root | children | a leaf |
|---|---|---|---|
| the fsspace picker (`fsspacePanel`) | the space's root (`mfs:boot`) | `<uri>.{0,1}>>.take(600)` | open, or pick a page |
| the memory panel's spaces | `~/memory` | `>>space.>>.vid()` | open the space |
| the machine panel's frame tree | `/.` | `>>child.vid()` | move the console there |

They become one widget with three tweak recs, and `fsspace::T` has its file browser by declaring the directory with
its own root. The widget draws the tree once (the machine panel's `├─ └─` connectors), reads a node's children
only when it is opened, and keeps the open nodes as the card's state.

After the refactor the default children step is the uri's own wildcard read, one level down, on whichever
dimension the node is on: `*<uri/+>` lists data, `*<::a::+::>` the machines below `::a::`, `*<//+>` the hosts. So
the default directory walks a location's three dimensions — cluster, machine, data — and the machine tree is no
longer a special panel, only the directory standing on the `::` dimension.

### 5.3 The topology widget — a distributed plan, drawn and live

The TUI draws a distributed chain's topology in ascii: the seed fanning out to each peer's lane, the coefficients
each lane's instructions leave, the lanes merging at home, a repeat's back edge.

```
      ┌─►//0─{10}─{1}─┐
{15}──┼─►//1─{2}──{1}─┼─►//local─{3}─{1}
      └─►//2─{3}──{1}─┘
```

The drawing is derived from data, and the portal draws from the same data. `explain()>>ext/topology` answers
`[flow => …, format => …]`, and `Topology.java` (Marko, 2026-11-20) rules that "the topology is data, its drawing is
derived": the `flow` travels, the `format` is one rendering of it. The portal never parses the ascii; it draws the
`flow`, as the TUI does.

- **What exists.** `ui/explain-flow.js` reads the flow into a model (runs, fans of lanes with their places and
  coefficient stages, a lane's nested plan, loops), pinned by `test/explain_flow_test.js`, and draws it as nested
  boxes. The model is the hard part, and it is done.
- **The case it must handle.** `start?hop=4(0).{0,2000}plus(1).explain()>>format` over four peers (Marko's capture,
  2026-12-04) is a tree reduction four hops deep: 2001 objs split 1067/534/267/133 across `//localhost:8777`,
  `//192.168.1.37:8555`, `//192.168.1.72:8555` and `//0.0.0.0:8555`; every lane with hop budget left plans again
  and fans out again, down to shares of `{3}` and `{1}`; the sums merge back up (`{38}`, `{303}`, `{1067}`) to
  `{2001}` at `//local`. In ascii that is a drawing about 200 columns wide, and it grows with every hop and peer.
- **What the widget adds.** SVG: one track per lane, labeled with the peer's name as the planning machine's network
  calls it, coefficient nodes along it; the fan-out, the merge at home and a repeat's back edge as paths. Beyond
  the ascii:
  - **fold by depth:** a lane's nested plan opens in place as a subtree, and a closed subtree is one edge carrying
    its sum, so a four-hop tree reads at whatever depth is useful;
  - **weight:** an edge's width scales with its coefficient on a log scale (`{1067}` beside `{3}`), and a range
    `{0,3}` draws its bounds;
  - **color by host:** one color per peer at every depth, so where each machine works across the levels shows at a
    glance, with a per-host total of what it handled;
  - **the lane's code on hover:** the explanation's branch rows carry each lane's program
    (`start?hop=3(0).{0,1066}plus(1)`) and its remaining hop budget.
- **Live.** The plan states what should flow; the wire trace (`~/network/analyzer/analysis/trace`, per peer
  exchanges and timings) states what did. Watched (§4), it lays measured traffic over the planned edges, so a slow
  or silent peer stands out on the same picture.
- **One flow, two renderings, one set of tests.** The flows `Topology`'s Java tests pin go into shared fixtures
  (as the fURI rows did, `src/test/resources/furi/`) that `explain_flow_test.js` reads too, so the ascii and the SVG
  cannot drift apart.
- **After the refactor** a lane's place is a location (`//0::a::`): clicking a lane opens that peer's card, the host
  rotation of §8.

It is a typed widget for an explanation, and it can come early: it needs the widget host (§11, phase 1), not the
machine side.

### 5.4 The analysis widget — any obj, measured

metatron already measures objs: an `analyzer::T` attaches to any obj and folds the events that touch it with
commutative monoid operators (counts add, maxima take the max), into one shape, `analysis::T`. The rules are in
`processor-computer-analysis.md` §7. The portal shows them as a standard widget, **analysis**, on every card.

- **Read.** An analyzer sits at its owner's address: a component's at `~/<component>/analyzer`, a computer's at
  `/processor/computer/<id>/analyzer`. A data address is read through `?analq`: `*<addr>?analq` (that obj),
  `*<addr>/+?analq` (its children), `*<addr>/#?analq` (the subtree). The widget reads the card's vid that way.
- **Attach and detach from the card.** A space measures itself always; a single address is tracked only after an
  explicit opt-in, `<addr>?analq -> analysis::[=>…]`, whose keys name the stats to keep. The card's **measure**
  action writes that rec and its detach writes `noobj`, so measuring an obj is a click and costs nothing until then.
- **Live.** The analysis is the push source §7 needs: `~/+/analyzer/analysis?subq` already publishes each
  analyzer's reading once per `step` (250 ms by default). The widget renders on publication, never on a timer.
- **A function, profiled, while it runs.** An analyzer attached to an instruction of a running job measures that
  instruction alone, as `profile()` measures a whole evaluation (the `profile_report::T` keys: apply, flow, per_inst,
  resolve, rewrite, repeat). The explain table and the topology widget (§5.3) show each instruction's reading
  beside its row and its node: a profiler at the level of a single function, live.
- **Click an instruction, attach an analyzer.** Every instruction the portal draws, an explain row, a topology
  node, an instruction in the editor or in an answer's text, carries one action menu: explain it, read its docs
  (`?docq` of its tid), **attach analyzer::T**, detach. Attaching writes the opt-in at the instruction's address
  in the running job; from then on its reading sits beside it as a small live badge (count, time) that opens the
  full analysis. The hook exists: `explainBadge` in `ui/explain-flow.js` is applied by whoever holds the code,
  "the same call everywhere", so the menu is that badge grown up, not a feature of each widget.
- **Red when it throws.** A fail is an event like any other, and a count of fails is a monoid too. When an
  attached instruction's fails rise, its badge turns red and shows the latest `fail::T` (its message and its cause
  chain), which opens as a card of its own; the processor keeps the fail objs (`~/processor/fail`, `::proc/fail`
  after the refactor). On the topology widget the lane that holds the instruction turns red with it, so a failing
  peer stands out in the cluster picture, and the merge node above it says how many of its lanes are failing.
- **Merged across the cluster.** Commutative monoids merge in any order, so the readings of several machines fold
  into one with the same operators that made them. A fan card's analysis (`//+::#/x?analq`, §8) is the cluster's,
  and on the topology widget a merge node's reading is exactly the sum of its lanes'.
- **Not an observer loop.** A processor that profiles measures every evaluation, including the deliveries of a
  subscription to its own analysis, so a subscriber never lets it go quiet (found 2026-11-14, bounded by `step`).
  The widget subscribes on a session whose evaluations are not profiled, or the analyzer leaves deliveries out.

### 5.5 The algebra widget — every algebra that exists

The goal (Marko): show all the algebras metatron has. The reason is how people learn: a person who writes a
data-processing job and sees it explained in abstract algebra learns the algebra through code they already
understand, its rings, monoids and lattices doing the work in front of them. They are already in space, as data:

- **A type's declarations.** `*rec?decq` answers `decs::[obj=>rec::T, theory=>[…]]`: one entry per role the type
  plays, each an instance of a theory whose fields are the type's own instructions and constants.

  ```
  ring=>ring_theory::[add=>!*</m/inst/plus?rng=/m/rec&dom=/m/rec>,
                      mul=>!*</m/inst/mult?rng=/m/rec&dom=/m/rec>, zero=>[=>], one=>[id()=>id()]]
  lattice=>lattice_theory::[meet=>…, join=>…, bottom=>[=>]]
  ```

  `rec` is a ring, an additive group, additive and multiplicative monoids, a commutative monoid, a lattice and a
  multi-graph (with `converse`); `int` is a ring, its groups and monoids, and a poset (`order=>id()`).
- **The theories.** Each lives at `/m/theory/<name>` and declares its slots and its laws by name:
  `*ring_theory` is `theory::T[?[add=>inst::T, mul=>inst::T, zero=>…, one=>…, {?}law=>[monoidic, unit,
  commutative, involution, left_distributive, right_distributive]]]`, and its `?docq` states the theory in LaTeX
  (`\(\langle R, +, \cdot, 0, 1 \rangle\)`, distributive on both sides), which the portal's lazy MathJax renders.

The widget reads those and shows them two ways:

- **From a type to its algebras.** On any card, the obj's type's declarations: one block per role, with the
  theory's statement in math, its operators (each an instruction with the §5.4 menu: docs, explain, attach an
  analyzer), its constants, and its laws by name with their statements. Later, a law can be checked live: the
  machine evaluates it on sample values of the type and the law turns green or red, because the laws are the spec.
- **From an algebra to every type that has it.** The theory space (`/m/theory/+`) as a directory (§5.2), and the
  whole picture as a table (§5.1): types down the side, theories across the top, each cell the role a type plays
  in that theory and the instructions that play it. A theory's own slots show what it contains (a ring is an
  abelian group and a monoid, distributive), so the theories also draw as a lattice of their own.
- **In play.** metatron is layers of coupled algebras, and an expression shows them at work. The explanation
  already writes an expression as math: `explain()>>equation` answers `([a=>1]+[b=>2])·[c=>3]` for
  `[a=>1].plus([b=>2]).mult([c=>3])`, and for a distributed chain the plan it runs
  (`Σ(g·g) = Σₚ Σ((Δₚg)·g)`). The explain card shows that equation typeset, and every operator in it links to the
  role it plays for its operands: `+` here is rec's `ring.add`, `·` its `ring.mul`, each with the theory's laws.
  The layers are visible as layers: the same `+` on a rec's values is int's `ring.add`, so a program over recs of
  ints shows two rings coupled, one inside the other. A distributed equation's `Σₚ` is the topology widget's fan
  (§5.3), the same plan in another notation.

## 6. The edit widget — change an obj and write it back

1. **Load** the obj's x-mtron text (the structural form, not the ui form, which clips).
2. **Edit** in a code editor. Start with no dependency: a `<textarea>` with the highlight.js layer the console
   already uses. Move to CodeMirror 6 (an ES module build kept under `docs/website/js/vendor/`, no outside request) when
   editing wants more: folding, the instset's signatures as completion, error marks.
3. **Check** before writing: the serializer parses the text in the browser, and a parse error is shown at its
   position, so a malformed obj never reaches the machine.
4. **Write** `<vid> -> value` through `write`. The vid is the obj's own address, so the write lands where the obj
   came from; a rec field written alone is `@vid/field >>= value`, the same write-back path
   `space-native-guis.md` uses for its cells.
5. **Conflict:** before writing, read the obj again; if it changed since it was loaded, show both and let the
   person choose, instead of silently overwriting. (Later, `watch` makes the change visible as it happens.)

## 7. Push, not polls

A panel read is a compile on the machine (the panels' own comments say a busy machine "drowns in its own polls").
`watch` should be pushed where the machine can push: a `?subq` subscription feeding an `SseStream`, which was built
for exactly that producer. Analyses already publish this way (§5.4), so they are the first stream to carry. A widget then renders when the value changes instead of asking every few seconds.
Polling stays as the fallback, with today's rules: one read in flight, back off when the machine is slow, idle off
screen.

## 8. Locations — one card, any host (after the refactor)

With the machine part in the uri, a card's address is a location plus data: `//ginger.local::a::/usr/dr/today`.
The JS fURI reads the machine part too (the port is committed and waits for the refactor), so it keeps the three
apart (`host()`, `machine()`, the data):

- **Rotate the host.** Swap only the host and the same widget shows the same data on another machine:
  `uri.host('chibi.local')` keeps the machine part and the data. The server tabs become the host component of the
  cards on screen, not separate pages.
- **Fan across the cluster.** A card whose location is a pattern, `//+::#/usr/dr/today`, shows the same data on
  every host and machine that has it, one row per match (the machine answers the read; `test()` decides the
  members). Moving through the data path of a fan card moves every row at once.

## 9. Widgets in space

A typed widget is an `as` row whose body answers the widget's module text. Its code lives in space, so a person can
write one, a boot file can declare one, and a machine carries its own.

- **Loading, best first.** (a) An http route serves widget modules with `Content-Type: text/javascript`
  (`MIME.MIMEType.TEXT_JAVASCRIPT` exists), so the browser imports them natively: `import('/widget/<tid>.js')`,
  cached by the browser, allowed by a strict content security policy (`script-src 'self'`). (b) Until that route
  exists, the module text comes over the session and is imported from a `Blob` URL (`script-src blob:`).
- **One contract both ways:** the default export is a custom element class (§3); the import map gives it the SDK.
- **The type chain is the machine's job.** The browser asks for the widget of an obj; the `as` graph answers with
  the most specific row. A refinement inherits its parent's widget unless it declares its own.

## 10. Trust

A widget runs with whatever its page can reach, and the portal holds sessions to every machine it has open. Three
tiers:

1. **shipped** with the portal (`/js`): trusted, as today;
2. **from the machine that serves the page:** trusted like the page;
3. **from any other machine or person:** run in a sandboxed iframe (`sandbox="allow-scripts"`, no same origin),
   given a machine context over `postMessage` that is narrowed to its card's obj, so it cannot read or write
   elsewhere.

## 11. The move, in phases

1. **The widget host.** Custom element hosts; today's factories wrapped; the machine context replaces `api`.
   Nothing changes on screen.
2. **Abstract and standard widgets:** table, tree, directory, form, edit (text and json exist), each taking a
   tweak rec.
   The topology widget (§5.3) can land here: its model exists.
3. **The machine side:** the widget media type and its `as` rows, the answer to "which widgets", tweak recs
   cascading down the type chain, and one panel moved into space as the proof. The wire panel is the candidate: one
   read and a poll, no bespoke dependencies. The fsspace picker, the memory spaces and the machine tree become
   directory tweaks.
4. **The rest of the panels** move into space; `mtron-obj-panels.js` shrinks to the standard widgets.
5. **Push:** `watch` over `?subq` and `SseStream`, analyses first; then the analysis widget's measure/detach and
   per-instruction readings on the explain and topology widgets (§5.4).
6. **Locations:** host rotation and fan cards.

## 12. Open

1. **The media type's name.** `application/x-mtron-portal` (Marko's spelling) for the widget leaf, beside
   `application/x-mtron` and `application/x-mtron-ui`?
2. **Where a widget's module text lives:** in the `as` row's body, or as a str obj at an address the row reads
   (a widget space keyed by tid), which an http route can serve directly.
3. **Trust:** confirm the three tiers, and whether a person's own widgets (tier 3 by origin) may opt into tier 2.
4. **The editor:** zero-dependency first, CodeMirror 6 later, or CodeMirror 6 from the start.
5. **Widget state** (a table's sort, a tree's open nodes): kept on the card in the page obj, in the browser, or not
   at all.
6. **The tweak rec's keys** for each abstract widget, and how a refinement removes a key it inherits (a merge
   cannot express "less").
7. **An instruction's address** for attaching an analyzer in a running job: its position in the computer's code,
   the inst's own vid, or what the explanation's row names; and whether an analyzer attached to an instruction
   follows it when the job ships a lane to a peer (§5.3), so a lane's readings come back with its flow.
8. **Reading every algebra at once:** whether a pattern read of the declarations (`?decq` over the type space)
   answers them all, or the widget walks the types it knows; and where a law's statement lives (the theory's
   `?docq` today), so a live law check can evaluate it.
