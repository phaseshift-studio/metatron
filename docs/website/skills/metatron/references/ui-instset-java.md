---
name: metatron-ui-architecture
description: Architecture of the metatron UI subsystem (Widget, Style, FloatingSurface, rec-backed widget state via SpaceRec, uiInstSet type registration).  Reference for agents creating or modifying widgets.
---

# Metatron UI Architecture

## Package map

```
isa.mach.type.ui
  Widget.java              ← interface: run(), format(), style(), floatAt()
  Stylable.java            ← Style inner class: border, anchor, width, height, scroll, top, left, zIndex, floatAt(), hasFloat()
  ScrollView.java          ← viewport windowing math (windowVertically/windowHorizontally/maxX/maxY) shared by FloatingSurface and widget-owned viewports
  Border.java              ← border constants (simple, continuous, rounded, none, hash, etc.)
isa.mach.type.ui.widget
  FloatingSurface.java     ← terminal-absolute rendering + Anchor enum + Slot + scroll tracking
  AccordionWidget.java     ← collapsible text panel (primary example)
  MenuBarWidget.java       ← top-pinned menu bar; renders at max z-index so it is never overlapped
  PanelWidget.java         ← simple bordered text panel
  TableWidget.java         ← tabular data
  TreeWidget.java          ← tree display
  SelectorWidget.java      ← interactive cursor-based selection
  Selector.java             ← selector with attachment
  AbstractWidget.java       ← base for interactive widgets (raw mode, key handling)
  GridWidget.java           ← widget grid layout
  MatrixWidget.java         ← grid of glyphs (lst of lsts), one-cell incremental repaint
  CardWidget.java           ← simple card
  WidgetCanvas.java         ← pane-bounded absolute/relative render helper
  Utilities.java            ← runCursorLessWidget, key constants
isa.mach.type.ui.console
  Console.java              ← REPL, terminal, pane tree, FloatingSurface integration
  StatusLine.java           ← terminal status bar
  Highlighter.java          ← syntax highlighting (language tokens + blocks) + visualLength/unformat
  Hotkeys.java              ← keystrokes typed while a job holds the console (alt+b, [q], type-ahead)
  CommandPalette.java       ← see isa.mach.type.ui.console.menu
isa.mach.type.ui.console.menu
  CommandPalette.java       ← : commands, builtin shortcut keys
isa.mach.type.ui.graphitty
  Graphitty.java            ← {{macro}} DSL → ANSI escapes, incl. {{syntax:lang}} blocks
isa.mach.type.ui.tmux
  Pane.java                 ← tmux-style split pane
  PaneNode.java             ← pane tree interface
  SplitContainer.java       ← pane split container
  SplitLayout.java          ← HORIZONTAL/VERTICAL split direction
isa.mach.type.ui.tool
  ExplainTool.java         ← drill-down code inspector (Tab on code in REPL)
  TraceTool.java           ← fail cause-chain explorer (:trace toggle)
  ProfileTool.java         ← instruction profiler (ExplainTool delegate)
  InstSelectorTool.java    ← instruction selector for dot-completion
  fURISelectorTool.java    ← URI/folder selector for wildcard completion
  TypeDiffTool.java        ← type diff visualizer
  TreeSelectTool.java      ← interactive tree browser with nested obj inspection
  SwipePanelWidgetTool.java ← left-right swipe panel for browsing a stream of objs
  ModalTool.java          ← modal popup panel (title + body), dismiss on space/enter/ctrl-d
isa.mach.ui
  uiInstSet.java            ← mtron type/instruction registration for all UI types
isa.m.type.reflect
  SpaceRec.java             ← widget base: one read path (read()), one write path (put()), no reflection
  JRec.java                 ← Java-backed mtron rec (frozen; clients: Console/Pane, Rewriter)
```

## 1. Widget interface (`Widget.java`)

Every widget implements `Widget<W> extends Stylable<W>, AutoCloseable, Runnable`.

Key methods:

```java
// Present this widget.  Default: checks style.hasFloat() →
// floatAt() + surface.render()  OR  Graphitty.out(format()).
// Interactive widgets (Selector, ExplainTool) override with modal loop.
default void run()

// String representation (for rendering).  Subclasses MUST override.
String format()

// CSS-style float positioning on any widget.
default W floatAt(FloatingSurface surface, int row, int col)

default W floatAt(FloatingSurface surface, Anchor anchor, int width)

default W floatAt(FloatingSurface surface, Anchor anchor, int width, int top, int left)

default W unfloat(FloatingSurface surface)
```

**Consolidation note:** `display()` was removed — `run()` is the single presentation method.

**Who draws:** `run()`'s default renders, but `AbstractWidget` overrides it with raw mode + attachment
only. So a widget under `AbstractWidget` appears on screen only if it overrides `run()` itself (`MenuBarWidget`,
`Selector`, `SelectorWidget`, `GridWidget`, and every tool do) or is drawn by a parent
that holds it (a line widget is drawn by its `MenuBarWidget`). Displaying a lone line widget prints
nothing — by design, not a bug.

**`chromeLines()`** — defaults to 1 if a border is configured, 0 otherwise. Widgets with column headers or status bars
override to add their own. Used by `FloatingSurface` to preserve structural chrome when the `height` cap clips body
lines.

**`rowCount()` / `rowString(int)` / `rowStrings()`** — defaults that split `format()` output by `\n`. Selectors iterate
over these for cursor navigation; a widget that wants column-aware selection should either override them or attach a
`TableWidget`.

## 2. Widget state — the rec is the only home (`SpaceRec.java`)

A widget's state is its rec and nothing else. `SpaceRec` is the base that enforces it, with two rules:

```java
// one read path — the space's copy when the rec is anchored, the local map otherwise
protected Map<Obj, Obj> read()

// one write path — at(key, value, MUTABLE): installs in the rec and saves it to the space
protected void put(final Obj key, final Obj value)
```

What follows from those two rules:

- **Read once per pass, pass the map down.** `read()` hits the space when the rec is anchored, so
  `format()` does one `read()` and derives everything from it (`get(fields, key)`,
  `getStr`/`getBool`/`getInt`/`getLines`). A render never reads per cell, per line or per call.
- **Walk values with `forEachValue(Obj, Consumer)`.** `stream()` over a `Lst` yields the *list*, not its
  members, so a caller that meant to walk members silently gets one value — a whole row read as a single
  cell, a body read as no lines at all.
- **Never shape-inspect a read.** `str`, `str{*}` (a coefficient: many str *values*) and `lst[str]::T`
  (one value that is a list) are three different types; `getLines` reads all three and
  `getBool(fields, key, fallback)` normalizes what it finds.
- **No state fields.** A Java field holding rec data goes stale the moment the rec changes — and the
  widget object is re-created from the rec on every update, so a field cannot even survive that. What
  may stay in Java: collaborators, per-render scratch, and the identity of the rec being rendered (view
  state such as scroll lives in `FloatingSurface` slots, not in the widget).
- **A key a widget reads should be declared by its `Type`** (`uiInstSet`), which also puts a value type
  on it. Rec patterns are open, so an undeclared key *works* — which is exactly why it needs the
  declaration to be a contract rather than a habit.

```java
public class MyWidget extends SpaceRec<MyWidget> implements Widget<MyWidget> {

    private static final Obj K_BODY = uri(BODY);

    public MyWidget(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
        super(jvm, tid, vid);
        readStyle();                                        // materialise defaults INTO the rec
    }

    private void readStyle() {
        final Obj s = this.get(this.read(), STYLE_KEY);
        final Style<MyWidget> style = Style.isStyle(s) ? Style.from(s) : Style.empty();
        style.stylable = this;
        this.put(STYLE_KEY, style);
    }

    @Override
    public String format() {
        final Map<Obj, Obj> fields = this.read();           // ONE read for the pass
        return this.getStr(fields, K_BODY);                 // typed, normalized
    }

    public MyWidget append(final String line) {
        final Map<Obj, Obj> fields = this.read();
        this.put(K_BODY, str(this.getStr(fields, K_BODY) + line));   // read-merge-write
        return this;
    }
}
```

**Historical note.** Until the 2026-07 widget pass this section documented two JRec models: *Model A*,
where `jvmRead()`/`jvmWrite()` were called ad hoc and `@JRecElement` fields were declared "metadata for
mtron introspection only" while Java went on reading them; and *Model B*, where the Java fields **were**
the store and a `sync()` method arbitrated against the rec using a `javaPopulated` flag (before that
flag, `TableWidget.sync()` destroyed Java-constructed tables, because the JVM round-trip changes
container types). Both models are gone — `AccordionWidget`, `PanelWidget`, `TreeWidget` and
`TableWidget` are `SpaceRec`s with no state fields, and builders such as `addRow()`/`addMetadata()`
write rec keys.

