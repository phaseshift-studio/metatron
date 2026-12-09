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

package studio.phaseshift.metatron.isa.m.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;

class SourceHeaderTest extends AbstractMetatronTest {

    @ParameterizedTest
    @CsvSource(
            delimiter = '%',
            value = {
                "[== | [mode=>local] | ==] 1 % [mode=>local]",
                "[== title ==] [== | [label=>'| ==]'] | ==] 1 % [label=>'| ==]']",
                "[== | [label=>'😀'] | ==] 1 % [label=>'😀']",
                "[== | [=>] | ==] 1 % [=>]",
                "[== ordinary comment ==] 1 %",
                "1 [== | [mode=>local] | ==] %",
                "\"[== | [mode=>local] | ==]\" %"
            })
    void readsAnOptionalLeadingSourceHeader(final String source, final String expected) {
        final var result = mParser.m_source_header().parse(source);
        final mParser.SourceHeader header = result.get();
        assertEquals(null != expected, header.present(), source);
        assertEquals(ObjmtronSerializer.parse(null == expected ? "[=>]" : expected), header.metadata(), source);
        assertEquals(source.length(), header.body().length(), "the body keeps the original source offsets");
        final int bodyValue = source.lastIndexOf('1');
        if (bodyValue >= 0) assertEquals('1', header.body().charAt(bodyValue), source);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "[== | [mode=>local] ==] 1",
                "[== | 42 | ==] 1",
                "[== | [mode=>local] |",
                "[== | [mode=>local] | ==] [== | [=>] | ==] 1"
            })
    void rejectsMalformedOrRepeatedSourceHeaders(final String source) {
        final var result = mParser.m_source_header().parse(source);
        assertEquals(true, result.isFailure(), source);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "[== | invalid header | ==] 2+3",
                "[== | [label=>'| ==]'] | ==] 2+3",
                "[== | [label=>\"\"\"| ==]\\\"\"\"] | ==] 2+3"
            })
    void ordinaryParsingSkipsTheHeaderAsAComment(final String source) {
        checkCodeParseApply(LOG, source, "5");
    }
}
