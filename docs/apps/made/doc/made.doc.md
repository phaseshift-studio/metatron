# made — the metatron Agent Development Environment

mADE is a generic agent development environment written as an mtron application. It is where
coding agents get a workspace, a job queue, runners to run the work on, services and servers
to test against, and the records of what happened — and where humans get a portal grid to
watch and steer all of it.

The application knows nothing about metatron. **mADE is the application; metatron is an
instance.** A profile supplies the recipes (verify, docs, fmt), the build image, the servers
and the project's knowledge. Another project supplies another profile.

## Running the skeleton

From the checkout root:

```bash
bin/metatron -b docs/apps/made/made.app.mtron
```

The boot profile mounts this directory on `app:` and imports `made.instset.mtron` as `made`,
then opens a console. At the console:

```
1./made/inst/hello()        [-- 'made'
```

## The objects

The instruction set declares the types mADE is made of; the spaces hold the rows.

| Type | What it is |
|---|---|
| `made:workspace` | a repository or worktree, the commit it is at, and the paths an agent may write |
| `made:agent` | a harness session working in a workspace, with an inbox |
| `made:runner` | a LAN host that can run jobs: cores, memory and a docker endpoint |
| `made:job` | one submitted unit of work: kind, workspace, owner, state, runner and result |
| `made:recipe` | a named sequence of steps a job runs |
| `made:service` | a long-running thing with an address and a health |
| `made:message` | a record from one agent or space to another; subscriptions ride `?subq` |

`made:inst/hello` is the application's ping: it replies `'made'` and gives the test file
something to call while the first real instructions are written.

## Where the metatron instance enters

The metatron profile — data, not code — supplies:

- **recipes**: `verify` (lint, landing suites, `test-select`, the selected tests, docs),
  `docs` (MarkdownRunner / metatron-site), `fmt`;
- **the image** the runners start containers from (`metatron-build:25`);
- **the servers** services are for (the metatron server on `//host:8555`, docs preview);
- **the knowledge** an agent needs (the skill docs, the instset references).

## Direction

The phases are in the [README](../README.md): job and runner spaces first, then runners as
nodes, recipes and verification, services and ephemeral servers, cards and grids, and finally
the generalisation step that lifts the app's names off metatron.

## Gaps

The skeleton holds types and one ping; there are no job, runner or message instructions yet,
and the boot profile has not been run through the console harness. Every phase adds its
instructions with tests in [`test/made.test.mtron`](../test/made.test.mtron) and its
documentation here.
