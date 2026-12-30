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

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class LocationWireTest extends AbstractMetatronTest {

    @ParameterizedTest
    @CsvSource(delimiter = '%', value = {"GVR0??", "Restaurante?", "????", "trail?name=road", "42"})
    public void roundTrip(final String highway) {
        final Obj record = ObjJSONSerializer.simple().readString(
                "{\"3761597\":{\"place_id\":84737345,\"address\":{\"highway\":\"" + highway + "\"}}}");
        final String wire = ObjmtronSerializer.single().write(record);
        assertEquals(record, ObjmtronSerializer.parse(wire), wire);
        final Obj keyed = ObjJSONSerializer.simple().readString("{\"" + highway + "\":42}");
        final String relation = ObjmtronSerializer.single().write(keyed);
        assertEquals(keyed, ObjmtronSerializer.parse(relation), relation);
    }
}
