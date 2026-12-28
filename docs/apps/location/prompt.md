# location

Use real locations to test the [geo instruction set](../../../lib/phaseshift/geo/geo.instset.mtron).
Read Ronald Bradford's [location extract](https://github.com/ronaldbradford/data/tree/main/mysql-data/location)
on demand and keep a local copy. Distribute its rows over three tblespaces. Keep the schema and the
geographic queries in mtron so someone at a console can change them.

Data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), ODbL 1.0.

## Try it

From the checkout root run `bin/metatron -b docs/apps/location/location.app.mtron`.
The app harvests three peers with fresh SQLite databases. Only the file cache survives a restart.
The module in `lib/phaseshift/location` declares the rows and the app's `location.instset.mtron`
translates Nominatim field order into geo coordinates.

Use the console commands in `acceptance.steps` to load the first row of each partition. To load
the whole extract instead, start a fresh session and use the three ranges in the boot file.
Each write appends a new row. Two observations with the same place ID can have different coordinates.

## Checks

1. The console sees three peers. The cache at `.data/location.txt` contains 53,068,384 bytes.
2. Reading lines 0, 30,026 and 60,052 gives one row per peer. The cluster counts three.
3. The first place's bounding box runs from 68.853961° E, 36.7259653° N to 68.8605004° E, 36.7311868° N.
4. From the first point near Kunduz the other two are about 5,431.602 km and 3,919.406 km away.
   These checks use the haversine formula with a mean Earth radius of 6,371,008.8 m.

The full extract contains 90,078 observations, including 10,193 with country code `gb`.
