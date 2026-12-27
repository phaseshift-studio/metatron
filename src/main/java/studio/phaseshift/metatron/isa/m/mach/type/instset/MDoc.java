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
import static studio.phaseshift.metatron.isa.m.mTypes.REC_TYPE;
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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.function.Consumer;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import studio.phaseshift.metatron.docs.DocsUtil;
import studio.phaseshift.metatron.docs.InstSetDocGenerator;
import studio.phaseshift.metatron.docs.MtronPreprocessor;
import studio.phaseshift.metatron.docs.TikzPreprocessor;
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
import studio.phaseshift.metatron.isa.m.web.parser.HTMLMarkdownSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronUISerializer;
import studio.phaseshift.metatron.util.CommonUtil;
import studio.phaseshift.metatron.util.MTronException;

/** Generates a standalone Markdown and HTML reference for an instruction set module. */
public final class MDoc {

    private static final fURI MDOC = M_ISA_TID.extend("mdoc");
    private static final String MODULE = "module";
    private static final String OUTPUT = "output";
    private static final String MODULE_SUFFIX = ".instset.mtron";
    private static final String SITE = "https://metatron.phaseshift.studio";

    private MDoc() {}

    public static Type type() {
        return TypeBuilder.build()
                .tid(REC_TID)
                .vid(MDOC, "an instruction set module's documentation configuration")
                .isaPredicate(rec(uri(MODULE), URI_TYPE, uri(OUTPUT).maybe(), URI_TYPE, uri("report").maybe(), REC_TYPE))
                .create();
    }

