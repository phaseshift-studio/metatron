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
public class ModulePageGeneratorTest {

    /**
     * A lib/ tree: mtrx with both editions of its reference and clstr with none, each with its
     * tests, plus what is not a module: loose files, a directory without an instset file, and one
     * whose instset file is named for another module.
     */
    private static Path lib(final Path tmp) throws IOException {
        final Path lib = tmp.resolve("lib");
        final Path mtrx = lib.resolve("phaseshift/mtrx");
        Files.createDirectories(mtrx.resolve("doc"));
        Files.createDirectories(mtrx.resolve("test"));
        Files.writeString(mtrx.resolve("mtrx.instset.mtron"), "[== mtrx ==]\n");
        Files.writeString(mtrx.resolve("test/mtrx.test.mtron"), "[== mtrx tests ==]\n");
        Files.writeString(mtrx.resolve("doc/mtrx.doc.md"), "# mtrx\n");
        Files.writeString(mtrx.resolve("doc/mtrx.doc.html"), "<!doctype html><title>mtrx</title>\n");
        final Path clstr = lib.resolve("phaseshift/clstr");
        Files.createDirectories(clstr.resolve("test"));
        Files.writeString(clstr.resolve("clstr.instset.mtron"), "[== clstr ==]\n");
        Files.writeString(clstr.resolve("test/clstr.test.mtron"), "[== clstr tests ==]\n");
        // not modules
        Files.writeString(lib.resolve("README.md"), "lib's own note\n");
        Files.writeString(lib.resolve("phaseshift/README.md"), "the org's own note\n");
        Files.createDirectories(lib.resolve("phaseshift/notes"));
        Files.writeString(lib.resolve("phaseshift/notes/notes.md"), "notes\n");
        Files.createDirectories(lib.resolve("phaseshift/rings"));
        Files.writeString(lib.resolve("phaseshift/rings/ring.instset.mtron"), "[== misnamed ==]\n");
        return lib;
    }

    @Test
    public void testScanFindsEachModuleByItsInstSetFile(@TempDir final Path tmp) throws IOException {
        assertEquals(List.of(new ModulePageGenerator.Module("phaseshift", "clstr", false, false),
                        new ModulePageGenerator.Module("phaseshift", "mtrx", true, true)),
                ModulePageGenerator.scan(lib(tmp)),
                "modules are ordered by org and name, and only their instset file makes them modules");
        assertEquals(List.of(), ModulePageGenerator.scan(tmp.resolve("missing")), "no lib/ means no modules");
    }

    @Test
    public void testPageFramesTheHtmlReferenceUnderTheSiteHeader() {
        final String page = ModulePageGenerator.page(new ModulePageGenerator.Module("phaseshift", "mtrx", true, true),
                "../../..");

        assertTrue(page.contains("<title>mtrx · PhaseShift Studio</title>"), "the page is titled for its module: " + page);
        // the site header and footer, with their links rewritten for lib/<org>/<module>/
        assertTrue(page.contains("id=\"isa_dropdown\""), "the page carries the site header");
        assertTrue(page.contains("href=\"../../../css/metatron.css\""), "header assets resolve three levels down");
        assertTrue(page.contains("<footer"), "the page carries the site footer");
        // the frame holds the reference as the module ships it: a sibling path, not a rendered copy
        assertTrue(page.contains("<iframe class=\"module-doc\" src=\"doc/mtrx.doc.html\" title=\"mtrx\"></iframe>"),
                "the page frames doc/mtrx.doc.html: " + page);
        assertTrue(page.contains("<script src=\"../../../js/module-doc.js\" defer></script>"),
                "the frame-sizing script resolves from the page's depth");
        // the frame sits in the header's <main>, which the footer closes
        final int frame = page.indexOf("<iframe");
        assertTrue(page.indexOf("<main") < frame && frame < page.indexOf("</main>"), "the frame is the page's content");
    }

    @Test
    public void testOnlyAModuleWithAnHtmlReferenceGetsAPage(@TempDir final Path tmp) throws IOException {
        final Path website = tmp.resolve("website");
        ModulePageGenerator.main(new String[]{"-l", lib(tmp).toString(), "-w", website.toString()});

        final Path mtrx = website.resolve("lib/phaseshift/mtrx/index.html");
        assertTrue(Files.isRegularFile(mtrx), "mtrx has an html reference, so it gets a page");
        assertTrue(Files.readString(mtrx).contains("src=\"doc/mtrx.doc.html\""), "the page frames mtrx's reference");
        assertFalse(Files.exists(website.resolve("lib/phaseshift/clstr")), "clstr has no reference to frame");
        assertFalse(Files.exists(website.resolve("lib/phaseshift/rings")), "rings is not a module");
        // a second run over the same tree leaves the page alone
        assertFalse(ModulePageGenerator.write(website, new ModulePageGenerator.Module("phaseshift", "mtrx", true, true)),
                "an unchanged page is not rewritten");
    }
}
