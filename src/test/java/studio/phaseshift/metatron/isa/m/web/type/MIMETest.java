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

package studio.phaseshift.metatron.isa.m.web.type;

import org.junit.jupiter.api.Test;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.isa.m.db.dcmnt.schema.storage.ObjBSONSerializer;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.web.parser.ObjHTMLSerializer;
import studio.phaseshift.metatron.isa.m.web.parser.ObjJSONSerializer;
import studio.phaseshift.metatron.isa.m.web.parser.ObjPlainTextSerializer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;

class MIMETest extends AbstractMetatronTest {
    @Test
    void plainTextPreservesQuotesAndNewlines() {
        final String text = "\"café\n'peer'\"";
        final var plain = MIME.MIMEType.TEXT_PLAIN;
        assertEquals(text, plain.serializer().write(str(text)));
        assertArrayEquals(text.getBytes(StandardCharsets.UTF_8), plain.toBytes(str(text)));
        assertEquals(text, plain.fromBytes(text.getBytes(StandardCharsets.UTF_8)).strValue());
    }

    @Test
    void testOf() {
        assertEquals(MIME.MIMEType.APPLICATION_JSON, MIME.MIMEType.of("application/json"));
        assertEquals(MIME.MIMEType.APPLICATION_ZIP, MIME.MIMEType.of("application/zip"));
        assertEquals(MIME.MIMEType.APPLICATION_MTRON_JSON, MIME.MIMEType.of("application/x-mtron+json"));
        assertEquals(MIME.MIMEType.TEXT_HTML, MIME.MIMEType.of("text/html; charset=UTF-8"));
        assertNull(MIME.MIMEType.of(null));
        assertNull(MIME.MIMEType.of("unknown/type"));
    }

    /**
     * THE CONSOLE OFFERS ONLY CODECS THE SERVER NEGOTIATES: the portal console's in and out selects
     * (boot/space/web/index.html) name each codec by its full mime, which the server reads back as a MIMEType.
     */
    @Test
    void testTheConsoleOffersOnlyNegotiatedCodecs() throws IOException {
        final String page = Files.readString(Path.of("boot/space/web/index.html"));
        final Matcher selects = Pattern.compile("<select id=\"(in|out)-mime\"[^>]*>(.*?)</select>", Pattern.DOTALL).matcher(page);
        final List<String> found = new ArrayList<>();
        final List<String> offered = new ArrayList<>();
        while (selects.find()) {
            found.add(selects.group(1));
            final Matcher options = Pattern.compile("<option value=\"([^\"]+)\"").matcher(selects.group(2));
            while (options.find()) offered.add(options.group(1));
        }
        assertEquals(List.of("in", "out"), found);
        assertEquals(2L, offered.stream().filter(MIME.MIMEType.APPLICATION_MTRON_JSON.value::equals).count());
        assertEquals(List.of(), offered.stream().filter(mime -> null == MIME.MIMEType.of(mime)).toList());
    }

    @Test
    void testFromExtension() {
        assertEquals(MIME.MIMEType.TEXT_CSS, MIME.MIMEType.fromExtension("style.css", null));
        assertEquals(MIME.MIMEType.APPLICATION_JAVASCRIPT, MIME.MIMEType.fromExtension("script.js", null));
        assertEquals(MIME.MIMEType.TEXT_HTML, MIME.MIMEType.fromExtension("index.html", null));
        assertEquals(MIME.MIMEType.APPLICATION_JSON, MIME.MIMEType.fromExtension("data.json", null));
        assertEquals(MIME.MIMEType.APPLICATION_LD_JSON, MIME.MIMEType.fromExtension("data.jsonld", null));
        assertEquals(MIME.MIMEType.APPLICATION_LD_JSON, MIME.MIMEType.fromExtension("data.json+ld", null));
        assertEquals(MIME.MIMEType.IMAGE_PNG, MIME.MIMEType.fromExtension("image.png", null));
        assertEquals(MIME.MIMEType.IMAGE_JPEG, MIME.MIMEType.fromExtension("photo.jpeg", null));
        assertEquals(MIME.MIMEType.TEXT_JAVA, MIME.MIMEType.fromExtension("/src/studio/phaseshift/metatron/isa/m/mInstSet.java", null));
        assertEquals(MIME.MIMEType.APPLICATION_MTRON, MIME.MIMEType.fromExtension("file.mtron", null));
        assertEquals(MIME.MIMEType.APPLICATION_ZIP, MIME.MIMEType.fromExtension("bundle.zip", null));
        assertEquals(MIME.MIMEType.APPLICATION_MTRON, MIME.MIMEType.fromExtension("file", null));
        assertEquals(MIME.MIMEType.TEXT_PLAIN, MIME.MIMEType.fromExtension("file.unknown", MIME.MIMEType.TEXT_PLAIN));
        assertNull(MIME.MIMEType.fromExtension("file.unknown", null));
        assertNull(MIME.MIMEType.fromExtension(null, null));
    }

    @Test
    void testIsJson() {
        assertTrue(MIME.MIMEType.APPLICATION_JSON.isJson());
        assertTrue(MIME.MIMEType.APPLICATION_LD_JSON.isJson());
        assertFalse(MIME.MIMEType.TEXT_HTML.isJson());
    }

