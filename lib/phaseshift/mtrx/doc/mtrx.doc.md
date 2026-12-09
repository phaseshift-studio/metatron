# mtrx

Instruction set `/phaseshift/mtrx`

Author drstynx

Sparse integer matrices. A row key maps column keys to cells. Missing cells are zero.

## Types

```mtron
rec::T[/m/inst/branch(/m/inst/is(/m/inst/eq([=>])),/m/inst/isa([uri::T=>rec::T[?[uri::T=>int::T]]]))]@/phaseshift/mtrx/mtrx
```

```mtron
mtrx::T[?[uri::T=>rec::T[/m/inst/isa([<0>=>int::T])./m/inst/is(/m/inst/dom()./m/inst/count()./m/inst/eq(1))]]]@/phaseshift/mtrx/vec
```

## Instructions

```mtron
iden?mtrx<=(n=>nat::T)
```

```mtron
hada?mtrx<={0}(a=>mtrx::T,
               b=>mtrx::T)
```

```mtron
mult?mtrx<=mtrx(right=>mtrx::T)
```

## Rewrites

```mtron
/phaseshift/mtrx/rewrite/iden_matrix_removal?code<=code(){
  update([iden(n::T).mult(iden(n::T))=>iden(<${*n}>)]) }
```

## Sugars

```mtron
[' o ',/phaseshift/mtrx/inst/hada]
```
