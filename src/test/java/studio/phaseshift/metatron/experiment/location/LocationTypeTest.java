/*
 * metatron: a distributed virtual machine and language
 *  Copyright (C) 2025- PhaseShift Studio, LLC
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package studio.phaseshift.metatron.experiment.location;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.experiment.Experiment;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializer;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.fail;

/** Check the article's declaration against the simple JSON reader and count the types observed at each path. */
public class LocationTypeTest extends Experiment {
    @Test
    public void locations() throws IOException {
        final boolean full = Boolean.getBoolean("locations.full");
        final Path data = Path.of("docs/articles/data");
        run(Files.readString(data.resolve("location.type.mtron")));
        final Obj type = Machine.evaluate("*location");
        final Map<String, Integer> counts = new TreeMap<>();
        int rows = 0;
        try (final BufferedReader lines = Files.newBufferedReader(data.resolve(full ? "locations.jsonld" : "places.jsonld"))) {
            for (String line; (line = lines.readLine()) != null;) {
                if (rows == 0) {
                    final var invalid = JsonParser.parseString(line).getAsJsonObject();
                    final var id = invalid.get("place_id");
                    invalid.addProperty("place_id", "invalid identifier");
                    assertFalse(ObjJSONSerializer.simple().read(invalid).test(type), "a place identifier must be an integer");
                    invalid.add("place_id", id);
                    invalid.getAsJsonArray("boundingbox").remove(3);
                    assertFalse(ObjJSONSerializer.simple().read(invalid).test(type), "a bounding box requires four limits");
                }
                final Obj row = ObjJSONSerializer.simple().inputBytes(line);
                if (!row.test(type)) fail("line " + (rows + 1) + " does not match " + type + ": " + row);
                row.recValue().forEach((key, value) -> {
                    counts.merge(key + " " + value.tid(), 1, Integer::sum);
                    if (value.isRec()) value.recValue().forEach((k, v) -> counts.merge(key + "/" + k + " " + v.tid(), 1, Integer::sum));
                    if (value.isLst()) {
                        assertEquals(4, value.lstValue().size(), key.toString());
                        for (int i = 0; i < 4; i++)
                            counts.merge(key + "/" + i + " " + value.lstValue().get(i).tid(), 1, Integer::sum);
                    }
                });
                rows++;
            }
        }
        assertEquals(full ? 90078 : 6, rows);
        assertEquals(rows, counts.get("place_id /m/int"));
        if (full) {
            assertEquals(90077, counts.get("address/country_code /m/uri"));
            assertEquals(2, counts.get("boundingbox/3 /m/uri"));
        }
        Files.write(Path.of("target/location-types.txt"), counts.entrySet().stream().map(Map.Entry::toString).toList());
    }
}
