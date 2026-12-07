# Java runtime and instruction sets

Use `final` on variables and arguments, `this.` on fields and lowercase short log messages.
Reuse names from `Tokens.java`, existing builders and `XXX.Helper` utilities. Throw exceptions with `MTronException.of()`.
Keep long-lived state visible to mtron as an `Obj` (usually a `Rec`). Reuse existing metatron types and avoid global registries.
Use `Machine.read()` and `Machine.write()` for scoped and remote data access.

## API design

- Expose only operations a component's user needs. Put shared algorithms and lifecycle or file I/O in its static `Helper`.
- Inline single-use trivial helpers. Keep the minimum hooks a contract needs. Remove redundant aliases and derivable arguments after checking callers.
- Put a shared type in its own file. Nest a refinement or helper that belongs to one host.
- Implement a shared algorithm once and test its contract across components. The parental-prefix walk lives in `Component.Prefix.Helper`.
- A prefix door reads the effective snapshot (nearest declaration wins). Writes store only local differences.
  Register from this level's rows. Write an empty table as `noobj`. Keep hot prefix lookup allocation-free.
- Keep per-event helpers allocation-free. Read existing constant map keys directly. Building an obj or resolving a type can reenter `TypeGraph.memo`.
- Extend `AbstractSpace` for automatic router registration. Register instruction sets through the `META-INF/services/` SPI.
- When retiring keyed data, search the key, token, literal and meaning across source, boot, config, tests, skill references and `?docq`.
  Update Javadoc links and check the resulting tree after an IDE move.

## Values and addresses

- Return the empty collection (`rec0()` or `lst()`) for an empty query. Avoid null and `Optional<Obj>`.
- Read through a possibly absent record with `x.at(K).orElse(rec0()).at(K2)`.
- Use `obj.stream()` for one or many matches. A single member collapses to itself. Multiple matches can inherit a member's tid and vid.
  Don't branch on a read result's shape. Sort by ledger id when order matters.
- A `+` read yields rels. Use `stream().map(Obj::asRel).map(Rel::second)` for values.
  Rebuild each address from its relative key with `Space.Helper.head(pattern).extend(key)`.
- Use `fURI` for addresses and `Obj` for values. Build URIs with `f()` and the fluent API.
- `head`/`tail` keep segments and `retract`/`pretract` drop segments. All preserve the scheme, host and leading slash.
  Call `removePrefix` only after `hasPrefix` verifies the segment boundary. Root an empty slice with `Space.Helper.root(...)`.
- Use `push` for a machine frame. A peer is a dialed network authority. Reject a host on push, including a host without an explicit port.
  Keep `hop` for sharded fold height and `move seam` for a move's frame transition.
