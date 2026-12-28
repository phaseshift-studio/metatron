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

package studio.phaseshift.metatron.isa.m.db.tble;

import com.google.gson.JsonParser;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static studio.phaseshift.metatron.furi.fURI.Singleton.f;

/**
 * Data © OpenStreetMap contributors, ODbL 1.0, https://www.openstreetmap.org/copyright.
 * Run only this test with -Dtest=LocationDatasetTest -Djunit.jupiter.conditions.deactivate=org.junit.jupiter.engine.extension.DisabledCondition.
 * Set -Ddataset.sample=true for the first row of each partition and the geo queries only.
 * Set -Ddataset.dir to the directory containing location.json to reuse an existing copy.
 */
@Disabled("Downloads the location dataset and starts three peers")
public class LocationDatasetTest extends AbstractMetatronTest {
    private static final TbleDataset LOCATION = new TbleDataset(
            "https://raw.githubusercontent.com/ronaldbradford/data/7eaad3049431a38cf3927e3ae9acbc0c8144da05/mysql-data/location/location.json",
            "c9e0cc9f37a6a8cc750ec1e827abe3bb95d358491092d8d59604db77bc3d87ac", 90078);

    @Test
    @Timeout(value = 90, unit = TimeUnit.MINUTES)
    void locations(@TempDir final Path directory) throws Exception {
        Machine.evaluate("http_client::[host=><https://#>]");
        final Path file = LOCATION.cached(Path.of(System.getProperty("dataset.dir", "target/datasets")));
        final String first;
        try (final var input = Files.newBufferedReader(file)) {
            first = input.readLine();
        }
        final String displayName = JsonParser.parseString(first).getAsJsonObject().get("display_name").getAsString();
        final var type = f("/phaseshift/location/place");
        final boolean sample = Boolean.getBoolean("dataset.sample");
        final var databases = LOCATION.load(file, directory, type, sample);
        Machine.evaluate("fsspace::[pattern=>repo:#,route=>[repo:=><.>]]@::mem/space/repo");
        Machine.evaluate("import(*<repo:lib/phaseshift/geo/geo.instset.mtron>,geo)");
        Machine.evaluate("import(*<repo:docs/apps/location/location.instset.mtron>,nominatim)");
        TbleDataset.query(databases, type, directory, () -> {
            if (sample) {
                checkCodeParseApply(LOG, "*//{1,2,3}/data/place/+.count()", "3");
            } else {
                checkCodeParseApply(LOG, "*//1/data/place/+.count()", "30026");
                checkCodeParseApply(LOG, "*//2/data/place/+.count()", "30026");
                checkCodeParseApply(LOG, "*//3/data/place/+.count()", "30026");
                checkCodeParseApply(LOG, "*//{1,2,3}/data/place/+.count()", "90078");
                checkCodeParseApply(LOG, "*//1/data/place/+.isa([country_code=>'gb']).count()", "15");
                checkCodeParseApply(LOG, "*//2/data/place/+.isa([country_code=>'gb']).count()", "28");
                checkCodeParseApply(LOG, "*//3/data/place/+.isa([country_code=>'gb']).count()", "10150");
                checkCodeParseApply(LOG, "*//{1,2,3}/data/place/+.isa([country_code=>'gb']).count()", "10193");
            }
            checkCodeParseApply(LOG, "*//1/data/place/1/name.nominatim:box()",
                    "geo:bbox2d::[68.853961,36.7259653,68.8605004,36.7311868]");
            // Independent haversine distances from Kunduz to the first row of each other partition.
            checkDistance(2, 5431601.52087525);
            checkDistance(3, 3919405.65706404);
            checkCodeParseApply(LOG, "*//1/data/place/1/place_id", "112226120");
            checkCodeParseApply(LOG, "*//1/data/place/1/display_name", "'" + displayName + "'");
            checkEquality(LOG, ObjJSONSerializer.simple().inputBytes(first),
                    ObjmtronSerializer.parse("*//1/data/place/1/name").apply(), true);
        });
    }

    private void checkDistance(final int peer, final double meters) {
        checkCodeParseApply(LOG, "*//1/data/place/1/name.nominatim:point().geo:distance(*//" + peer
                + "/data/place/1/name.nominatim:point()).minus(/m/math/metric/meter::" + meters
                + ").as(real::T).is(lt(0.3937007874)).is(gt(-0.3937007874)).count()", "1");
    }
}
