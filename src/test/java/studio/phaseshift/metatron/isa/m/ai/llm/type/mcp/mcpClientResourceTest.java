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

package studio.phaseshift.metatron.isa.m.ai.llm.type.mcp;

import dev.langchain4j.mcp.client.McpBlobResourceContents;
import dev.langchain4j.mcp.client.McpTextResourceContents;
import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;

import java.util.List;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

/** The record a resource read answers: its catalog entry (metadata) with the content the server sent. */
public class mcpClientResourceTest extends AbstractMetatronTest {

    private static Rec catalogEntry() {
        return rec(uri(URI), uri("references/a.md"),
                uri(NAME), str("a"),
                uri(DESC), str("a resource"),
                uri(MIME_TYPE), str("text/markdown"));
    }

    @Test
    public void testResourceRecordCarriesTextAndMetadata() {
        final Obj record = mcpClient.resourceRecord(catalogEntry(), "references/a.md",
                List.of(new McpTextResourceContents("references/a.md", "the content", "text/markdown")));
        final Rec read = record.asRec();
        checkEquality(LOG, str("the content"), read.at(uri(TEXT)), true);
        checkEquality(LOG, uri("references/a.md"), read.at(uri(URI)), true);
        checkEquality(LOG, str("a"), read.at(uri(NAME)), true);
        checkEquality(LOG, str("a resource"), read.at(uri(DESC)), true);
        checkEquality(LOG, str("text/markdown"), read.at(uri(MIME_TYPE)), true);
    }

    @Test
    public void testResourceRecordCarriesBlobAsBase64Text() {
        final Obj record = mcpClient.resourceRecord(catalogEntry(), "references/a.md",
                List.of(new McpBlobResourceContents("references/a.md", "aGVsbG8=", "application/octet-stream")));
        checkEquality(LOG, str("aGVsbG8="), record.asRec().at(uri(TEXT)), true);
    }
}
