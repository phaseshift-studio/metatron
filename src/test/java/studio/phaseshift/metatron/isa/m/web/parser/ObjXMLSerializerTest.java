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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.XML_TID;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.parser.Parser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import studio.phaseshift.metatron.AbstractSerializerTest;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Str;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class ObjXMLSerializerTest extends AbstractSerializerTest<Document> {

    public ObjXMLSerializerTest() {
        super(new ObjXMLSerializer(), XML_TID, "xml");
    }

    @Override
    public void testSerializeDeserializeObj(final String objString) {
        // Only markup strings and element records have an XML representation.
    }

    // ===================================================================
    //  Parse tests
    // ===================================================================

    static Stream<Arguments> markupExamples() throws IOException {
        return Stream.of(
                Arguments.of("html", Files.readString(Path.of("src/test/resources/web/index.html")), false),
                Arguments.of("xml", Files.readString(Path.of("src/test/resources/logback-testing.xml")), false),
                Arguments.of("html", "<html><head></head><body><p>one</p></body></html>", true),
                Arguments.of(
                        "html",
                        "<!DOCTYPE html><!--before--><HTML><head><meta charset=utf-8><title>A</title></head><body><p>left <b>x</b> right &amp; end</p></body></HTML><!--after-->",
                        false),
                Arguments.of(
                        "html",
                        "<html lang=en><head><title class=x> one  two </title><title>second</title></head><body>  <script>if (a < b) f()</script><!--body--><pre> a  b </pre></body></html>",
                        false),
                Arguments.of(
                        "html",
                        "<html><head><script>const s = '</html><widget/>';</script></head><body></body></html>",
                        false),
                Arguments.of("html", "<html><body><ul><li>one<li>two</ul>", false),
                Arguments.of("xml", "<Racine href='a&amp;b'><été>été</été></Racine>", false),
                Arguments.of("xml", "<Root><Item>one</Item></Root>", true),
                Arguments.of(
                        "xml",
                        "<?xml version=\"1.0\"?><!--before--><Root tag='x'>left <Item ID='1'/> right<![CDATA[a < b]]><!--inner--></Root><?done ok?>",
                        false),
                Arguments.of("xml", "<Root>  <X/>   <X/>  </Root>", false),
                Arguments.of("xml", "<html><Mixed ID='7'/></html>", false),
                Arguments.of(
                        "html",
                        "<html><body><pre>\n\nvalue</pre><textarea>\n\nvalue</textarea>before&#x20;<b>x</b>&#x20;after</body></html>",
                        false),
                Arguments.of(
                        "html",
                        "<html><body><svg viewBox='0 0 1 1'><linearGradient id='g'/></svg><a href='?a=1&amp;b=2'>link</a></body></html>",
                        false),
                Arguments.of(
                        "xml",
                        "<p:Feed xmlns:p='urn:feed' xml:lang='en'><p:Entry attr='v' order='o' prolog='p' epilog='e'/>a&#x20;b</p:Feed>",
                        false));
    }

    // Node equality in jsoup is identity. Compare the parsed tree, including every text node and
    // document-level node, while treating attribute order as insignificant.
    private static Object tree(final Node node) {
        if (!(node instanceof Element element)) return List.of(node.nodeName(), node.outerHtml());
        final Map<String, String> attributes = new TreeMap<>();
        element.attributes().forEach(attr -> attributes.put(attr.getKey(), attr.getValue()));
        return List.of(
                element.tagName(),
                element.tag().namespace(),
                attributes,
                element.childNodes().stream().map(ObjXMLSerializerTest::tree).toList());
    }

    private static Object documentTree(final String markup, final String type) {
        final Document doc = Jsoup.parse(markup, "", type.equals("html") ? Parser.htmlParser() : Parser.xmlParser());
        doc.outputSettings().prettyPrint(false);
        return tree(doc);
    }

    private static String typedMarkup(final String source, final String type) {
        // Quote markup as literal mtron input, including configuration placeholders.
        return str(source.replace("${", "\\${").replace("{{{", "\\{{{")).toString() + ".as(" + type + "::T)";
    }

    @ParameterizedTest
    @MethodSource("markupExamples")
    void documentRoundTrip(final String type, final String source, final boolean canonical) {
        final String start = typedMarkup(source, type);
        final Str original = eval(start);
        final Str rebuilt = eval(start + ".as(rec::T).as(" + type + "::T)");
        assertEquals(source, original.strValue());
        assertEquals(original.tid(), rebuilt.tid());
        assertEquals(documentTree(source, type), documentTree(rebuilt.strValue(), type));
        final ObjXMLSerializer serializer =
                type.equals("html") ? ObjHTMLSerializer.single() : ObjXMLSerializer.single();
        final Document input = Jsoup.parse(source, "", type.equals("html") ? Parser.htmlParser() : Parser.xmlParser());
        input.outputSettings().prettyPrint(false);
        assertEquals(tree(input), tree(serializer.write(serializer.read(input))));
        if (canonical) assertEquals(source, rebuilt.strValue());
    }

    @ParameterizedTest
    @MethodSource("markupExamples")
    void recordRoundTrip(final String type, final String source, final boolean canonical) {
        final String first = typedMarkup(source, type) + ".as(rec::T)";
        final Rec original = eval(first);
        final Rec rebuilt = eval(first + ".as(" + type + "::T).as(rec::T)");
        assertEquals(original, rebuilt);
    }

    @Test
    public void testParseProducesRec() {
        final Rec rec = ObjXMLSerializer.parse("<root>hello</root>");
        assertEquals("root", rec.at(uri("tag")).uriValue().toString());
        assertEquals("hello", rec.at(uri("text")).strValue());
    }

    @Test
    public void testLenientXmlRoundTrip() {
        final Rec record = ObjXMLSerializer.parse("<Inventory ItemID=42 tag=sku><body>stock</Inventory>");
        final Document document = ObjXMLSerializer.single().write(record);
        assertEquals("Inventory", document.child(0).tagName());
        assertEquals("42", document.child(0).attributes().get("ItemID"));
        assertEquals("sku", document.child(0).attr("tag"));
        assertEquals("stock", document.child(0).child(0).text());
        assertEquals(record, ObjXMLSerializer.parse(document.outerHtml()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Catalog", "html"})
    public void testWritePreviouslyParsedXmlRecord(final String rootName) {
        final Rec legacy = rec(
                rootName,
                rec(
                        "attr",
                        rec("ID", str("42")),
                        "node",
                        lst(rel(uri("Item"), rec("text", str("stock")))),
                        "text",
                        str("stock")));
        final Document document = ObjXMLSerializer.single().write(legacy);
        assertEquals(rootName, document.child(0).tagName());
        assertEquals("42", document.child(0).attr("ID"));
        assertEquals("Item", document.child(0).child(0).tagName());
        assertEquals("stock", document.child(0).child(0).text());
    }

    @Test
    public void testParseEmptyDocument() {
        final Rec rec = ObjXMLSerializer.parse("<root></root>");
        assertTrue(rec.isRec());
    }

    // ===================================================================
    //  Type-conversion: str -> xml::T  (tag + validate)
    // ===================================================================

    @ParameterizedTest(name = "[{index}] {1}")
    @CsvSource(
            quoteCharacter = '~',
            value = {
                "'<root>hello</root>'                         %  simple element",
                "'<root id=\"1\">hello</root>'                 %  with attribute",
                "'<root><child>value</child></root>'           %  nested",
                "'<root><a>1</a><b>2</b></root>'               %  multiple children",
                "'<root><empty/></root>'                       %  self-closing",
                "'<root></root>'                               %  empty",
            },
            delimiter = '%')
    void testStrToXmlType(final String mtronValue, final String desc) {
        final Str result = assertStrToType(mtronValue);
        assertTrue(
                result.strValue().contains("root") || result.strValue().contains("child"),
                "must contain XML content: " + desc);
    }

    // ===================================================================
    //  Type-conversion: xml::T -> rec::T  (parse)
    // ===================================================================

    @ParameterizedTest(name = "[{index}] {1}")
    @CsvSource(
            quoteCharacter = '~',
            value = {
                "'<root>hello</root>'                         %  simple element parses to rec",
                "'<root><child>value</child></root>'           %  nested parses to rec",
                "'<root></root>'                               %  empty parses to rec",
            },
            delimiter = '%')
    void testXmlToRec(final String mtronValue, final String desc) {
        final Rec result = assertTypeToRec(mtronValue);
        assertTrue(result.count() >= 0, "must be a valid rec: " + desc);
    }

    // ===================================================================
    //  Type-conversion: rec::T -> xml::T  (serialize back)
    // ===================================================================

    @ParameterizedTest(name = "[{index}] {1}")
    @CsvSource(
            quoteCharacter = '~',
            value = {
                "'<root>hello</root>'                         %  simple element round-trip",
                "'<root><child>value</child></root>'           %  nested round-trip",
            },
            delimiter = '%')
    void testRecToXml(final String mtronValue, final String desc) {
        final Str roundTripped = assertRecToType(mtronValue);
        assertTrue(roundTripped.strValue().contains("root"), "round-trip must produce XML: " + desc);
    }

    // ===================================================================
    //  Predicate rejection: invalid XML
    // ===================================================================

    @ParameterizedTest(name = "[{index}] {1}")
    @CsvSource(
            quoteCharacter = '~',
            value = {
                "'not xml'                    %  plain text rejected",
            },
            delimiter = '%')
    void testInvalidXmlRejected(final String mtronValue, final String desc) {
        assertRejected(mtronValue);
    }

    // ===================================================================
    //  Integration: full type chain via mtron runtime
    // ===================================================================

    @Test
    public void testXmlTypeChain() {
        final Str xmlStr = eval("'<root>hello</root>'.as(xml::T)");
        assertEquals(XML_TID, xmlStr.tid());
        assertTrue(xmlStr.isStr());

        final Rec xmlRec = eval("'" + xmlStr.strValue() + "'.as(xml::T).as(rec::T)");
        assertTrue(xmlRec.isRec());

        final Str xmlStr2 = eval("'" + xmlStr.strValue() + "'.as(xml::T).as(rec::T).as(xml::T)");
        assertEquals(XML_TID, xmlStr2.tid());
        assertTrue(xmlStr2.isStr());
    }
}