### What the migration removed, widget by widget

| widget                                            | state fields before                                                               | now                                                                 |
|---------------------------------------------------|-----------------------------------------------------------------------------------|---------------------------------------------------------------------|
| `AccordionWidget`                                 | `cursor`, `style`, `lastRenderHeight` + rehydration helper                        | none; body/toggle latch in the rec                                  |
| `PanelWidget`                                     | `cursor`, `maxWidth`, `style`                                                     | none; wrap width is the style's `width`                             |
| `TreeWidget`                                      | `rows` (a render cache), `style`, `forceExpand` (Java-only, lost on re-hydration) | none; `expand` is a rec key (`uri{*}` of branch uris)               |
| `TableWidget`                                     | `headers`, `table`, `metadata` (`@JRecElement`), `style`, `javaPopulated`         | none; `header`/`row`/`metadata` are rec keys                        |
| `AbstractWidget` (and every widget/tool under it) | six `jvmWrite()` call sites, two style reads through `at()`                       | `put()`/`read()`; `size` and `eraseWidget()` were dead and are gone |
| `Console`, `Pane`, `RewriterBuilder`              | many `@JRecElement` fields                                                        | unchanged — `JRec` is frozen; these are its only remaining clients  |

Two traps that came out of that pass, both worth knowing before you touch a widget:

- **`at(key, value)` is not a write.** Two-arg `at` is the *immutable* form: it clones the rec with the
  key set and returns the clone, so `this.at(k, v);` writes nothing. Use `put(k, v)`. This is exactly
  how `SwipePanelWidgetTool(Lst)` came to build a swipe panel with no `obj` for months.
- **`JRec.jvm()` returns a copy** (it folds annotated fields and methods into a temp map), so
  `jvm().put(...)` on a JRec subclass is a silent no-op. On a `SpaceRec` the map is the rec's own. If
  you are on a JRec-backed class (Console, Pane, Rewriter), write through `put`/`jvmWrite`.

## 3. Style system (`Stylable.Style`)

Style is a JVM-backed rec. Fields:

| Field           | Type            | Description                                                                                                                                                                                   |
|-----------------|-----------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `border`        | uri             | simple, continuous, rounded, none, thick, hash, asterisk, period                                                                                                                              |
| `background`    | str             | Graphitty color macro e.g. `{{[R]}}`                                                                                                                                                          |
| `foreground`    | str             | Graphitty color macro e.g. `{{g}}`                                                                                                                                                            |
| `highlight`     | str             | Syntax a widget colorizes its own body lines with — a `conf/nanorc` token (`mtron`, `java`, `python`, `txt`).  A line carrying a `{{syntax:…}}` tag is left to the whole-body pass (§ 4, § 9) |
| `divider`       | str             | Column/row divider char                                                                                                                                                                       |
| `headerDivider` | str             | Header divider char                                                                                                                                                                           |
| `pointer`       | str             | Selection pointer e.g. `{{r}}>`                                                                                                                                                               |
| `anchor`        | uri (coproduct) | top_left, top_middle, top_right, middle, bottom_left, bottom_middle, bottom_right                                                                                                             |
| `width`         | int             | Display width in columns; 0 = natural                                                                                                                                                         |
| `top`           | int             | Row offset from anchor edge (CSS top)                                                                                                                                                         |
| `left`          | int             | Column offset from anchor edge (CSS left)                                                                                                                                                     |
| `leftMargin`    | int             | Left margin                                                                                                                                                                                   |
| `rightMargin`   | int             | Right margin                                                                                                                                                                                  |
| `topMargin`     | int             | Top margin                                                                                                                                                                                    |
| `bottomMargin`  | int             | Bottom margin                                                                                                                                                                                 |
| `height`        | int             | **Viewport** height in rows; 0 = natural. Content taller than this is windowed (header/chrome pinned, newest lines at the bottom) and scrolls — nothing is discarded                          |
| `scroll`        | union/uri/bool  | Which axes may scroll: `scroll=>union(x,y)` (both, the default), `union(y)` (vertical only), `none`/`false` (off)                                                                             |
| `scrollX`       | int             | Initial horizontal scroll offset (column at the left edge)                                                                                                                                    |
| `scrollY`       | int             | Initial vertical scroll offset (body row at the top); 0 = follow the newest content                                                                                                           |
| `zIndex`        | int             | Render order among floating widgets: higher = drawn later (on top). Default 0. Menu bars use `Integer.MAX_VALUE`.                                                                             |
| `focus`         | str             | Focus highlight color (Graphitty code, e.g. `{{r}}`) applied to the focus marker of the active widget                                                                                         |
| `focus_token`   | str             | Marker char drawn at the focused widget's top-left corner (default `▶`)                                                                                                                       |

Float-related:

```java
style.floatAt(anchor, width, top, left)  // configure floating
style.

hasFloat()                          // true if anchor is set
style.

anchor()                            // returns Anchor enum
style.

width()                             // display width override
style.

top() /style.

left()                // offsets
style.

unfloat()                           // clear floating config
style.

zIndex(n)                           // render order: higher z = drawn on top of lower (default 0)
style.

focus(color) / focus()             // focus highlight color (Graphitty code)
style.

focusToken(token) / focusToken()  // focus marker char (default ▶)
style.

focused(bool) / focused()         // transient keyboard-focus flag

style.scrollAxes() / scrollAxes(mask)   // SCROLL_X | SCROLL_Y | SCROLL_XY | SCROLL_NONE
style.scrollableX() / scrollableY()     // axis predicates
style.scrollX() / scrollY()             // seeded offsets (a viewport opens partway into the text)
style.scrollTo(x, y) / scrollBy(dx, dy) // write the offsets
```

`scrollAxes()` parses the declaration tolerantly (`union(x,y)` arrives unevaluated — `=>` quotes
it — so the text, uri, bool, lst and rec forms all resolve to the same axis mask;
`Style.parseAxes(Obj)` is the entry point).

Text utility:

```java
Style.wrapLines(List<String> lines, int maxWidth) →List<String>
// Splits lines at word boundaries to fit maxWidth visual chars.
// Any widget with text content can call this.
```

## 4. FloatingSurface + Anchor

```java
// Terminal-absolute rendering surface.  Draw AFTER pane content.
FloatingSurface surface = new FloatingSurface(terminal);

// Pin a widget:
surface.

add(widget, row, col);                       // absolute
surface.

add(widget, anchor, width);                  // anchored
surface.

add(widget, anchor, width, top, left);       // anchored + offsets

// Anchor enum: TOP_LEFT, TOP_MIDDLE, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_MIDDLE, BOTTOM_RIGHT
// Anchor.parse("top_middle") → TOP_MIDDLE  (also "tm", "tl", "tr", "bl", "bm", "br")

// Render cycle (automatic):
surface.

render();  // \033[s → draw all (z-sorted) → \033[u (preserves cursor)
surface.

remove(widget);  // unpin + clear area
surface.

clear();         // remove all
```

**Console integration** is automatic:

```java
Console.LOCAL_INSTANCE.getFloatingSurface()  // shared instance
// Rendered at every prepareForInput() + renderPanes()
// Widget.run() also calls render() for immediate display
```

### Rendering semantics

- **Width-scoped clearing** — each widget's previous footprint is tracked as `prevHeight` **and** `prevWidth`. Stale
  content is cleared with width-bounded spaces, never `\033[K` (erase-to-end-of-line), so a widget anchored at one
  column can never blank a widget anchored at another column on the same rows (e.g. a tall `BOTTOM_RIGHT` accordion
  under a `TOP_LEFT` widget). Shrink (a taller/wider prior render) is cleaned within the old footprint only.
- **Scroll compensation** — console output is written at the bottom and scrolls the terminal, carrying bottom-anchored
  widgets up the screen. The render thread counts newlines in every `writeToTerminal` write (all console output flows
  through the serialized bridge) and each render pass erases every widget's previous representation *at its scrolled
  position* (`oldLastRow − scroll`), width-scoped. Without this, stale copies rise row-by-row with each output line.
- **z-order** — `renderInternal` draws widgets sorted by `style.zIndex()` ascending (stable sort — equal-z widgets keep
  their current order). Higher z paints on top when regions overlap. `MenuBarWidget.run()` sets
  `zIndex(Integer.MAX_VALUE)` so the bar is never overlapped.

### Backgrounding a busy console (`<alt>+b`)

