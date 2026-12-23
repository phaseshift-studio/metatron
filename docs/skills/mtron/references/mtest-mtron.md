```mtron
*clstr:.to(motifs/clstr_selected/instset)

*<fs:lib/phaseshift/clstr/test/clstr.test.mtron>.
  -<[<spread_graph> => >>spread_graph].
  to(motifs/clstr_selected/test)

mtest::[module=>motifs/clstr_selected].run().
  -<[passed=> >>passed,failed=> >>failed]
```
