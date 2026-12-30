The full Nominatim dataset is not distributed with metatron. The file
places.jsonld contains six records from the full dataset.

To download all 90,078 records from GitHub, run this command from the
root of the metatron checkout.

    curl -fL -o docs/articles/data/locations.jsonld \
        https://raw.githubusercontent.com/ronaldbradford/data/7eaad3049431a38cf3927e3ae9acbc0c8144da05/mysql-data/location/location.json

The source file is named location.json. Save it as locations.jsonld so
metatron reads each line as a separate JSON object.

Data © OpenStreetMap contributors, ODbL 1.0. https://osm.org/copyright
