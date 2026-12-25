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

package studio.phaseshift.metatron.docs;

import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes one website page per mtron module: the site header and footer ({@link SiteChrome})
 * around an iframe of the module's own reference, {@code doc/<module>.doc.html}.
 *
 * <p>Modules live in the repository's {@code lib/}, one directory per module under its org:
 * {@code lib/<org>/<module>/} holds {@code <module>.instset.mtron}, {@code test/<module>.test.mtron}
 * and, once generated, the module's reference as {@code doc/<module>.doc.md} and
 * {@code doc/<module>.doc.html}. The build copies that tree unchanged to {@code docs/website/lib}
 * (the pom's {@code copy-lib-to-website}), and this generator adds
 * {@code docs/website/lib/<org>/<module>/index.html} for each module whose reference has an html
 * edition. That reference is a standalone page with its own stylesheet, so it is framed rather
 * than re-rendered: the site's stylesheets never reach it, and the file the menu's {@code [html]}
 * pill opens stays exactly what the module ships. {@code js/module-doc.js} blends the reference
 * into the page and sizes the frame to it. {@link HeaderGenerator} lists the same modules in the
 * instruction-sets dropdown. The site build clears {@code docs/website/lib} before this runs (the
 * pom's {@code clean-lib-for-site}), so a module removed from {@code lib/} leaves no page behind.</p>
 *
 * <p>Only the file layout is read: no module is loaded or evaluated.</p>
 *
 * <h3>Usage</h3>
 * <pre>
 * java studio.phaseshift.metatron.docs.ModulePageGenerator [-l &lt;lib-dir&gt;] [-w &lt;website-dir&gt;]
 * </pre>
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public final class ModulePageGenerator {

    private static final GraphittyLogger LOG = Graphitty.log(ModulePageGenerator.class);

    private ModulePageGenerator() {
    }

    public static void main(final String[] args) throws IOException {
        Path libDir = Path.of("lib");
        Path websiteDir = Path.of("docs/website");
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "-l", "--lib" -> libDir = Path.of(args[++i]);
                case "-w", "--website" -> websiteDir = Path.of(args[++i]);
                default -> LOG.error("[modules] ignoring unknown arg: %s", args[i]);
            }
        }
        final List<Module> modules = scan(libDir);
        int written = 0;
        for (final Module module : modules) {
            if (module.html() && write(websiteDir, module)) written++;
        }
        LOG.info("[modules] %d modules, %d pages written", modules.size(), written);
    }

    /**
     * The modules under {@code libDir}, ordered by org and then by name: every
     * {@code <org>/<module>/} directory that holds {@code <module>.instset.mtron}, with whether its
     * {@code doc/} holds the Markdown and the html edition of its reference.
     */
    static List<Module> scan(final Path libDir) throws IOException {
        if (!Files.isDirectory(libDir)) {
            LOG.error("[modules] not a directory: %s", libDir);
            return List.of();
        }
        final List<Module> modules = new ArrayList<>();
        for (final Path org : directories(libDir)) {
            for (final Path dir : directories(org)) {
                final String name = dir.getFileName().toString();
                if (!Files.isRegularFile(dir.resolve(name + ".instset.mtron"))) continue;
                modules.add(new Module(org.getFileName().toString(), name,
                        Files.isRegularFile(dir.resolve("doc").resolve(name + ".doc.md")),
                        Files.isRegularFile(dir.resolve("doc").resolve(name + ".doc.html")),
                        Files.isRegularFile(dir.resolve("test").resolve(name + ".test.mtron"))));
            }
        }
        return modules;
    }

    /**
     * The (sorted) subdirectories of {@code dir}.
     */
    private static List<Path> directories(final Path dir) throws IOException {
        try (final var stream = Files.list(dir)) {
            return stream.filter(Files::isDirectory).sorted().toList();
        }
    }

    /**
     * Write {@code module}'s page under {@code websiteDir}, returning {@code false} when the file
     * already holds it, so a site build that changes nothing leaves no diff.
     */
    static boolean write(final Path websiteDir, final Module module) throws IOException {
        final Path file = websiteDir.resolve("lib").resolve(module.page());
        if (!DocsUtil.writeIfChanged(file, render(module))) return false;
        LOG.info("[modules] wrote %s", file);
        return true;
    }

    /**
     * {@code module}'s page: the site header, the frame around the module's html reference (a
     * sibling path, {@code doc/<module>.doc.html}), the script that blends and sizes the frame, and
     * the site footer. Every page sits at {@code lib/<org>/<module>/index.html}, so its links climb
     * back to the website root from that depth.
     */
    static String render(final Module module) {
        final String depth = DocsUtil.depth(Path.of(""), Path.of("lib").resolve(module.page()));
        final String name = DocsUtil.esc(module.name());
        return SiteChrome.header(depth, name + " · PhaseShift Studio", "")
                + "    <iframe class=\"module-doc\" src=\"doc/" + name + ".doc.html\" title=\"" + name + "\"></iframe>\n"
                + "    <script src=\"" + depth + "/js/module-doc.js\" defer></script>\n"
                + SiteChrome.footer(depth);
    }

    /**
     * One module of {@code lib/}: its org, its name, whether its test suite exists, and whether its reference exists as Markdown
     * ({@code doc/<name>.doc.md}) and as html ({@code doc/<name>.doc.html}). Each path below is
     * relative to {@code lib/}, which is the same path in the repository and on the website.
     */
    record Module(String org, String name, boolean markdown, boolean html, boolean test) {

        /** The module's source, {@code <org>/<name>/<name>.instset.mtron}. */
        String source() {
            return this.org + "/" + this.name + "/" + this.name + ".instset.mtron";
        }

        /** The module's test suite. */
        String testSource() {
            return this.org + "/" + this.name + "/test/" + this.name + ".test.mtron";
        }

        /** The Markdown edition of its reference. */
        String markdownDoc() {
            return this.org + "/" + this.name + "/doc/" + this.name + ".doc.md";
        }

        /** The html edition of its reference. */
        String htmlDoc() {
            return this.org + "/" + this.name + "/doc/" + this.name + ".doc.html";
        }

        /** The page this generator writes, framing {@link #htmlDoc()}. */
        String page() {
            return this.org + "/" + this.name + "/index.html";
        }
    }
}