A console line runs its `SwarmMachine` **on the repl thread**: `executeMtron` starts the machine
with `applyAsync()` and then waits on its future. Forgetting to thread a long agent prompt therefore
parks the repl — the keyboard looks dead even though the machine is already on its own thread.

`Console.awaitForeground(mach, future, line)` replaces that wait. It polls the future every
`FOREGROUND_POLL_MS` (120 ms) while a **watcher thread** (`Console.watchTerminal`, a platform
`CoreThread`) reads the terminal and classifies each keystroke through `Hotkeys`:

| Key      | Effect                                                                              |
|----------|-------------------------------------------------------------------------------------|
| `alt+b`  | **detach** — hand the running job to the background and return to the prompt        |
| `ctrl+c` | stop the job (raw mode can disable sigint on some terminals — this is the fallback) |
| `[q]`    | cancel the stream — only honored once the cancel offer has been printed             |
| any text | kept as the next prompt's seed buffer, so typing ahead of a long job is never lost  |

**Why a watcher thread and not a poll loop.** Two terminal facts force the shape:

- Outside `readLine()` jline has restored the tty's **cooked** attributes, so keystrokes are
  line-buffered and a lone `alt+b` never arrives — `awaitForeground` therefore holds
  `terminal.enterRawMode()` for the life of the job (jline saves/restores its own attributes around
  each `readLine`, so handing the cooked attributes back afterwards is what it expects).
- `NonBlockingReader.read(timeout)`/`peek(timeout)` cannot be used for polling: with `timeout == 0`
  (`read()`) a raw-mode read never expires at all, and in cooked mode even `peek(1)` blocks in the
  pty's native read. So the blocking read lives on the watcher thread — never on the repl thread —
  and uses a **bounded** `read(WATCH_READ_MS = 100)`.

**The handoff is ordered** (`beginWatch`/`endWatch`/`releaseTerminal`, all under `watchGate`).
A read that is still pending when the cooked attributes go back becomes a *blocking cooked* read
that eats the user's next keystroke — in practice the escape byte of an arrow key, leaving its tail
in the line as literal text (the classic `OA` in the prompt). So the watcher is told to stop, the
prompt waits (bounded by `WATCH_HANDOFF_MS`) for it to leave its read, and only then are the cooked
attributes restored.

**Escape sequences are swallowed whole.** `Hotkeys` is a pure, terminal-free state machine (`NORMAL → ESC → CSI`): the
detach combo is `\e b`, arrows/function keys/unknown alt-combos are
consumed and dropped, `DEL`/backspace edit the kept text, and a keystroke is only ever *taken* when
the watcher owns the terminal. A read that expires (`READ_EXPIRED`) drops a half-seen sequence, and
a sequence already in flight is finished even after the job ended (`Hotkeys.inSequence()` keeps
`beginWatch` true) — either way no fragment can reach the next line as text. `alt+b` is deliberately **not a keymap
binding**: jline's emacs map owns `\eb` (backward-word) while the prompt is live.

Detaching does not touch the job — it keeps its thread, keeps updating widgets, and stays
addressable at its own vid (machines live under `/sys/machine/<n>`, spawned threads under
`/sys/thread/<uuid>`; the banner echoes it). What changes is the console's *attention*:
`detachForegroundJob` clears both interrupt handles (`Console.machine` and `activePane.machine()`)
so ctrl-c at the returning prompt cannot kill it, and starts a "background result collector" thread
that prints the job's result when it halts. The rest of the current input (later `;`-separated
segments) is abandoned with the backgrounded turn.

```java
console.backgroundJobs()       // detached jobs still running, in detach order
console.backgroundJobVids()    // their vids (each addressable, e.g. /sys/machine/2)
console.stopBackgroundJobs()   // stop them all — returns the count
```

**Testing it.**  `bin/metatron-console` boots a console-only VM in a pty and plays a step script at
it (`bin/metatron-docker build console --steps bin/test/console-smoke.steps`), which is the only way to
exercise the raw-mode path — see AGENTS.md → "Driving the console in a pty".

`:bg` lists them, `:bg stop` stops them. The decision table lives in the terminal-free
`Console.foregroundStep(detach, interrupt, cancel, userMode, nowMs, offerAtMs)` → `{WAIT, DETACH,
INTERRUPT, CANCEL, OFFER_CANCEL}`: detach beats everything, ctrl+c beats cancel, and a widget on
screen (`userMode`) suppresses the cancel offer, as before.

### Widget focus & keyboard resize

Floating widgets can be cycled and resized from the keyboard, mirroring the console pane
system (`activePane` ↔ `activeWidget`).

**Keys** (bound in `CommandPalette.bindKeys()`):

| Keys              | Action                                                                                            |
|-------------------|---------------------------------------------------------------------------------------------------|
| `alt+w`           | cycle focus to the next floating widget (wraps)                                                   |
| `alt+^` / `alt+v` | grow / shrink focused widget height (±1 row)                                                      |
| `alt+>` / `alt+<` | grow / shrink focused widget width (±4 cols); falls back to pane resize when no widget is focused |

Colon commands: `:next-widget`, `:prev-widget`, `:focus-widget [name\|off]`, `:widgets`
(lists floating widgets, active one marked — same pattern as `:panes`), and `:keymap`
(which builtin shortcut key is currently held by the console vs shadowed by a later binder).

**Key durability (reassertion)** — the five shortcut sequences above are *reasserted
builtins*: `CommandPalette.bindBuiltin` registers handler identity with the console
(`console.registerBuiltinKey(seq, handler)`), and `Console.prepareForInput` calls
`reassertBuiltinKeys()` **before every prompt** — restoring any sequence a later binder (a menu line key, a tool)
shadowed, by identity comparison on the shared `"main"` keymap (`Console.reassertBuiltin(keyMap, registered)`). A shadow
can therefore only last until
the next read — never across turns. This matters because the jline fork **pre-binds `\e<` = beginning-of-history and
`\e>` = end-of-history on its emacs map —
both silent**: an unowned `alt+<` / `alt+>` does nothing visible (it quietly jumps the
prompt history), which is exactly what "the key is dead" looks like.  `:keymap` shows the
current owner of each builtin sequence and the total escape-sequence binding count.

**Which edge moves is decided by the slot's anchor** — the anchor pins one edge, the free
edge does the moving: a bottom-anchored widget's **top** edge lifts on `alt+^` (grow height);
a left-anchored widget's **right** edge extends on `alt+>` (grow width), while a
right-anchored one pulls in its **left** edge; top-anchored widgets are the mirror image (their bottom/right edges are
the free ones).

**Focus registry** lives on the `Console` (analogous to `activePane`):

```java
console.hasFloatingWidgets()
console.getFloatingWidgets()           // deterministic order (FloatingSurface.widgets())
console.getActiveWidget()              // the focused floating widget (null = none)
console.focusWidget(w)                 // set focus (null clears)
console.nextWidget() / prevWidget()    // cycle focus (wraps)
console.growActiveWidgetWidth() / shrinkActiveWidgetWidth()   // ±4 cols (WIDGET_WIDTH_STEP)
console.growActiveWidgetHeight() / shrinkActiveWidgetHeight() // ±1 row (WIDGET_HEIGHT_STEP)
```

Focus is tracked by a **stable key** — `FloatingSurface.widgetKey(w)` (the widget's `vid`,
e.g. `think_widget`, with an identity fallback for vid-less widgets) — rather than the
instance: a floating widget is re-hydrated into a fresh instance on every `.display()`
update, and the key is what keeps focus and resize durable across re-floats.
`FloatingSurface.setFocusKey(key)` is the presentation hint the render pass consumes.

**Geometry durability** — the slot (not the widget instance) owns the live geometry:

- `FloatingSurface.nudge(w, widthΔ, heightΔ)` mutates `slot.targetWidth` (clamped to
  `[10, terminalWidth]`) and the slot's effective height cap (clamped to ≥3 rows), also
  refreshes the live `style.width()` for content-shaping widgets (e.g. `AccordionWidget`
  body wrap), and re-renders.
- On re-float, `add(widget, anchor, width, top, left)` carries the replaced slot's
  `targetWidth` and `heightCap` into the new slot — the rehydrated instance's (un-resized) `style.width()`/
  `style.height()` must not reset user geometry — and
  back-fills the resized width into the fresh instance's style when its own was unset.
- Rendering resolves the height cap as `slot.heightCap > 0 ? slot.heightCap : style.height()`.

