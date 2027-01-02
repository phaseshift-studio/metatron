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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;

/**
 * THE LOSSLESS FORM IS ONE WRITTEN FORM ON BOTH SIDES. The rows under src/test/resources/lossless_json are read here and by the
 * portal's JS suite (docs/website/js/test), so a change to either side breaks the suite of the side that changed:
 * <ul>
 *   <li>rows.csv: an obj as the machine writes it in x-mtron and in application/x-mtron+json. The written form read is written
 *   as the json, and the json read is written as the written form; the JS builds from each json the obj its text parser
 *   builds from the written form, and writes that obj as the written form.</li>
 *   <li>pretty.csv: the text a person reads, the machine's prettyPrint of each json read, which the portal lays out
 *   itself (docs/website/js/sdk/obj_mtron_ui_serializer.js).</li>
 *   <li>evaluated.csv: an answer only an evaluation makes (an instruction's definition, whose Java body the json carries
 *   as its language alone): its json, and the text the console prints for it.</li>
 *   <li>written.csv: what the machine writes in x-mtron but does not read back as it, which the page writes as the
 *   machine does.</li>
 *   <li>redirect.csv: the machine's names the rows are written with (its ::instset/redirect), both ways; bigs.csv: a
 *   small uri with several big uris, and the one it is read as.</li>
 * </ul>
 */
public class LosslessJsonRowsTest extends AbstractMetatronTest {

    @BeforeAll
    static void web() {
        InstSet.importInstSet(WEB_ISA_TID);
    }

    @ParameterizedTest
    @CsvFileSource(resources = "/lossless_json/rows.csv", delimiter = '%', quoteCharacter = '`', maxCharsPerColumn = 65536)
    void testAnObjTravelsAsItsLosslessJson(final String writtenForm, final String json) {
        assertEquals(json.trim(), ObjJSONSerializer.single().write(ObjmtronSerializer.parse(writtenForm.trim())).toString(),
                "the written form read is written as the json");
        assertEquals(writtenForm.trim(), ObjmtronSerializer.single().write(ObjJSONSerializer.parse(json.trim())),
                "the json read is written as the written form");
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
    @CsvFileSource(resources = "/lossless_json/written.csv", delimiter = '%', quoteCharacter = '`', maxCharsPerColumn = 65536)
    void testWhatTheMachineWritesButDoesNotReadBack(final String writtenForm, final String json) {
        assertEquals(writtenForm.trim(), ObjmtronSerializer.single().write(ObjJSONSerializer.parse(json.trim())),
                "the json read is written as the written form");
        assertNotEquals(json.trim(), ObjJSONSerializer.single().write(ObjmtronSerializer.parse(writtenForm.trim())).toString(),
                "and the written form does not read back as it: a row that does belongs in rows.csv");
    }

    @ParameterizedTest
    @CsvFileSource(resources = "/lossless_json/evaluated.csv", delimiter = '%', quoteCharacter = '`', maxCharsPerColumn = 65536)
    void testAnAnswerTravelsAndReadsAsTheConsolePrintsIt(final String expression, final String json, final String pretty) {
        final Obj answer = Machine.Helper.evalAt(Machine.current(), () -> Machine.parse(expression.trim()).apply(noobj()));
        assertEquals(json.trim(), ObjJSONSerializer.single().write(answer).toString(), "the answer travels as the json");
        assertEquals(pretty.trim().replace("\\n", "\n"),
                new String(ObjmtronUISerializer.prettyPrint().outputBytes(answer).array(), StandardCharsets.UTF_8),
                "the text a person reads, as the console lays it out");
    }

    @ParameterizedTest
    @CsvFileSource(resources = "/lossless_json/redirect.csv", delimiter = '%')
    void testTheRowsAreNamedAsTheMachineNamesThem(final String name, final String big) {
        final fURI path = f(big.trim());
        final Obj row = Machine.read(f("::instset/redirect")).asRec().at(uri(name.trim()));
        assertEquals(List.of(path), bigs(row).stream().filter(path::equals).toList(),
                name.trim() + " is one of the small uris the machine writes " + path + " by: " + row);
        assertEquals(f(name.trim()), Machine.current().instset().small(path),
                "the name the machine writes " + path + " by");
    }

    @ParameterizedTest
    @CsvFileSource(resources = "/lossless_json/bigs.csv", delimiter = '%')
    void testASmallUriWithSeveralBigUrisIsReadAsOne(final String name, final String big, final String bigs) {
        assertEquals(List.of(bigs.trim().split("\\s+")),
                bigs(Machine.read(f("::instset/redirect")).asRec().at(uri(name.trim()))).stream().map(fURI::toString).toList(),
                "the big uris the machine's table holds for " + name.trim() + ", in its order");
        assertEquals(f(big.trim()), Machine.current().instset().big(f(name.trim())),
                "the big uri the machine reads " + name.trim() + " as");
    }

    /** a small uri's row, its big uri or the stream of its big uris, as the big uris in the order it lists them */
    private static List<fURI> bigs(final Obj row) {
        return row.stream().map(Obj::uriValue).toList();
    }
}
