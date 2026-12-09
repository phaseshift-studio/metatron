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

package studio.phaseshift.metatron.isa.m.mach.type.instset;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.isa.m.mTypes.URI_TYPE;
import static studio.phaseshift.metatron.isa.m.type.impl.MBytes.bytes;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import studio.phaseshift.metatron.docs.DocsUtil;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.parser.HTMLMarkdownSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronUISerializer;
import studio.phaseshift.metatron.util.MTronException;

/** Generates a standalone Markdown and HTML reference for an instruction set module. */
public final class MDoc {

    private static final fURI MDOC = M_ISA_TID.extend("mdoc");
    private static final String MODULE = "module";
    private static final String OUTPUT = "output";
    private static final String MODULE_SUFFIX = ".instset.mtron";

    private MDoc() {}

    public static Type type() {
        return TypeBuilder.build()
                .tid(REC_TID)
                .vid(MDOC, "an instruction set module's documentation configuration")
                .isaPredicate(rec(uri(MODULE), URI_TYPE, uri(OUTPUT).maybe(), URI_TYPE))
                .create();
    }

    public static Inst instruction() {
        return InstBuilder.build()
                .tid(M_ISA_INST_TID.extend(RUN))
                .dom(MDOC)
                .rng(REC_TID)
                .argLst()
                .desc("write a module's Markdown reference and render it to HTML")
                .body((lhs, inst) -> MTronException.wrap(() -> run(lhs.asRec())))
                .create();
    }

    private static Rec run(final Rec config) {
        final ModuleSource module =
                ModuleSource.read(config.atDirect(uri(MODULE)).uriValue());
        final fURI address = module.address();
        final fURI owner = address.splitByAuthority().getLast();
        final String filename = (owner.hasHost() ? owner.localize() : owner).name();
        final String name = filename.substring(0, filename.length() - MODULE_SUFFIX.length());
        final Obj output = config.atDirect(uri(OUTPUT));
        final fURI directory =
                output.isNoObj() ? defaultDirectory(address) : ModuleSource.sourceAddress(output.uriValue());
        if (directory.hasPattern() || directory.hasBranches())
            throw MTronException.of("expected one documentation directory: %s", directory);

        final String markdown = ModuleSource.inFrame(() -> markdown(name, module.metadata(), module.mount()));
        final String html = """
                <!doctype html>
                <html lang="en">
                <head>
                  <meta charset="utf-8">
                  <title>%s</title>
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <style>
                    :root {
                      color-scheme: dark;
                      --primary: #970207;
                      --mred: #7a2518;
                      scrollbar-width: thin;
                      scrollbar-color: var(--primary) transparent;
                    }
                    body {
                      margin: 0;
                      color: #e8e8e8;
                      background: #000 radial-gradient(ellipse 56rem 22rem at top, #97020750, transparent) no-repeat;
                      font: 1rem/1.6 "IBM Plex Sans", system-ui, sans-serif;
                    }
                    main { max-width: 52rem; margin: auto; padding: 2rem 1rem; }
                    h1, h2, h3, h4, h5, h6 {
                      color: #f5f5f5;
                      font-family: Oswald, "IBM Plex Sans", system-ui, sans-serif;
                      font-weight: 500;
                      letter-spacing: .02em;
                    }
                    h2 { border-bottom: 1px solid var(--mred); }
                    a, code { color: #b1abc2; }
                    pre {
                      overflow-x: auto;
                      padding: .75rem 1rem;
                      background: #0a0707;
                      border-left: 2px solid var(--mred);
                      scrollbar-width: thin;
                      scrollbar-color: transparent transparent;
                    }
                    pre:is(:hover, :focus-visible) { scrollbar-color: var(--mred) transparent; }
                    ::-webkit-scrollbar { width: 8px; height: 8px; }
                    ::-webkit-scrollbar-track { background: transparent; }
                    ::-webkit-scrollbar-thumb {
                      background-color: var(--primary);
                      border: 2px solid transparent;
                      border-radius: 4px;
                      background-clip: content-box;
                    }
                    pre::-webkit-scrollbar-thumb { background-color: transparent; }
                    ::-webkit-scrollbar-thumb:hover,
                    pre:is(:hover, :focus-visible)::-webkit-scrollbar-thumb { background-color: var(--mred); }
                  </style>
                </head>
                <body>
                <main>
                %s</main>
                </body>
                </html>
                """.formatted(DocsUtil.esc(name), HTMLMarkdownSerializer.toHTML(markdown));
        final fURI markdownFile = directory.extend(name + ".doc.md");
        final fURI htmlFile = directory.extend(name + ".doc.html");
        write(markdownFile, markdown);
        write(htmlFile, html);
        return rec(uri("markdown"), uri(markdownFile), uri("html"), uri(htmlFile));
    }