**Focus marker** — `FloatingSurface.renderWidget` draws `▶` in the focused widget's own **top-left corner cell — inside
the box**. Placing the marker inside the widget's erase
region makes ghost markers impossible: whatever owns that cell on the next pass paints over
it, so a marker can never outlive its widget's next draw (a left-of-box marker used to sit *outside* every erase region
and survived re-floats as a ghost). The top-of-pass blank (`markerRow`/`markerCol`) remains as a belt-and-braces sweep.
Related scroll hygiene: the
scroll-compensation erase blanks a **wrap-tolerant band** (4 rows above + 1 below the
computed stale position, scoped to the widget's own columns) — wrapped console lines add
visual rows without newlines, so the true scroll can exceed `scrollAccum` and leave a stale
box copy otherwise.

### Widget scrolling

Every pinned widget is drawn through a **viewport**: the rows it may occupy (its `style.height`
when set, otherwise its natural height capped by the terminal). Content that does not fit is **off the viewport, never
discarded** — the widget's body still holds every line — so the
reader can scroll back to it. That is the whole point: a live `thoughts`/`audit` widget used
to lose the top of its text to the height cap.

The mechanics are deliberately general:

- **`ScrollView`** (pure static math, no terminal) does the windowing:
  `maxY(content, chrome, viewport)`, `maxX(contentWidth, viewportWidth)`,
  `windowVertically(lines, chrome, offset, viewport)`, `windowHorizontally(line, offset, width)`,
  `contentWidth(lines)`.  `FloatingSurface` uses it for every widget, and any widget that owns
  its own viewport (see `ModalTool`) uses the same calls — so scrolling means the same thing
  everywhere.
- **Chrome is pinned.** `Stylable.chromeLines()` (1 when a border is configured, widgets with
  headers/status rows override) rows never scroll; only the body under them does.
- **Tail by default.** A viewport that is not scrolled shows the *newest* content — the legacy
  cap behavior, byte-identical: `offset = maxY` (follow). Scrolling up (or seeding
  `style.scrollY`) drops the follow and holds the reader's **absolute** row, so text appended
  by an ongoing job does not yank the view out from under someone reading earlier lines.
  Scrolling back down to the end restores the follow.
- **One horizontal window per line.** A line that fits is drawn verbatim (color codes intact);
  a shifted or overlong line is drawn as its text window (Graphitty-stripped), which is the
  same treatment the width clip always applied.
- **Tall without a cap** — a widget with no `height` whose content is taller than the terminal
  is windowed to the terminal (`termHeight - 2`) instead of drawing rows off the bottom edge,
  and becomes scrollable. A terminal that reports no usable height (`0`) is not clamped at all.

**The slot owns the scroll place** — exactly like `targetWidth`/`heightCap`:

```java
surface.scroll(w, dx, dy)      // move the viewport (respects style scrollAxes); true = accepted
surface.scrollTo(w, row)       // absolute body row (clamped); drops follow unless at the tail
surface.scrollToTail(w)        // back to the newest content (follow again)
surface.canScroll(w)           // is there anything off the viewport on a scrollable axis?
surface.isScrolled(w)          // scrolled away from the newest content / from column 0
surface.scrollInfo(w)          // "rows 12-31/240 (scrolled) col 3/180" — for status + tests
surface.pageRows(w)            // one page (viewport body rows − 1)
surface.widgetAt(row, col)     // hit test: the topmost widget covering a terminal cell
surface.renderNow()            // render AND wait (decisions that need fresh metrics)
```

`add()` carries `scrollX`/`scrollY`/`follow` across a re-float (a `.display()` update
re-hydrates a fresh instance), and a first float seeds them from `style.scrollX/scrollY`.

> **The slot registry is identity-keyed** (`IdentityHashMap` behind synchronized accessors).
> `Obj.hashCode` is derived from `jvm()` contents (`Obj.Helper.objHashCode`), and a widget
> writes to its own jvm as it renders (an accordion latches its toggle instruction, an append
> lands) — so a content-keyed map silently loses the widget the moment it draws. Iteration
> always goes through `slotSnapshot()` so the lock is never held while calling into a widget.

**Keys** (`CommandPalette.bindKeys()`, all registered as reasserted builtins):

| Keys                  | Action                                                                                                                           |
|-----------------------|----------------------------------------------------------------------------------------------------------------------------------|
| `alt+u` / `alt+d`     | scroll the focused widget's viewport up / down one line                                                                          |
| `pageup` / `pagedown` | scroll it one page (viewport body rows − 1)                                                                                      |
| `alt+,` / `alt+.`     | scroll it one column left / right                                                                                                |
| `alt+0`               | put the viewport back on the newest line (follow again)                                                                          |
| click                 | focus the widget under the pointer; click its header to fold it; click empty terminal to clear the focus and give the mouse back |
| mouse wheel           | scroll the widget under the pointer (or the focused one); a left click on a widget focuses it                                    |

The scroll keys are **chained builtins** (`CommandPalette.chained`): when nothing scrollable is
focused they fall through to whatever previously owned the key (jline's own page/history
bindings), so taking `pageup`/`pagedown` costs the console nothing.

Colon commands: `:scroll [up|down|pageup|pagedown|left|right|top|bottom|line N] [n]` (no argument
reports the focused widget's viewport), and `:widgets` now appends each widget's scroll info.

### The pointer's gesture vocabulary

Any pinned widget can be worked with the mouse (see `Console.clickAt`):

| Gesture                                                                   | Effect                                                                                                                                       |
|---------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------|
| click a widget                                                            | focus it (`Console.focusWidget`), and the pointer is armed for the widgets                                                                   |
| click a widget's own affordance                                           | the widget acts — an accordion's header (its `[-]` / `[+]` included) folds it (see `Widget.onClick`)                                         |
| click terminal with no widget under it                                    | clear the focus **and hand the mouse back to the terminal**                                                                                  |
| wheel                                                                     | scroll the widget under the pointer (or the focused one)                                                                                     |
| **press the focused widget's chevron**                                    | take hold of the widget — the chevron is its top-left cell, so the drag is a translation                                                     |
| **press the focused widget's corner marker** (`◢`, its bottom-right cell) | take hold of its size — the mouse counterpart of `nudge()`                                                                                   |
| **drag with the button held**                                             | the corner follows the pointer (`FloatingSurface.placeAt`) or the box follows the pointer's delta (`FloatingSurface.resizeTo`), both clamped |
| **release**                                                               | park it: a move writes `style => [top=>, left=>]`, a resize writes `width`/`height` — the rec, which is what survives the next `.display()`  |

### Moving and reshaping a widget by mouse

**The handles are painted in the widget's own box**, and that is the whole design:
`FloatingSurface` draws `▶` in the *top-left* rendered cell and `◢` in the *bottom-right* one, so the
cell a user grabs is the geometry the gesture changes — the origin for a move (which makes the drag a
translation, the corner landing where the pointer is) and the far corner for a resize (which makes it a
width/height delta). Neither needs an offset calculation, and targets that small stay safe to hit:
nobody clicks a corner by accident, and the body stays free for selection, scrolling and affordances.
Only the focused widget has handles, and a box drawn one cell wide and tall gets no corner marker
rather than two glyphs on one cell.

The two gestures are one code path with the handle as the difference: `FloatingSurface.handleAt`
returns `MOVE` or `RESIZE` for a cell, and `Console` keeps `{widget, handle, press cell, box at press}`
so a motion is a delta from the press instead of an accumulation of events.

Where the widget sits *while moving* is view state and lives on its slot; where it is **parked** is
rec state and is written once, on release:

- `Console.mousePressed/Dragged/Released` (dispatched from the mouse handler in `CommandPalette`)
  run the gesture. A press and release with no motion stays a click — the press already focused it.
- `FloatingSurface.placeAt(widget, row, col)` writes the slot's anchor offsets via the anchor **inverse**
  (`Slot.offsetRowFor/offsetColFor`, the mirror of `rowFor/colFor`) and queue-renders —
  never a synchronous pass per motion event.
- `FloatingSurface.resizeTo(widget, width, height)` writes the slot's `targetWidth`/`heightCap` — the
  same two fields `nudge()` steps by key — clamped to `MIN_WIDTH`/`MIN_HEIGHT` (a resize can never
  demolish a widget) and to the terminal. A **cap only ever limits**: the drawn box is
  `min(cap, content)`, so raising a cap past the content's length changes nothing, and a right- or
  bottom-anchored box grows leftward/upward because the anchor pins one edge and the free edge moves.
- the release calls the widget's style write path (`style().top(..).left(..).applyStyle()`, plus
  `width`/`height` after a resize), so the geometry lands in the rec and survives the re-hydration
  every update performs. A move deliberately writes *no* height: a cap nobody asked for would clip
  content that arrives later.
- **Clamping** keeps the chevron on screen: a handle dragged off the terminal would be
  unreachable, and the widget would be stuck where only its body showed.
- Only **anchored** widgets are draggable (`FloatingSurface.placement` returns null otherwise): a
  `Slot.fixed` belongs to a pane layout, which owns its position.

A drag holds the pointer for its whole duration (`syncWidgetMouseTracking` treats `dragging()` as
"wanted"), because a mid-gesture hand-back to the terminal would drop the release event and leave the
widget in flight. End-to-end coverage: `bin/test/console-drag.steps` sends press/motion/release bytes
and reads the widgets back out of the store — rendered text cannot say where a box sits, but the store
can (a move parks `top=>3, left=>8`; a resize parks `width=>33, height=>6`).

Affordances go through `Widget.onClick(int row, int col)` — **local** coordinates (`0,0` = the widget's top-left
rendered cell), so a widget tests a click against its own
layout without knowing where it was pinned; the default returns false, which leaves the click
to the console (focus).  `FloatingSurface.click(widget, row, col)` does the translation and
re-renders when the widget consumed the click.

`AccordionWidget` makes the **`[-]` / `[+]` glyph** the toggle, NOT the whole header: a header is
where a pointer naturally lands to focus and scroll a widget, and folding on the way in turns "let
me read this" into "where did the text go" — a folded accordion draws nothing but its header, and
that regression is exactly what a whole-header target caused once.

A **folded header reports what it is holding** (`[+] 3` = three body lines), so a folded widget and
a widget whose body never arrived can never be mistaken for each other. The fold lives in the
widget's rec — the space, for a store-backed widget — so it survives the agent's
`>>=[body=>...].display()` updates: folded once, it stays folded while text piles up inside it (verified in
`bin/test/console-widget-mouse.steps`, which folds, writes more body, and checks the
fold held).

**A title never widens its box** — `Utilities.titleClip(title, width, chrome)` is the one rule the
titled boxes clip through: an explicit `style=>[width=>x]` is the box's width, the box spends its
own chrome first (border sides, margins, and any glyph drawn beside the title), and the title — the
one thing in a header that can be arbitrarily long — is what gives way, clipped with `…`. The call
sites differ only in their numbers: `AccordionWidget` (the declared width is the whole box; chrome
is the two border sides plus `" [-] "`, and the clip feeds `onClick` too, so the toggle glyph's
target moves with it), `PanelWidget` (the declared width IS the content width, so chrome is 0 —
this is what `ModalTool`, the `CardUtil` popups and `TreeSelectTool` render through, all of which
constrain the panel to the terminal), and `CardWidget` (a declared width is a cap, not a fill: a
small card keeps its natural size, and its body wraps when the cap bites). A title is one line by
definition, so newlines are flattened to spaces on the way through — a title carrying one cannot
break the box it sits in.

A click costs **one render pass**: `Console.clickAt` renders the focus change and, when the
widget also acted, the affordance (the surface coalesces the two), and it never blocks the
console thread — `focusWidget` renders fire-and-forget. (It used to `renderNow()`, which
stalled the reader thread on a full pass for every focus and every click; that stall is what
made the pointer feel heavy.)

**Who owns the pointer** — `Console.pointerWanted(focused, released, widgets)` (pure, tested):

- a widget is **focused** → the widgets own the mouse (scroll, affordances, moving the focus);
- widgets are **on screen and not released** → they own it, so a cold click can focus one;
- the user **wheeled over empty terminal** (nothing under the pointer, nothing focused) →
  `Console.releasePointer()` drops the focus and hands the pointer back, so the terminal gets its
  own mouse again — the wheel scrolls the terminal's scrollback and drag-selection works — until
  the next prompt or a widget is re-focused via `alt+w`;
- **nothing on screen** → the terminal's mouse, always.

The enable/disable sequences are the console's own, not jline's:
`MOUSE_ON = ?1000h ?1002h ?1006h` (button events, button-event tracking — motion while a button is
held, which is what a drag is — and the SGR encoding) and a full `MOUSE_OFF` sweep. **Deliberately not
`MouseSupport.trackMouse(Normal)`, which also enables `?1005h`** — the legacy
UTF-8 coordinate encoding, whose mix with 1006 makes a terminal report the pointer in either
encoding and mis-decode columns; that is exactly the failure mode where a widget's *body* still
focuses on a click while its three-cell `[-]` target cannot be hit.

Two callers keep the mode honest:

- `Console.prepareForInput()` re-asserts it **once per prompt** (forced) — jline releases
  tracking at the end of every `readLine`, so the flag alone would leave the pointer dead from
  the second prompt on. It also clears the release, so a new prompt re-arms the pointer after a
  wheel handed it back to the terminal.
- the hotkey watcher's idle tick reconciles **only on a change**, so a widget floated while the
  user sat at the prompt becomes clickable within a tick — and only while the prompt owns the
  terminal. While a job holds the console the mouse stays off, so its bytes can never be
  mistaken for typed input by the watcher.

The handler is bound to `MouseSupport.keys()` (the `\033[<` / `\033[M` prefixes) and reads the
event the way jline does — `reader.readMouseEvent()`, whose payload the keymap already pushed
back as a macro. Two jline details are load-bearing:

- **`MouseEvent` coordinates are 0-BASED** (a click at terminal column 5 arrives as `x=4`),
  while widget geometry and the console's gestures are 1-based: `CommandPalette` converts once,
  at the handler.
- **a click is a press *and* a release** — jline keeps the button down until the release (`\033[<0;Cx;CyM` then `...m`)
  arrives, and reads any later press as a `dragged` event. This
  only bites hand-written mouse bytes (a real terminal always sends both).

Console-side API:

```java
console.scrollActiveWidget(dx, dy)   // + pageActiveWidget(dir), tailActiveWidget(), scrollActiveWidgetTo(row)
console.activeWidgetScrolls()        // focused widget has something off its viewport
console.activeWidgetScrollInfo()     // "notes rows 12-31/240 (scrolled)"
console.clickAt(row, col)            // the pointer's gesture: affordance → focus → (empty terminal) blur
console.syncWidgetMouseTracking()    // re-evaluate mouse mode against what is on screen
```

**Widgets that draw their own viewport** — `ModalTool` (the non-floating path) windows the panel
to the screen with the same `ScrollView` calls, and binds ↑/↓/`j`/`k`, page keys and the wheel
through its own `BindingReader` key loop (`terminal.readMouseEvent(reader::readCharacter,
reader.getLastBinding())` is the read-back idiom, since the keymap consumed the payload).

### Rendering a pinned widget has to stay cheap

A pinned widget is re-rendered **in full, on every pass** — a wheel notch, a page key, a resize, a
click. Three things make that affordable (measured on a 300-line accordion: a pass went from
~500 ms to ~8 ms):

- **Highlighting is memoized, not repeated.** A widget that colorizes its own body lines (`style.highlight(language)`)
  asks for `Highlighter.highlightLine(language, line)`, never
  `new Highlighter(lang).highlight(line)` per line: highlighting is a full syntax pass per line (~600 µs), and a 60 row
  body re-highlighted on every pass cost **38 ms per pass** before the
  memo (`LINE_CACHE`, bounded, shared across widget instances on purpose — a widget is
  re-hydrated into a fresh instance by every update, so a per-widget memo would be cold exactly
  when a live widget needs it).

  A `{{syntax:java}} … {{/syntax:java}}` block is highlighted the same way, and the seam is where the
  widget draws. A block that nothing draws inside is ONE memoized `Highlighter.highlightBlock` pass;
  a block whose lines carry the widget's own border and colour is colorized piece by piece through
  `Highlighter.block(language)`, which carries jline's multi-line state across the seams (a comment
  opened on one line of the block is still a comment on the next). A line carrying a block tag is
  handed back untouched either way: a block spans several lines, so only the pass that sees the whole
  body can colorize it — that pass is `FloatingSurface`'s `Graphitty.string(sb)`.
