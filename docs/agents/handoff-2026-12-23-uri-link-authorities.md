# URI link(), shuffle(), and rot() on cluster routes

## Link authority hops and machine stacks

A coordinator can name a node by its route through the spawn tree. For example, `//a//b` reaches the child called `//b` from `//a`. Extend the existing URI link operation so two such routes compose when the left route ends at the first hop of the right route. Consume their shared hop once. Both `~*` and `link()` should reach the same implementation.

### Link acceptance examples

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

## Shuffle authority-only routes

Extend the URI shuffle product to interleave two sequences of authority hops. Each interleaving contributes one route, preserving the hop order within each operand. Evaluate the examples as URI values in an isolated VM.

| Expression | Expected terms in the URI sum |
|---|---|
| `<//a>.shuffle(<//b>)` | `//a//b` and `//b//a`, once each |
| `<//a//b>.shuffle(<//c//d>)` | `//a//b//c//d`, `//a//c//b//d`, `//a//c//d//b`, `//c//a//b//d`, `//c//a//d//b`, `//c//d//a//b`, once each |
| `<//a>.shuffle(<//a>)` | `//a//a` with coefficient two |

Compare URI sums including coefficients, independently of display order. The first case gives both directed edges for an unordered pair of distinct peers, which is the motivating clique example.

Add regression coverage for the existing data-path shuffle and its documented mixed-component case, `<//0/a>.shuffle(<//1/b>)`, which currently yields URI zero. The requested extension concerns authority-only operands. Update the shuffle section in `docs/skills/mtron/references/m-instset-mtron.md` with an executable authority example and verify the rendered result.

## Rotate authority-only routes

The console returned `//1//2//3` for `//1//2//3.rot(2)`. Extend the existing signed rotation to the sequence of authority hops. A positive count moves hops from the tail to the front. A negative count moves them from the front to the tail. Reduce the count modulo the number of hops.

```mtron
//1//2//3.rot(1)    [-- //3//1//2 --]
//1//2//3.rot(2)    [-- //2//3//1 --]
//1//2//3.rot(-1)   [-- //2//3//1 --]
//1//2//3.rot(3)    [-- //1//2//3 --]
//1//2//3.rot(4)    [-- //3//1//2 --]
```

Use the two-hop rotation as the regression case and the full turn as an identity check. Keep the existing data-path rotation tests, including `a/b/c.rot(2)` yielding `b/c/a`. Add an executable authority-only example beside them in the mtron instruction reference.
