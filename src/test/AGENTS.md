# Tests

JUnit 5. Every test class extends `AbstractMetatronTest`, which boots and shuts down the VM.

* **Prefer `@ParameterizedTest` + `@CsvSource` with `delimiter = '%'`.** Each row is a self-contained mtron
  scenario, so a corner case is one CSV line. Don't name the parameterized test. Use a plain `@Test` only for
  multi-step orchestration (concurrency, complex setup/teardown).
* `@TestData` preloads data or configures metatron state before the test method runs.
* Assert with the `AbstractMetatronTest` helpers — `checkCodeParseApply`, `checkCodeEvaluate`, `checkEquality`, and
  `<ERROR>` as an expected value for the fail path — rather than `assertTrue/False`, which tell the reader nothing.
* The canonical example of the style is `studio.phaseshift.metatron.isa.m.mInstSetTest`.

The full style guide, the `@Training` annotation (tests as LLM fine-tuning data), the test bootstrap and the test
containers are in [docs/agents/testing.md](../../docs/agents/testing.md).

Mirror the main package. Cover corner cases that could break the change. Use `@SkipInheritedTests` for selective skipping.

## Shared test compilation

A targeted `-Dtest` run still compiles every test source. Keep test edits compiling before switching tasks.
If syntax errors point past a Javadoc example, check for a literal `*/` inside `{@code ...}` that closed the comment early.