- **Measuring text is O (1) for plain text.** `Graphitty.strip`/`viewLength` return the input
  unchanged when it has no `{{…}}` code, no ANSI escape and nothing outside ASCII — 2.4 µs → 34 ns
  per call, and every widget measures every one of its lines. That same all-ASCII case is why a
  plain line still measures exactly as it always did: there a column IS a char, so `viewLength`
  answers with the char count without walking code points.
- **Widget passes outrank console output.** The render thread drains `urgentQueue` (widget
  passes: `render()`, `renderNow()`) ahead of `renderQueue` (console output, slot erases), so an
  agent streaming a widget body cannot make a scroll wait behind thousands of output writes. The
  queues cannot interleave badly: a widget pass positions the cursor absolutely and restores it.

`-Dmetatron.render.trace=true` logs one line per pass (and the widget's `format()` time inside
it); `bin/metatron-console` passes extra switches via
`METATRON_CONSOLE_JAVA_OPTS="-Dmetatron.render.trace=true"`.

### Reads must go through the store, not `at()`

`JRec.at()` reads the **construction-time snapshot**; `jvmWrite()` on a *store-backed* widget
(`accordion_widget::[…]@<think_widget>`) writes the space. So a widget that reads its own fields
with `at()` keeps serving the pre-mutation value: a click folded the accordion *in the space*
while it went on drawing itself unfolded — invisible for every ephemeral (vid-less) widget, which
is why it survived the unit tests and showed up only on a live `think_widget`.

