# clstr

Instruction set `/phaseshift/clstr`

harvest local peers, share their network prefixes, and connect their shared machine stacks.

## Instructions

```mtron
harvest?rec<=int{*}(#{?}::T)
harvest?rec<=uri(#{?}::T)
spread?#{*}<=uri(#::T)
prefix?rec<=uri()
prefix?rec<=uri(rec::T)
```

To grow two generations, have each spawning machine fetch the boot as plain text. The spawning machine reads the header for JVM options, then the new peer evaluates the body.

```mtron
<//{0,1}//{0,1}>.clstr:spread(|clstr:harvest(*<http://localhost:8777/peer/boot?mimeq=text/plain>))
```

After harvest, each parent can send its known prefixes to each child, omitting the child's own name. On a parent that knows only `//0` and `//1`, this gives the two siblings names for one another. The endpoint keeps its scheme, port, and route. The child joins the incoming record with its own table and writes the result to `::net/prefix`. Repeating a binding is idempotent. Use a distinct alias when the same name denotes different endpoints at different levels.

```mtron
<//{0,1}>.spread(|prefix())
```

To choose the names per child, pass a generated record to `prefix(row)` from the spread action. For example, this gives `//0` the local alias `//next` for the parent's `//1` endpoint.

```mtron
//0.spread(|prefix(-<[//next=>*~::net/prefix.>-.is(dom().eq(//1)).rng()]))
```

The boot can set a heap cap for each peer it starts.

```mtron
[== | [jvm=>[options=>"-Xmx5g"]] | ==]
```

```mtron
clique?rec<=rec()
```

```mtron
clstr:inst/cluster?rec<={0}(prefixes=>uri{*}::T,shared_machine_name=>uri::T)
```
