# Testing — agent reference

Moved out of [AGENTS.md](../../AGENTS.md) on 2026-10-21 so that file holds only the rules every session needs; AGENTS.md
links here where it applies. [src/test/AGENTS.md](../../src/test/AGENTS.md) is the summary.

## Test Framework

- **JUnit 5** (Jupiter), surefire 3.5.5
- Test logging: `src/test/resources/logback-testing.xml`
- All tests extend `AbstractMetatronTest` which handles boot/shutdown

## Test Styles — `@ParameterizedTest` Preferred

- **Use `@ParameterizedTest` + `@CsvSource`** as the default pattern for new tests. Each CSV row is a self-contained
  scenario using mtron string expressions. This keeps tests data-extensible — corner cases are one CSV line, not new
  Java methods.
- Don't name your `@ParameterizedTest` -- i.e. don't do `(name = "[{index}] {1}")`
- Use standalone `@Test` methods only for multistep orchestration (e.g., concurrency tests, complex setup/teardown) or
  non-tabular scenarios.
- The `%` delimiter avoids collision with mtron syntax which use commas, pipes, semicolons.
- When a CSV column starts with a single-quoted mtron string, set `quoteCharacter` to a character absent from the row
  so JUnit preserves the mtron quotes.
- When a row depends on uncertain syntax or fixture behavior, check the expression on the same execution path the
  test uses.
- Before a scratch test script edits files it will restore from a commit, check that each target matches that commit,
  including staged and unstaged changes. Save pending edits before running the script.
- The `@TestData` test method annotation enables preloading data (or configuring metatron state) prior to test
  evaluation.

**Example** — three scenarios, one test method:

```java

@ParameterizedTest()
@TestData(value = {
        "a -> 555",
        "@/sys/thread/executor >>= noobj"
})
@CsvSource(value = {
        "/c1 % \"immutable\" % \"mutated\" % blocks overwrite after constQ",
        "/c2 % \"first\"     % \"second\"  % preserves initial value",
}, delimiter = '%')
void testConstQ(String uri, String initial, String mutate, String desc) { ...}
```

## `@Training` — Template-Based Training Data

`@Training` (and `@Training.SkipTraining(reason)`) marks a `@ParameterizedTest` + `@CsvSource` method for
extraction into the LLM fine-tuning corpus. A row counts only if its `input`, evaluated, reproduces its
`output`, so the annotation carries rules that change with the pipeline — a mandatory `input`, how columns
are composed into an expression, `{{{@TestData}}}` setup, and when to skip a method outright.

See [unsloth-training-mtron.md](../skills/mtron/references/unsloth-training-mtron.md) §1 *Dataset
Extraction* for the annotation contract, the extraction/verification commands, and the corpus format.

- **Leverage static helpers** from `AbstractMetatronTest` for assertion logic:
    - `checkCodeParseApply(LOG, code, expected)` — parse + apply mtron, assert result
    - `checkCodeEvaluate(LOG, evaluate, fetch, expected)` — evaluate, fetch read-back, assert
    - `checkEquality(LOG, a, b, equals)` — compare two objs with log output
    - `<ERROR>` as an expected value triggers the fail-expected assertion path.
    - avoid `assertTrue/False` assertions as they provide little information back to user on failure.

## Canonical Test Examples

The best example of the desired test-style can be found at:
`studio.phaseshift.metatron.isa.m.mInstSetTest`

## Test Bootstrap (Important)

Every test class must extend `AbstractMetatronTest`. In `@BeforeAll`:

1. `BootLoader.BOOTING = true` — sets booting state
2. `BootLoader.TESTING = true` — skips shutdown hook headless wait
3. `BootLoader.load(...)` — initializes the VM
4. `Typer.CHECKS.forEach(flag -> Typer.Helper.set(flag, !Typer.CODE_RESOLVE.equals(flag)))` — every check point on
   except full code resolution (dynamic resolution is 'ok'). The state belongs to the loaded machine's compiler, so it
   is set after the load: before it, `Typer.Helper.set` has no machine to write and sets nothing. A test that installs
   its own compiler sets it AFTER `Machine.current().compiler(...)`.