Pinned widgets therefore read through `jvmRead()` — one snapshot per render pass, with a uri-name
fallback because a store round-trip need not preserve key identity (`AccordionWidget.field`).

**End-to-end checks** — `bin/test/console-widget-scroll.steps` floats a 24-line accordion in a
10-row viewport and asserts, in a real pty, that `alt+w` + `alt+u` + `pageup` + the wheel bring
earlier lines back and that `alt+0` returns to the tail; `bin/test/console-widget-mouse.steps`
does the same for the pointer: click to focus, click `[-]`/`[+]` to collapse/expand, click empty
terminal to unfocus.

```bash
bin/metatron-console --from classes --steps bin/test/console-widget-scroll.steps
bin/metatron-console --from classes --steps bin/test/console-widget-mouse.steps
bin/metatron-docker build console --steps bin/test/console-widget-mouse.steps   # isolated
```

The pointer suite ends by clicking away, re-arming with `alt+w` and folding the accordion
again — and `--raw` shows the hand-back in bytes: `?1006l` right after the click that landed on
empty terminal, `?1006h` again once a widget is focused.

**Deterministic focus order** — `surface.widgets()` sorts slots by z-index (lowest first) →
anchor reading order (top row→bottom row, left→right) → top/left offsets → target width (widest first). Only slot
geometry — stable across re-floats — feeds the order, so cycling
never jumps around.

## 5. Instruction registration (`uiInstSet.java`)

Widgets are mtron-constructable via `uiInstSet`.

### Type registration

```java
// Each widget type needs:
public static final fURI UI_MYWIDGET_TID = UI_ISA_TID.extend("mywidget");
public static Type UI_MYWIDGET_TYPE;

// In setup():
UI_MYWIDGET_TYPE =TypeBuilder.

build()
    .

tid(UI_WIDGET_TID)               // parent type
    .

vid(UI_MYWIDGET_TID)             // this type
    .

isaPredicate(rec(                // field declarations for mtron introspection
        uri("title").

maybe(),STR_TYPE,

uri("body").

maybe(),STR_TYPE
    ))
            .

constructor(instC(INST_CTOR_TID.dom(ALL.maybe()).

rng(UI_MYWIDGET_TID),

lst(T(REC_TID)),
        (lhs,inst)->new

MyWidget(inst.arg(0).

as().

jvm(),UI_MYWIDGET_TID,inst.

arg(0).

vid())))
        .

create();
```

### Instruction registration

```java
// display — standard for all widgets
docWrap(instC(UI_INST_TID.extend("display")
        .

dom(UI_WIDGET_TID).

rng(NOOBJ_TID),

lst(),
        (lhs,inst)->{((Widget<?>)lhs).

run(); ((Widget<?>)lhs).

close(); return

noobj(); }),
        "display the widget on the terminal");

// Custom instructions (AccordionWidget example):
// Register in the widget's format() method with a one-time guard:
        if(!jvm.

containsKey(uri("toggle"))){
        this.

at(uri("toggle"),instLambda((l,i)->{
        this.

toggle();
        Graphitty.

out(Console.getTerminal().

output(), this.

format() +"\n");
        return

noobj();
    }),MUTABLE);
        }
```

### Coproduct types

```java
// For closed-set URI values (like Anchor) — derived from the enum so they stay in sync:
UI_ANCHOR_TYPE =TypeBuilder.

build()
    .

tid(URI_TID)
    .

vid(UI_ANCHOR_TID)
    .

isaPredicate(inside_(lst(Arrays.stream(FloatingSurface.Anchor.values())
        .

map(a ->

uri(a.name().

toLowerCase()))
        .

toArray(Obj[]::new))))
        .

create();
```

## 6. How to create a new Widget

1. **Create the Java class** in `isa.mach.type.ui.widget`:
   ```java
   public class MyWidget extends JRec<MyWidget> implements Widget<MyWidget> {
       // @JRecElement fields for mtron introspection
       @JRecElement(key = "title", rng = "/m/str")
       private String _title = "";

       // Obj key constants (uri-wrapped once for performance)
       private static final Obj K_TITLE = uri("title");

       private Style<MyWidget> style = Style.empty();

       // JRec constructor
       public MyWidget(Map<Obj, Obj> jvm, fURI tid, fURI vid) {
           super(new HashMap<>(jvm), tid, vid);
           readStyle(this.jvm());  // pull style from JVM before run()
       }

       private void readStyle(Map<Obj, Obj> jvm) {
           Obj s = jvm.get(uri("style"));
           if (s != null && s.isRec()) {
               Style<MyWidget> st = Style.from(s.as());
               st.stylable = this;
               this.style(st);
           }
       }

       // Mutations: write through to persistent store
       public void setTitle(String t) { jvmWrite(K_TITLE, str(t)); }

       // Accessors: read from persistent store
       public String getTitle() { return jvmStr(jvmRead(), K_TITLE); }

       // format() — one jvmRead(), extract all state
       @Override public String format() {
           Map<Obj, Obj> jvm = jvmRead();
           String title = jvmStr(jvm, K_TITLE);
           // ... build and return formatted string ...
       }

       // Style
       @Override public Style<MyWidget> getStyle() { return style; }
       @Override public MyWidget style(Style<MyWidget> s) {
           this.style = s;
           if (this.style.border() == Border.none)
               this.style.border(Border.continuous);
           return this;
       }

       // Widget contract
       @Override public void close() {}
       @Override public String renderInPlace() { return format() + "\n"; }
       @Override public String renderFresh() { return format() + "\n"; }
       @Override public MyWidget cursor(Cursor c) { return this; }
   }
   ```

2. **Register the type** in `uiInstSet.java`:
    - Add `public static final fURI UI_MYWIDGET_TID` and `public static Type UI_MYWIDGET_TYPE`
    - Add type definition in `setup()` with `.isaPredicate(rec(...))` and `.constructor(...)`
    - Add to `display` instruction if needed

3. **For floating support**: nothing extra — `Widget.run()` already checks `style.hasFloat()`

4. **For word-wrap**: call `Stylable.Style.wrapLines(lines, maxWidth)` in `format()`

5. **For interactive widgets** (keyboard input): extend `AbstractWidget`, override `run()` with a modal loop using
   `BindingReader`

6. **Choose the right state model**:

   | If your widget…                                                    | Use                                                                                                                    |
   |--------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------|
   | Has simple key/value fields, built from mtron or Java              | **Model A** (JVM-as-source-of-truth).  Mutators call `jvmWrite()`, `format()` calls `jvmRead()`.  See AccordionWidget. |
   | Has list/table data populated via Java builders (`addRow()`, etc.) | **Model B** (Java-fields-as-storage) with the `javaPopulated` tracking flag.  See TableWidget.                         |
   | Is a pure display widget with no mutable state                     | Either — Model A is simpler.                                                                                           |

## 7. Key patterns

### Read style from JVM before run ()

```java
public MyWidget(...) {
    super(...);
    readStyle(this.jvm());  // ← CRITICAL: run() checks style.hasFloat() before format()
}
```

### @JRecElement fields are metadata, NOT state

```java

@JRecElement(key = "title", rng = "/m/str")
private String _title = "";  // never read by Java code — jvmStr() is the source of truth
```

### One jvmRead () per render

```java
Map<Obj, Obj> jvm = jvmRead();  // single roundtrip
String a = jvmStr(jvm, "a");
boolean b = jvmBool(jvm, "b");
List<String> c = jvmBody(jvm, "c");
```

### Anchor naming

```java
// mtron: anchor=>top_middle  (URI, not string)
// Java:  FloatingSurface.Anchor.TOP_MIDDLE
// Full:  top_left, top_middle, top_right, bottom_left, bottom_middle, bottom_right
// Short: tl, tm, tr, bl, bm, br
```

