# clstr

Instruction set `/phaseshift/clstr`

harvest local peers, share their network prefixes, and connect their shared machine stacks.

## Instructions

```mtron
harvest?rec<=int{*}(#{?}::T)
harvest?rec<=uri(#{?}::T)
spread?#{*}<=uri(#::T)
```

To grow two generations, have each spawning machine fetch the boot as plain text. The spawning machine reads the header for JVM options, then the new peer evaluates the body.

```mtron
<//{0,1}//{0,1}>.clstr:spread(|clstr:harvest(*<http://localhost:8777/peer/boot?mimeq=text/plain>))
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
