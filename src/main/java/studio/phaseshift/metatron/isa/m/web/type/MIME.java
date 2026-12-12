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

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.db.dcmnt.schema.storage.ObjBSONSerializer;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Str;
import studio.phaseshift.metatron.isa.m.web.parser.*;
import studio.phaseshift.metatron.util.MTronException;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static studio.phaseshift.metatron.isa.m.type.ObjFactory.LOG;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.*;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class MIME {
    public enum MIMEType {
        APPLICATION_BSON("application/bson"),
        APPLICATION_JSON("application/json"),
        APPLICATION_LD_JSON("application/ld+json"),
        APPLICATION_ZIP("application/zip"),
        MEDIA("media/"),
        MEDIA_MPEG("media/mpeg"),
        APPLICATION_OCTET_STREAM("application/octet-stream"),
        APPLICATION_ATOM_XML("application/atom+xml"),
        APPLICATION_XML("application/xml"),
        APPLICATION_MTRON("application/x-mtron"),
        APPLICATION_MTRON_UI("application/x-mtron-ui"),
        APPLICATION_MTRON_JSON("application/x-mtron+json"),
        APPLICATION_MTRON_JS("application/x-mtron+js"),
        APPLICATION_YAML("application/yaml"),
        APPLICATION_JAVASCRIPT("application/javascript"),
        TEXT_HTML("text/html"),
        TEXT_PLAIN("text/plain"),
        TEXT_CSS("text/css"),
        TEXT_MARKDOWN("text/markdown"),
        TEXT_JAVASCRIPT("text/javascript"),
        TEXT_X_SHELLSCRIPT("text/x-shellscript"),
        TEXT_JAVA("text/x-java"),
        TEXT_PYTHON("text/x-python"),
        TEXT_EVENT_STREAM("text/event-stream"),
        IMAGE_PNG("image/png"),
        IMAGE_JPEG("image/jpeg"),
        IMAGE_GIF("image/gif"),
        IMAGE_SVG("image/svg+xml"),
        IMAGE_ICO("image/x-icon"),
        APPLICATION_XHTML_XML("application/xhtml+xml");
        public final String value;

        MIMEType(final String value) {
            this.value = value;
        }

        /**
         * Returns true if this content type should be transmitted as a WebSocket text frame
         * rather than a binary frame (i.e. it is human-readable UTF-8 text).
         */
        private static final Set<MIMEType> TEXT_MIMES =
                Set.of(APPLICATION_JSON, APPLICATION_LD_JSON, APPLICATION_MTRON, APPLICATION_MTRON_JSON,
                        APPLICATION_MTRON_JS, APPLICATION_YAML, APPLICATION_JAVASCRIPT, APPLICATION_XML,
                        APPLICATION_XHTML_XML, APPLICATION_ATOM_XML);

        public boolean isText() {
            return this.value.startsWith("text/") || TEXT_MIMES.contains(this);
        }

        public static MIMEType of(final String contentType) {
            if (null == contentType) return null;
            final String normalized = contentType.contains(";") ? contentType.substring(0, contentType.indexOf(';')).trim() : contentType;
            return Arrays.stream(MIMEType.values()).filter(ct -> (normalized.equalsIgnoreCase(ct.value))).findAny().orElse(null);
        }

        public static MIMEType of(final String contentType, final MIMEType defaultType) {
            final MIMEType mimeType = MIMEType.of(contentType);
            return null == mimeType ? defaultType : mimeType;
        }

        public static MIMEType fromProbe(final File file, final MIMEType defaultType) {
            try {
                final MIMEType contentType = of(Files.probeContentType(file.toPath()));
                LOG.debug("probed content type: %s", contentType);
                return contentType == null ? defaultType : contentType;
            } catch (final IOException e) {
                LOG.error("using default type %s as file probe failed: %s", defaultType, e);
                return defaultType;
            }
        }

        /**
         * determine the content type from the obj type. e.g. json::T, html::T, markdown::T.
         * defaults to application/mtron.
         */
        public static MIMEType fromType(final Obj obj, final MIMEType defaultType) {
            final fURI basePath = Obj.Helper.specificTypeId(obj).basePath();
            if (basePath.equals(HTML_TID)) return TEXT_HTML;
            if (basePath.equals(MARKDOWN_TID)) return TEXT_MARKDOWN;
            if (basePath.equals(WEB_JSON_TID)) return APPLICATION_JSON;
            if (basePath.equals(XML_TID)) return APPLICATION_XML;
            if (basePath.equals(CSS_TID)) return TEXT_CSS;
            if (basePath.equals(JAVA_TID)) return TEXT_JAVA;
            return defaultType;
        }

        /**
         * determine the content type from a file extension
         */
        public static MIMEType fromExtension(final String filename, final MIMEType defaultType) {
            if (filename == null) return defaultType;
            final String lower = filename.toLowerCase();
            final String extension = (lower.contains(".") ? lower.substring(lower.lastIndexOf('.') + 1) : "").trim();
            if (extension.isEmpty() || extension.equals("mtron")) return APPLICATION_MTRON;
            if (extension.equals("txt")) return TEXT_PLAIN;
            if (extension.equals("css")) return TEXT_CSS;
            if (extension.equals("js")) return APPLICATION_JAVASCRIPT;
            if (extension.equals("md")) return TEXT_MARKDOWN;
            if (extension.equals("html") || extension.endsWith("htm")) return TEXT_HTML;
            if (extension.equals("json")) return APPLICATION_JSON;
            if (extension.equals("xml")) return APPLICATION_XML;
            if (extension.equals("png")) return IMAGE_PNG;
            if (extension.equals("yaml") || extension.equals("yml")) return APPLICATION_YAML;
            if (extension.equals("jpg") || extension.equals("jpeg")) return IMAGE_JPEG;
            if (extension.equals("gif")) return IMAGE_GIF;
            if (extension.equals("svg")) return IMAGE_SVG;
            if (extension.equals("ico")) return IMAGE_ICO;
            if (extension.equals("sh")) return TEXT_X_SHELLSCRIPT;
            if (extension.equals("bash")) return TEXT_X_SHELLSCRIPT;
            if (extension.equals("py")) return TEXT_PYTHON;
            if (extension.equals("java")) return TEXT_JAVA;
            if (extension.equals("zip")) return APPLICATION_ZIP;
            return defaultType;
        }

        public boolean isJson() {
            return this.equals(APPLICATION_JSON) || this.equals(APPLICATION_LD_JSON);
        }

        public boolean isHtml() {
            return this.equals(TEXT_HTML);
        }

        public boolean isMarkdown() {
            return this.equals(TEXT_MARKDOWN);
        }

        public boolean isMtron() {
            return this.equals(APPLICATION_MTRON);
        }

        public boolean isMtronUI() {
            return this.equals(APPLICATION_MTRON_UI);
        }

        /** the lossless JSON of an obj (ObjJSONSerializer's OPAQUE form): data a client reads, never mtron text */
        public boolean isMtronJson() {
            return this.equals(APPLICATION_MTRON_JSON);
        }

        /**
         * THE OBJ'S JAVASCRIPT FORM: an obj written as the JavaScript source it carries — a card
         * module is a str whose content IS the code, so this mime is how a page (or anything
         * else that speaks mime) fetches that code as code, not as an mtron value.
         */
        public boolean isMtronJs() {
            return this.equals(APPLICATION_MTRON_JS);
        }

        /**
         * Returns the type TID for this MIME type (e.g. TEXT_HTML → HTML_TID).
         * Returns null for MIME types that don't have a corresponding metatron type.
         */
        public fURI toTid() {
            return switch (this) {
                case TEXT_HTML -> HTML_TID;
                case TEXT_MARKDOWN -> MARKDOWN_TID;
                case APPLICATION_JSON -> WEB_JSON_TID;
                case APPLICATION_XML -> XML_TID;
                case TEXT_CSS -> CSS_TID;
                case TEXT_EVENT_STREAM -> SSE_TID;
                case TEXT_JAVA -> JAVA_TID;
                case APPLICATION_YAML -> YAML_TID;
                // APPLICATION_MTRON intentionally omitted — it's the structural parse gate
                case APPLICATION_MTRON -> null;
                default -> null;
            };
        }

        public boolean isXml() {
            return this.equals(APPLICATION_ATOM_XML) || this.equals(APPLICATION_XHTML_XML) || this.equals(APPLICATION_XML);
        }

        public boolean isAudio() {
            return List.of(MEDIA, MEDIA_MPEG).contains(this);
        }

        public boolean isBinary() {
            return this.equals(APPLICATION_OCTET_STREAM);
        }

        public boolean isPlain() {
            return this.equals(TEXT_PLAIN);
        }

        public boolean isBSON() {
            return this.equals(APPLICATION_BSON);
        }

        public boolean isZip() {
            return this.equals(APPLICATION_ZIP);
        }

        public boolean isShell() {
            return this.equals(TEXT_X_SHELLSCRIPT);
        }

        public boolean isJava() {
            return this.equals(TEXT_JAVA);
        }

        public boolean isYaml() {
            return this.equals(APPLICATION_YAML);
        }

        public static final String VALUE = "Content-Type";

        public ObjSerializer<?> serializer() {
            if (this.isMtron()) return ObjmtronSerializer.single();
            if (this.isMtronUI()) return ObjmtronUISerializer.prettyPrint();
            if (this.isMtronJson()) return ObjJSONSerializer.single();
            // the write direction is the source itself: the plain-text serializer's bytes ARE the
            // carried text (Str.Helper.cleanString). a TreeSitter JS serializer — ObjJavaSerializer's
            // shape — can take the read direction over later, parsing JS source into an mtron tree.
            if (this.isMtronJs()) return ObjPlainTextSerializer.single();
            if (this.isJson()) return ObjJSONSerializer.web();
            if (this.isYaml()) return ObjYAMLSerializer.single();
            if (this.isHtml()) return ObjHTMLSerializer.single();
            if (this.isXml()) return ObjXMLSerializer.single();
            if (this.isMarkdown()) return ObjMarkdownSerializer.single();
            if (this.isJava()) return ObjJavaSerializer.single();
            if (this.isBSON()) return ObjBSONSerializer.single();
            if (this.isZip()) return ObjZipSerializer.single();
            return ObjPlainTextSerializer.single();
        }

        public Obj exec(final Str source) {
            if (this.isShell()) {
                try {
                    Runtime.getRuntime().exec(new String[]{source.strValue()});
                } catch (final IOException e) {
                    throw MTronException.of(e);
                }
            } else if (this.isMtron()) {
                return ObjmtronSerializer.parse(source.strValue());
            }
            throw MTronException.of("no exec for %s", this.value);
        }

        public boolean hasSerializer() {
            return this.serializer() != null;
        }

        public Obj fromBytes(final String data) {
            return this.fromBytes(data.getBytes());
        }

        public Obj fromBytes(final byte[] data) {
            return Optional.ofNullable(this.serializer())
                    .map(s -> s.inputBytes(ByteBuffer.wrap(data)))
                    .orElseThrow(() -> MTronException.of("no serializer for %s", this.value));
        }

        public byte[] toBytes(final Obj obj) {
            // Bytes are already bytes. The fallback for a type with no serializer is the plain-text one, which
            // would stringify them — so an image read as bytes (fsSpace) has to be written verbatim here, or the
            // transport re-corrupts what the read was fixed to preserve.
            if (obj.isBytes())
                return obj.asBytes().jvm().array();
            return Optional.ofNullable(this.serializer())
                    .map(s -> s.outputBytes(obj).array())
                    .orElseThrow(() -> MTronException.of("no serializer for %s", this.value));

        }
    }
}
