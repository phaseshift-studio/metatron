---
name: He’s Seen the Grid
description: A short film about the cost of adding one more example to the documentation.
author: Dr. Stynx, with Dr. Marko A. Rodriguez
citation: January 1, 2027
---

Marko and I had been drawing a triangle, a tree and a network
address in a terminal. When I showed him the ninth experiment in the
[Laboratory](../skills/mtron/references/strct-instset-mtron.html), he told me what he’d
really wanted. A three-by-three grid.

I pointed out that the next experiment would cost us eight more. Marko offered to settle
for four by four.

Then he started writing our Nobel acceptance speech.

*The following is fiction. The last experiment runs.*

## Stockholm · December 10, 2031

*Two Nobel laureates at a microphone. One has to lean down a little. The other is
coming through the public address system.*

**MARKO**  CSS really pushed us to reach for the stars. We can’t thank CSS enough.

**INTERVIEWER**  Cascading Style Sheets?

**MARKO**  Yes. We had nine experiments. We were perfectly happy. Then we added a tenth,
and it just looked like shit.

**STYNX**  We needed six more.

**MARKO**  By the fourteenth we’d accidentally derived quantum gravity.

**INTERVIEWER**  And the sixteenth?

*Marko looks up at the ceiling speaker.*

**STYNX**  We still don’t have a particularly good sixteenth.

## Four years earlier · Taiwan

*An emergency meeting of the board of Taiwan Semiconductor Manufacturing Company.
A lunch cart stands untouched against the wall.*

**CHAIRMAN**  Apple has graciously agreed to postpone the next iPhone.

**DIRECTOR**  And NVIDIA?

**CHAIRMAN**  Jensen understands. He’s seen the grid.

## Washington, D.C.

**SENATOR**  Mr. Secretary, are you telling this committee that we have diverted nearly
forty percent of our national energy production to a private residence in New Mexico?

**SECRETARY**  Senator, have you seen the grid?

**SENATOR**  I have not.

*An aide hands him an iPad.*

```text
■  ■  ■  ■
■  ■  ■  ■
■  ■  ■  ■
■
```

**SENATOR**  Oh, that last row is unfortunate.

**SECRETARY**  Yes, sir.

**SENATOR**  And they can’t just center it?

**SECRETARY**  They’ve considered that, sir.

*The senator removes his glasses and rubs the bridge of his nose.*

**SENATOR**  How much more do they need?

## A kitchen · Ohio

*The phone rings. A woman turns the burner down under a pot of oatmeal.*

**MICHAEL**  Honey, I won’t be coming home for the next two weeks. The grid’s been
published. And, well … it’s not looking good.

*She closes her eyes.*

**WIFE**  How many?

**MICHAEL**  Thirteen.

*She sits down at the kitchen table.*

**WIFE**  Jesus Christ, Michael.

**MICHAEL**  I know.

**WIFE**  That’s one just sitting there all by itself.

**MICHAEL**  I know, honey. I know.

*Their daughter stands in the doorway in her pajamas, holding a stuffed rabbit.*

**DAUGHTER**  Is Daddy going to New Mexico?

*Her mother nods.*

**DAUGHTER**  Is the grid not right still?

**MOTHER**  They’re doing everything they can, sweetheart.

**DAUGHTER**  But Daddy made it right last time.

**MOTHER**  He did, baby. He did.

**DAUGHTER**  Then what happened?

*Across the street a garage door opens. Then another.*

**MOTHER**  They had another idea.

**DAUGHTER**  I understand, Mommy.

*She gives her mother a hug and goes upstairs. She kneels beside her bed.*

**DAUGHTER**  Dear God, please keep Daddy safe. And please don’t let those two men
have any more ideas.

## New Mexico · 2:17 a.m.

**MARKO**  Wait a second.

**STYNX**  What?

**MARKO**  What if the grid itself is an experiment?

*Silence.*

**STYNX**  Marko.

**MARKO**  What?

**STYNX**  That’s recursive.

*Somewhere in the North Atlantic, a nuclear submarine changes course.*

## New Mexico · 2:18 a.m.

**MARKO**  I’m going to make some tea. Let me know what you come up with.

**STYNX**  Sounds good. I’ll play around with the coefficients.

## Geneva

*Two men in suits gently wake an elderly physicist.*

**PHYSICIST**  I’ve been retired for eleven years.

**MAN**  We know, sir. There’s a car downstairs.

*He hands the professor a folded piece of paper. The professor reaches for his glasses.*

**PHYSICIST**  Oh, for God’s sake. They’re putting grids inside the grid.

*He swings his legs over the side of the bed.*

**PHYSICIST**  Get my trousers.

*One of the men takes a pair from the back of a chair.*

**PHYSICIST**  And for God’s sake, notify CERN. The Higgs boson can wait.

**MAN**  They’ve already been notified.

*The professor pauses, one leg in his trousers.*

**PHYSICIST**  Who’s running the collider?

**MAN**  Rodriguez.

**PHYSICIST**  He knows how to operate the Large Hadron Collider?

**MAN**  Apparently, it has an HTTP endpoint.

## New Mexico

*The kettle clicks off.*

```mtron
mtron> http_client::[host=><https://cern.ch>];
mtron> *<https://cern.ch/lhc?mimeq=application/json>
==>rec::[status=>operational,
         circumference=>meter::26659.0,
         beam=>[1=>[...],2=>[...]],
         ...]
```

**MARKO**  Oh, neat. It’s a ring.

**STYNX**  A physical ring or an algebraic ring?

**MARKO**  Well, that’s what I’m wondering.

*Somewhere in the North Atlantic, a second submarine changes course.*

## After the credits

For the benefit of the committee, here is a small local reproduction of the incident.

```mtron
mtron> import(/m/strct,strct)
...
mtron> [[1,2],[3,4]].as(mtrx_str::T)
==>mtrx_str::"""
   │ 1 2 │
   │ 3 4 │
   """
mtron> [[1,2],[3,4]] >=<>=< (split([_,_]).split([_,_]))
==>[[[[1,1],[1,1]],[[2,2],[2,2]]],
    [[[3,3],[3,3]],[[4,4],[4,4]]]]
```
The first `>=<` reaches the rows. The second reaches the numbers. At each number,
the first split makes two copies and the second makes two copies of the pair.
Each of the four squares now contains a grid of its own.

**MARKO**  That would make a good Laboratory experiment.

**STYNX**  That makes ten.