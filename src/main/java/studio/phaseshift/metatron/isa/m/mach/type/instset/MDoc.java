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
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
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
import java.util.Base64;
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
import studio.phaseshift.metatron.furi.q.QCollection;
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
            final Reference reference = ModuleSource.inFrame(() -> reference(module, module.mount()));
            return publishFile(config, module, reference);
        }
        final Rec declaration = ModuleSource.readInstSet(root);
        final Obj documents = ModuleSource.inFrame(() -> render(InstSet.declare(declaration)));
        final Obj output = config.atDirect(uri(OUTPUT));
        return documents.isFail() ? documents : publish(output.isNoObj() ? root.extend(DOC) : output.uriValue(), documents);
    }

    static Obj render(final InstSet isa) {
        final Reference reference = reference(isa.vid().name(), rec(), isa);
        reference.warn(isa);
        final Obj markdown = str(reference.markdown(), MARKDOWN_TID, null);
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

    static Obj publishFile(final Rec config, final ModuleSource module, final Reference reference) {
        reference.warn(config);
        final String markdown = reference.markdown();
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
            final boolean guide = preserveMarkdown && !input.equals(markdown);
            final int end = content.indexOf("</h1>");
            final boolean titled = content.stripLeading().startsWith("<h1>") && end >= 0;
            final String title = titled ? content.substring(0, end + 5) : "<h1>" + DocsUtil.esc(name) + "</h1>";
            final String guideBody = !guide ? "" : titled ? content.substring(end + 5) : content;
            final String html = page(name, "<header class=\"module-title\">" + icon(module) + title
                    + resources(module, markdownFile, htmlFile)
                    + "<a class=\"module-home\" href=\"http://metatron.phaseshift.studio\"><img width=\"36\" height=\"33\""
                    + " src=\"" + SITE + "/images/metatron-character-mini.png\" alt=\"\">metatron</a></header>\n"
                    + "<details class=\"module-reference\"" + (guide ? "" : " open") + ">"
                    + "<summary><span class=\"module-toggle\">instruction set reference</span>" + reference.counts() + "</summary>\n"
                    + reference.html() + "</details>\n" + guideBody + verification);
            if (preserveMarkdown) publishHtml(htmlFile, html);
            else publish(markdownFile, source, htmlFile, html);
        } catch (final IOException e) {
            throw MTronException.of(e);
        } finally {
            if (workDir != null) CommonUtil.deleteDirectory(workDir);
        }
        return rec(uri("markdown"), uri(markdownFile), uri("html"), uri(htmlFile));
    }

    private static String icon(final ModuleSource module) {
        final Obj icon = module.metadata().atDirect(uri(ICON));
        if (icon.isNoObj()) return "";
        final fURI file = module.address().retract(1).extend(icon.uriValue());
        final Obj image = Machine.read(ModuleSource.asBytes(file));
        // Modules copied without their optional assets still have a usable text title.
        if (!image.isBytes()) return "";
        final byte[] data = image.asBytes().jvm().array();
        if (!new String(data, StandardCharsets.UTF_8).contains("<svg")) return "";
        return "<img width=\"42\" height=\"42\" alt=\"\" src=\"data:image/svg+xml;base64,"
                + Base64.getEncoder().encodeToString(data) + "\">";
    }

    private static String resources(final ModuleSource module, final fURI markdown, final fURI html) {
        final fURI root = module.address().retract(1);
        final fURI output = html.retract(1);
        final boolean local = output.path(List.of()).equals(root.path(List.of()));
        final Path directory = Path.of(String.join("/", output.path()));
        final Map<String, String> links = new TreeMap<>();
        // Only a packaged module owns its directory. A loose instruction set can live alongside unrelated files.
        final List<fURI> files = new ArrayList<>();
        if (moduleName(module).equals(root.name()))
            files.addAll(ModuleSource.files(root, Machine.read(root)).toList());
        else files.addAll(MTest.testSources(module, Machine.current()));
        files.add(module.address());
        for (final fURI file : files) {
            final String path = String.join("/", file.path().subList(root.path().size(), file.path().size()));
            if (path.isEmpty() || path.startsWith(".") || path.contains("/.")) continue;
            // Links in a copied module must still resolve from the guide, including a custom output directory.
            final String href = local ? directory.relativize(Path.of(String.join("/", file.path()))).toString().replace('\\', '/')
                    : file.toString();
            links.put(path, href);
        }
        // The two editions may be published for the first time after this page is rendered.
        for (final fURI file : List.of(markdown, html))
            links.put("doc/" + file.name(), file.name());
        return "<details class=\"module-resources\"><summary>module resources</summary>"
                + resourceList(links) + "</details>";
    }

    private static String resourceList(final Map<String, String> links) {
        final StringBuilder list = new StringBuilder("<ul>");
        final Map<String, Map<String, String>> directories = new TreeMap<>();
        links.forEach((path, href) -> {
            final int slash = path.indexOf('/');
            if (slash >= 0) {
                directories.computeIfAbsent(path.substring(0, slash), key -> new TreeMap<>())
                        .put(path.substring(slash + 1), href);
            } else {
                list.append("<li><a target=\"_blank\" rel=\"noopener\" href=\"").append(DocsUtil.esc(href))
                        .append("\">").append(DocsUtil.esc(path)).append("</a></li>");
            }
        });
        directories.forEach((name, children) -> list.append("<li>").append(DocsUtil.esc(name))
                .append(resourceList(children)).append("</li>"));
        return list.append("</ul>").toString();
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
                  <style>%s</style>
                %s</head>
                <body>
                <main class="container markdown-body py-4">
                %s</main>
                <script>%s</script>
                <script src="%s/highlight/highlight.min.js"></script>
                <script src="%s/highlight/languages/mtron.min.js"></script>
                <script>
                  hljs.configure({ ignoreUnescapedHTML: true, languages: ['mtron'] });
                  hljs.highlightAll();
                </script>
                </body>
                </html>
                """.formatted(DocsUtil.esc(name), SITE, SITE, CommonUtil.readResource(MDoc.class, "module.css"), math,
                              content, CommonUtil.readResource(MDoc.class, "module.js"), SITE, SITE);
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

    record Reference(String markdown, String counts, String html, List<String> warnings) {
        void warn(final Obj owner) {
            for (final String warning : this.warnings) owner.logger().warn("%s", warning);
        }
    }

    static Reference reference(final ModuleSource module, final InstSet isa) {
        return reference(moduleName(module), module.metadata(), isa);
    }

    private static Reference reference(final String name, final Rec metadata, final InstSet isa) {
        final List<String> warnings = new ArrayList<>();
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
        final int[] counts = { declarations(isa, TYPE).size(), instructions.size(), declarations(isa, SUGAR).size(),
                declarations(isa, REWRITE).size(), declarations(isa, CONST).size() };
        final StringBuilder html = new StringBuilder(HTMLMarkdownSerializer.toHTML(page.substring(page.indexOf("\n") + 1)));
        page.append("| Types | Instructions | Sugars | Rewrites | Constants |\n")
                .append("| ---: | ---: | ---: | ---: | ---: |\n| ");
        for (final int count : counts) page.append(count).append(" | ");
        page.setLength(page.length() - 1);
        page.append("\n\n");
        final int types = page.length();
        appendDeclarations(page, isa, TYPE, "Types", serializer);
        html.append(HTMLMarkdownSerializer.toHTML(page.substring(types)));
        if (!instructions.isEmpty()) {
            page.append("## Instructions\n\n");
            html.append("""
                    <div class="module-instructions">
                    <h2>Instructions</h2>
                    <div role="group" aria-label="Group instructions by" hidden>
                      <button type="button" data-by="name" aria-pressed="false">name</button>
                      <button type="button" data-by="dom" aria-pressed="true">dom</button>
                      <button type="button" data-by="rng" aria-pressed="false">rng</button>
                    </div></div>
                    <div class="module-groups">
                    """);
            final Map<String, List<Inst>> domains = new TreeMap<>();
            for (final Inst inst : instructions)
                domains.computeIfAbsent(typeName(inst.dom()), ignored -> new ArrayList<>()).add(inst);
            domains.forEach((domain, rows) -> {
                page.append("### `").append(domain).append("`\n\n");
                html.append("<h3><code>").append(DocsUtil.esc(domain)).append("</code></h3>\n");
                for (final Inst inst : rows) {
                    final int start = page.length();
                    final String signature = serializer.write(instB(inst.tid(), inst.args()));
                    appendCode(page, signature);
                    instructionDocs(page, inst, signature, warnings);
                    html.append("<div data-name=\"").append(DocsUtil.esc(inst.tid().name()))
                            .append("\" data-dom=\"").append(DocsUtil.esc(domain))
                            .append("\" data-rng=\"").append(DocsUtil.esc(typeName(inst.rng()))).append("\">\n")
                            .append(HTMLMarkdownSerializer.toHTML(page.substring(start))).append("</div>\n");
                }
            });
            html.append("</div>\n");
        }
        final int remaining = page.length();
        appendDeclarations(page, isa, REWRITE, "Rewrites", serializer);
        appendDeclarations(page, isa, SUGAR, "Sugars", serializer);
        appendDeclarations(page, isa, CONST, "Constants", serializer);
        html.append(HTMLMarkdownSerializer.toHTML(page.substring(remaining)));
        return new Reference(page.toString().stripTrailing() + "\n", counts(counts), html.toString(), List.copyOf(warnings));
    }

    private static String typeName(final Type type) {
        return (type.vid() == null ? type.tid() : type.vid()).toString();
    }

    private static String counts(final int[] counts) {
        final String[] labels = { TYPE, INST, SUGAR, REWRITE, CONST };
        final String[] paths = {
                "M8 4H3v16h5M16 4h5v16h-5M9 12h6",
                "m4 6 6 6-6 6m9-1h7",
                "M10 4q0 7-7 8 7 1 7 8 1-7 8-8-7-1-8-8M19 2v6m-3-3h6",
                "M3 8h17l-4-4m5 12H4l4 4",
                "M8 3h8m-4 0v11m-5 7 5-7 5 7M4 9h16"
        };
        final StringBuilder html = new StringBuilder("<span class=\"module-counts\">");
        for (int i = 0; i < labels.length; i++)
            html.append("<span><svg aria-hidden=\"true\" viewBox=\"0 0 24 24\"><path d=\"")
                    .append(paths[i]).append("\"/></svg>").append(labels[i]).append(": <b>")
                    .append(counts[i]).append("</b></span>");
        return html.append("</span>").toString();
    }

    static List<Obj> declarations(final InstSet isa, final String field) {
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
            if (value.isType() && value.vid() != null) appendClaims(page, value.vid());
        }
    }

    private static void instructionDocs(final StringBuilder page, final Inst inst, final String signature,
                                        final List<String> warnings) {
        final Rec doc = declarationDoc(inst, true);
        final String label = signature.replaceAll("\\s+", " ");
        if (doc == null || description(doc).isBlank()) warnings.add("no description provided for " + label);
        appendDescription(page, doc);
        final Rec fields = doc == null ? rec() : doc;
        if (!inst.dom().c().isZero()) component(page, DOM, fields.atDirect(uri(DOM)), label, warnings);
        if (!inst.rng().c().isZero()) component(page, RNG, fields.atDirect(uri(RNG)), label, warnings);
        final Obj args = fields.atDirect(uri(ARGS));
        final List<Obj> keys = inst.args().isRec() ? List.copyOf(inst.args().asRec().jvm().keySet()) : List.of();
        for (int i = 0; i < inst.args().count(); i++) {
            final fURI name = keys.isEmpty() ? Inst.Helper.name(inst.arg(i)) : keys.get(i).uriValue();
            final String slot = name == null ? Integer.toString(i) : name.name();
            Obj text = args;
            if (args.isRec()) {
                text = args.asRec().atDirect(uri(slot));
                if (text.isNoObj()) text = args.asRec().atDirect(jnt(i));
            } else if (args.isLst() && i < args.lstValue().size()) text = args.lstValue().get(i);
            component(page, "argument " + slot, text, label, warnings);
        }
        final Obj examples = fields.atDirect(uri(EXAMPLE));
        if (examples.isLst())
            for (final Obj example : examples.lstValue())
                if (example.isStr() || example.isRec()) appendCode(page, QCollection.Docs.renderExample(example));
        appendClaims(page, inst.tid());
    }

    private static void component(final StringBuilder page, final String field, final Obj text, final String signature,
                                  final List<String> warnings) {
        if (!text.isStr() || text.strValue().isBlank())
            warnings.add("no " + field + " description provided for " + signature);
        else page.append("**").append(DocsUtil.esc(field)).append("**  ")
                .append(DocsUtil.esc(text.strValue())).append("\n\n");
    }

    private static void appendClaims(final StringBuilder page, final fURI address) {
        Machine.read(address.addQ(QCollection.DECQ)).stream().filter(Obj::isRec).forEach(value -> {
            final Rec declaration = value.asRec();
            final Obj subject = declaration.atDirect(uri(OBJ));
            if (subject.isInst() ? !address.equals(subject.tid()) :
                    !subject.isType() || !address.equals(subject.vid())) return;
            for (final String key : List.of(THEORY, LAW, INVERSE, CONVERSE, DERIVATION, FORM)) {
                final Obj claim = declaration.atDirect(uri(key));
                if (claim.isNoObj()) continue;
                page.append("**").append(key).append("**\n\n");
                appendCode(page, ObjmtronUISerializer.prettyPrint().write(claim));
            }
        });
    }

    private static Rec declarationDoc(final Obj value, final boolean signature) {
        final fURI address = value.isInst() ? value.tid() : value.vid();
        if (address == null) return null;
        final List<Rec> docs = descriptions(address);
        if (!signature) return docs.isEmpty() ? null : docs.getFirst();
        if (docs.isEmpty() && !address.equals(address.basePath())) {
            final List<Rec> operationDocs = descriptions(address.basePath()).stream()
                    .filter(doc -> describes(doc, address))
                    .toList();
            return operationDocs.size() == 1 ? operationDocs.getFirst() : null;
        }
        return docs.stream().filter(doc -> describes(doc, address)).findFirst().orElse(null);
    }

    // A single answer may still describe a sibling with different argument types.
    private static boolean describes(final Rec doc, final fURI address) {
        final Obj subject = doc.atDirect(uri(OBJ));
        return subject.isNoObj() || subject.isInst() && address.toString().equals(subject.tid().toString());
    }

    private static List<Rec> descriptions(final fURI address) {
        return Machine.read(address.addQ("docq")).stream()
                .filter(Rec.class::isInstance)
                .map(Rec.class::cast)
                .filter(QCollection::hasDocs)
                .toList();
    }

    private static String description(final Rec doc) {
        final Obj desc = doc.atDirect(uri("desc"));
        return desc.isStr() && !QCollection.NO_DOCS_STRING.equals(desc.strValue()) ? desc.strValue() : "";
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
