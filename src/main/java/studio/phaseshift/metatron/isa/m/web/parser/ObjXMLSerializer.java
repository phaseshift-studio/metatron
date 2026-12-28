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
import org.jsoup.nodes.CDataNode;
import org.jsoup.nodes.Comment;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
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

    // Markup permits names and URL written forms outside the mtron address grammar.
    private static Obj uriOrString(final String text) {
        try {
            final Obj address = uri(text);
            if (!address.isNoObj() && address.uriValue().toString().equals(text)) return address;
        } catch (final MTronException ignored) {
            // Retain the literal value.
        }
        return str(text);
    }

    private static String writtenForm(final Obj value) {
        return value.isStr() ? value.strValue() : value.uriValue().toString();
    }

    // Ordinary children stay in out. When text or other DOM nodes are interleaved, order
    // records their positions, referring to out children in sequence and named HTML children by key.
    private Rec readElement(final Element element, final String role) {
        Rec record = role.isEmpty() ? rec().at(uri(TAG), uriOrString(element.tagName())) : rec();
        Rec reserved = rec();
        for (final org.jsoup.nodes.Attribute attribute : element.attributes()) {
            final String key = attribute.getKey();
            if (isField(key, role) || !key.matches("[A-Za-z_][A-Za-z0-9_-]*")) {
                // Qualified names such as xmlns:p are literal XML names, not mtron addresses.
                reserved = reserved.at(str(key), str(attribute.getValue()));
            } else {
                final Obj value = key.equalsIgnoreCase(SRC) || key.equalsIgnoreCase(HREF)
                        ? uriOrString(attribute.getValue())
                        : str(attribute.getValue());
                record = record.at(uri(key), value);
            }
        }
        if (reserved.count() > 0) record = record.at(uri("attr"), reserved);

        final List<Obj> children = new ArrayList<>();
        final List<Obj> order = new ArrayList<>();
        for (final Node node : element.childNodes()) {
            if (node instanceof Element child) {
                final String name = child.tagName();
                final boolean named = (role.equals(HTML) && (name.equals(HEAD) || name.equals(BODY)))
                        || (role.equals(HEAD) && name.equals(TITLE));
                if (named && record.at(uri(name)).isNoObj()) {
                    final boolean plainTitle = name.equals(TITLE)
                            && child.attributesSize() == 0
                            && (child.childNodeSize() == 0
                                    || child.childNodeSize() == 1 && child.childNode(0) instanceof TextNode);
                    record = record.at(uri(name), plainTitle ? str(child.wholeText()) : readElement(child, name));
                    order.add(uri(name));
                } else {
                    children.add(readElement(child, ""));
                    order.add(uri(OUT));
                }
            } else if (element.childNodeSize() == 1 && node instanceof DataNode data) {
                record = record.at(uri(DATA), str(data.getWholeData()));
            } else if (element.childNodeSize() == 1 && node instanceof TextNode text && !(node instanceof CDataNode)) {
                record = record.at(uri(TEXT), str(text.getWholeText()));
            } else {
                order.add(readNode(node));
            }
        }
        if (!children.isEmpty()) record = record.at(uri(OUT), lst(children));
        if (!order.isEmpty() && !order.equals(defaultOrder(record, children.size(), role)))
            record = record.at(uri(ORDER), lst(order));
        return record;
    }

    private static boolean isField(final String key, final String role) {
        return switch (key) {
            case TAG, TEXT, OUT, DATA, ORDER, "attr", "prolog", "epilog" -> true;
            case HEAD, BODY -> role.equals(HTML);
            case TITLE -> role.equals(HEAD);
            default -> false;
        };
    }

    private static List<Obj> defaultOrder(final Rec record, final int children, final String role) {
        final List<Obj> order = new ArrayList<>();
        for (final String name :
                role.equals(HTML) ? List.of(HEAD, BODY) : role.equals(HEAD) ? List.of(TITLE) : List.<String>of())
            if (!record.at(uri(name)).isNoObj()) order.add(uri(name));
        for (int i = 0; i < children; i++) order.add(uri(OUT));
        return order;
    }

    private Obj readNode(final Node node) {
        if (node instanceof Comment comment) return rec().at(uri("comment"), str(comment.getData()));
        if (node instanceof CDataNode cdata) return rec().at(uri("cdata"), str(cdata.getWholeText()));
        if (node instanceof TextNode text) return str(text.getWholeText());
        if (node instanceof DataNode data) return rec().at(uri(DATA), str(data.getWholeData()));
        // Declarations and doctypes carry their own markup delimiters.
        return rec().at(uri("markup"), str(node.outerHtml()));
    }

    private void appendNode(final Element parent, final Obj value) {
        if (value.isStr()) {
            parent.appendChild(new TextNode(value.strValue()));
        } else {
            final Rec node = value.asRec();
            if (node.at(uri("comment")).isStr())
                parent.appendChild(new Comment(node.at(uri("comment")).strValue()));
            else if (node.at(uri("cdata")).isStr())
                parent.appendChild(new CDataNode(node.at(uri("cdata")).strValue()));
            else if (node.at(uri(DATA)).isStr())
                parent.appendChild(new DataNode(node.at(uri(DATA)).strValue()));
            else Parser.parseXmlFragment(node.at(uri("markup")).strValue(), "").forEach(parent::appendChild);
        }
    }

    private void writeElement(final Rec record, final Element element, final String role) {
        record.at(uri("attr"))
                .ifPresent(attrs -> attrs.asRec()
                        .elements()
                        .forEach(attr -> element.attr(
                                attr.first().isStr()
                                        ? attr.first().strValue()
                                        : attr.first().uriValue().toString(),
                                attr.second().strValue())));
        record.elements().forEach(entry -> {
            final String key = entry.first().uriValue().toString();
            final Obj value = entry.second();
            if (!isField(key, role) && !value.isRec() && !value.isLst())
                element.attr(
                        key,
                        value.isStr()
                                ? value.strValue()
                                : value.isUri() ? value.uriValue().toString() : value.toString());
        });

        record.at(uri(DATA)).ifPresent(data -> element.appendChild(new DataNode(data.strValue())));
        record.at(uri(TEXT)).ifPresent(text -> element.appendChild(new TextNode(text.strValue())));
        final Obj out = record.at(uri(OUT));
        final List<Obj> children = out.isLst() ? out.asLst().elements().toList() : List.of();
        final Obj layout = record.at(uri(ORDER));
        final List<Obj> order =
                layout.isLst() ? layout.asLst().elements().toList() : defaultOrder(record, children.size(), role);
        final var remaining = children.iterator();
        for (final Obj item : order) {
            if (!item.isUri()) {
                appendNode(element, item);
            } else if (item.equals(uri(OUT))) {
                if (remaining.hasNext()) appendElement(element, remaining.next().asRec(), role);
            } else {
                final String name = item.uriValue().toString();
                final Obj child = record.at(item);
                if (child.isRec()) writeElement(child.asRec(), element.appendElement(name), name);
                else if (child.isStr()) element.appendElement(name).appendChild(new TextNode(child.strValue()));
            }
        }
        remaining.forEachRemaining(child -> appendElement(element, child.asRec(), role));
    }

    private void appendElement(final Element parent, final Rec child, final String role) {
        final String name = writtenForm(child.at(uri(TAG)).orElse(uri(role.equals(HEAD) ? "meta" : DIV)));
        writeElement(child, parent.appendElement(name), "");
    }

    protected Element root(final Document document) {
        if (document.childrenSize() != 1) throw MTronException.of("expected a document with one root element");
        return document.child(0);
    }

    protected Parser parser() {
        return Parser.xmlParser();
    }

    protected Document parseDocument(final String markup) {
        final Document document = Jsoup.parse(markup, "", Parser.xmlParser());
        root(document);
        return document;
    }

    @Override
    public Rec read(final Document document) {
        final Element element = root(document);
        final boolean html = element.tagName().equals(HTML)
                && document.parser().defaultNamespace().equals(Parser.NamespaceHtml);
        Rec record = html ? rec().at(uri(HTML), readElement(element, HTML)) : readElement(element, "");
        final List<Obj> prolog = document.childNodes().subList(0, element.siblingIndex()).stream()
                .map(this::readNode)
                .toList();
        final List<Obj> epilog =
                document.childNodes().subList(element.siblingIndex() + 1, document.childNodeSize()).stream()
                        .map(this::readNode)
                        .toList();
        if (!prolog.isEmpty()) record = record.at(uri("prolog"), lst(prolog));
        if (!epilog.isEmpty()) record = record.at(uri("epilog"), lst(epilog));
        return record;
    }

    @Override
    public Obj inputBytes(final ByteBuffer bytes) {
        return read(parseDocument(StandardCharsets.UTF_8.decode(bytes).toString()));
    }

    @Override
    public Document write(final Obj obj) {
        if (obj.isStr()) {
            // The html tree builder pretty-prints by default, which re-indents the markup a str already is.
            final Document document = parseDocument(obj.strValue());
            document.outputSettings().prettyPrint(false);
            return document;
        }
        if (!obj.isRec()) throw MTronException.of("expected a markup string or element rec");

        final Document document = parser().parseInput("", "");
        document.empty();
        document.outputSettings().prettyPrint(false);
        final Rec record = obj.asRec();
        final Obj html = record.at(uri(HTML));
        final Obj tag = record.at(uri(TAG));
        record.at(uri("prolog"))
                .ifPresent(nodes -> nodes.asLst().elements().forEach(node -> appendNode(document, node)));
        if (tag.isUri() || tag.isStr()) {
            writeElement(record, document.appendElement(writtenForm(tag)), "");
        } else if (html.isRec()
                && !html.asRec().at(uri("node")).isLst()
                && (!html.asRec().at(uri("attr")).isRec()
                        || html.asRec().at(uri(HEAD)).isRec()
                        || html.asRec().at(uri(BODY)).isRec())) {
            writeElement(html.asRec(), document.appendElement(HTML), HTML);
        } else {
            if (record.count() != 1) throw MTronException.of("expected a tagged element or a single root entry");
            writeLegacyElement(record.elements().findFirst().orElseThrow(), document);
        }
        record.at(uri("epilog"))
                .ifPresent(nodes -> nodes.asLst().elements().forEach(node -> appendNode(document, node)));
        root(document);
        // Resolve element namespaces in their complete context, including inherited xmlns bindings and SVG.
        final Document result = parser().parseInput(document.outerHtml(), "");
        result.outputSettings().prettyPrint(false);
        return result;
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
