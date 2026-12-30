The full Nominatim dataset is not distributed with metatron. The file
places.jsonld contains six records from the full dataset.

Before building the site from a fresh checkout, download all 90,078
records from GitHub and check the exact bytes used by the article.
The offsets in the experiment depend on this version and its LF line
endings. Run these commands from the root of the metatron checkout.

    curl -fL -o docs/articles/data/locations.jsonld \
        https://raw.githubusercontent.com/ronaldbradford/data/7eaad3049431a38cf3927e3ae9acbc0c8144da05/mysql-data/location/location.json

    echo 'c9e0cc9f37a6a8cc750ec1e827abe3bb95d358491092d8d59604db77bc3d87ac  docs/articles/data/locations.jsonld' | sha256sum -c -
    bin/metatron-docker --harness codex --desc "Build the location article" build docs docs/articles/partitioning-range-algebra.md

The source file is named location.json. Save it as locations.jsonld so
metatron reads each line as a separate JSON object.

Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright
