# made — the metatron Agent Development Environment

mADE is a generic agent development environment written as an mtron application. It is where
coding agents get a workspace, a job queue, runners to run the work on, services and servers
to test against, and the records of what happened — and where humans get a portal grid to
watch and steer all of it.

The generic instruction set knows nothing about the metatron project. **mADE is the application; metatron is an
instance.** A profile supplies the recipes (verify, docs, fmt), the build image, the servers
and the project's knowledge. Another project supplies another profile.

## Runner status

From the checkout root:

```bash
bin/metatron -b docs/apps/made/made.app.mtron
```

The boot profile imports `made:` and opens `.made/metatron.made.mtron` at `/dev/metatron`.
The project names its root (`fs:.`) and the user space (`/usr`). The installation chooses
how to mount `/usr`. Opening the project runs none of its commands.

Take a snapshot with the project's `status` command. It calls `bin/metatron-remote status --json`
with the SSH and Docker access of the user running metatron.

```mtron
/dev/metatron/command/status().dom()
*/dev/metatron/runner/+/status/+.>>format
*/dev/metatron/runner/+/status/machine/building.sum()
```

The first read groups the shell rows by host. The second adds the running container
counts across measured hosts. A host that cannot be reached has no count. The local
runner also holds the build cap, local restrictions and history totals when present.
The history counts omit malformed log entries without a valid exit code and duration.

Run `/dev/metatron/command/status().dom()` to replace the snapshot and list its hosts.
A read of the snapshot makes no new SSH connections.

## Project commands

Read `*/dev/metatron/command/+` to inspect the instructions. From the checkout root,
`/dev/metatron/command/verify()` runs `bin/verify` using `METATRON_HARNESS` and
`METATRON_TASK_DESC` from the environment. Set both before launching the console.
`/dev/metatron/command/site()` runs `bin/metatron-site all` to rebuild the website.

## Constructing a runner

A runner has a host URI and a status record. The constructor also accepts a single host name
mapped to a record containing a `machine` row. It turns the name into an authority and keeps
all the rows, including any active builds. These expressions describe the same runner.

```mtron
made:runner::[host=>//ginger,status=>[machine=>[cores=>24]]]
made:runner::[ginger=>[machine=>[cores=>24]]]
[ginger=>[machine=>[cores=>24]]].as(made:runner::T)
```

For a fleet, split the record into one entry per host before construction. Keep the original
keys so each runner has an address in the project.

```mtron
[ginger=>[machine=>[cores=>24]],chibi=>[machine=>[cores=>16]]].-<.-<[dom()=>-<.as(made:runner::T)].sum()
```

The metatron project's `/dev/metatron/runners()` also gives each shell row a
`format` field that reads its `line`. Other projects can supply their own status records.

## The objects

The instruction set declares the types mADE is made of; the spaces hold the rows.

| Type | What it is |
|---|---|
| `made:project` | a name, root URI, user space URI and optional commands |
| `made:user` | a named person or agent |
| `made:workspace` | a repository or worktree, the commit it is at, and the paths an agent may write |
| `made:agent` | a harness session working in a workspace, with an inbox |
| `made:runner` | a host URI and its status rows |
| `made:job` | one submitted unit of work: kind, workspace, owner, state, runner and result |
| `made:recipe` | a named sequence of steps a job runs |
| `made:service` | a long-running thing with an address and a health |
| `made:message` | a record from one agent or space to another; subscriptions ride `?subq` |

`made:inst/hello` is the application's ping: it replies `'made'` and gives the test file
something to call while the first real instructions are written.

## Where the metatron instance enters

Planned additions to the metatron profile include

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

[Console checks](../acceptance.steps) cover status, refresh, runner types and the
formatted wildcard read. [gaps.json](../gaps.json) records the JSON conversion
issue encountered while implementing the profile. Job submission and messaging
remain planned.