### Border defaults

```java
if(this.style.border() ==Border.none)
        this.style.

border(Border.continuous);  // Unicode box-drawing characters
```

## 8. Tool package (`isa.mach.type.ui.tool`)

Tools are higher-level compositions of widgets for specific REPL interactions. They extend `AbstractWidget` and override
`run()` with a modal input loop. Unlike display-only widgets (which use `Widget.run()` default → float or inline
`format()`), tools own their entire render cycle via `beginRedraw()` → `WidgetCanvas`.

### Lifecycle

```java
// In Console.java — triggered by Tab, Enter on code, colon commands, etc.
ExplainTool explain = new ExplainTool(code.as());
Utilities.

runCursorLessWidget(explain, true);
```

`Utilities.runCursorLessWidget()` hides the cursor, calls `widget.run()`, then calls
`widget.close()`:

```java
public static void runCursorLessWidget(Widget<?> widget, boolean close) {
    int height = widget.height();
    Graphitty.log(Widget.class).none("{{.}}");   // hide cursor
    widget.run();
    Graphitty.log(Widget.class).none("{{*}}{{^%d}}", height); // show cursor, move up
    if (close) widget.close();
}
```

### Rendering pattern

Tools use `beginRedraw()` → `WidgetCanvas` (relative mode when no pane bounds are set):

```java
private void redrawStack() {
    WidgetCanvas canvas = beginRedraw(totalHeightUsed);
    for (String line : table.rowStrings()) {
        canvas.line(line);
    }
    canvas.statusLine("{{w}}ctrl-d{{g}}:close {{X}}");
    totalHeightUsed = canvas.finish();
}
```

`WidgetCanvas` handles two modes transparently:

- **Absolute** (pane bounds set): ANSI cursor-positioning inside the pane's content area. Lines exceeding
  `contentMaxLines` are silently dropped.
- **Relative** (no pane bounds): cursor-up to previous height → clear line → print → `\r\n`.  `previousHeight` is used
  to clear leftover lines from taller prior renders.

### Owning the screen (full-terminal mode)

With the console drawing its own screen (the default; `-Dmetatron.console.screen=false` opts out), every
terminal-bound write funnels through the screen: the console records it as transcript rows and paints the
region above the prompt with absolute positioning. An in-place tool (the `redrawStack` pattern above)
emits its own cursor math, so its frames must neither be recorded as content nor have the region repainted
under them — do either one and the table doubles itself on every key (or the session dumps every frame the
moment the tool closes). The contract:

- `beginToolRun()` / `endToolRun(finalFrame)` (`AbstractWidget`) bracket the tool's ownership of the terminal.
  While active, the tool's frames reach the terminal raw (their cursor math IS the in-place redraw), nothing
  is recorded, and the screen never repaints the region (a paint hands the cursor somewhere the tool did not
  expect). Wrap the input loop — `endToolRun` in a `finally`, so every exit, including an error, hands the
  terminal back.
- `endToolRun` settles the tool's last frame into the transcript — what the tool leaves on screen is what a
  reader scrolls back to (the screen keeps text and styling and strips terminal commands,
  `ScreenPainter.noCommands`) — then clears the screen and repaints fully from its own content, because the
  tool's raw frames scrolled the terminal somewhere the painter cannot have followed. Net effect: the tool
  leaves exactly one copy of its final state, at the tail of the transcript.
- Content-less tools (transient selections, swipes) pass `null`.

### Tool → Widget dependencies

| Tool                   | Widgets used                                                     |
|------------------------|------------------------------------------------------------------|
| `ExplainTool`          | `ProfileTool` → `TableWidget` (instruction table)                |
| `TraceTool`            | `TableWidget` (cause chain + stack frames)                       |
| `InstSelectorTool`     | `SelectorWidget` → `TableWidget` (instruction pairs)             |
| `fURISelectorTool`     | `SelectorWidget` → `TableWidget` (URI pairs)                     |
| `TreeSelectTool`       | `TreeWidget` (navigable tree) + `PanelWidget` (detail panel)     |
| `SwipePanelWidgetTool` | `PanelWidget` (obj display panel, docq + Highlighter formatting) |
| `ModalTool`            | `PanelWidget` (title + body popup panel)                         |

**Important:** These tools populate their `TableWidget`s via Java API (`addRow()`,
`addMetadata()`). They rely on the `sync()` guard pattern (section 2) to prevent data corruption — without it,
`TableWidget.format()` → `sync()` would clear Java-populated rows and replace them with JVM-serialized representations
that don't preserve the exact column structure.

### Selector vs SelectorWidget

Two selection widgets exist with different rendering approaches:

- **`Selector`** (older): Uses JLine's `Display.updateAnsi()` for rendering. Navigates an attached widget's
  `rowString()` output.
- **`SelectorWidget`** (newer): Uses `beginRedraw()` → `WidgetCanvas` for rendering. Manages its own `TableWidget` with
  item pairs. Preferred for new tool development.

### applyStyle () vs apply () — real-world footgun

```java
// WRONG — .apply() calls Obj.apply() (identity function — returns the Style, not the widget):
widget.style().

border(...).

apply();
// ^^ compiles, runs without error, but does NOT wire the style to the widget.
//    ProfileTool.java line 63 still uses this pattern (as of 2026-07-26).

// RIGHT — .applyStyle() calls stylable.style(this):
widget.

style().

border(...).

applyStyle();
```

The default `Obj.apply()` (no-arg) returns `this` — the `Style` object. The return value is discarded, so the chain
silently no-ops. The compiler can't catch this because `Style extends MRec extends MObj implements Obj`, and `Obj` has
`default Obj apply() { return this.apply(noobj()); }`.

## 9. Graphitty — terminal markup DSL (`Graphitty.java`)

Graphitty is a lightweight macro-to-ANSI preprocessor used throughout the UI layer. Tags are written `{{...}}` and are
stripped by `Graphitty.strip()` for visual-length calculations. The DSL supports four families of tags: colour and
effect,
cursor and screen, chaining with `&`, and `{{syntax:lang}}` blocks of foreign source.

### Colour / effect tags

| Tag                                                                                           | ANSI equivalent | Description                                                       |
|-----------------------------------------------------------------------------------------------|-----------------|-------------------------------------------------------------------|
| `{{X}}`                                                                                       | `\033[m`        | reset all attributes                                              |
| `{{k}}` / `{{r}}` / `{{g}}` / `{{y}}` / `{{b}}` / `{{m}}` / `{{c}}` / `{{w}}`                 | `\033[30..37m`  | foreground: black, red, green, yellow, blue, magenta, cyan, white |
| `{{d}}`                                                                                       | `\033[39m`      | default foreground                                                |
| `{{[k]}}` / `{{[r]}}` / `{{[g]}}` / `{{[y]}}` / `{{[b]}}` / `{{[m]}}` / `{{[c]}}` / `{{[w]}}` | `\033[40..47m`  | background colours                                                |
| `{{[X]}}`                                                                                     | `\033[49m`      | default background                                                |
| `{{R}}` / `{{G}}` / `{{Y}}` / `{{B}}` / `{{M}}` / `{{C}}` / `{{W}}`                           | `\033[1;3xm`    | bold foregrounds                                                  |
| `{{~}}`                                                                                       | `\033[3m`       | italics                                                           |
| `{{_}}`                                                                                       | `\033[4m`       | underline                                                         |
| `{{-}}`                                                                                       | `\033[9m`       | strikethrough                                                     |

### Cursor / screen tags

| Tag       | ANSI equivalent | Description                                  |
|-----------|-----------------|----------------------------------------------|
| `{{@}}`   | `\033[H`        | cursor home (row 1, col 1)                   |
| `{{^N}}`  | `\033[NA`       | up N lines (e.g. `{{^5}}`; N=1 when omitted) |
| `{{vN}}`  | `\033[NB`       | down N lines                                 |
| `{{<N}}`  | `\033[ND`       | left N columns                               |
| `{{>N}}`  | `\033[NC`       | right N columns                              |
| `{{\|N}}` | `\033[NG`       | absolute column N (1-based)                  |
| `{{-N}}`  | `\033[NH`       | absolute row N (1-based)                     |
| `{{^<N}}` | `\033[NF`       | beginning of Nth previous line               |
| `{{v<N}}` | `\033[NE`       | beginning of Nth next line                   |
| `{{-X-}}` | `\033[2K`       | clear entire current line                    |
| `{{X-}}`  | `\033[0K`       | clear from cursor to end of line             |
| `{{-X}}`  | `\033[1K`       | clear from beginning of line to cursor       |
| `{{XX}}`  | `\033[2J`       | clear entire screen                          |
| `{{Xv}}`  | `\033[0J`       | clear from cursor to bottom of screen        |
| `{{X^}}`  | `\033[1J`       | clear from top of screen to cursor           |
| `{{(s)}}` | `\033[s`        | save cursor position                         |
| `{{(e)}}` | `\033[u`        | restore cursor position                      |
| `{{*}}`   | `\033[?25h`     | show cursor                                  |
| `{{.}}`   | `\033[?25l`     | hide cursor                                  |