## Asserting on what a server records

Wait on the thing you assert. A test that waits for one event (a reply) and then asserts on another (a meter, a log
line, a stored record) races the producer whenever the producer records after it sends: `QProc.Layer.read` counts a
read after its source returns, and the source is what sends the reply. Read the producer to see which side of the
event its recording falls on, then poll for the recorded value with a deadline and assert inside the poll's exit.

## What a test printed

Surefire redirects a test class's stdout to a file, so `print` output from a docker run is in
`.docker-target/surefire-reports/<class>-output.txt` (synced back after the run), not in the summary. To assert on what
mtron printed, bind its stdout around the evaluation, as a host does, and read the capture:
`final mSystem.Capture printed = new mSystem.Capture(); printed.run(() -> checkCodeParseApply(LOG, code, expected));`
then `printed.text()` (see `mInstSetTest.testPrint`).

## Test Infrastructure

- **Test containers**: MySQL (3306), PostgreSQL (5432), MariaDB (3307) — run in CI
    - a custom container example exists with ChromaDB.
- **In-memory**: MongoDB (`mongo-java-server`), MQTT (`moquette-broker`)
- SQLite JDBC available in both compile and test scope

## The portal's JavaScript

The web portal (`boot/space/web/index.html`, the code under `docs/website/js`) is checked in five layers:

- **Lint.** `bin/test/js-lint` runs ESLint (`eslint.config.mjs`: `no-undef`, `no-unused-vars`, `no-import-assign`)
  over the portal's sdk, ui, app and tests, the card code under `boot/space/web/cards` and `src/test/js`. `bin/lint`
  runs it, so `bin/verify` gates it; the build image pins ESLint.
- **Unit tests.** `bin/test/js-test` runs `docs/website/js/test/*_test.js` under `node --test`, and Maven runs it in
  every test build. Every module under `app/` imports without a DOM (only `portal.js`, the entry, touches the page as
  it loads), so what a module computes is tested in node; `portal_app_test.js` is the app's own.
- **Shared rows.** A `%`-delimited CSV under `src/test/resources/<area>/` is read by a Java `@CsvFileSource` test and
  by the JS suite (`docs/website/js/test/shared_rows.js`), so the two ports cannot drift: `furi/` for fURI,
  `portal/wire.csv` for the shapes the portal reads (`PortalWireRowsTest` and `portal_app_test.js` both parse and write
  each row back to the same text), `portal/names.csv` for how the page asks for the machine's names, and
  `lossless_json/` for application/x-mtron+json: `LosslessJsonRowsTest` holds each row's x-mtron and json to what the
  machine writes, and `mtron_obj_test.js` builds from the json the obj the text parser builds from the x-mtron, naming
  types through the machine's `::instset/redirect` rows (`redirect.csv` and `homes.csv`, held to the machine's table too).
  Its `pretty.csv` is the text a person reads: the machine's `prettyPrint` of each json, which
  `obj_mtron_ui_serializer_test.js` holds the page's own layout to; `evaluated.csv` is the same for an answer only an
  evaluation makes, laid out from the live obj; `written.csv` is what the machine writes in x-mtron but does not read
  back. The browser checks' fake machines answer with these rows too (`src/test/js/machine_rows.py`).
- **The machine.** `wsRouteLadderTest` drives the portal session over a socket, and runs
  `src/test/js/portal_session_peer.mjs`, which speaks the session protocol with the portal's own session code.
- **A browser.** `bin/test/portal-browser` runs each `src/test/js/portal_*.py`: the real shell over a fake machine, in
  chrome-headless-shell (`METATRON_HEADLESS_CHROME`, else Playwright's cache), asserting on the dumped DOM. Under its
  virtual time IndexedDB never answers, so a check that needs the browser's copy of a page gives the page a memory
  store. `bin/verify` runs them when the portal's code, style, shell or a check changed; on a host without the engine
  the script exits 3, and `bin/verify` ends by saying the checks were skipped.

`bin/test/test-select` searches the test tree for a changed `docs/website/js` file's name, so a change to the panel
library or the session code selects `wsRouteLadderTest`.

---
