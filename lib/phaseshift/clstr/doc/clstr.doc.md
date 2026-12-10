# clstr

Instruction set `/phaseshift/clstr`

harvest local peers, share their network prefixes, and connect their shared machine stacks.

## Instructions

```mtron
harvest?rec<=int{*}(uri{?}::T)
```

```mtron
clique?rec<=rec()
```

```mtron
cluster?rec<={0}(prefixes=>uri{*}::T,shared_machine_name=>uri::T)
```
