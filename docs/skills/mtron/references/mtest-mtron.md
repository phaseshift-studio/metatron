```mtron
*clstr:.to(motifs/clstr_selected/instset)

*<fs:lib/phaseshift/clstr/test/clstr.test.mtron>.
  -<[<generate_spread> => >>generate_spread].
  to(motifs/clstr_selected/test)

mtest::[module=>motifs/clstr_selected].run().
  -<[passed=> >>passed,failed=> >>failed]
```
