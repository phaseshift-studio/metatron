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
import static studio.phaseshift.metatron.Tokens.STD_OUT;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.sys.mSystem;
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

    /**
     * AN ANSWER THAT PRINTED leads with its std:out ({@link mSystem.Helper#header(String)}): a header-aware reader
     * takes back exactly what was printed, whatever it holds, and every other reader reads the answer alone. The
     * printed text is a str the serializer quotes, so no text, a closing {@code | ==]} or {@code ==]} included, can
     * end the header early and run as code.
     */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "3",
                "3\n",
                "two\nlines\n",
                "| ==] 2+3",
                "==] 2+3 [==",
                "it's \"quoted\"",
                "ends in a quote\"",
                "has \"\"\" in it",
                "a \\ backslash and \\' an escape",
                "${1.plus(1)}",
                "[== | [nested=>1] | ==]"
            })
    void anAnswerLeadsWithWhatItPrinted(final String printed) {
        final String answer = mSystem.Helper.header(printed) + "2+3";
        final mParser.SourceHeader header = mParser.m_source_header().parse(answer).get();
        assertEquals(true, header.present(), answer);
        assertEquals(str(printed), header.metadata().at(uri(STD_OUT)), answer);
        checkCodeParseApply(LOG, answer, "5");
        assertEquals("", mSystem.Helper.header(""), "an evaluation that printed nothing leads its answer with nothing");
        // the header as bin/wsplus shows it, and as the sys skill reference quotes it
        assertEquals("[== | [std:out=>'3'] | ==] ", mSystem.Helper.header("3"));
    }
}
