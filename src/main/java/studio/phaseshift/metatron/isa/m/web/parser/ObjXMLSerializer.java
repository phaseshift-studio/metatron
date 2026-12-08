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

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.OBJ_XML_SERIALIZER_TID;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Rel;
import studio.phaseshift.metatron.isa.m.web.type.AbstractObjSerializer;
import studio.phaseshift.metatron.util.MTronException;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class ObjXMLSerializer extends AbstractObjSerializer<Document> {

    public static final fURI OBJ_XML_SERIALIZER_VID = OBJ_XML_SERIALIZER_TID;

    private static final ObjXMLSerializer INSTANCE = new ObjXMLSerializer();

    public static ObjXMLSerializer single() {
        return INSTANCE;
    }

    public ObjXMLSerializer() {
        this(OBJ_XML_SERIALIZER_TID);
    }

    protected ObjXMLSerializer(final fURI serializerId) {
        super(serializerId, serializerId);
    }

    private Rec readElement(final Element element) {
        final String tagName = element.nodeName();
        Rec record = rec().at(uri(TAG), uri(tagName));
        Rec reserved = rec();
        for (final org.jsoup.nodes.Attribute attribute : element.attributes()) {
            final String key = attribute.getKey();
            if (key.equals(TAG) || key.equals(OUT) || key.equals(TEXT) || key.equals(DATA) || key.equals("attr")) {
                reserved = reserved.at(uri(key), str(attribute.getValue()));
                continue;
            }
            record = record.at(
                    uri(key),
                    key.equalsIgnoreCase(SRC) || key.equalsIgnoreCase(HREF)
                            ? uri(attribute.getValue())
                            : str(attribute.getValue()));
        }

        if (reserved.count() > 0) record = record.at(uri("attr"), reserved);

        // Process children
        final List<Obj> children = new ArrayList<>();
        element.children().forEach(e -> children.add(readElement(e)));

        if (!children.isEmpty()) {
            record = record.at(uri(OUT), lst(children));
        }

        if (!element.ownText().isBlank()) record = record.at(uri(TEXT), str(element.ownText()));
        if (!element.data().isBlank()) record = record.at(uri(DATA), str(element.data()));

        return record;
    }

    private Rec readHtmlElement(final Element htmlElement) {
        Rec rec = rec();

        // Find head and body children
        Element headElement = null;
        Element bodyElement = null;

        for (Element child : htmlElement.children()) {
            if (child.nodeName().equals(HEAD)) {
                headElement = child;
            } else if (child.nodeName().equals(BODY)) {
                bodyElement = child;
            }
        }

        // Add head and body as direct keys
        if (headElement != null) {
            rec = rec.at(uri(HEAD), readHeadElement(headElement));
        }
        if (bodyElement != null) {
            rec = rec.at(uri(BODY), readBodyElement(bodyElement));
        }

        // Store attributes
        for (org.jsoup.nodes.Attribute a : htmlElement.attributes()) {
            rec = rec.at(uri(a.getKey()), str(a.getValue()));
        }

        return rec;
    }

    private Rec readHeadElement(final Element headElement) {
        Rec rec = rec();
        final List<Obj> children = new ArrayList<>();

        for (Element child : headElement.children()) {
            if (child.nodeName().equals(TITLE)) {
                rec = rec.at(uri(TITLE), str(child.text()));
            } else {
                // All other head children (meta, link, style, script, etc.)
                children.add(readElement(child));
            }
        }

        // Add other children as list
        if (!children.isEmpty()) {
            rec = rec.at(uri(OUT), lst(children));
        }

        // Store attributes
        for (org.jsoup.nodes.Attribute a : headElement.attributes()) {
            rec = rec.at(uri(a.getKey()), str(a.getValue()));
        }

        return rec;
    }

    private Rec readBodyElement(final Element bodyElement) {
        Rec rec = rec();
        final List<Obj> outgoing = new ArrayList<>();

        // Process all body children
        bodyElement.children().forEach(e -> outgoing.add(readElement(e)));

        if (!outgoing.isEmpty()) {
            rec = rec.at(uri(OUT), lst(outgoing));
        }

        // Store attributes
        for (org.jsoup.nodes.Attribute a : bodyElement.attributes()) {
            rec = rec.at(uri(a.getKey()), str(a.getValue()));
        }

        if (!bodyElement.ownText().isBlank()) rec = rec.at(uri(TEXT), str(bodyElement.ownText()));

        return rec;
    }

    private Element writeElement(final Rec rec, final Element element) {
        rec.at(uri(DATA)).ifPresent(data -> {
            final DataNode dataNode = new DataNode(data.strValue());
            element.appendChild(dataNode);
        });
        rec.at(uri(TEXT)).ifPresent(text -> element.text(text.strValue()));

        // Process children list
        final Obj outgoing = rec.at(uri(OUT));
        if (!outgoing.isNoObj() && outgoing.isLst()) {
            outgoing.asLst().elements().forEach(out -> {
                if (out.isRec()) {
                    final Rec outRec = out.asRec();
                    final String tagName =
                            outRec.at(uri(TAG)).orElse(uri(DIV)).uriValue().toString();
                    final Element newElement = new Element(tagName);
                    element.appendChild(writeElement(outRec, newElement));
                }
            });
        }

        final Obj reserved = rec.at(uri("attr"));
        if (reserved.isRec())
            reserved.asRec()
                    .elements()
                    .forEach(attr -> element.attr(
                            attr.first().uriValue().toString(), attr.second().strValue()));

        // Process attributes (skip special keys: text, data, tag, children)
        rec.elements()
                .filter(e -> !e.first().uriValue().toString().equals(TEXT)
                        && !e.first().uriValue().toString().equals(DATA)
                        && !e.first().uriValue().toString().equals(TAG)
                        && !e.first().uriValue().toString().equals(OUT))
                .forEach(e -> {
                    if (!e.second().isRec() && !e.second().isLst()) {
                        final String attrValue = e.second().isStr()
                                ? e.second().strValue()
                                : (e.second().isUri()
                                        ? e.second().uriValue().toString()
                                        : e.second().toString());
                        element.attr(e.first().uriValue().toString(), attrValue);
                    }
                });
        return element;
    }

    private Element writeHtmlElement(final Rec htmlRec, final Element htmlElement) {
        // Write head if present
        final Obj headObj = htmlRec.at(uri(HEAD));
        if (!headObj.isNoObj() && headObj.isRec()) {
            final Element headElement = htmlElement.appendElement(HEAD);
            writeHeadElement(headObj.asRec(), headElement);
        }

        // Write body if present
        final Obj bodyObj = htmlRec.at(uri(BODY));
        if (!bodyObj.isNoObj() && bodyObj.isRec()) {
            final Element bodyElement = htmlElement.appendElement(BODY);
            writeBodyElement(bodyObj.asRec(), bodyElement);
        }

        // Process attributes (skip head, body)
        htmlRec.elements()
                .filter(e -> !e.first().uriValue().toString().equals(HEAD)
                        && !e.first().uriValue().toString().equals(BODY))
                .forEach(e -> {
                    if (!e.second().isRec() && !e.second().isLst()) {
                        final String attrValue = e.second().isStr()
                                ? e.second().strValue()
                                : (e.second().isUri()
                                        ? e.second().uriValue().toString()
                                        : e.second().toString());
                        htmlElement.attr(e.first().uriValue().toString(), attrValue);
                    }
                });

        return htmlElement;
    }

    private Element writeHeadElement(final Rec headRec, final Element headElement) {
        // Write title if present
        final Obj titleObj = headRec.at(uri(TITLE));
        if (!titleObj.isNoObj()) {
            final Element titleElement = headElement.appendElement(TITLE);
            titleElement.text(titleObj.strValue());
        }

        // Write other children (meta, link, style, script, etc.)
        final Obj childrenObj = headRec.at(uri(OUT));
        if (!childrenObj.isNoObj() && childrenObj.isLst()) {
            childrenObj.asLst().elements().forEach(child -> {
                if (child.isRec()) {
                    final Rec childRec = child.asRec();
                    final String tagName =
                            childRec.at(uri(TAG)).orElse(uri("meta")).uriValue().toString();
                    final Element newElement = new Element(tagName);
                    headElement.appendChild(writeElement(childRec, newElement));
                }
            });
        }

        // Process attributes (skip title, children)
        headRec.elements()
                .filter(e -> !e.first().uriValue().toString().equals(TITLE)
                        && !e.first().uriValue().toString().equals(OUT))
                .forEach(e -> {
                    if (!e.second().isRec() && !e.second().isLst()) {
                        final String attrValue = e.second().isStr()
                                ? e.second().strValue()
                                : (e.second().isUri()
                                        ? e.second().uriValue().toString()
                                        : e.second().toString());
                        headElement.attr(e.first().uriValue().toString(), attrValue);
                    }
                });

        return headElement;
    }

    private Element writeBodyElement(final Rec bodyRec, final Element bodyElement) {
        // Write text if present
        bodyRec.at(uri(TEXT)).ifPresent(text -> bodyElement.text(text.strValue()));

        // Write children
        final Obj childrenObj = bodyRec.at(uri(OUT));
        if (!childrenObj.isNoObj() && childrenObj.isLst()) {
            childrenObj.asLst().elements().forEach(child -> {
                if (child.isRec()) {
                    final Rec childRec = child.asRec();
                    final String tagName =
                            childRec.at(uri(TAG)).orElse(uri(DIV)).uriValue().toString();
                    final Element newElement = new Element(tagName);
                    bodyElement.appendChild(writeElement(childRec, newElement));
                }
            });
        }

        // Process attributes (skip text, children)
        bodyRec.elements()
                .filter(e -> !e.first().uriValue().toString().equals(TEXT)
                        && !e.first().uriValue().toString().equals(OUT))
                .forEach(e -> {
                    if (!e.second().isRec() && !e.second().isLst()) {
                        final String attrValue = e.second().isStr()
                                ? e.second().strValue()
                                : (e.second().isUri()
                                        ? e.second().uriValue().toString()
                                        : e.second().toString());
                        bodyElement.attr(e.first().uriValue().toString(), attrValue);
                    }
                });

        return bodyElement;
    }

    protected Element root(final Document document) {
        if (document.childrenSize() != 1) throw MTronException.of("expected a document with one root element");
        return document.child(0);
    }

    protected final Document parseDocument(final String markup) {
        // The XML tree builder exposes the supplied root. The HTML tree builder synthesizes one for fragments.
        final Document document = Jsoup.parse(markup, "", Parser.xmlParser());
        return root(document).normalName().equals(HTML) ? Jsoup.parse(markup) : document;
    }

    @Override
    public Rec read(final Document document) {
        final Element element = root(document);
        return element.normalName().equals(HTML) ? rec().at(uri(HTML), readHtmlElement(element)) : readElement(element);
    }

    @Override
    public Obj inputBytes(final ByteBuffer bytes) {
        return read(parseDocument(StandardCharsets.UTF_8.decode(bytes).toString()));
    }

    @Override
    public Document write(final Obj obj) {
        if (obj.isStr()) return parseDocument(obj.strValue());
        if (!obj.isRec()) throw MTronException.of("expected a markup string or element rec");

        final Document document = new Document("");
        final Rec record = obj.asRec();
        final Obj html = record.at(uri(HTML));
        final Obj tag = record.at(uri(TAG));
        if (html.isRec()
                && !html.asRec().at(uri("attr")).isRec()
                && !html.asRec().at(uri("node")).isLst()) {
            writeHtmlElement(html.asRec(), document.appendElement(HTML));
        } else {
            document.parser(Parser.xmlParser());
            document.outputSettings().syntax(Document.OutputSettings.Syntax.xml);
            if (tag.isUri()) {
                writeElement(record, document.appendElement(tag.uriValue().toString()));
            } else {
                // XML records persisted by the DOM serializer use [root => [attr => ..., node => ..., text => ...]].
                if (record.count() != 1) throw MTronException.of("expected a tagged element or a single root entry");
                final Rel entry = record.elements().findFirst().orElseThrow();
                writeLegacyElement(entry, document);
            }
        }
        root(document);
        return document;
    }

    private void writeLegacyElement(final Rel entry, final Element parent) {
        final Element element = parent.appendElement(entry.first().uriValue().toString());
        final Rec content = entry.second().asRec();
        content.at(uri("attr"))
                .ifPresent(attrs -> attrs.asRec()
                        .elements()
                        .forEach(attr -> element.attr(
                                attr.first().uriValue().toString(),
                                attr.second().strValue())));
        final Obj nodes = content.at(uri("node"));
        if (nodes.isLst() && nodes.asLst().count() > 0)
            nodes.asLst().elements().forEach(child -> writeLegacyElement(child.asRel(), element));
        else content.at(uri(TEXT)).ifPresent(text -> element.text(text.strValue()));
    }

    public Rec translatePage(final File page) {
        try {
            return read(parseDocument(Files.readString(page.toPath())));
        } catch (final IOException e) {
            throw MTronException.of(e, "%s", page);
        }
    }

    public static Rec parse(final String markup) {
        return INSTANCE.read(INSTANCE.parseDocument(markup));
    }
}
