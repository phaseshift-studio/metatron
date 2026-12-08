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

import static studio.phaseshift.metatron.Tokens.HTML;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.OBJ_HTML_SERIALIZER_TID;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.util.MTronException;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class ObjHTMLSerializer extends ObjXMLSerializer {

    public static final fURI OBJ_HTML_SERIALIZER_VID = OBJ_HTML_SERIALIZER_TID;
    private static final ObjHTMLSerializer INSTANCE = new ObjHTMLSerializer();

    public ObjHTMLSerializer() {
        super(OBJ_HTML_SERIALIZER_TID);
    }

    public static ObjHTMLSerializer single() {
        return INSTANCE;
    }

    @Override
    protected Parser parser() {
        return Parser.htmlParser();
    }

    @Override
    protected Document parseDocument(final String markup) {
        final Document document = parser().setTrackPosition(true).parseInput(markup, "");
        if (root(document).sourceRange().isImplicit()) throw MTronException.of("expected an explicit <html> root");
        return document;
    }

    @Override
    protected Element root(final Document document) {
        final Element element = super.root(document);
        if (!element.normalName().equals(HTML))
            throw MTronException.of("expected an <html> root, found <%s>", element.tagName());
        return element;
    }

    public static Rec parse(final String html) {
        return INSTANCE.read(INSTANCE.parseDocument(html));
    }
}
