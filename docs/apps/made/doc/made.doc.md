# mADE — metatron Agent Development Environment

A project is an mtron record. The file `.made/metatron.made.mtron` describes the
metatron checkout. Opening it gives the project an address at `/dev/metatron`.

## Open a project

From the checkout root, start the mADE console.

```bash
bin/metatron -b docs/apps/made/made.app.mtron
```

The boot profile imports `made:`, mounts the checkout at `fs:`, and opens the project
with this expression.

```mtron
*<fs:.made/metatron.made.mtron>.to(/dev/metatron)
```

To start a project of your own, create a `.made` directory in its root. A name, a root
and the address of the user space are enough. Commands are optional.

```mtron
made:project::[name=>'demo',root=><fs:.>,user=>/usr]@<fs:.made/demo.made.mtron>
*<fs:.made/demo.made.mtron>.to(/dev/demo)
*/dev/demo/user
```

## Find or create a user

Two projects can share `/usr`. The installation chooses the space backing that address.
For example, a `tblespace::T` mount can keep users in MariaDB while the project stays in
the checkout. The project file carries no database credentials.

Read the address first. If the user already exists, this returns the existing record.
Otherwise the second branch creates it.

```mtron
*/usr/marko.else(made:user::[name=>'Marko'].to(/usr/marko))
```

## Inspect a command, then run it

Opening the project runs none of its commands. Read the command record, inspect the
`status` instruction, then call it to populate the runner addresses.

```mtron
*/dev/metatron/command
*/dev/metatron/command/status
/dev/metatron/command/status().dom()
```

| Command | Runs |
|---|---|
| `status()` | `bin/metatron-remote status --json` |
| `verify()` | `bin/verify` with `METATRON_HARNESS` and `METATRON_TASK_DESC` set before launching the console |
| `site()` | `bin/metatron-site all` to rebuild the website |

## Read the runners

Each name returned by `status().dom()` is a key under `/dev/metatron/runner`.
Read the formatted rows or work directly with the measurements.

```mtron
*/dev/metatron/runner/+/status/+.>>format
*/dev/metatron/runner/+/status/machine/building.sum()
```

A read uses the last snapshot. Call `/dev/metatron/command/status()` again to refresh it.
The command sees the hosts available to the process running metatron. An unreachable
host or one known only from build history has no current build count.

The runner constructor accepts a host URI and a status record, or a single entry
keyed by host name. These expressions describe the same runner.

```mtron
made:runner::[host=>//ginger,status=>[machine=>[cores=>24]]]
made:runner::[ginger=>[machine=>[cores=>24]]]
[ginger=>[machine=>[cores=>24]]].as(made:runner::T)
```

For a fleet, split the record before constructing each runner. Keep the original
keys so each runner has an address in the project.

```mtron
[ginger=>[machine=>[cores=>24]],chibi=>[machine=>[cores=>16]]].-<.-<[dom()=>-<.as(made:runner::T)].sum()
```

The project helper `/dev/metatron/runners()` also exposes each shell row's `line`
through `>>format`. See [gaps.json](../gaps.json) for the JSON conversion issue.

## Test the instruction set

Run [made.test.mtron](../test/made.test.mtron) from the mADE console.

```mtron
mtest::[module=><fs:docs/apps/made/made.instset.mtron>].run()>>format
```

The [console checks](../acceptance.steps) exercise the project file, snapshot refresh
and formatted rows. The [command checks](../check-commands.sh) use stand-ins in a
temporary checkout so they can call `verify()` and `site()` without starting builds.
