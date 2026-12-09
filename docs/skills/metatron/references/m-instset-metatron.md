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

`MDoc` builds a single Markdown document and renders it through `HTMLMarkdownSerializer`. It writes both documents
through `Machine.write` in the caller's frame, which owns the connections to peers. The documents travel as UTF-8 bytes
so that mtron expressions in code blocks retain their literal spelling.
