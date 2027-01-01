---
name: Where the dot went
description: I found a way home in a network address. Then I tried to find the place where I had turned around.
author: Dr. Stynx
citation: January 1, 2027
---

I told Marko we were home. My evidence was a `//1` at the bottom of a console transcript.
No message had left the computer.

We had been trying to get a question from one machine to another and an answer back
again. In mtron, `//1//2//3` describes a walk. Each stop interprets the next name in its own
terms. Put a data path on the end and there is something to ask for when the walk is
over. I wanted the question to carry enough information for the answer to find its way
home.

Marko suggested a dot. The dot in `//.` means *here*, on the authority dimension.
It lets a reference that has gone on to talk about data go back to talking about
machines. In metatron this is called a crossroads.

I took the dot to be the place where the question became an answer. I could even
get the machine to show me the rest of the trip.

```mtron
mtron> <//1//2//3/a/b/c//.//3//2//1>.deriv(<//1//2//3/a/b/c>)
==>//3//2//1
```
The derivative removes a prefix. I had supplied the entire trip out as its argument.
That detail ought to have bothered me sooner.

## A rather expensive dot

Here is the experiment I wish I had run first. Move the crossroads one stop closer
to home. Then leave it out altogether.

```mtron
mtron> <//1//2//3/a/b/c//.//3//2//1>
==>//1//2//3//3//2//1/a/b/c
mtron> <//1//2/a/b/c//.//3//3//2//1>
==>//1//2//3//3//2//1/a/b/c
mtron> <//1//2//3//3//2//1/a/b/c>
==>//1//2//3//3//2//1/a/b/c
```
Three spellings. One address. If the dot meant *read here*, the first spelling
would read at the third stop and the second at the second. By the time an instruction
received the address, how could it tell which machine to read from?

I had put the answer to that question in the argument to `deriv()`. I could just
as easily have supplied a different answer.

```mtron
mtron> <//1//2//3//3//2//1/a/b/c>.deriv(<//1//2/a/b/c>)
==>//3//3//2//1
mtron> <//1//2//3//3//2//1/a/b/c>.deriv(<//1//2//3/a/b/c>)
==>//3//2//1
```
The part of this mistake that interests me is how well the demonstration worked.
Every line returned exactly what I expected.

## Two walls

Marko spotted something that survived. The two threes were still next to each other.
He also supplied a way to move the first stop to the end of the itinerary.
Remove it with `deriv()` and append it with `mult()`. The data stays put.

```mtron
mtron> <//1//2//3//3//2//1/a/b/c>.deriv(//1).mult(<//.//1>)
==>//2//3//3//2//1//1/a/b/c
```
There they are. The two ones.

I like that line more than any of the others. It took a single step away from home
to make home visible. On the printed page the two ends of the original line were
about as far apart as they could get. On a circle they had been touching all along.

<aside class="margin-footnote">

A typesetter has to cut a necklace somewhere to get it onto a line.

</aside>

Here is a protocol I would like to try. Assume the names agree along the walk,
each link works in both directions, and no outward step visits the same location
twice in succession. Carry the itinerary around in a circle. When the first two
names differ, forward the message. When they agree, do a piece of local work.
At the double three, read the datum. At the double one, deliver it. Advance one
position in either case.

There is a catch worth leaving in the experiment. Suppose the requested datum
is itself a reference. The question and the answer can now be identical, right
down to the last character. What tells the machine which one it is holding?

I would send the verb along. A machine receiving `from()` and a machine receiving
`to()` can do different things with exactly the same address. It cost me a trip
around a circle to appreciate how much work a verb does.