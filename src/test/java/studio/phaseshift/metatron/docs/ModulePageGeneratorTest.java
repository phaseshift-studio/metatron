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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import studio.phaseshift.metatron.AbstractMetatronTest;
import studio.phaseshift.metatron.docs.ModulePageGenerator.Module;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * The website's modules are read from lib/'s file layout alone: a directory
 * <org>/<module>/ holding <module>.instset.mtron is a module, and its
 * doc/<module>.doc.md and doc/<module>.doc.html are the two editions of its reference.
 * The scan decides what the header's modules block lists, and a module with an html
 * reference gets a page that frames that file, unchanged, under the site header.
 */
public class ModulePageGeneratorTest extends AbstractMetatronTest {

    /**
     * A lib/ tree across two orgs with each combination of a reference's editions: mtrx has both,
     * solo only the html, draft only the Markdown, clstr neither, and each has its tests. Beside
     * them is what is not a module: loose files, a directory without an instset file, and rings,
     * whose instset file is named for another module though it holds an html reference a page
     * would frame.
     */
    private static Path lib(final Path tmp) throws IOException {
        final Path lib = tmp.resolve("lib");
        module(lib, "phaseshift/mtrx", true, true);
        module(lib, "acme/solo", false, true);
        module(lib, "phaseshift/draft", true, false);
        module(lib, "phaseshift/clstr", false, false);
        Files.writeString(lib.resolve("README.md"), "lib's own note\n");
        Files.writeString(lib.resolve("phaseshift/README.md"), "the org's own note\n");
        Files.createDirectories(lib.resolve("phaseshift/notes"));
        Files.writeString(lib.resolve("phaseshift/notes/notes.md"), "notes\n");
        Files.createDirectories(lib.resolve("phaseshift/rings/doc"));
        Files.writeString(lib.resolve("phaseshift/rings/ring.instset.mtron"), "[== misnamed ==]\n");
        Files.writeString(lib.resolve("phaseshift/rings/doc/rings.doc.html"), "<!doctype html><title>rings</title>\n");
        return lib;
    }

    private static void module(final Path lib, final String path, final boolean markdown, final boolean html)
            throws IOException {
        final Path dir = lib.resolve(path);
        final String name = dir.getFileName().toString();
        Files.createDirectories(dir.resolve("test"));
        Files.writeString(dir.resolve(name + ".instset.mtron"), "[== " + name + " ==]\n");
        Files.writeString(dir.resolve("test").resolve(name + ".test.mtron"), "[== " + name + " tests ==]\n");
        Files.createDirectories(dir.resolve("doc"));
        if (markdown) Files.writeString(dir.resolve("doc").resolve(name + ".doc.md"), "# " + name + "\n");
        if (html) Files.writeString(dir.resolve("doc").resolve(name + ".doc.html"), "<!doctype html><title>" + name + "</title>\n");
    }

    @Test
    public void testScanFindsEachModuleByItsInstSetFile(@TempDir final Path tmp) throws IOException {
        assertEquals(List.of(new Module("acme", "solo", false, true, true),
                        new Module("phaseshift", "clstr", false, false, true),
                        new Module("phaseshift", "draft", true, false, true),
                        new Module("phaseshift", "mtrx", true, true, true)),
                ModulePageGenerator.scan(lib(tmp)),
                "modules are ordered by org and name, each edition is read from its own file, and only a module's"
                        + " instset file makes it one");
        assertEquals(List.of(), ModulePageGenerator.scan(tmp.resolve("missing")), "no lib/ means no modules");
    }

    @Test
    public void testPageFramesTheHtmlReferenceUnderTheSiteHeader() {
        final String page = ModulePageGenerator.render(new Module("phaseshift", "mtrx", true, true, true));

        assertTrue(page.contains("<title>mtrx · PhaseShift Studio</title>"), "the page is titled for its module: " + page);
        // the site header and footer, their links climbing from lib/<org>/<module>/ to the website root
        assertTrue(page.contains("id=\"isa_dropdown\""), "the page carries the site header: " + page);
        assertTrue(page.contains("href=\"../../../css/metatron.css\""), "header assets resolve three levels down: " + page);
        assertTrue(page.contains("<footer"), "the page carries the site footer: " + page);
        // the frame holds the reference as the module ships it: a sibling path, not a rendered copy
        assertTrue(page.contains("<iframe class=\"module-doc\" src=\"doc/mtrx.doc.html\" title=\"mtrx\"></iframe>"),
                "the page frames doc/mtrx.doc.html: " + page);
        assertTrue(page.contains("<script src=\"../../../js/module-doc.js\" defer></script>"),
                "the script that blends and sizes the frame resolves from the page's depth: " + page);
        // the frame sits in the header's <main>, which the footer closes
        final int frame = page.indexOf("<iframe");
        assertTrue(page.indexOf("<main") < frame && frame < page.indexOf("</main>"), "the frame is the page's content: " + page);
    }

    @Test
    public void testPageEscapesTheModuleName() {
        final String page = ModulePageGenerator.render(new Module("r&d", "x'y", false, true, true));

        assertTrue(page.contains("<title>x&#39;y · PhaseShift Studio</title>"), "the title is escaped: " + page);
        assertTrue(page.contains("<iframe class=\"module-doc\" src=\"doc/x&#39;y.doc.html\" title=\"x&#39;y\"></iframe>"),
                "the frame's source and title are escaped: " + page);
    }

    @Test
    public void testOnlyAModuleWithAnHtmlReferenceGetsAPage(@TempDir final Path tmp) throws IOException {
        final Path website = tmp.resolve("website");
        ModulePageGenerator.main(new String[]{"-l", lib(tmp).toString(), "-w", website.toString()});

        // an html reference, with or without the Markdown beside it: a page whose links climb to the root
        for (final String name : List.of("acme/solo", "phaseshift/mtrx")) {
            final String page = Files.readString(website.resolve("lib").resolve(name).resolve("index.html"));
            final String leaf = name.substring(name.indexOf('/') + 1);
            assertTrue(page.contains("<iframe class=\"module-doc\" src=\"doc/" + leaf + ".doc.html\""),
                    name + "'s page frames its reference: " + page);
            assertTrue(page.contains("<script src=\"../../../js/module-doc.js\" defer></script>"),
                    name + "'s page links resolve from lib/<org>/<module>/: " + page);
        }
        // the Markdown alone, no reference, or no module: nothing to frame, so no page
        for (final String name : List.of("phaseshift/draft", "phaseshift/clstr", "phaseshift/rings")) {
            assertFalse(Files.exists(website.resolve("lib").resolve(name)), name + " gets no page");
        }
    }

    @Test
    public void testWriteRewritesOnlyAChangedPage(@TempDir final Path tmp) throws IOException {
        final Path website = tmp.resolve("website");
        final Module mtrx = new Module("phaseshift", "mtrx", true, true, true);
        final Path page = website.resolve("lib/phaseshift/mtrx/index.html");
        Files.createDirectories(page.getParent());
        Files.writeString(page, "stale\n");

        assertTrue(ModulePageGenerator.write(website, mtrx), "a page whose content changed is rewritten");
        assertEquals(ModulePageGenerator.render(mtrx), Files.readString(page), "and now holds the current page");
        assertFalse(ModulePageGenerator.write(website, mtrx), "an unchanged page is not rewritten");
    }
}
