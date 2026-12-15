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

package studio.phaseshift.metatron.isa.m.web.parser;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronUISerializer;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;

/**
 * THE LOSSLESS FORM IS ONE SPELLING ON BOTH SIDES. Each row of src/test/resources/lossless_json/rows.csv is an obj as the
 * machine writes it in x-mtron and in application/x-mtron+json: the spelling read is written as the json, and the json
 * read is written as the spelling. The portal's JS suite (docs/website/js/test/mtron_obj_test.js) reads the same rows and
 * builds from each json the obj its text parser builds from the spelling, naming types through redirect.csv — the
 * machine's own name table, which the second test holds those rows to. pretty.csv is the text a person reads: the
 * machine's prettyPrint of each json, which the portal lays out itself (docs/website/js/sdk/obj_mtron_ui_serializer.js).
 */
public class LosslessJsonRowsTest extends AbstractMetatronTest {

    @BeforeAll
    static void web() {
        InstSet.importInstSet(WEB_ISA_TID);
    }

    @ParameterizedTest
    @CsvFileSource(resources = "/lossless_json/rows.csv", delimiter = '%', quoteCharacter = '`', maxCharsPerColumn = 65536)
    void testAnObjTravelsAsItsLosslessJson(final String spelling, final String json) {
        assertEquals(json.trim(), ObjJSONSerializer.single().write(ObjmtronSerializer.parse(spelling.trim())).toString(),
                "the spelling read is written as the json");
        assertEquals(spelling.trim(), ObjmtronSerializer.single().write(ObjJSONSerializer.parse(json.trim())),
                "the json read is written as the spelling");
    }

    @ParameterizedTest
    @CsvFileSource(resources = "/lossless_json/pretty.csv", delimiter = '%', quoteCharacter = '`', maxCharsPerColumn = 65536)
    void testThePageLaysOutWhatTheMachinePrettyPrints(final String json, final String pretty) {
        final Obj obj = ObjJSONSerializer.parse(json.trim());
        assertEquals(pretty.trim().replace("\\n", "\n"),
                new String(ObjmtronUISerializer.prettyPrint().outputBytes(obj).array(), StandardCharsets.UTF_8),
                "the text a person reads, as the machine lays it out");
    }

    @ParameterizedTest
    @CsvFileSource(resources = "/lossless_json/redirect.csv", delimiter = '%')
    void testTheRowsAreNamedAsTheMachineNamesThem(final String name, final String home) {
        final fURI path = f(home.trim());
        final Obj homes = Machine.read(f("::mem/redirect")).asRec().at(uri(name.trim()));
        assertEquals(List.of(path), homes.stream().map(Obj::uriValue).filter(path::equals).toList(),
                name.trim() + " is one of the names the machine writes " + path + " by: " + homes);
    }
}
