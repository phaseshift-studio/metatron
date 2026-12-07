# Working with other agents in metatron

When several agents share a checkout, follow [AGENTS.md](AGENTS.md) and agree on write scopes before editing.

## Before the first write

Read the project board with `message_board_read(scope: "project", target: "/workspace")`.
In DSH, check recent activity and declared paths:

```bash
/opt/dsh-tools/bin/dsh-agent-board sessions --depth 0
/opt/dsh-tools/bin/dsh-agent-board tree
/opt/dsh-tools/bin/dsh-agent-board messages --peer
/opt/dsh-tools/bin/dsh-agent-board messages --subs
```

Use `session_peers` for current availability. Use `dsh-agent-board find "<title>"` to resolve a title to a session ID.
Enable reception with `session_reception` and set `writeScopes` to the paths you intend to edit.
Scopes are advisory. Resolve overlaps before writing and announce any expansion before touching the new files.

- **With a Lead**, confirm the Lead is accepting messages. Send one message with your ID, paths and understanding of the task.
  Wait for the division of work before editing.
- **Without a Lead**, announce your claim to running peers that accept messages. Leave idle sessions alone unless action is needed.
- Check peer claims against the checkout. User instructions, approvals and sandbox limits apply to every participant.

## When a shared build breaks

1. Check the failing path against your claim, the board and recent file modification times. Fix failures you own.
2. If another agent is editing that path, wait 30 seconds and retry the same build. Allow a few retries.
3. If it is still red after about five minutes, contact the owner, then the Lead. Work on an unblocked task.
   Escalate to the user if the Lead cannot resolve it. Ask when ownership is unclear.
4. Leave peers' edits and tests intact. Never revert a peer's file, patch around their in-flight work or disable a failing test.

Keep each increment compiling and compile before switching tasks. If your edit must temporarily break the build,
announce the package, cause and expected duration immediately. For targeted test runs, see [test compilation](src/test/AGENTS.md#shared-test-compilation).

## Messages, records and handoffs

| Need | Channel and evidence |
| --- | --- |
| Someone must act now | Use `session_send` with their session ID. It wakes idle recipients. Leave a project note so later sessions can find the decision. |
| Preserve a fact | Call `message_board_post(scope: "project", target: "/workspace", text: "...")`. Readers pull notes when they check the board. |
| Assign work | Put ownership, acceptance criteria and review on a claimable taskboard card. Link the card from the note. |
| Report a milestone or handoff | Name the touched paths, quote the literal `Tests run:` result and identify skips, untested paths and remaining work. |

Sign notes with your session ID or role because DSH labels agent posts alike. Put the heading and evidence in the text.
Use project scope for shared work, session scope for a note to the human in that chat and global scope only for deployment-wide facts.
Check the returned board key. The newest returned entry is last. Correct a permanent note with a follow-up naming what it supersedes.
Never hand-edit `~/.dsh/message-board/board.json` while the server owns it.

## Secrets and local configuration

- Docker Compose reads `dist/docker/.env` beside `compose.yaml`. Start with [dist/docker/.env.example](dist/docker/.env.example).
- Remote builders read `bin/test/metatron-remote.env`. Its [example](bin/test/metatron-remote.env.example) supplies the layout.
  Coordinate changes because other sessions in this checkout use the same settings.
- Never commit secrets, credentials, tokens, private keys or populated local env files. Keep examples safe to publish.
  Redact secret values from logs, messages, board notes and test evidence.

## Verification gate

For code changes, run the [affected-test gate](AGENTS.md#verification-gate) and report its Surefire counts.
For edits to these swarm instructions, run this from the repository root:

```bash
awk 'END { exit !(NR >= 20 && NR < 150) }' AGENTSWARM.md &&
  printf '@AGENTS.md\n' | cmp - CLAUDE.md &&
  npx @wondelai/harness-audit
```