    public static Inst instruction() {
        return InstBuilder.build()
                .tid(M_ISA_INST_TID.extend(RUN))
                .dom(MDOC)
                .rng(ALL_STAR)
                .argLst()
                .desc("write a module's Markdown reference or evaluate its authored mtron_pre examples and render HTML")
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

    static String moduleName(final ModuleSource module) {
        final fURI owner = module.address().splitByAuthority().getLast();
        final String filename = (owner.hasHost() ? owner.localize() : owner).name();
        return filename.substring(0, filename.length() - MODULE_SUFFIX.length());
    }

    /** Check the generated reference and authored guides without publishing to the module's space. */
    static final class Checks {
        final List<String> failures = new ArrayList<>();
        long files;
        long examples;
        long failed;

        void reference(final String markdown) {
            final String html = HTMLMarkdownSerializer.toHTML(markdown);
            if (!html.contains("<h1>") || !html.contains("<table>"))
                this.failures.add("invalid generated instruction set reference");
        }

        void guides(final ModuleSource module, final boolean packaged, final List<String> warnings) {
            final fURI root = defaultDirectory(module.address()).asNode();
            final Obj tree = Machine.read(root);
            if (tree.isNoObj() && ModuleSource.missingDirectory(root)) {
                if (packaged) warnings.add("missing doc/ directory");
                return;
            }
            final List<fURI> files = ModuleSource.files(root, tree)
                    .sorted(Comparator.comparing(fURI::toString)).toList();
            if (packaged) {
                for (final String suffix : List.of(".doc.md", ".doc.html")) {
                    final fURI required = root.extend(moduleName(module) + suffix);
                    if (!files.contains(required)) this.failures.add("missing package file: " + required);
                }
            }
            for (final fURI file : files) {
                if (!file.name().endsWith(".md")) continue;
                final Obj bytes = Machine.read(ModuleSource.asBytes(file));
                if (bytes.isBytes()) guide(file, new String(bytes.asBytes().jvm().array(), StandardCharsets.UTF_8));
                else this.failures.add("unable to read Markdown at " + file + ": " + bytes);
            }
        }

        void guide(final fURI file, final String markdown) {
            this.files++;
            final List<String> errors = new ArrayList<>();
            try {
                final var compiled = compileGuide(markdown, errors::add);
                this.examples += compiled.blocks().stream().flatMap(block -> block.statements().stream())
                        .filter(statement -> !statement.input().isBlank()).count();
                this.failed += errors.size();
                final String html = HTMLMarkdownSerializer.toHTML(compiled.text());
                if (html.isBlank()) this.failures.add(file + ": empty Markdown");
                if (html.contains("class=\"language-mtron_pre\""))
                    this.failures.add(file + ": unclosed or unevaluated mtron_pre block");
            } catch (final RuntimeException e) {
                this.failures.add(file + ": " + e);
            }
            errors.forEach(error -> this.failures.add(file + ": " + error));
        }
    }

    private static MtronPreprocessor.Result compileGuide(final String markdown,
                                                         final Consumer<String> onFailure) {
        return ModuleSource.inFrame(() -> new MtronPreprocessor(MtronPreprocessor.MARKDOWN_HEADER, false, onFailure)
                .compile(markdown));
    }

    private static String verification(final Rec config, final fURI address) {
        final Obj supplied = config.atDirect(uri("report"));
        if (supplied.isNoObj()) return "";
        final Rec report = supplied.asRec();
        if (!uri(address).equals(report.atDirect(uri(MODULE))))
            throw MTronException.of("verification report does not belong to %s", address);
        return "<h2>Verification</h2><pre>" + DocsUtil.esc(report.atDirect(uri(FORMAT)).strValue()) + "</pre>\n";
    }

    static Obj publishFile(final Rec config, final ModuleSource module, final String markdown) {
        final fURI address = module.address();
        final String name = moduleName(module);
        final String verification = verification(config, address);
        final Obj output = config.atDirect(uri(OUTPUT));
        final fURI directory =
                output.isNoObj() ? defaultDirectory(address) : ModuleSource.sourceAddress(output.uriValue());
        if (directory.hasPattern() || directory.hasBranches())
            throw MTronException.of("expected one documentation directory: %s", directory);

        final fURI outputDirectory = directory.removeQ("append");
        final fURI markdownFile = outputDirectory.extend(name + ".doc.md");
        final fURI htmlFile = outputDirectory.extend(name + ".doc.html");
        final Obj authored = snapshot(markdownFile);
        final boolean preserveMarkdown = !authored.isNoObj();
        final String input = preserveMarkdown
                ? new String(authored.asBytes().jvm().array(), StandardCharsets.UTF_8)
                : markdown;

        // Keep bindings across examples in one guide and discard them when the guide is done.
        final List<String> errors = new ArrayList<>();
        final String source = preserveMarkdown && MtronPreprocessor.MARKDOWN_HEADER.matcher(input).find()
                ? compileGuide(input, errors::add).text()
                : input;
        if (!errors.isEmpty())
            throw MTronException.of("%s: %s", markdownFile, String.join("\n", errors));
        final Path workDir;
        try {
            workDir = TikzPreprocessor.MARKDOWN_BLOCK.matcher(source).find()
                    ? Files.createTempDirectory("mdoc-tikz-") : null;
        } catch (final IOException e) {
            throw MTronException.of(e);
        }
        try {
            final TikzPreprocessor.Inline inline = workDir == null
                    ? null : TikzPreprocessor.processMarkdownInline(source, workDir);
            final String htmlSource = inline == null ? source : inline.text();
            final Map<String, String> figures = inline == null ? Map.of() : inline.figures();
            final Obj rendered = toHtml(str(htmlSource, MARKDOWN_TID, null));
            if (rendered.isFail()) return rendered;
            final String body = rendered.strValue();
            if (body.contains("class=\"language-mtron_pre\"") || source.isBlank())
                throw MTronException.of("empty Markdown or unevaluated mtron_pre block at %s", markdownFile);
            // Supply the standalone page chrome around the body returned by Markdown's HTML conversion.
            final String open = "<html><body>";
            final String close = "</body></html>";
            final String stripped = body.startsWith(open) && body.endsWith(close)
                    ? body.substring(open.length(), body.length() - close.length())
                    : body;
            final String content = figures.entrySet().stream()
                    .reduce(stripped, (text, figure) -> text.replace(figure.getKey(), figure.getValue()),
                            (left, right) -> right);
            final String reference = preserveMarkdown && !input.equals(markdown)
                    ? "<details class=\"module-reference\"><summary>Instruction set reference</summary>\n"
                            + HTMLMarkdownSerializer.toHTML(markdown.substring(markdown.indexOf('\n') + 1))
                            + "</details>\n"
                    : "";
            final String html = page(name, content + reference + testSources(module) + verification);
            if (preserveMarkdown) publishHtml(htmlFile, html);
            else publish(markdownFile, source, htmlFile, html);
        } catch (final IOException e) {
            throw MTronException.of(e);
        } finally {
            if (workDir != null) CommonUtil.deleteDirectory(workDir);
        }
        return rec(uri("markdown"), uri(markdownFile), uri("html"), uri(htmlFile));
    }

    private static String testSources(final ModuleSource module) {
        final List<fURI> sources = MTest.testSources(module, Machine.current());
        if (sources.isEmpty()) return "";
        final StringBuilder html = new StringBuilder("<details><summary>Test sources (")
                .append(sources.size()).append(")</summary><ul>");
        final int base = module.address().retract(1).path().size();
        for (final fURI source : sources)
            html.append("<li><code>").append(DocsUtil.esc(String.join("/", source.path().subList(base, source.path().size()))))
                    .append("</code></li>");
        return html.append("</ul></details>\n").toString();
    }

    private static String page(final String name, final String content) {
        // A module runs in its own document, outside the site's MathJax loader.
        final String math = content.contains("\\(") || content.contains("\\[")
                ? "  <script defer src=\"https://cdn.jsdelivr.net/npm/mathjax@4/tex-mml-chtml.js\"></script>\n"
                : "";
        return """
                <!doctype html>
                <html lang="en">
                <head>
                  <meta charset="utf-8">
                  <title>%s</title>
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <link rel="stylesheet" href="%s/css/bootstrap.min.css">
                  <link rel="stylesheet" href="%s/css/metatron.css">
                  <link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/highlight.js/11.5.0/styles/night-owl.min.css">
                %s</head>
                <body>
                <main class="container markdown-body py-4">
                %s</main>
                <script src="%s/highlight/highlight.min.js"></script>
                <script src="%s/highlight/languages/mtron.min.js"></script>
                <script>
                  hljs.configure({ ignoreUnescapedHTML: true, languages: ['mtron'] });
                  hljs.highlightAll();
                </script>
                </body>
                </html>
                """.formatted(DocsUtil.esc(name), SITE, SITE, math, content, SITE, SITE);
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

    /** Publish only the generated HTML, leaving an authored Markdown source untouched. */
    private static synchronized void publishHtml(final fURI htmlFile, final String html) {
        final Obj oldHtml = snapshot(htmlFile);
        try {
            write(htmlFile, html);
        } catch (final RuntimeException failure) {
            restore(htmlFile, oldHtml, failure);
            throw failure;
        }
    }

    private static fURI defaultDirectory(final fURI address) {
        final var path = new ArrayList<>(address.path());
        final String filename = path.getLast();
        final fURI directory = address.qLess().retract(1);
        if (filename.equals(directory.name() + MODULE_SUFFIX)) return directory.extend("doc/");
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
        final Obj prefix = metadata.atDirect(uri(PREFIX));
        if (prefix.isUri()) page.append("Prefix `").append(prefix).append(":`\n\n");
        final Obj tests = metadata.atDirect(uri(TEST));
        if (tests.isUri()) page.append("Test selector `").append(tests).append("`\n\n");
        final List<Inst> instructions = InstSetDocGenerator.declaredInsts(isa);
        page.append("| Types | Instructions | Sugars | Rewrites | Constants |\n")
                .append("| ---: | ---: | ---: | ---: | ---: |\n| ")
                .append(declarations(isa, TYPE).size()).append(" | ")
                .append(instructions.size()).append(" | ")
                .append(declarations(isa, SUGAR).size()).append(" | ")
                .append(declarations(isa, REWRITE).size()).append(" | ")
                .append(declarations(isa, CONST).size()).append(" |\n\n");
        appendDeclarations(page, isa, TYPE, "Types", serializer);
        if (!instructions.isEmpty()) {
            page.append("## Instructions\n\n");
            final Map<String, List<Inst>> domains = new TreeMap<>();
            for (final Inst inst : instructions) {
                final var domain = inst.dom();
                final String key = (domain.vid() == null ? domain.tid() : domain.vid()).toString();
                domains.computeIfAbsent(key, ignored -> new ArrayList<>()).add(inst);
            }
            domains.forEach((domain, rows) -> {
                page.append("### `").append(domain).append("`\n\n");
                for (final Inst inst : rows) {
                    appendCode(page, serializer.write(instB(inst.tid(), inst.args())));
                    appendDescription(page, declarationDoc(inst, true));
                }
            });
        }
        appendDeclarations(page, isa, REWRITE, "Rewrites", serializer);
        appendDeclarations(page, isa, SUGAR, "Sugars", serializer);
        appendDeclarations(page, isa, CONST, "Constants", serializer);
        return page.toString().stripTrailing() + "\n";
    }

    private static List<Obj> declarations(final InstSet isa, final String field) {
        final Obj declaration = isa.jvm().get(uri(field));
        return declaration != null && declaration.isLst() ? declaration.lstValue() : List.of();
    }

    private static void appendDeclarations(
            final StringBuilder page,
            final InstSet isa,
            final String field,
            final String heading,
            final ObjmtronSerializer serializer) {
        final List<Obj> values = declarations(isa, field);
        if (values.isEmpty()) return;
        page.append("## ").append(heading).append("\n\n");
        for (final Obj value : values) {
            appendCode(page, serializer.write(value));
            appendDescription(page, declarationDoc(value, false));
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
