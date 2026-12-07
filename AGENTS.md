# metatron

metatron is the Java virtual machine. mtron is its functional language. Use both names in lowercase.
Use American English and established project vocabulary. Ask when a term is unclear.
Name new mtron files `<name>.<usage>.mtron`, such as `mach.instset.mtron`.

## Commands

**Install** the distribution from a fresh directory.

```bash
curl -fsSL https://metatron.phaseshift.studio/install.sh | bash
```

**Dev server** — run from the checkout root on a free host with ports 8555 and 8777 available.
This command recreates the named dev container. Never point it at the live server.

```bash
bin/metatron-docker dev
```

**Production build** — package the application JAR from the checkout root.

```bash
bin/metatron-docker build
```

## Verification gate

**Verify code changes** from the root of your own worktree. Run the affected test classes on the final tree:

```bash
test_selection=$(./bin/test-select) &&
  bin/metatron-docker build test "$test_selection"
```

Inspect the classes reported by `./bin/test-select` and the Surefire summary. Require a positive `Tests run:` count with
zero failures and errors.
If selection finds no classes for a code change, identify the affected suite explicitly (e.g.
`bin/metatron-docker build test -Dtest=memSpaceTest`). Never supply an empty class or method selector.
For a changed skill example or changed printed output, run `bin/metatron-docker build docs` with its source file
and inspect the rendered output for `fail::`.

For instruction-file changes, verify the root budget, Claude import and all six harness stations:

```bash
awk 'END { exit !(NR >= 20 && NR < 150) }' AGENTS.md &&
  printf '@AGENTS.md\n' | cmp - CLAUDE.md &&
  npx @wondelai/harness-audit
```

## Absolute rules

- Run Git only in your own worktree. Never run `git` in the main checkout or move the main branch. From main,
  `git -C <main checkout> worktree add -b <new-branch> <new-path> main` is allowed.
  Leave the shared stash, git config and worktree list alone. Save unfinished work in a WIP commit.
- Check `bin/metatron-remote status` before building. Wait when the builders are saturated.
  Build and test through `bin/metatron-docker`. Never use host Maven, mvnw, javac or a host-side VM for tests.
- Keep the live Java server and its container running. Use isolated `build` verbs for agent work.
- Check Docker mounts with `DRY_RUN=1` from inside a container. See the
  [build environment](docs/agents/build-environment.md) and [console harness](docs/agents/console-harness.md).

## Secrets and local configuration

- For Docker Compose, copy [dist/docker/.env.example](dist/docker/.env.example) to `dist/docker/.env`.
- For remote builders, copy [bin/test/metatron-remote.env.example](bin/test/metatron-remote.env.example) to
  `bin/test/metatron-remote.env`.
- Never commit secrets, credentials, tokens, private keys or populated local env files. Use placeholders in committed
  examples.

## Finding code and project decisions

- Start code discovery with codebase-memory-mcp. Use `search_graph` to locate symbols, `trace_path` for callers,
  `get_code_snippet` for source and `query_graph` for relationships. Use text search for literals, configs or missing
  graph results.
- Hindsight bank `coding-agent::metatron` is shared across harnesses. Search its knowledge pages before a bug fix,
  test, feature, design explanation or commit. Read the relevant page and verify claims against the current code.
  Use `hindsight_reflect` for a past decision's rationale. Report unavailable memory tools.
- Search before recording a dated finding with `hindsight_ingest_document`. Preserve exact values.
  Record stale facts as `Correction: <topic>` with evidence. Keep harness-specific memory in addition to the shared
  record.
- Call `hindsight_capture_initiative` before implementing a feature and update its page when scope changes.
  Skip chores and bug fixes. Credit recalled facts with `🧠 From Hindsight memory (<page>)`.

## Scoped instructions

When agents share a checkout, follow [AGENTSWARM.md](AGENTSWARM.md) before the first write.

Read the applicable file when a change crosses directories:

- [Java runtime and instruction sets](src/main/java/AGENTS.md) covers APIs, objects, spaces and address handling.
- [Tests](src/test/AGENTS.md) covers JUnit fixtures, mtron scenarios and assertions. New code requires tests.
- [Documentation](docs/AGENTS.md) maps generated website files to their sources. Edit skill sources in
  `docs/skills/`. Update references, examples and `?docq` strings when their documented behavior changes.
  Create or rewrite Markdown only on request or for mechanical updates.

## Landing on main

Read [CONTRIBUTING.md](CONTRIBUTING.md). Use conventional commits and reference the relevant issue.

1. Commit on your branch in your worktree.
2. Run `git rebase main` there.
3. Start the background `metatron-reviewer` in Claude Code with the base from `git merge-base main HEAD`.
   Give the reviewer the applicable scoped instructions. Landing proceeds while the review runs.
   Verify findings in code and fix them on the branch or in a follow-up commit.
4. Run the affected test classes on the rebased tree and check the counts.
5. Immediately before handing the human the merge command, run `git log --oneline HEAD..main` in your worktree.
   If it lists commits, repeat the rebase and verification. Hand Marko
   `git -C <main checkout> merge --ff-only <branch>`.

Use absolute paths in handoff commands and give every Git step an explicit `-C` directory.
Write referenced files before handoff and identify files available only in one checkout, including the ignored
`.claude/` hooks.