    @Test
    void testIsHtml() {
        assertTrue(MIME.MIMEType.TEXT_HTML.isHtml());
        assertFalse(MIME.MIMEType.APPLICATION_JSON.isHtml());
    }

    @Test
    void testIsMtron() {
        assertTrue(MIME.MIMEType.APPLICATION_MTRON.isMtron());
        assertFalse(MIME.MIMEType.APPLICATION_JSON.isMtron());
    }

    /**
     * CODE AS CODE: a str that holds JavaScript is written as the source itself under text/javascript, and read back as a
     * str of it — the way a page fetches a module's code by its address (?mimeq=text/javascript). The portal reads every
     * obj as application/x-mtron+json (Marko, 2026-12-15); application/x-mtron+js, which did this, is retired.
     */
    @Test
    void testJavaScriptIsTheSourceItself() {
        assertEquals(MIME.MIMEType.TEXT_JAVASCRIPT, MIME.MIMEType.of("text/javascript"));
        assertNull(MIME.MIMEType.of("application/x-mtron+js"), "the retired mime names nothing");
        Machine.write(f("/usr/mime/code"), str("1.+2"));
        assertEquals(str("1.+2"), Machine.read(f("/usr/mime/code?mimeq=text/javascript")),
                "code is read at its address as a str of the source, which travels as a text frame");
        assertInstanceOf(ObjPlainTextSerializer.class, MIME.MIMEType.TEXT_JAVASCRIPT.serializer());
        assertEquals("1.+2", new String(MIME.MIMEType.TEXT_JAVASCRIPT.serializer()
                        .outputBytes(ObjmtronSerializer.parse("'1.+2'")).array(), StandardCharsets.UTF_8));
        assertEquals("1.+2", MIME.MIMEType.TEXT_JAVASCRIPT
                .fromBytes("1.+2".getBytes(StandardCharsets.UTF_8)).strValue());
    }

    @Test
    void testIsXml() {
        assertTrue(MIME.MIMEType.APPLICATION_XML.isXml());
        assertTrue(MIME.MIMEType.APPLICATION_ATOM_XML.isXml());
        assertTrue(MIME.MIMEType.APPLICATION_XHTML_XML.isXml());
        assertFalse(MIME.MIMEType.APPLICATION_JSON.isXml());
    }

    @Test
    void testIsAudio() {
        assertTrue(MIME.MIMEType.MEDIA.isAudio());
        assertTrue(MIME.MIMEType.MEDIA_MPEG.isAudio());
        assertFalse(MIME.MIMEType.APPLICATION_JSON.isAudio());
    }

    @Test
    void testIsBinary() {
        assertTrue(MIME.MIMEType.APPLICATION_OCTET_STREAM.isBinary());
        assertFalse(MIME.MIMEType.APPLICATION_JSON.isBinary());
    }

    @Test
    void testIsPlain() {
        assertTrue(MIME.MIMEType.TEXT_PLAIN.isPlain());
        assertFalse(MIME.MIMEType.APPLICATION_JSON.isPlain());
    }

    @Test
    void testIsBSON() {
        assertTrue(MIME.MIMEType.APPLICATION_BSON.isBSON());
        assertFalse(MIME.MIMEType.APPLICATION_ZIP.isBSON());
    }

    @Test
    void testIsZip() {
        assertTrue(MIME.MIMEType.APPLICATION_ZIP.isZip());
        assertFalse(MIME.MIMEType.APPLICATION_ZIP.isText());
        assertFalse(MIME.MIMEType.TEXT_PLAIN.isZip());
    }

    @Test
    void testSerializer() {
        assertInstanceOf(ObjmtronSerializer.class, MIME.MIMEType.APPLICATION_MTRON.serializer());
        assertInstanceOf(ObjJSONSerializer.class, MIME.MIMEType.APPLICATION_JSON.serializer());
        assertInstanceOf(ObjHTMLSerializer.class, MIME.MIMEType.TEXT_HTML.serializer());
        assertInstanceOf(ObjBSONSerializer.class, MIME.MIMEType.APPLICATION_BSON.serializer());
        assertInstanceOf(ObjJavaSerializer.class, MIME.MIMEType.TEXT_JAVA.serializer());
        assertInstanceOf(ObjZipSerializer.class, MIME.MIMEType.APPLICATION_ZIP.serializer());
        // THE LOSSLESS JSON IS ITS OWN MIME (Marko, 2026-12-09): application/x-mtron+json writes an obj as data, its
        // point kept, while application/json stays the plain document
        assertEquals("{\"_bid\":\"/m/int\",\"_tid\":{\"uri\":\"/m/int\",\"p\":[3,3],\"c\":[3,3]},\"_value\":5}",
                new String(MIME.MIMEType.APPLICATION_MTRON_JSON.serializer().outputBytes(ObjmtronSerializer.parse("{3}5")).array(),
                        StandardCharsets.UTF_8));
        assertEquals("5", MIME.MIMEType.APPLICATION_JSON.serializer().write(ObjmtronSerializer.parse("{3}5")).toString());
        assertTrue(MIME.MIMEType.APPLICATION_MTRON_JSON.isText());
        // assertTrue(Content.ContentType.TEXT_PLAIN.serializer() instanceof ObjSimpleJSONSerializer);
    }
}
