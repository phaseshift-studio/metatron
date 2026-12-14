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

`InstSetTool.verify(Path)` validates one package directory in a booted machine. The overload that takes a package
root checks the header's `instset` against the directory's exact path below that root. The tool validates the file
layout, regenerates both documentation files in a temporary copy, and runs the tests selected by the header when
`test/` is present. Missing optional fields and directories are reported as warnings.
