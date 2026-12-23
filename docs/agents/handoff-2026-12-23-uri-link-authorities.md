# Extend URI link() to authority hops and machine stacks

A coordinator can name a node by its route through the spawn tree. For example, `//a//b` reaches the child called `//b` from `//a`. Extend the existing URI link operation so two such routes compose when the left route ends at the first hop of the right route. Consume their shared hop once. Both `~*` and `link()` should reach the same implementation.

## Acceptance examples

```mtron
//a//b ~* //b//c           [-- //a//b//c --]
//a//b.link(//b//c)        [-- //a//b//c --]
//a//b ~* //x//c           [-- <noobj> --]
//a//b ~* //b              [-- //a//b --]
//a//a ~* //a//b           [-- //a//a//b --]
//a//b ~* //b//c ~* //c//d [-- //a//b//c//d --]
```

Machine-stack linking is also required. Apply the same tail/head rule to the machine component (the `:::machine::` case). For stacks with entries `[a,b]` and `[b,c]`, the result must have entries `[a,b,c]`. Joining `[a,b]` to `[x,c]` must yield the URI zero, `<noobj>`. Test both spellings of the instruction using the parser’s canonical machine-stack URI literals, including an existing repeated machine name away from the junction. Test that a matching name in a different URI component does not accidentally satisfy the machine junction.

Use distinct hop names in the primary tests so comparing the wrong end fails visibly. Preserve repeated hops away from the junction. Exercise the existing path cases alongside them, including `/a/b/c ~* /c/e/f` and `/a/b/c ~* /d/e/f`. Consult the existing URI implementation and tests for pattern matching and component boundaries before extending the rule to patterned or mixed-component routes.

The returned URI is a value. The examples should run in an isolated VM with no peers. Add focused tests and update the `link()` section in `docs/skills/mtron/references/m-instset-mtron.md`. Run the repository verification gate and render the changed reference.
