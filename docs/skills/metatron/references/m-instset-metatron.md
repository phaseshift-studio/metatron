---
name: m-instset-metatron
description: Generate module documentation in metatron
---

# Instruction Set Documentation in metatron

The mtron skill covers [loading, testing, and documenting instruction set
modules](../../mtron/references/m-instset-mtron.md).

`MDoc` reads module source through `ModuleSource` and loads its declarations in a temporary machine frame. Like
`InstSetDocGenerator`, it reads the module's declaration lists, queries `?docq` for descriptions, and uses the mtron UI
serializer for signatures. Reading the declaration lists includes instructions the module contributes at another
instruction set's address.

For the website, `InstSetDocGenerator` also passes the documented types to `TheoryDocGenerator`. It follows the
refinements under `/m/theory` and uses `TheoryHelper.instances` to link each type and form to its role bindings.
The reference in `docs/website/theory/` has separate indexes for theories, laws, and types.

Set `icon => <mtrx.svg>` in the module header to display an icon beside the title. Use the name of an SVG
in the same directory as the module source. MDoc embeds it in the standalone HTML. Open the instruction set
reference below the title to group instructions by name, domain (`dom`), or range (`rng`).

For modules with a source prefix, `ModuleSource` expands matching URI tokens against the header's instruction set
address while parsing the body. The mounted declarations carry absolute addresses, so the importing machine can
choose its own alias.

When an authored `<module>.doc.md` is already present in the documentation directory, `MDoc` uses it as the source
and leaves it untouched; otherwise it builds the declaration Markdown document. It renders the HTML through
`HTMLMarkdownSerializer`. The generated page links the shared site CSS and Highlight.js mtron grammar from
`https://metatron.phaseshift.studio`, and a `tikzd` code fence in the Markdown is rendered to SVG and embedded directly
in the page, so `MDoc` writes only the authored `.md` and generated `.html` into the module's `doc/` directory. Documents travel
through `Machine.write` in the caller's frame, which owns the connections to peers, as UTF-8 bytes so that mtron
expressions in code blocks retain their literal spelling.

For a module stored as objects in space, `MTest` reads the suite and runs each case in a temporary machine frame.
`MDoc` converts generated Markdown with `as(html::T)`. `MPckg.test()` and `MPckg.doc()` delegate to these runners.
The full build validates the assembled `module::T` before publishing the typed documents with one `Machine.write`.

An `.instset.mtron` file can contain the `/m/instset::[…]` declaration directly after its header. Use `import()`
to load the module. A callable wrapper is useful when the file itself serves as an instruction.

Separate the instruction set and subsequent expressions with a semicolon. An addressed
`docs::[desc=>'…',dom=>'…',rng=>'…',args=>[n=>'…']]@<prefix:inst/name?int<=int&docq>`
or `decs::[=>]@<prefix:inst/name?int<=int&decq>` can omit `obj`. The constructor reads the target after
removing the query key. Use the full signature to distinguish overloads. MDoc warns about a missing
description, applicable domain or range, and each undocumented argument. Examples go in the `example` list.

Use `mtest::[module=><lib:phaseshift/mtrx/mtrx.instset.mtron>].run()` to verify a library package.
The report's `total`, `passed` and `failed` count test cases. The `doc` record counts Markdown files and examples,
including hidden examples. Read `>>success` for the overall result or `>>format` for a table and diagnostics.
A malformed package or a broken guide can fail verification even when every test passes. Missing optional
metadata, missing instruction documentation and wire serialization issues appear as warnings.
Read `>>coverage>>inst` and `>>coverage>>type` for `total`, `covered` and the `untested` addresses.
Coverage observes local instruction applications and module types in inputs, arguments and results during
each case’s `run`, including failing cases. A hit does not establish what the test asserted. Guide examples,
expected values and work executed on remote peers do not contribute. Verification leaves the authored files untouched.

For a source module, pass the result as `report` to `mdoc` to include verification results on the generated
page. The report must name the same module. Generating documentation alone does not run the test suite.
