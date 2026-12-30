# mADE — metatron Agent Development Environment

**An agent development environment written in mtron.** mADE gives coding agents a place to
work — and a way for humans to watch them work: workspaces, agents, runners, jobs, recipes,
services and messages are metatron objects in spaces, and the portal's saved grids are the
windows onto them.

mADE is generic on purpose. Workspaces, jobs and runners know nothing about metatron or
maven: **mADE is the application, metatron is an instance.** A profile supplies the recipes
(`verify`, docs, fmt), the build image, the servers and the project's knowledge. Another
project is another profile.

## What it does

- **Workspaces and agents** — a workspace is a repo/worktree, the commit it is at, and the
  paths an agent may write; an agent is an identity (a harness session) linked to a
  workspace, with an inbox.
- **Runners** — LAN hosts, each a metatron node with a docker endpoint (`dckrspace::T`),
  scored by load, cores and in-flight leases. The current `metatron-remote` fleet (ginger,
  chibi, chokes, axel, booger) is the first runner set.
- **Jobs and recipes** — a job is a row: kind, workspace, params, owner, state, runner,
  container, logs, result. A recipe is data: `verify` = lint + landing suites + `test-select`
  + tests + docs. `bin/metatron-docker`, `bin/verify` and `bin/metatron-site` become clients
  of the job space.
- **Services and servers** — long-running things (a metatron server, a docs preview, an
  ollama) with addresses and health; an agent can raise an ephemeral metatron server to test
  expressions without the live one.
- **Messages and records** — append-only rows with `?subq` subscriptions: job events, agent
  mailboxes, peer notes.
- **Cards and grids** — the human window: JS cards (`xxx-card.json` in `fsspace`) and saved
  portal grids (`portal_page`) — a different grid for each domain of discourse.

## Principles

- **mtron first.** The app is a boot profile (`made.app.mtron`) and an instruction set
  (`made.instset.mtron`) over metatron's spaces. Java grows only when the platform lacks a
  general capability (container log capture, cross-node `?subq`, atomic claim), and every
  such change is a general feature any metatron app can use — never mADE-specific.
- **Data, not code.** Recipes, runner lists, profiles, cards and grids are values in spaces.
- **No silent mocks.** A capability is either real (with a test) or named as a gap.

## Direction

0. **Job and runner spaces** — one node holds the record; today's scripts write a job row;
   MCP gains `job_submit` / `job_status` / `job_wait` / `job_log`; a jobs card and a
   "build fleet" grid read it.
1. **Runners as nodes** — a runner boot exposes its docker through `dckrspace::T`, subscribes
   to its queue, runs the build container, posts state and logs; ssh+rsync stays as fallback.
2. **Recipes and verification** — verify/docs/fmt as profile data; results (`Tests run:`,
   `fail::`) are job fields.
3. **Services and ephemeral servers** — `server_up` / `server_eval`, docs preview.
4. **Cards and grids** — split the portal's panel registration into `xxx-card.json`; the
   agent-ide card and the inbox card.
5. **Generalise** — the app's names leave metatron; metatron becomes a profile.

## Layout

```
docs/apps/made/
  README.md             this file: what mADE is and where it is going
  made.app.mtron        the application boot profile
  mm.instset.mtron      the metatron runner status profile
  acceptance.steps      console checks for the runner table
  made.instset.mtron    the instruction set: workspace, agent, runner, job, recipe, service, message
  doc/made.doc.md       the guide
  test/made.test.mtron  the application's tests
```

The [runner status table](doc/made.doc.md#runner-status) is available in the console
with `*/dev/metatron/runner/+/status/+.>>format`. The remaining phases are planned.
