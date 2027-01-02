# metatron

metatron is the Java virtual machine. mtron is its functional language. Use both names in lowercase.
Use American English. Before naming a class, method, or field, or describing a concept in Javadoc or prose,
look up the term in the API that defines the concept and in the project documentation. Reuse that term.
For example, call an instruction set an instruction set and a version counter a version counter.
If the sources disagree or the term is unclear, ask the user before introducing a new name.
Name new mtron files `<name>.<usage>.mtron`, such as `mach.instset.mtron`.

Read "Terminology Rosetta Stone" in Hindsight bank `coding-agent::metatron`.
`http://ginger.local:8888/v1/default/banks/coding-agent%3A%3Ametatron/documents/terminology-rosetta-stone-preferred-terms-over-crept-in-lingo-marko-2026-12-21`
and use its preferred terms in new code and prose.

## Every obj is a function

Read [PlatonicObj.java](src/main/java/studio/phaseshift/metatron/isa/m/type/PlatonicObj.java).
Every obj has a Java representation `jvm()`, a type reference `tid()`, an optional address `vid()`,
and a function `apply(lhs)` mapping an obj to an obj. Even a value is a function. In mtron, `1.apply(10)` returns `1`.

When an instruction transforms the same obj, compute the Java result in helpers and call `lhs.jvm(result)`
once in the instruction body. This preserves the type and anchor. Each intermediate call can check the type
and write to memory. A fresh `lst(slots)` loses the refinement and anchor. For a new obj or a change of
type, choose the result type and address according to the instruction's contract.

After `a -> [1,2,3,4]`, `@a.rot(2)` must return `[3,4,1,2]@a` and `*a` must read `[3,4,1,2]`.
Test the value, `tid()`, `vid()` and subsequent read. Include a refined type so a base type cannot pass by accident.

## Commands

- Install in a fresh directory with `curl -fsSL https://metatron.phaseshift.studio/install.sh | bash`.
- Run `bin/metatron-docker dev` from the checkout root on a free host with ports 8555 and 8777 available.
  It recreates the named dev container. Never point it at the live server.
- Package the production JAR from the checkout root with `bin/metatron-docker build`.

## Verification gate

**Verify code changes** from the root of your own worktree with
`./bin/verify --harness <claude|codex|dsh|opencode> --desc "<what the change does>"`.

It runs `./bin/lint` (spotless:check, checkstyle:check and the portal JavaScript's ESLint), the landing scripts' own
Python suites, the portal's browser checks when the portal changed ([testing](docs/agents/testing.md)), then the test
classes `./bin/test/test-select` names for the change: always `mInstSetTest`, then the area the change touches. Builds
are job submissions: `bin/verify`, `bin/hunk-revert-check` and `bin/metatron-docker` (before its
verb) take `--harness` and `--desc`, or read `METATRON_HARNESS` and `METATRON_TASK_DESC`; `bin/verify` refuses
before lint without them. The format check is ratcheted to `origin/main`, so it checks the files a branch touched,
not the whole tree; `bin/metatron-docker build fmt` applies that format. When no test class uses the change it lints
and says so: identify the affected suite explicitly (e.g. `bin/metatron-docker build test -Dtest=memSpaceTest`).
Never supply an empty class or method selector.

Inspect the classes reported by `./bin/test/test-select` and the Surefire summary. Require a positive `Tests run:` count
with zero failures and errors.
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

## Production boundary

The live deployment is the user's, and an agent never deploys to it, restarts it, migrates it or deletes it:

- never point `bin/metatron-docker dev` at the live server; it recreates the live `metatron` container;
- never push the production images `.github/workflows/docker.yml` publishes, and never deploy by hand;
- never touch the remote builders' daemons (`chibi`, `chokes`, `ginger`) or the databases they serve;
- never read the secrets in `dist/docker/.env` or `bin/test/metatron-remote.env`.

## Secrets and local configuration

- For Docker Compose, copy [dist/docker/.env.example](dist/docker/.env.example) to `dist/docker/.env`.
- For remote builders, copy [bin/test/metatron-remote.env.example](bin/test/metatron-remote.env.example) to
  `bin/test/metatron-remote.env`.
- Never commit secrets, credentials, tokens, private keys or populated local env files. Use placeholders in committed
  examples.

## MCP servers

`.mcp.json` lists the servers this codebase expects: hindsight (project memory), codegraph (symbols and callers),
metatron (the live VM), tikz (article diagrams) and playwright (JS front-end checks). Claude Code reads it directly
and asks once for approval. Another harness gets the same list from `bin/mcp <harness>`: `codex` prints the
`[mcp_servers.*]` tables for `.codex/config.toml`, `cursor` writes `.cursor/mcp.json`.

Machine-specific commands and endpoints are `${VAR:-default}` overrides in that file, never edits to it. The hindsight
entry runs the installer's copy in `~/.hindsight` (`npx @vectorize-io/hindsight-coding-agents install <harness>`),
which reads `~/.hindsight/coding-agent.json`; a copy in the checkout is missing from every worktree. The last two
servers are task-specific: tikz for article diagrams, playwright for front-end work.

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
3. At each landing, ask the user whether to run `metatron-reviewer`, unless he already requested review of this change.
   Start the reviewer only with his explicit approval for this run. Continue verification while awaiting his answer.
   For an approved review, give the reviewer the base from `git merge-base main HEAD` and the applicable scoped
   instructions. Landing proceeds while the review runs.
   Verify findings in code and fix them on the branch or in a follow-up commit.
4. Run the affected test classes on the rebased tree and check the counts.
5. Immediately before handing the human the merge command, run `git log --oneline HEAD..main` in your worktree.
   If it lists commits, repeat the rebase and verification. Hand user
   `git -C <main checkout> merge --ff-only <branch>`.

Use absolute paths in handoff commands and give every Git step an explicit `-C` directory.
Write referenced files before handoff and identify files available only in one checkout, including machine-local
configuration such as `.claude/settings.local.json`.