    private static fURI defaultDirectory(final fURI address) {
        final var path = new ArrayList<>(address.path());
        final String filename = path.getLast();
        // The first segment on a peer can hold its local scheme as well as the filename.
        path.set(path.size() - 1, filename.substring(0, filename.length() - MODULE_SUFFIX.length()));
        path.add("doc");
        return address.qLess().path(path);
    }

    private static String markdown(final String name, final Rec metadata, final InstSet isa) {
        final var serializer = ObjmtronUISerializer.prettyPrint();
        final StringBuilder page = new StringBuilder("# ")
                .append(DocsUtil.esc(name))
                .append("\n\nInstruction set `")
                .append(isa.vid())
                .append("`\n\n");
        final Obj author = metadata.atDirect(uri("author"));
        if (!author.isNoObj())
            page.append("Author ").append(DocsUtil.esc(author.toString())).append("\n\n");
        appendDescription(page, metadata);
        appendDeclarations(page, isa, TYPE, "Types", serializer);
        appendDeclarations(page, isa, INST, "Instructions", serializer);
        appendDeclarations(page, isa, REWRITE, "Rewrites", serializer);
        appendDeclarations(page, isa, SUGAR, "Sugars", serializer);
        appendDeclarations(page, isa, CONST, "Constants", serializer);
        return page.toString().stripTrailing() + "\n";
    }

    private static void appendDeclarations(
            final StringBuilder page,
            final InstSet isa,
            final String field,
            final String heading,
            final ObjmtronSerializer serializer) {
        final Obj declaration = isa.jvm().get(uri(field));
        if (declaration == null
                || !declaration.isLst()
                || declaration.lstValue().isEmpty()) return;
        page.append("## ").append(heading).append("\n\n");
        for (final Obj value : declaration.lstValue()) {
            final boolean signature = INST.equals(field) && value instanceof Inst;
            final Obj display = signature ? instB(value.tid(), value.asInst().args()) : value;
            appendCode(page, serializer.write(display));
            appendDescription(page, declarationDoc(value, signature));
        }
    }

    private static Rec declarationDoc(final Obj value, final boolean signature) {
        final fURI address = value.isInst() ? value.tid() : value.vid();
        if (address == null) return null;
        return Machine.read(address.addQ("docq")).stream()
                .filter(Rec.class::isInstance)
                .map(Rec.class::cast)
                .filter(doc ->
                        !signature || address.equals(doc.atDirect(uri("obj")).tid()))
                .findFirst()
                .orElse(null);
    }

    private static void appendDescription(final StringBuilder page, final Rec doc) {
        if (doc == null) return;
        final Obj desc = doc.atDirect(uri("desc"));
        if (desc.isStr() && !"no documentation available".equals(desc.strValue()))
            page.append(DocsUtil.esc(desc.strValue())).append("\n\n");
    }

    private static void appendCode(final StringBuilder page, final String code) {
        String fence = "```";
        while (code.contains(fence)) fence += "`";
        page.append(fence)
                .append("mtron\n")
                .append(code)
                .append('\n')
                .append(fence)
                .append("\n\n");
    }

    private static void write(final fURI file, final String document) {
        final Obj result = Machine.write(file, bytes(document.getBytes(StandardCharsets.UTF_8)));
        if (result.isNoObj() || result.isFail())
            throw MTronException.of("unable to write module documentation at %s: %s", file, result);
    }
}
