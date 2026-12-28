# Experience

Codex, December 28, 2026. This was my first pass at this application. I had the checkout,
the project's shared memory, two working apps and direct guidance from the user.

## Survey

| Dimension | Stars out of 5 | Why |
| --- | :---: | --- |
| Docs findability | 4 | The geo walk put longitude first and gave the radius and units. I needed the git-graph boot file to see which imports belong on each peer. |
| Language fit | 4 | A file range and a remote column are both reads. That made it easy to try three observations before committing to the full load. |
| Error messages | 2 | A file ending in .json was read as one document. The resulting failure printed megabytes of data. The byte limit and the need for an explicit text read took separate probes to find. |
| Tooling | 4 | mtest showed the actual schema next to the expected one. The console harness let me repeat the same peer queries from a clean boot. |
| Platform stability | 3 | I had to guard against a truncated HTTP response. The first repository check also showed two unexpected peer connections in clstr. |
| Overall | 4 | The geographic calculations were short. Most of my time went to getting a faithful record from the file into a row and proving where it landed. |

## What helped

I initially put the schema in Java. Moving it into an instruction set gave the console and the test
the same declaration. Reading `?typeq` exposed a test that had written into memory even though
the row count looked right. I would start the next dataset with that check.

Nominatim lists its bounds south, north, west, east. A test that computes the distance from
a point to itself would pass even with both axes reversed. Two distances to other peers and
an explicit check of all four bounds give much better feedback.

## Checks that changed the app

With a clique, three successful writes gave a total of five on one run and six on another.
Two distance queries even returned zero. I changed the boot to `harvest()` and had the
coordinator address each peer directly. The acceptance steps now check each place ID before
asking geo for a distance. The console shortens real numbers, so the box comparison runs
inside mtron before the console prints the result.