### Syntax blocks (`{{syntax:lang}}` … `{{/syntax:lang}}`)

Everything between the tags is **foreign source code**: its literal text is captured and colorized from a `conf/nanorc`
syntax file, and the tags themselves never reach the terminal. The end tag must name the same language as the open tag.

```java
// colorize a block of source anywhere a string is drawn:
"{{syntax:java}}" + source + "{{/syntax:java}}"
```

| Language token                                                                            | Resolves to                                    |
|-------------------------------------------------------------------------------------------|------------------------------------------------|
| `java`, `python`, `yaml`, `sql`, `json`, `javascript`, `html`, `xml`, `markdown`, `mtron` | `conf/nanorc/<token>.nanorc`                   |
| `js` / `ts` → javascript, `py` → python, `yml` → yaml, `md` → markdown, `htm` → html      | the same files, short forms                    |
| `txt`, `text`, `plain`, `none`, anything else                                             | no highlighting — the text is emitted as it is |

A token names the **file**; jline is then asked for the syntax name that file *declares* (`syntax "Java"`), because
jline
matches a syntax name by exact equality — passing `java` straight through landed on a same-named system nanorc, or, on a
host without one, on nothing at all. A user file in `~/.metatron/<token>.nanorc` wins over the shipped one. A new
language needs both halves: `conf/nanorc/<language>.nanorc` **and** an `include <language>.nanorc` line in
`conf/nanorc/jnanorc` — resolution reads the file, but jline only looks at the files `jnanorc` includes, so one that is
missing from that list resolves to a syntax with no rules and the text is drawn plain.

| Call                                         | Use                                                                                 |
|----------------------------------------------|-------------------------------------------------------------------------------------|
| `Highlighter.syntaxName(language)`           | the syntax a token resolves to; `null` means plain text                             |
| `Highlighter.highlightBlock(language, code)` | a whole block in one pass, memoized                                                 |
| `Highlighter.block(language)`                | a stateful colorizer for a block that arrives in pieces                             |
| `Highlighter.highlightLine(language, line)`  | one line of a body — a line with no syntax, or carrying a block tag, is handed back |

Rules of the road:

- **Markup still applies inside a block.**  A block is not a verbatim region: the markup of the document around it keeps
  working through it, which is what lets a widget draw its border and its colours *through* the lines of a block it
  renders. Only literal text is code. Code that has to *show* a tag escapes it — `\{\{b\}\}` renders as `{{b}}`.
- **Measuring captures the block too**, with escapes off: the tags are dropped and the code is kept, so
  `Graphitty.strip()`, `viewLength()` and `Highlighter.visualLength()` measure exactly what is drawn on the line.
- **A block that is never closed** renders what it captured; the flush belongs to the outermost parse. A tag alone on a
  line is simply dropped — a widget measures its body line by line, so an end tag can arrive without its opener.
- **A mismatched end tag reports** `unmatched syntax wrap: /syntax:sql != /syntax:java`, the same shape as any other
  unmatched rule wrap.
- **No nesting**: inside a block another `{{syntax:…}}` is markup like any other and does not open a second block.
- **A rule that merely contains the prefix** — `{{/syntax:java}}`, `{{not_syntax:java}}` — names no language: a block
  opens
  only on a rule that STARTS with `syntax:`.

Trailing whitespace at a markup boundary is emitted outside the colouring: in a bordered body it is the widget's
padding,
and a syntax file that colours trailing whitespace would otherwise paint it.

```java
// a widget drawing its border through the block's lines — one block, two rows of it:
"{{X}}│{{X}} {{syntax:java}}class A {" + padding + "{{X}}│{{X}}\n"
  + "{{X}}│{{X}} int x = 42;" + padding + "{{X}}│{{X}}\n"
  + "{{X}}│{{X}} {{/syntax:java}}{{X}}│{{X}}\n"
// → the border is emitted in order, `int` is colorized, no tag text is drawn
```

`bin/test/console-syntax-block.steps` drives this in a real console — an accordion whose body is a block — and is the
regression for the day a line-oriented pass split a block apart.

### Stack and chaining

Every opened tag is **pushed onto a stack**. Closing with `{{/rule}}` pops the most-recently-opened matching rule and
restores the previous style. If the popped rule had a parent still on the stack, the parent's escape is re-emitted with
a
`\033[0;…` prefix so the parent style "wins" over the default reset.

Tags separated by `&` are **chained** — `{{r&_}}` emits red-foreground (`\033[31m`)
followed by underline (`\033[4m`), pushing both rules in left-to-right order.

A `{{syntax:lang}}` block is the exception: it is matched **by name**, not by position, and never joins that stack. So
markup inside the block pushes and pops above whatever encloses it, the rule the stack leads with is what resumes after
the block, and only the exactly written `{{/syntax:lang}}` closes it.

```java
// Stack example — closing restores the previous colour:
"{{B}}blue title{{/B}} and normal text"   // bold blue → reset → normal

// Chaining example — multiple effects in one tag:
        "{{r&_}}red underlined{{/r&_}}"            // red + underline → reset both

// Combined:
        "{{b}}a {{R}}bold red{{/R}} then back to blue{{/b}}."  // bold red → blue → normal
```

### Static helpers

| Method                                  | Purpose                                                                                                                                                                                                                                                                                                                                                                      |
|-----------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `Graphitty.string(f, args...)`          | Convert a Graphitty format string to ANSI.  Used everywhere in widget `format()` methods.                                                                                                                                                                                                                                                                                    |
| `Graphitty.strip(str)`                  | Remove all ANSI escapes (and Graphitty tags) to measure **visual length**.  Used by `Highlighter.visualLength()` and `WidgetCanvas` for width clipping.                                                                                                                                                                                                                      |
| `Graphitty.out(stream, f, args...)`     | Write a Graphitty string directly to an output stream.  Used by `WidgetCanvas.finish()` for the final flush.                                                                                                                                                                                                                                                                 |
| `Graphitty.writeToTerminal(f, args...)` | Write through the serialized terminal-writer bridge (FloatingSurface-safe).                                                                                                                                                                                                                                                                                                  |
| `Graphitty.viewLength(str)`             | The **display columns** `str` occupies: stripped, then summed a code point at a time through jline's `WCWidth` — a CJK glyph is 2, a variation selector or combining mark 0, an emoji 1 glyph across 2 chars, a line break 0.  All-printable-ASCII lines short-circuit to the char count.  This is the measure `Highlighter.visualLength()` and every widget width rides on. |
| `Graphitty.viewIndex(str, columns)`     | The char index at which `str` has spent `columns` of its `viewLength` — for slicing a line at a column boundary (`substring` counts chars).  Never lands inside a surrogate pair; a zero-width mark stays with its base.                                                                                                                                                     |
| `Graphitty.viewPrefix(str, columns)`    | `viewIndex` as a slice, never shorter than the first code point — a clip makes progress even when one glyph is wider than the budget.                                                                                                                                                                                                                                        |

`Graphitty` owns the tags; what a `{{syntax:lang}}` block is colored *with* is `Highlighter`'s — see **Syntax blocks**
above for `syntaxName`, `highlightBlock`, `block` and the line-oriented `highlightLine`.

### Typical widget usage

Widgets emit **Graphitty-markup strings** from `format()`. The caller is responsible for converting them to ANSI before
writing to the terminal:

```java
// In a widget format() method — return Graphitty markup:
@Override
public String format() {
    return "{{b}}Welcome{{X}} to the {{w}}Machine{{X}}";
}

// At the call site — convert to ANSI and flush:
Graphitty.

out(terminal.output(),widget.

format());
// or: terminal.writer().write(Graphitty.string(widget.format()));
```

`WidgetCanvas` handles this automatically: `canvas.line(content)` stores the raw markup, and `canvas.finish()` passes
the entire buffer through `Graphitty.out()`
in one batch.  `canvas.statusLine()` pre-converts its argument with
`Graphitty.string()` immediately (because it needs to measure the stripped length for pane-width clipping in absolute
mode).