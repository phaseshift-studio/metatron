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
import static studio.phaseshift.metatron.isa.m.mInstSet.AS_INST_TID;
import static studio.phaseshift.metatron.isa.m.mTypes.URI_TYPE;
import static studio.phaseshift.metatron.isa.m.type.impl.MBytes.bytes;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.HTML_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.MARKDOWN_TID;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import studio.phaseshift.metatron.docs.DocsUtil;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Inst;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.InstBuilder;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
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
                .rng(ALL_STAR)
                .argLst()
                .desc("write a module's Markdown reference and render it to HTML")
                .body((lhs, inst) -> MTronException.wrap(() -> run(lhs.asRec())))
                .create();
    }

    public static Obj run(final Rec config) {
        final fURI root = config.atDirect(uri(MODULE)).uriValue();
        if (ModuleSource.isModule(root)) {
            final ModuleSource module = ModuleSource.read(root);
            final String markdown = ModuleSource.inFrame(() -> markdown(module, module.mount()));
            return publishFile(config, module, markdown);
        }
        final Rec declaration = ModuleSource.readInstSet(root);
        final Obj documents = ModuleSource.inFrame(() -> render(InstSet.declare(declaration)));
        final Obj output = config.atDirect(uri(OUTPUT));
        return documents.isFail() ? documents : publish(output.isNoObj() ? root.extend(DOC) : output.uriValue(), documents);
    }

    static Obj render(final InstSet isa) {
        final Obj markdown = str(markdown(isa.vid().name(), rec(), isa), MARKDOWN_TID, null);
        final Obj html = toHtml(markdown);
        return html.isFail() ? html : objs(markdown, html);
    }

    private static Obj toHtml(final Obj document) {
        final Obj target = Machine.read(HTML_TID);
        if (!(target instanceof Type htmlType))
            throw MTronException.of("module documentation requires the html type");
        final Obj html = instB(AS_INST_TID, lst(htmlType)).apply(document);
        if (html.isFail() || (html.isStr() && HTML_TID.equals(html.tid().basePath()))) return html;
        throw MTronException.of("expected HTML documentation, got %s", html);
    }

    static Obj publish(final fURI address, final Obj documents) {
        if (address.hasPattern() || address.hasBranches())
            throw MTronException.of("expected one documentation address: %s", address);
        final Obj result = Machine.write(address.addQ(REPLACE), documents);
        if (result.isFail()) return result;
        // An unrouted Machine.write can answer with its input without storing it.
        final Obj stored = Machine.read(address);
        if (stored.isFail()) return stored;
        if (!documents.equals(Space.Helper.detach(stored)))
            throw MTronException.of("unable to publish module documentation at %s", address);
        return documents;
    }

    private static String moduleName(final ModuleSource module) {
        final fURI owner = module.address().splitByAuthority().getLast();
        final String filename = (owner.hasHost() ? owner.localize() : owner).name();
        return filename.substring(0, filename.length() - MODULE_SUFFIX.length());
    }

    static Obj publishFile(final Rec config, final ModuleSource module, final String markdown) {
        final fURI address = module.address();
        final String name = moduleName(module);
        final Obj output = config.atDirect(uri(OUTPUT));
        final fURI directory =
                output.isNoObj() ? defaultDirectory(address) : ModuleSource.sourceAddress(output.uriValue());
        if (directory.hasPattern() || directory.hasBranches())
            throw MTronException.of("expected one documentation directory: %s", directory);

        final Obj rendered = toHtml(str(markdown, MARKDOWN_TID, null));
        if (rendered.isFail()) return rendered;
        final String body = rendered.strValue();
        // Supply the standalone page chrome around the body returned by Markdown's HTML conversion.
        final String open = "<html><body>";
        final String close = "</body></html>";
        final String content = body.startsWith(open) && body.endsWith(close)
                ? body.substring(open.length(), body.length() - close.length())
                : body;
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
                """.formatted(DocsUtil.esc(name), content);
        final fURI outputDirectory = directory.removeQ("append");
        final fURI markdownFile = outputDirectory.extend(name + ".doc.md");
        final fURI htmlFile = outputDirectory.extend(name + ".doc.html");
        publish(markdownFile, markdown, htmlFile, html);
        return rec(uri("markdown"), uri(markdownFile), uri("html"), uri(htmlFile));
    }

    /** Serialize publications within this VM so recovery cannot race another MDoc run. */
    private static synchronized void publish(
            final fURI markdownFile, final String markdown, final fURI htmlFile, final String html) {
        final Obj oldMarkdown = snapshot(markdownFile);
        final Obj oldHtml = snapshot(htmlFile);
        boolean htmlAttempted = false;
        try {
            write(markdownFile, markdown);
            htmlAttempted = true;
            write(htmlFile, html);
        } catch (final RuntimeException failure) {
            if (htmlAttempted) restore(htmlFile, oldHtml, failure);
            restore(markdownFile, oldMarkdown, failure);
            throw failure;
        }
    }

    private static fURI defaultDirectory(final fURI address) {
        final var path = new ArrayList<>(address.path());
        final String filename = path.getLast();
        // The first segment on a peer can hold its local scheme as well as the filename.
        path.set(path.size() - 1, filename.substring(0, filename.length() - MODULE_SUFFIX.length()));
        path.add("doc");
        return address.qLess().path(path);
    }

    static String markdown(final ModuleSource module, final InstSet isa) {
        return markdown(moduleName(module), module.metadata(), isa);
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
        final List<Rec> docs = descriptions(address);
        if (!signature) return docs.isEmpty() ? null : docs.getFirst();
        if (docs.isEmpty() && !address.equals(address.basePath())) {
            final List<Rec> operationDocs = descriptions(address.basePath()).stream()
                    .filter(doc -> doc.atDirect(uri("obj")).isNoObj())
                    .toList();
            return operationDocs.size() == 1 ? operationDocs.getFirst() : null;
        }
        // Use the exact contract when an overloaded address returns several documents.
        return docs.stream()
                .filter(doc -> {
                    final Obj described = doc.atDirect(uri("obj"));
                    return described.isInst()
                            && address.toString().equals(described.tid().toString());
                })
                .findFirst()
                .orElse(docs.size() == 1 ? docs.getFirst() : null);
    }

    private static List<Rec> descriptions(final fURI address) {
        return Machine.read(address.addQ("docq")).stream()
                .filter(Rec.class::isInstance)
                .map(Rec.class::cast)
                .filter(doc -> !description(doc).isEmpty())
                .toList();
    }

    private static String description(final Rec doc) {
        final Obj desc = doc.atDirect(uri("desc"));
        return desc.isStr() && !"no documentation available".equals(desc.strValue()) ? desc.strValue() : "";
    }

    private static void appendDescription(final StringBuilder page, final Rec doc) {
        if (doc == null) return;
        final String desc = description(doc);
        if (!desc.isEmpty()) page.append(DocsUtil.esc(desc)).append("\n\n");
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

    private static Obj snapshot(final fURI file) {
        final Obj document = Machine.read(ModuleSource.asBytes(file));
        if (!document.isNoObj() && !document.isBytes())
            throw MTronException.of("unable to read the existing documentation file at %s: %s", file, document);
        return document;
    }

    private static void restore(final fURI file, final Obj previous, final RuntimeException failure) {
        try {
            if (previous.equals(snapshot(file))) return;
            final Obj restored = Machine.write(file, previous);
            if (restored.isFail() || (!previous.isNoObj() && restored.isNoObj()))
                throw MTronException.of("unable to restore module documentation at %s: %s", file, restored);
        } catch (final RuntimeException restoreFailure) {
            failure.addSuppressed(restoreFailure);
        }
    }

    private static void write(final fURI file, final String document) {
        final Obj result = Machine.write(file, bytes(document.getBytes(StandardCharsets.UTF_8)));
        if (result.isNoObj() || result.isFail())
            throw MTronException.of("unable to write module documentation at %s: %s", file, result);
    }
}
